package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/**
 * Real on-device PaddleOCR inference engine powered by ONNX Runtime (`com.microsoft.onnxruntime`):
 * 1. DB text detection (`ch_PP-OCRv4_det_infer.onnx`) -> connected-component bounding boxes
 * 2. Cropped text-line recognition (`en_PP-OCRv3_rec_infer.onnx` or multilingual `ch_PP-OCRv4_rec_infer.onnx`)
 * 3. CTC greedy decoding mapped against the downloaded PaddleOCR character dictionary
 */
public final class PaddleOcrEngine implements OcrEngine {

    private static final int DET_MAX_SIDE = 960;
    private static final float DET_THRESH = 0.30f;
    private static final float DET_BOX_THRESH = 0.50f;
    private static final int REC_HEIGHT = 48;
    private static final int REC_MAX_WIDTH = 640;

    private static final float[] DET_MEAN = {0.485f, 0.456f, 0.406f};
    private static final float[] DET_STD = {0.229f, 0.224f, 0.225f};

    private OrtEnvironment env;
    private OrtSession detSession;
    private OrtSession recSession;
    private String loadedLanguage;
    private List<String> dict;
    private TextRecognizer devanagariFallback;

    private void ensureInitialized(Context context, String language) throws IOException {
        PaddleOcrManager manager = new PaddleOcrManager(context);
        if (!manager.isModelBundleReady(language)) {
            throw new IOException("PaddleOCR models for " + language + " are not downloaded yet");
        }
        try {
            if (env == null) {
                env = OrtEnvironment.getEnvironment();
            }
            if (detSession == null) {
                OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
                opts.setIntraOpNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors())));
                detSession = env.createSession(manager.getDetectionModelFile().getAbsolutePath(), opts);
            }
            boolean sameLangProfile = loadedLanguage != null
                    && PaddleOcrManager.isEnglishOnly(loadedLanguage) == PaddleOcrManager.isEnglishOnly(language);
            if (recSession == null || !sameLangProfile) {
                if (recSession != null) {
                    recSession.close();
                    recSession = null;
                }
                OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
                opts.setIntraOpNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors())));
                recSession = env.createSession(manager.getRecognitionModelFile(language).getAbsolutePath(), opts);
                dict = manager.loadDictionary(language);
                loadedLanguage = language;
            }
        } catch (OrtException e) {
            throw new IOException("Failed to initialize ONNX Runtime PaddleOCR session", e);
        }
    }

    @Override
    public String recognizePage(Context context, Bitmap bitmap, OcrOptions options) throws IOException {
        if (context == null || bitmap == null || bitmap.isRecycled()) {
            return "";
        }
        String language = options != null ? options.getLanguage() : "English";
        if ("Hindi".equalsIgnoreCase(language)) {
            return recognizeDevanagariWithPreprocess(bitmap, options);
        }
        ensureInitialized(context, language);

        Bitmap preprocessed = OcrImagePreprocessor.preprocess(
                bitmap,
                options == null || options.isEnhanceContrast(),
                options != null && options.isBinarizeScan()
        );
        Bitmap inputBmp = preprocessed != null ? preprocessed : bitmap;

        try {
            List<Rect> boxes = detectTextBoxes(inputBmp);
            if (boxes.isEmpty()) {
                return "";
            }

            StringBuilder out = new StringBuilder();
            Rect prevBox = null;
            for (Rect box : boxes) {
                String lineText = recognizeCrop(inputBmp, box);
                if (lineText.isEmpty()) {
                    continue;
                }
                if (prevBox != null) {
                    int rowTol = Math.max(10, Math.min(prevBox.height(), box.height()) / 2);
                    if (Math.abs(box.top - prevBox.top) <= rowTol) {
                        out.append("   ").append(lineText);
                    } else {
                        out.append('\n').append(lineText);
                    }
                } else {
                    out.append(lineText);
                }
                prevBox = box;
            }
            return out.toString().trim();
        } catch (OrtException e) {
            throw new IOException("PaddleOCR inference failed", e);
        } finally {
            if (preprocessed != null && preprocessed != bitmap && !preprocessed.isRecycled()) {
                preprocessed.recycle();
            }
        }
    }

    private List<Rect> detectTextBoxes(Bitmap src) throws OrtException {
        int srcW = src.getWidth();
        int srcH = src.getHeight();

        float ratio = 1f;
        int maxSide = Math.max(srcW, srcH);
        if (maxSide > DET_MAX_SIDE) {
            ratio = DET_MAX_SIDE / (float) maxSide;
        }
        int detW = Math.max(32, ((Math.round(srcW * ratio) + 31) / 32) * 32);
        int detH = Math.max(32, ((Math.round(srcH * ratio) + 31) / 32) * 32);

        Bitmap resized = Bitmap.createScaledBitmap(src, detW, detH, true);
        int[] pixels = new int[detW * detH];
        resized.getPixels(pixels, 0, detW, 0, 0, detW, detH);
        if (resized != src && !resized.isRecycled()) {
            resized.recycle();
        }

        int plane = detW * detH;
        FloatBuffer fb = FloatBuffer.allocate(3 * plane);
        for (int i = 0; i < plane; i++) {
            int p = pixels[i];
            float r = ((p >> 16) & 0xFF) / 255f;
            float g = ((p >> 8) & 0xFF) / 255f;
            float b = (p & 0xFF) / 255f;
            fb.put(i, (b - DET_MEAN[0]) / DET_STD[0]);
            fb.put(plane + i, (g - DET_MEAN[1]) / DET_STD[1]);
            fb.put(2 * plane + i, (r - DET_MEAN[2]) / DET_STD[2]);
        }
        fb.rewind();

        String inputName = detSession.getInputNames().iterator().next();
        long[] shape = {1L, 3L, detH, detW};
        float[] probMap = new float[plane];
        try (OnnxTensor inputTensor = OnnxTensor.createTensor(env, fb, shape);
             OrtSession.Result result = detSession.run(Collections.singletonMap(inputName, inputTensor))) {
            OnnxTensor outTensor = (OnnxTensor) result.get(0);
            FloatBuffer outBuf = outTensor.getFloatBuffer();
            outBuf.get(probMap);
        }

        // Connected-components BFS over probMap > DET_THRESH
        boolean[] visited = new boolean[plane];
        int[] queue = new int[plane];
        List<Rect> boxes = new ArrayList<>();
        float scaleX = srcW / (float) detW;
        float scaleY = srcH / (float) detH;

        for (int y = 0; y < detH; y++) {
            int rowOff = y * detW;
            for (int x = 0; x < detW; x++) {
                int idx = rowOff + x;
                if (visited[idx] || probMap[idx] <= DET_THRESH) {
                    continue;
                }

                int head = 0;
                int tail = 0;
                queue[tail++] = idx;
                visited[idx] = true;

                int minX = x, maxX = x, minY = y, maxY = y;
                double probSum = 0;
                int count = 0;

                while (head < tail) {
                    int cur = queue[head++];
                    int cy = cur / detW;
                    int cx = cur - cy * detW;
                    probSum += probMap[cur];
                    count++;

                    if (cx < minX) minX = cx;
                    if (cx > maxX) maxX = cx;
                    if (cy < minY) minY = cy;
                    if (cy > maxY) maxY = cy;

                    if (cx > 0 && !visited[cur - 1] && probMap[cur - 1] > DET_THRESH) {
                        visited[cur - 1] = true;
                        queue[tail++] = cur - 1;
                    }
                    if (cx + 1 < detW && !visited[cur + 1] && probMap[cur + 1] > DET_THRESH) {
                        visited[cur + 1] = true;
                        queue[tail++] = cur + 1;
                    }
                    if (cy > 0 && !visited[cur - detW] && probMap[cur - detW] > DET_THRESH) {
                        visited[cur - detW] = true;
                        queue[tail++] = cur - detW;
                    }
                    if (cy + 1 < detH && !visited[cur + detW] && probMap[cur + detW] > DET_THRESH) {
                        visited[cur + detW] = true;
                        queue[tail++] = cur + detW;
                    }
                }

                int bw = maxX - minX + 1;
                int bh = maxY - minY + 1;
                if (bw < 3 || bh < 3 || count == 0 || (probSum / count) < DET_BOX_THRESH) {
                    continue;
                }

                // DB unclip padding so characters are not clipped at box borders
                float padX = bh * 0.25f;
                float padY = bh * 0.45f;
                int left = Math.max(0, Math.round((minX - padX) * scaleX));
                int top = Math.max(0, Math.round((minY - padY) * scaleY));
                int right = Math.min(srcW, Math.round((maxX + 1 + padX) * scaleX));
                int bottom = Math.min(srcH, Math.round((maxY + 1 + padY) * scaleY));
                if (right > left && bottom > top) {
                    boxes.add(new Rect(left, top, right, bottom));
                }
            }
        }

        Collections.sort(boxes, (a, b) -> {
            int rowTol = Math.max(10, Math.min(a.height(), b.height()) / 2);
            if (Math.abs(a.top - b.top) <= rowTol) {
                return Integer.compare(a.left, b.left);
            }
            return Integer.compare(a.top, b.top);
        });
        return boxes;
    }

    private String recognizeCrop(Bitmap src, Rect box) throws OrtException {
        int cw = Math.max(1, box.width());
        int ch = Math.max(1, box.height());
        int recW = Math.max(REC_HEIGHT, Math.min(REC_MAX_WIDTH, Math.round(REC_HEIGHT * (cw / (float) ch))));

        Bitmap crop = Bitmap.createBitmap(src, box.left, box.top, cw, ch);
        Bitmap resized = Bitmap.createScaledBitmap(crop, recW, REC_HEIGHT, true);
        if (crop != src && !crop.isRecycled()) {
            crop.recycle();
        }

        int plane = recW * REC_HEIGHT;
        int[] pixels = new int[plane];
        resized.getPixels(pixels, 0, recW, 0, 0, recW, REC_HEIGHT);
        if (!resized.isRecycled()) {
            resized.recycle();
        }

        FloatBuffer fb = FloatBuffer.allocate(3 * plane);
        for (int i = 0; i < plane; i++) {
            int p = pixels[i];
            float r = ((p >> 16) & 0xFF) / 127.5f - 1f;
            float g = ((p >> 8) & 0xFF) / 127.5f - 1f;
            float b = (p & 0xFF) / 127.5f - 1f;
            fb.put(i, b);
            fb.put(plane + i, g);
            fb.put(2 * plane + i, r);
        }
        fb.rewind();

        String inputName = recSession.getInputNames().iterator().next();
        long[] shape = {1L, 3L, REC_HEIGHT, recW};
        try (OnnxTensor inputTensor = OnnxTensor.createTensor(env, fb, shape);
             OrtSession.Result result = recSession.run(Collections.singletonMap(inputName, inputTensor))) {
            OnnxTensor outTensor = (OnnxTensor) result.get(0);
            long[] outShape = outTensor.getInfo().getShape(); // [1, T, numClasses]
            if (outShape.length < 3) {
                return "";
            }
            int steps = (int) outShape[1];
            int classes = (int) outShape[2];
            FloatBuffer outBuf = outTensor.getFloatBuffer();

            StringBuilder sb = new StringBuilder();
            int prevIdx = -1;
            int dictSize = dict != null ? dict.size() : 0;

            for (int t = 0; t < steps; t++) {
                int base = t * classes;
                int bestIdx = 0;
                float bestScore = outBuf.get(base);
                for (int c = 1; c < classes; c++) {
                    float val = outBuf.get(base + c);
                    if (val > bestScore) {
                        bestScore = val;
                        bestIdx = c;
                    }
                }
                if (bestIdx > 0 && bestIdx != prevIdx) {
                    if (bestIdx <= dictSize) {
                        sb.append(dict.get(bestIdx - 1));
                    } else if (bestIdx == dictSize + 1) {
                        sb.append(' ');
                    }
                }
                prevIdx = bestIdx;
            }
            return sb.toString().trim();
        }
    }

    private String recognizeDevanagariWithPreprocess(Bitmap bitmap, OcrOptions options) throws IOException {
        Bitmap preprocessed = OcrImagePreprocessor.preprocess(
                bitmap,
                options == null || options.isEnhanceContrast(),
                options != null && options.isBinarizeScan()
        );
        Bitmap inputBmp = preprocessed != null ? preprocessed : bitmap;
        try {
            if (devanagariFallback == null) {
                devanagariFallback = TextRecognition.getClient(
                        new DevanagariTextRecognizerOptions.Builder().build());
            }
            Text result = Tasks.await(devanagariFallback.process(InputImage.fromBitmap(inputBmp, 0)));
            return result != null && result.getText() != null ? result.getText().trim() : "";
        } catch (ExecutionException e) {
            throw new IOException("Hindi OCR failed", e.getCause() != null ? e.getCause() : e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("OCR interrupted", e);
        } finally {
            if (preprocessed != null && preprocessed != bitmap && !preprocessed.isRecycled()) {
                preprocessed.recycle();
            }
        }
    }

    @Override
    public void close() {
        try {
            if (detSession != null) detSession.close();
        } catch (OrtException ignored) {
        }
        try {
            if (recSession != null) recSession.close();
        } catch (OrtException ignored) {
        }
        if (devanagariFallback != null) {
            devanagariFallback.close();
            devanagariFallback = null;
        }
        detSession = null;
        recSession = null;
    }
}
