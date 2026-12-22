package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.harsh.pdfstudio.utils.AppExecutors;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * On-demand local repository for real PaddleOCR ONNX models & language dictionaries,
 * modeled after {@code FontManager}:
 * checks {@code filesDir/ocr_models/paddleocr/} first, and downloads required PP-OCR ONNX
 * weights + character dictionaries on demand.
 */
public final class PaddleOcrManager {

    public interface DownloadListener {
        void onProgress(int percent);
        void onReady();
        void onFailed(String error);
    }

    private static final String REPO_DIR = "ocr_models/paddleocr";

    public static final String DET_MODEL_FILE = "ch_PP-OCRv4_det_infer.onnx";
    public static final String EN_REC_MODEL_FILE = "en_PP-OCRv3_rec_infer.onnx";
    public static final String MULTI_REC_MODEL_FILE = "ch_PP-OCRv4_rec_infer.onnx";
    public static final String EN_DICT_FILE = "en_dict.txt";
    public static final String MULTI_DICT_FILE = "ppocr_keys_v1.txt";

    private static final String DET_MODEL_URL =
            "https://huggingface.co/SWHL/RapidOCR/resolve/main/PP-OCRv4/ch_PP-OCRv4_det_infer.onnx";
    private static final String EN_REC_MODEL_URL =
            "https://huggingface.co/SWHL/RapidOCR/resolve/main/PP-OCRv3/en_PP-OCRv3_rec_infer.onnx";
    private static final String MULTI_REC_MODEL_URL =
            "https://huggingface.co/SWHL/RapidOCR/resolve/main/PP-OCRv4/ch_PP-OCRv4_rec_infer.onnx";
    private static final String EN_DICT_URL =
            "https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/main/ppocr/utils/en_dict.txt";
    private static final String MULTI_DICT_URL =
            "https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/main/ppocr/utils/ppocr_keys_v1.txt";

    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean IN_FLIGHT = new AtomicBoolean(false);

    private final File modelDir;

    public PaddleOcrManager(@NonNull Context context) {
        Context appCtx = context.getApplicationContext();
        this.modelDir = new File(appCtx.getFilesDir(), REPO_DIR);
        if (!modelDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            modelDir.mkdirs();
        }
    }

    public static boolean isEnglishOnly(String language) {
        return language == null || language.trim().isEmpty() || "English".equalsIgnoreCase(language.trim());
    }

    public boolean isModelBundleReady() {
        return isModelBundleReady("English");
    }

    public boolean isModelBundleReady(String language) {
        File det = new File(modelDir, DET_MODEL_FILE);
        boolean english = isEnglishOnly(language);
        File rec = new File(modelDir, english ? EN_REC_MODEL_FILE : MULTI_REC_MODEL_FILE);
        File dict = new File(modelDir, english ? EN_DICT_FILE : MULTI_DICT_FILE);
        return det.exists() && det.length() > 100_000
                && rec.exists() && rec.length() > 100_000
                && dict.exists() && dict.length() > 0;
    }

    public File getDetectionModelFile() {
        return new File(modelDir, DET_MODEL_FILE);
    }

    public File getRecognitionModelFile(String language) {
        return new File(modelDir, isEnglishOnly(language) ? EN_REC_MODEL_FILE : MULTI_REC_MODEL_FILE);
    }

    public List<String> loadDictionary(String language) throws IOException {
        File dictFile = new File(modelDir, isEnglishOnly(language) ? EN_DICT_FILE : MULTI_DICT_FILE);
        if (!dictFile.exists()) {
            throw new IOException("OCR dictionary missing: " + dictFile.getName());
        }
        List<String> chars = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(dictFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                chars.add(line);
            }
        }
        return chars;
    }

    public void downloadModelsIfNeeded(@NonNull DownloadListener listener) {
        downloadModelsIfNeeded("English", listener);
    }

    public void downloadModelsIfNeeded(String language, @NonNull DownloadListener listener) {
        if (isModelBundleReady(language)) {
            MAIN_HANDLER.post(listener::onReady);
            return;
        }
        if (!IN_FLIGHT.compareAndSet(false, true)) {
            return;
        }

        final boolean english = isEnglishOnly(language);
        AppExecutors.networkIo().execute(() -> {
            try {
                if (!modelDir.exists() && !modelDir.mkdirs()) {
                    throw new IOException("Unable to create PaddleOCR model directory");
                }

                // 1. Shared detection model (~4.7 MB)
                File detFile = getDetectionModelFile();
                if (!detFile.exists() || detFile.length() < 100_000) {
                    downloadFileAtomically(DET_MODEL_URL, detFile, listener, 0, 45);
                } else {
                    postProgress(listener, 45);
                }

                // 2. Language-specific recognition model
                File recFile = getRecognitionModelFile(language);
                String recUrl = english ? EN_REC_MODEL_URL : MULTI_REC_MODEL_URL;
                if (!recFile.exists() || recFile.length() < 100_000) {
                    downloadFileAtomically(recUrl, recFile, listener, 45, 92);
                } else {
                    postProgress(listener, 92);
                }

                // 3. Language dictionary
                File dictFile = new File(modelDir, english ? EN_DICT_FILE : MULTI_DICT_FILE);
                String dictUrl = english ? EN_DICT_URL : MULTI_DICT_URL;
                if (!dictFile.exists() || dictFile.length() == 0) {
                    downloadFileAtomically(dictUrl, dictFile, listener, 92, 100);
                }

                postProgress(listener, 100);
                MAIN_HANDLER.post(listener::onReady);
            } catch (IOException | RuntimeException e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Download failed";
                MAIN_HANDLER.post(() -> listener.onFailed(msg));
            } finally {
                IN_FLIGHT.set(false);
            }
        });
    }

    private static void downloadFileAtomically(
            String url,
            File target,
            DownloadListener listener,
            int startPct,
            int endPct) throws IOException {
        Request req = new Request.Builder().url(url).get().build();
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (Response resp = HTTP_CLIENT.newCall(req).execute()) {
            if (!resp.isSuccessful()) {
                throw new IOException("HTTP " + resp.code() + " downloading " + target.getName());
            }
            ResponseBody body = resp.body();
            if (body == null) {
                throw new IOException("Empty response body");
            }
            long total = body.contentLength();
            long readSoFar = 0;
            byte[] buf = new byte[16384];
            try (InputStream is = body.byteStream();
                 FileOutputStream fos = new FileOutputStream(tmp)) {
                int read;
                while ((read = is.read(buf)) != -1) {
                    fos.write(buf, 0, read);
                    readSoFar += read;
                    if (total > 0) {
                        int pct = startPct + (int) (((endPct - startPct) * readSoFar) / total);
                        postProgress(listener, Math.min(endPct, pct));
                    }
                }
                fos.flush();
            }
        } catch (IOException e) {
            if (tmp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
            throw e;
        }
        if (target.exists()) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
        }
        if (!tmp.renameTo(target)) {
            if (tmp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
            throw new IOException("Failed to finalize " + target.getName());
        }
    }

    private static void postProgress(DownloadListener listener, int pct) {
        MAIN_HANDLER.post(() -> listener.onProgress(pct));
    }
}
