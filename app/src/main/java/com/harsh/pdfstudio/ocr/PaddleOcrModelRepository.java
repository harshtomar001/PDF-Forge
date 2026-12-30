package com.harsh.pdfstudio.ocr;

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
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Canonical external-resource repository for PaddleOCR data files (.onnx models and .txt
 * character dictionaries) stored in {@code filesDir/ocr_models/paddleocr_feature/}.
 * Never downloads or registers executable code or native .so libraries.
 */
public final class PaddleOcrModelRepository {

    public static final String REPO_DIR = "ocr_models/paddleocr_feature";
    private static final long MIN_REQUIRED_FREE_BYTES = 64L * 1024L * 1024L;

    public static final String DET_MODEL_FILE = "ch_PP-OCRv4_det_infer.onnx";
    public static final String EN_REC_MODEL_FILE = "en_PP-OCRv3_rec_infer.onnx";
    public static final String MULTI_REC_MODEL_FILE = "ch_PP-OCRv4_rec_infer.onnx";
    public static final String EN_DICT_FILE = "en_dict.txt";
    public static final String MULTI_DICT_FILE = "ppocr_keys_v1.txt";

    public static final String DET_SHA256 =
            "d2a7720d45a54257208b1e13e36a8479894cb74155a5efe29462512d42f49da9";
    public static final String EN_REC_SHA256 =
            "ef7abd8bd3629ae57ea2c28b425c1bd258a871b93fd2fe7c433946ade9b5d9ea";
    public static final String MULTI_REC_SHA256 =
            "48fc40f24f6d2a207a2b1091d3437eb3cc3eb6b676dc3ef9c37384005483683b";
    public static final String EN_DICT_SHA256 =
            "5662df9d2d03f0e8ca0d3b0649d6acbab904b6a14b3d3521463c71c37c668ce3";
    public static final String MULTI_DICT_SHA256 =
            "a1c84d9bdb9ab29043c58896224d32941783eb821629618416dcb08f12886492";

    public enum ResourceState {
        NOT_DOWNLOADED,
        PARTIAL,
        VERIFICATION_FAILED,
        DOWNLOADED_VERIFIED
    }

    public enum FeatureAndModelState {
        FEATURE_NOT_INSTALLED,
        FEATURE_INSTALLED_MODELS_NOT_DOWNLOADED,
        MODELS_PARTIALLY_DOWNLOADED,
        MODELS_VERIFICATION_FAILED,
        MODELS_VERIFIED_AND_READY,
        PADDLE_OCR_FULLY_READY
    }

    public static final class ResourceSpec {
        @NonNull public final String fileName;
        @NonNull public final String displayName;
        @NonNull public final String downloadUrl;
        @Nullable public final String expectedSha256;
        public final long minBytes;

        ResourceSpec(
                @NonNull String fileName,
                @NonNull String displayName,
                @NonNull String downloadUrl,
                @Nullable String expectedSha256,
                long minBytes) {
            this.fileName = fileName;
            this.displayName = displayName;
            this.downloadUrl = downloadUrl;
            this.expectedSha256 = expectedSha256;
            this.minBytes = minBytes;
        }

        public boolean hasPinnedSha256() {
            return expectedSha256 != null && !expectedSha256.isEmpty();
        }
    }

    public static final class ResourceStatus {
        @NonNull public final ResourceSpec spec;
        @NonNull public final ResourceState state;
        public final long sizeBytes;
        @Nullable public final String errorMessage;

        ResourceStatus(
                @NonNull ResourceSpec spec,
                @NonNull ResourceState state,
                long sizeBytes,
                @Nullable String errorMessage) {
            this.spec = spec;
            this.state = state;
            this.sizeBytes = sizeBytes;
            this.errorMessage = errorMessage;
        }
    }

    public interface DownloadProgressListener {
        void onProgress(int percent);
    }

    private static final List<ResourceSpec> ALL_SPECS;

    static {
        List<ResourceSpec> specs = new ArrayList<>();
        specs.add(new ResourceSpec(
                DET_MODEL_FILE,
                "PaddleOCR Text Detector (PP-OCRv4)",
                "https://huggingface.co/SWHL/RapidOCR/resolve/main/PP-OCRv4/ch_PP-OCRv4_det_infer.onnx",
                DET_SHA256,
                100_000L));
        specs.add(new ResourceSpec(
                EN_REC_MODEL_FILE,
                "PaddleOCR English Recognizer",
                "https://huggingface.co/SWHL/RapidOCR/resolve/main/PP-OCRv3/en_PP-OCRv3_rec_infer.onnx",
                EN_REC_SHA256,
                100_000L));
        specs.add(new ResourceSpec(
                MULTI_REC_MODEL_FILE,
                "PaddleOCR Multilingual Recognizer",
                "https://huggingface.co/SWHL/RapidOCR/resolve/main/PP-OCRv4/ch_PP-OCRv4_rec_infer.onnx",
                MULTI_REC_SHA256,
                100_000L));
        specs.add(new ResourceSpec(
                EN_DICT_FILE,
                "PaddleOCR English Dictionary",
                "https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/main/ppocr/utils/en_dict.txt",
                EN_DICT_SHA256,
                190L));
        specs.add(new ResourceSpec(
                MULTI_DICT_FILE,
                "PaddleOCR Multilingual Dictionary",
                "https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/main/ppocr/utils/ppocr_keys_v1.txt",
                MULTI_DICT_SHA256,
                26_250L));
        ALL_SPECS = Collections.unmodifiableList(specs);
    }

    private static final OkHttpClient DEFAULT_HTTP_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private static final Set<String> IN_FLIGHT_FILES = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<String, Call> ACTIVE_CALLS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Boolean> CANCEL_FLAGS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String> VERIFICATION_ERRORS = new ConcurrentHashMap<>();

    private final File modelDir;
    private final OkHttpClient httpClient;

    public PaddleOcrModelRepository(@NonNull Context context) {
        this(new File(context.getApplicationContext().getFilesDir(), REPO_DIR), DEFAULT_HTTP_CLIENT);
    }

    public PaddleOcrModelRepository(@NonNull File modelDir, @NonNull OkHttpClient httpClient) {
        this.modelDir = modelDir;
        this.httpClient = httpClient;
        if (!modelDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            modelDir.mkdirs();
        }
    }

    @NonNull
    public static List<ResourceSpec> getAllSpecs() {
        return ALL_SPECS;
    }

    @Nullable
    public static ResourceSpec findSpec(@NonNull String fileName) {
        for (ResourceSpec spec : ALL_SPECS) {
            if (spec.fileName.equals(fileName)) {
                return spec;
            }
        }
        return null;
    }

    public static boolean isEnglishOnly(@Nullable String language) {
        return language == null || language.trim().isEmpty() || "English".equalsIgnoreCase(language.trim());
    }

    public static boolean isAnyDownloadInProgress() {
        return !IN_FLIGHT_FILES.isEmpty();
    }

    public static boolean isFileDownloadInProgress(@NonNull String fileName) {
        return IN_FLIGHT_FILES.contains(fileName);
    }

    @NonNull
    public File getModelDir() {
        return modelDir;
    }

    @NonNull
    public File getDetectionModelFile() {
        return new File(modelDir, DET_MODEL_FILE);
    }

    @NonNull
    public File getRecognitionModelFile(@Nullable String language) {
        return new File(modelDir, isEnglishOnly(language) ? EN_REC_MODEL_FILE : MULTI_REC_MODEL_FILE);
    }

    @NonNull
    public File getDictionaryFile(@Nullable String language) {
        return new File(modelDir, isEnglishOnly(language) ? EN_DICT_FILE : MULTI_DICT_FILE);
    }

    @NonNull
    public List<ResourceStatus> inspectAllResources() {
        List<ResourceStatus> result = new ArrayList<>(ALL_SPECS.size());
        for (ResourceSpec spec : ALL_SPECS) {
            result.add(inspectResource(spec));
        }
        return result;
    }

    @NonNull
    public ResourceStatus inspectResource(@NonNull ResourceSpec spec) {
        File target = new File(modelDir, spec.fileName);
        File tmp = new File(modelDir, spec.fileName + ".tmp");

        if (target.exists() && target.isFile()) {
            if (target.length() < spec.minBytes) {
                return new ResourceStatus(spec, ResourceState.PARTIAL, target.length(),
                        "Incomplete file (" + target.length() + " bytes)");
            }
            if (spec.hasPinnedSha256()) {
                try {
                    String actual = computeSha256Hex(target);
                    if (!spec.expectedSha256.equalsIgnoreCase(actual)) {
                        //noinspection ResultOfMethodCallIgnored
                        target.delete();
                        String err = "SHA-256 mismatch; corrupted file removed";
                        VERIFICATION_ERRORS.put(spec.fileName, err);
                        return new ResourceStatus(spec, ResourceState.VERIFICATION_FAILED, 0L, err);
                    }
                } catch (IOException e) {
                    String err = "Unable to verify SHA-256";
                    return new ResourceStatus(spec, ResourceState.VERIFICATION_FAILED, target.length(), err);
                }
            }
            VERIFICATION_ERRORS.remove(spec.fileName);
            return new ResourceStatus(spec, ResourceState.DOWNLOADED_VERIFIED, target.length(), null);
        }

        if (tmp.exists() && tmp.isFile() && tmp.length() > 0L) {
            return new ResourceStatus(spec, ResourceState.PARTIAL, tmp.length(), "Interrupted download");
        }
        String lastErr = VERIFICATION_ERRORS.get(spec.fileName);
        if (lastErr != null) {
            return new ResourceStatus(spec, ResourceState.VERIFICATION_FAILED, 0L, lastErr);
        }
        return new ResourceStatus(spec, ResourceState.NOT_DOWNLOADED, 0L, null);
    }

    public boolean isBundleReady(@Nullable String language) {
        boolean english = isEnglishOnly(language);
        ResourceSpec det = findSpec(DET_MODEL_FILE);
        ResourceSpec rec = findSpec(english ? EN_REC_MODEL_FILE : MULTI_REC_MODEL_FILE);
        ResourceSpec dict = findSpec(english ? EN_DICT_FILE : MULTI_DICT_FILE);
        return det != null && rec != null && dict != null
                && inspectResource(det).state == ResourceState.DOWNLOADED_VERIFIED
                && inspectResource(rec).state == ResourceState.DOWNLOADED_VERIFIED
                && inspectResource(dict).state == ResourceState.DOWNLOADED_VERIFIED;
    }

    /**
     * Returns {@code true} only when all five required PaddleOCR data files
     * (detector, English recognizer, multilingual recognizer, and both dictionaries)
     * are present and verified.
     */
    public boolean areAllResourcesReady() {
        for (ResourceSpec spec : ALL_SPECS) {
            if (inspectResource(spec).state != ResourceState.DOWNLOADED_VERIFIED) {
                return false;
            }
        }
        return !ALL_SPECS.isEmpty();
    }

    public boolean hasAnyVerificationFailure() {
        for (ResourceSpec spec : ALL_SPECS) {
            if (inspectResource(spec).state == ResourceState.VERIFICATION_FAILED) {
                return true;
            }
        }
        return false;
    }

    public long getTotalDownloadedBytes() {
        long total = 0L;
        for (ResourceStatus status : inspectAllResources()) {
            if (status.state == ResourceState.DOWNLOADED_VERIFIED) {
                total += status.sizeBytes;
            }
        }
        return total;
    }

    public boolean deleteAllResources() {
        cancelAllDownloads();
        boolean ok = deleteRecursively(modelDir);
        for (ResourceSpec spec : ALL_SPECS) {
            VERIFICATION_ERRORS.remove(spec.fileName);
        }
        return ok;
    }

    private static boolean deleteRecursively(@NonNull File file) {
        if (!file.exists()) {
            return true;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        return file.delete();
    }

    @NonNull
    public FeatureAndModelState computeFeatureAndModelState(
            boolean featureInstalled,
            @Nullable String language) {
        boolean english = isEnglishOnly(language);
        ResourceSpec[] required = new ResourceSpec[]{
                findSpec(DET_MODEL_FILE),
                findSpec(english ? EN_REC_MODEL_FILE : MULTI_REC_MODEL_FILE),
                findSpec(english ? EN_DICT_FILE : MULTI_DICT_FILE)
        };
        int readyCount = 0;
        boolean anyPartial = false;
        boolean anyFailed = false;
        for (ResourceSpec spec : required) {
            if (spec == null) continue;
            ResourceState st = inspectResource(spec).state;
            if (st == ResourceState.DOWNLOADED_VERIFIED) {
                readyCount++;
            } else if (st == ResourceState.PARTIAL) {
                anyPartial = true;
            } else if (st == ResourceState.VERIFICATION_FAILED) {
                anyFailed = true;
            }
        }
        if (readyCount == required.length) {
            return featureInstalled
                    ? FeatureAndModelState.PADDLE_OCR_FULLY_READY
                    : FeatureAndModelState.MODELS_VERIFIED_AND_READY;
        }
        if (anyFailed) {
            return FeatureAndModelState.MODELS_VERIFICATION_FAILED;
        }
        if (anyPartial || readyCount > 0) {
            return FeatureAndModelState.MODELS_PARTIALLY_DOWNLOADED;
        }
        return featureInstalled
                ? FeatureAndModelState.FEATURE_INSTALLED_MODELS_NOT_DOWNLOADED
                : FeatureAndModelState.FEATURE_NOT_INSTALLED;
    }

    @NonNull
    public List<String> loadDictionary(@Nullable String language) throws IOException {
        File dictFile = getDictionaryFile(language);
        ResourceSpec spec = findSpec(dictFile.getName());
        if (spec == null || inspectResource(spec).state != ResourceState.DOWNLOADED_VERIFIED) {
            throw new IOException("OCR dictionary missing or incomplete: " + dictFile.getName());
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

    /**
     * Downloads and verifies all five required PaddleOCR data files (detection model,
     * English recognition model, multilingual recognition model, and both dictionaries)
     * as one unified operation.
     */
    public void downloadAllResourcesBlocking(@Nullable DownloadProgressListener listener)
            throws IOException {
        int totalSpecs = ALL_SPECS.size();
        if (totalSpecs == 0) {
            throw new IOException("No PaddleOCR resource specifications configured");
        }
        final int[] weights = new int[]{20, 35, 35, 5, 5};
        int basePct = 0;
        for (int i = 0; i < totalSpecs; i++) {
            ResourceSpec spec = ALL_SPECS.get(i);
            int weight = i < weights.length ? weights[i] : (100 / totalSpecs);
            int currentBase = basePct;
            downloadResourceBlocking(spec, pct -> {
                if (listener != null) {
                    listener.onProgress(Math.min(99, currentBase + (pct * weight) / 100));
                }
            });
            basePct += weight;
        }
        if (listener != null) {
            listener.onProgress(100);
        }
    }

    public void downloadBundleBlocking(
            @Nullable String language,
            @Nullable DownloadProgressListener listener) throws IOException {
        boolean english = isEnglishOnly(language);
        ResourceSpec det = findSpec(DET_MODEL_FILE);
        ResourceSpec rec = findSpec(english ? EN_REC_MODEL_FILE : MULTI_REC_MODEL_FILE);
        ResourceSpec dict = findSpec(english ? EN_DICT_FILE : MULTI_DICT_FILE);
        if (det == null || rec == null || dict == null) {
            throw new IOException("Invalid PaddleOCR resource specification");
        }
        downloadResourceBlocking(det, pct -> {
            if (listener != null) listener.onProgress((pct * 45) / 100);
        });
        downloadResourceBlocking(rec, pct -> {
            if (listener != null) listener.onProgress(45 + (pct * 47) / 100);
        });
        downloadResourceBlocking(dict, pct -> {
            if (listener != null) listener.onProgress(92 + (pct * 8) / 100);
        });
        if (listener != null) listener.onProgress(100);
    }

    public void downloadResourceBlocking(
            @NonNull ResourceSpec spec,
            @Nullable DownloadProgressListener listener) throws IOException {
        if (inspectResource(spec).state == ResourceState.DOWNLOADED_VERIFIED) {
            if (listener != null) listener.onProgress(100);
            return;
        }
        if (!IN_FLIGHT_FILES.add(spec.fileName)) {
            throw new IOException("Download already in progress for " + spec.fileName);
        }
        CANCEL_FLAGS.put(spec.fileName, Boolean.FALSE);
        VERIFICATION_ERRORS.remove(spec.fileName);

        File tmp = new File(modelDir, spec.fileName + ".tmp");
        File target = new File(modelDir, spec.fileName);
        try {
            if (!modelDir.exists() && !modelDir.mkdirs()) {
                throw new IOException("Unable to create PaddleOCR model directory");
            }
            if (!hasSufficientStorage()) {
                throw new IOException("Insufficient storage space for " + spec.displayName);
            }
            deleteQuietly(tmp);

            Request req = new Request.Builder().url(spec.downloadUrl).get().build();
            Call call = httpClient.newCall(req);
            ACTIVE_CALLS.put(spec.fileName, call);
            try (Response resp = call.execute()) {
                if (!resp.isSuccessful() || resp.body() == null) {
                    throw new IOException("HTTP " + resp.code() + " downloading " + spec.fileName);
                }
                ResponseBody body = resp.body();
                long total = body.contentLength();
                long readSoFar = 0L;
                byte[] buf = new byte[16384];
                try (InputStream is = body.byteStream();
                     FileOutputStream fos = new FileOutputStream(tmp)) {
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        if (Boolean.TRUE.equals(CANCEL_FLAGS.get(spec.fileName))) {
                            throw new IOException("Download cancelled");
                        }
                        fos.write(buf, 0, n);
                        readSoFar += n;
                        if (listener != null && total > 0) {
                            int pct = (int) Math.min(99L, (100L * readSoFar) / total);
                            listener.onProgress(pct);
                        }
                    }
                    fos.flush();
                }
            }

            if (tmp.length() < spec.minBytes) {
                throw new IOException("Downloaded file is incomplete: " + spec.fileName);
            }
            if (spec.hasPinnedSha256()) {
                String actual = computeSha256Hex(tmp);
                if (!spec.expectedSha256.equalsIgnoreCase(actual)) {
                    String err = "SHA-256 verification failed for " + spec.fileName;
                    VERIFICATION_ERRORS.put(spec.fileName, err);
                    throw new IOException(err);
                }
            }

            deleteQuietly(target);
            if (!tmp.renameTo(target)) {
                throw new IOException("Failed to finalize " + spec.fileName);
            }
            if (listener != null) listener.onProgress(100);
        } catch (IOException | RuntimeException e) {
            deleteQuietly(tmp);
            throw e instanceof IOException ? (IOException) e : new IOException(e.getMessage(), e);
        } finally {
            ACTIVE_CALLS.remove(spec.fileName);
            CANCEL_FLAGS.remove(spec.fileName);
            IN_FLIGHT_FILES.remove(spec.fileName);
        }
    }

    public static void cancelDownload(@NonNull String fileName) {
        CANCEL_FLAGS.put(fileName, Boolean.TRUE);
        Call call = ACTIVE_CALLS.get(fileName);
        if (call != null) {
            call.cancel();
        }
    }

    public static void cancelAllDownloads() {
        for (ResourceSpec spec : ALL_SPECS) {
            cancelDownload(spec.fileName);
        }
    }

    public boolean deleteResource(@NonNull String fileName) {
        if (IN_FLIGHT_FILES.contains(fileName)) {
            return false;
        }
        VERIFICATION_ERRORS.remove(fileName);
        boolean deleted = deleteQuietly(new File(modelDir, fileName));
        deleteQuietly(new File(modelDir, fileName + ".tmp"));
        return deleted;
    }

    private boolean hasSufficientStorage() {
        try {
            StatFs stat = new StatFs(modelDir.getAbsolutePath());
            return stat.getAvailableBytes() >= MIN_REQUIRED_FREE_BYTES;
        } catch (IllegalArgumentException e) {
            return true;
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
            return sb.toString().toLowerCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }
    }

    private static boolean deleteQuietly(@Nullable File f) {
        return f != null && f.exists() && f.delete();
    }
}
