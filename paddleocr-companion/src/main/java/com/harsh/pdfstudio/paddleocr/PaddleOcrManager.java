package com.harsh.pdfstudio.paddleocr;

import android.content.Context;
import android.os.StatFs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Companion-owned repository for PaddleOCR ONNX models & character dictionaries
 * stored inside the companion's private {@code filesDir/ocr_models/paddleocr/}.
 */
public final class PaddleOcrManager {

    public interface DownloadListener {
        void onProgress(int percent);
        void onReady();
        void onFailed(String error);
    }

    private static final String REPO_DIR = "ocr_models/paddleocr";
    private static final long MIN_REQUIRED_FREE_BYTES = 64L * 1024L * 1024L;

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

    /**
     * Authoritative SHA-256 digests for SWHL/RapidOCR ONNX models and PaddleOCR dictionaries.
     */
    private static final Map<String, String> PINNED_SHA256 =
            Collections.synchronizedMap(new HashMap<>());

    static {
        PINNED_SHA256.put(DET_MODEL_FILE, "d2a7720d45a54257208b1e13e36a8479894cb74155a5efe29462512d42f49da9");
        PINNED_SHA256.put(EN_REC_MODEL_FILE, "ef7abd8bd3629ae57ea2c28b425c1bd258a871b93fd2fe7c433946ade9b5d9ea");
        PINNED_SHA256.put(MULTI_REC_MODEL_FILE, "48fc40f24f6d2a207a2b1091d3437eb3cc3eb6b676dc3ef9c37384005483683b");
        PINNED_SHA256.put(EN_DICT_FILE, "5662df9d2d03f0e8ca0d3b0649d6acbab904b6a14b3d3521463c71c37c668ce3");
        PINNED_SHA256.put(MULTI_DICT_FILE, "a1c84d9bdb9ab29043c58896224d32941783eb821629618416dcb08f12886492");
    }

    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private final File modelDir;
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    @Nullable
    private volatile Call activeCall;

    public PaddleOcrManager(@NonNull Context context) {
        this(new File(context.getApplicationContext().getFilesDir(), REPO_DIR));
    }

    PaddleOcrManager(@NonNull File modelDir) {
        this.modelDir = modelDir;
        if (!modelDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            modelDir.mkdirs();
        }
    }

    public static void setPinnedSha256(@NonNull String fileName, @Nullable String sha256Hex) {
        if (sha256Hex == null || sha256Hex.trim().isEmpty()) {
            PINNED_SHA256.remove(fileName);
        } else {
            PINNED_SHA256.put(fileName, sha256Hex.trim().toLowerCase(java.util.Locale.ROOT));
        }
    }

    public static boolean isEnglishOnly(@Nullable String language) {
        return language == null || language.trim().isEmpty() || "English".equalsIgnoreCase(language.trim());
    }

    public boolean isModelBundleReady(@Nullable String language) {
        File det = new File(modelDir, DET_MODEL_FILE);
        boolean english = isEnglishOnly(language);
        File rec = new File(modelDir, english ? EN_REC_MODEL_FILE : MULTI_REC_MODEL_FILE);
        File dict = new File(modelDir, english ? EN_DICT_FILE : MULTI_DICT_FILE);
        return isFileValid(det, 100_000L)
                && isFileValid(rec, 100_000L)
                && isFileValid(dict, 1L);
    }

    private boolean isFileValid(@NonNull File file, long minBytes) {
        if (!file.exists() || !file.isFile() || file.length() < minBytes) {
            return false;
        }
        String pinned = PINNED_SHA256.get(file.getName());
        if (pinned != null) {
            try {
                String actual = computeSha256Hex(file);
                if (!pinned.equalsIgnoreCase(actual)) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                    return false;
                }
            } catch (IOException e) {
                return false;
            }
        }
        return true;
    }

    public void invalidateCorruptedModels(@Nullable String language) {
        deleteQuietly(getDetectionModelFile());
        deleteQuietly(getRecognitionModelFile(language));
    }

    /**
     * Deletes only the managed PaddleOCR model and dictionary files (and their .tmp staging files)
     * inside {@code filesDir/ocr_models/paddleocr/}. Never touches ONNX Runtime libraries or other files.
     *
     * @return {@code true} if all managed model files are absent or deleted, {@code false} on partial failure.
     */
    public boolean deleteManagedModels() {
        String[] managedFiles = {
                DET_MODEL_FILE,
                EN_REC_MODEL_FILE,
                MULTI_REC_MODEL_FILE,
                EN_DICT_FILE,
                MULTI_DICT_FILE
        };
        boolean allDeleted = true;
        for (String name : managedFiles) {
            if (!deleteFileStrict(new File(modelDir, name))) {
                allDeleted = false;
            }
            if (!deleteFileStrict(new File(modelDir, name + ".tmp"))) {
                allDeleted = false;
            }
        }
        return allDeleted;
    }

    private static boolean deleteFileStrict(@NonNull File file) {
        if (!file.exists()) {
            return true;
        }
        return file.delete();
    }

    public File getDetectionModelFile() {
        return new File(modelDir, DET_MODEL_FILE);
    }

    public File getRecognitionModelFile(@Nullable String language) {
        return new File(modelDir, isEnglishOnly(language) ? EN_REC_MODEL_FILE : MULTI_REC_MODEL_FILE);
    }

    public List<String> loadDictionary(@Nullable String language) throws IOException {
        File dictFile = new File(modelDir, isEnglishOnly(language) ? EN_DICT_FILE : MULTI_DICT_FILE);
        if (!isFileValid(dictFile, 1L)) {
            throw new IOException("OCR dictionary missing or corrupted: " + dictFile.getName());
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

    public void cancel() {
        cancelled.set(true);
        Call call = activeCall;
        if (call != null) {
            call.cancel();
        }
    }

    public void downloadModelsBlocking(
            @Nullable String language,
            @NonNull DownloadListener listener) {
        cancelled.set(false);
        if (isModelBundleReady(language)) {
            listener.onProgress(100);
            listener.onReady();
            return;
        }
        try {
            if (!modelDir.exists() && !modelDir.mkdirs()) {
                throw new IOException("Unable to create PaddleOCR model directory");
            }
            if (!hasSufficientStorage()) {
                throw new IOException("Insufficient storage space for PaddleOCR models");
            }

            final boolean english = isEnglishOnly(language);
            File detFile = getDetectionModelFile();
            if (!isFileValid(detFile, 100_000L)) {
                downloadFileAtomically(DET_MODEL_URL, detFile, listener, 0, 45);
            } else {
                listener.onProgress(45);
            }

            File recFile = getRecognitionModelFile(language);
            String recUrl = english ? EN_REC_MODEL_URL : MULTI_REC_MODEL_URL;
            if (!isFileValid(recFile, 100_000L)) {
                downloadFileAtomically(recUrl, recFile, listener, 45, 92);
            } else {
                listener.onProgress(92);
            }

            File dictFile = new File(modelDir, english ? EN_DICT_FILE : MULTI_DICT_FILE);
            String dictUrl = english ? EN_DICT_URL : MULTI_DICT_URL;
            if (!isFileValid(dictFile, 1L)) {
                downloadFileAtomically(dictUrl, dictFile, listener, 92, 100);
            }

            listener.onProgress(100);
            listener.onReady();
        } catch (IOException | RuntimeException e) {
            String msg = e.getMessage() != null ? e.getMessage() : "Download failed";
            listener.onFailed(msg);
        } finally {
            activeCall = null;
        }
    }

    private boolean hasSufficientStorage() {
        try {
            StatFs stat = new StatFs(modelDir.getAbsolutePath());
            return stat.getAvailableBytes() >= MIN_REQUIRED_FREE_BYTES;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private void downloadFileAtomically(
            String url,
            File target,
            DownloadListener listener,
            int startPct,
            int endPct) throws IOException {
        if (cancelled.get()) {
            throw new IOException("Download cancelled");
        }
        Request req = new Request.Builder().url(url).get().build();
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        Call call = HTTP_CLIENT.newCall(req);
        activeCall = call;
        try (Response resp = call.execute()) {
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
                    if (cancelled.get()) {
                        throw new IOException("Download cancelled");
                    }
                    fos.write(buf, 0, read);
                    readSoFar += read;
                    if (total > 0) {
                        int pct = startPct + (int) (((endPct - startPct) * readSoFar) / total);
                        listener.onProgress(Math.min(endPct, pct));
                    }
                }
                fos.flush();
            }

            if (tmp.length() == 0) {
                throw new IOException("Downloaded file is empty: " + target.getName());
            }

            String expectedSha256 = PINNED_SHA256.get(target.getName());
            if (expectedSha256 != null) {
                String actualSha256 = computeSha256Hex(tmp);
                if (!expectedSha256.equalsIgnoreCase(actualSha256)) {
                    throw new IOException("SHA-256 integrity check failed for " + target.getName());
                }
            }
        } catch (IOException e) {
            deleteQuietly(tmp);
            throw e;
        }

        deleteQuietly(target);
        if (!tmp.renameTo(target)) {
            deleteQuietly(tmp);
            throw new IOException("Failed to finalize " + target.getName());
        }
    }

    @NonNull
    public static String computeSha256Hex(@NonNull File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16384];
            try (FileInputStream fis = new FileInputStream(file)) {
                int n;
                while ((n = fis.read(buf)) != -1) {
                    md.update(buf, 0, n);
                }
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }
    }

    private static void deleteQuietly(@Nullable File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
