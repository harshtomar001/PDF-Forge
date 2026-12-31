package com.harsh.pdfstudio.paddleocr;

import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.ocr.ipc.IModelDownloadCallback;
import com.harsh.pdfstudio.ocr.ipc.IOcrRecognizeCallback;
import com.harsh.pdfstudio.ocr.ipc.IPaddleOcrService;
import com.harsh.pdfstudio.ocr.ipc.OcrCompanionCapabilities;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcError;
import com.harsh.pdfstudio.ocr.ipc.SigningIdentityVerifier;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bound AIDL service for the PaddleOCR companion application.
 * Protected by signature-level permission and runtime caller UID + signing-digest checks.
 * Owns ONNX Runtime execution, model downloads, and ParcelFileDescriptor lifecycle.
 */
public class PaddleOcrService extends Service {

    private static final int MAX_IMAGE_BYTES = 32 * 1024 * 1024;
    private static final int MAX_IMAGE_DIMENSION = 4096;

    private static final String[] SUPPORTED_LANGUAGES = {
            "English", "Spanish", "French", "German", "Italian", "Portuguese"
    };

    private final ExecutorService ocrExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor();
    private final ConcurrentHashMap<String, AtomicBoolean> activeRecognitions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, PaddleOcrManager> activeDownloads = new ConcurrentHashMap<>();
    private final PaddleOcrEngine paddleOcrEngine = new PaddleOcrEngine();
    private final Object modelStorageLock = new Object();
    private final AtomicBoolean deletionInProgress = new AtomicBoolean(false);

    private final IPaddleOcrService.Stub binder = new IPaddleOcrService.Stub() {
        @Override
        public OcrCompanionCapabilities getCapabilities(int clientProtocolVersion) {
            enforceAuthorizedCaller();
            return new OcrCompanionCapabilities(
                    OcrIpcConstants.PROTOCOL_VERSION,
                    OcrIpcConstants.MIN_SUPPORTED_PROTOCOL_VERSION,
                    BuildConfig.VERSION_CODE,
                    BuildConfig.VERSION_NAME,
                    true,
                    Build.SUPPORTED_ABIS,
                    SUPPORTED_LANGUAGES
            );
        }

        @Override
        public int getModelStatus(String language) {
            enforceAuthorizedCaller();
            PaddleOcrManager manager = new PaddleOcrManager(PaddleOcrService.this);
            return manager.isModelBundleReady(language)
                    ? OcrIpcConstants.STATUS_READY
                    : OcrIpcConstants.STATUS_MODEL_DOWNLOAD_REQUIRED;
        }

        @Override
        public void prepareModels(
                String requestId,
                String language,
                IModelDownloadCallback callback) throws RemoteException {
            if (!isAuthorizedCaller()) {
                if (callback != null) {
                    callback.onError(requestId, new OcrIpcError(
                            OcrIpcError.ERROR_UNAUTHORIZED,
                            "Unauthorized caller",
                            false));
                }
                return;
            }
            if (requestId == null || requestId.trim().isEmpty()) {
                if (callback != null) {
                    callback.onError(requestId, new OcrIpcError(
                            OcrIpcError.ERROR_INVALID_INPUT,
                            "Missing requestId",
                            false));
                }
                return;
            }

            if (deletionInProgress.get()) {
                if (callback != null) {
                    callback.onError(requestId, new OcrIpcError(
                            OcrIpcError.ERROR_MODEL_NOT_READY,
                            "Model deletion is in progress; please retry",
                            true));
                }
                return;
            }

            final PaddleOcrManager manager = new PaddleOcrManager(PaddleOcrService.this);
            activeDownloads.put(requestId, manager);
            try {
                downloadExecutor.execute(() -> {
                    synchronized (modelStorageLock) {
                        if (deletionInProgress.get()) {
                            activeDownloads.remove(requestId, manager);
                            if (callback != null) {
                                try {
                                    callback.onError(requestId, new OcrIpcError(
                                            OcrIpcError.ERROR_MODEL_NOT_READY,
                                            "Model deletion is in progress; please retry",
                                            true));
                                } catch (RemoteException ignored) {
                                }
                            }
                            return;
                        }
                        try {
                            manager.downloadModelsBlocking(language, new PaddleOcrManager.DownloadListener() {
                                @Override
                                public void onProgress(int percent) {
                                    if (callback != null) {
                                        try {
                                            callback.onProgress(requestId, percent);
                                        } catch (RemoteException ignored) {
                                        }
                                    }
                                }

                                @Override
                                public void onReady() {
                                    if (callback != null) {
                                        try {
                                            callback.onReady(requestId);
                                        } catch (RemoteException ignored) {
                                        }
                                    }
                                }

                                @Override
                                public void onFailed(String error) {
                                    if (callback != null) {
                                        try {
                                            callback.onError(requestId, new OcrIpcError(
                                                    OcrIpcError.ERROR_MODEL_NOT_READY,
                                                    error != null ? error : "Model download failed",
                                                    true));
                                        } catch (RemoteException ignored) {
                                        }
                                    }
                                }
                            });
                        } finally {
                            activeDownloads.remove(requestId, manager);
                        }
                    }
                });
            } catch (RejectedExecutionException e) {
                activeDownloads.remove(requestId, manager);
                if (callback != null) {
                    callback.onError(requestId, new OcrIpcError(
                            OcrIpcError.ERROR_INTERNAL,
                            "Download executor unavailable",
                            true));
                }
            }
        }

        @Override
        public void cancelModelPreparation(String requestId) {
            enforceAuthorizedCaller();
            if (requestId == null) return;
            PaddleOcrManager manager = activeDownloads.remove(requestId);
            if (manager != null) {
                manager.cancel();
            }
        }

        @Override
        public void recognizePage(
                String requestId,
                ParcelFileDescriptor imageFd,
                String language,
                boolean enhanceContrast,
                boolean binarizeScan,
                IOcrRecognizeCallback callback) throws RemoteException {
            if (!isAuthorizedCaller()) {
                closeQuietly(imageFd);
                if (callback != null) {
                    callback.onError(requestId, new OcrIpcError(
                            OcrIpcError.ERROR_UNAUTHORIZED,
                            "Unauthorized caller",
                            false));
                }
                return;
            }
            if (requestId == null || requestId.trim().isEmpty() || imageFd == null) {
                closeQuietly(imageFd);
                if (callback != null) {
                    callback.onError(requestId, new OcrIpcError(
                            OcrIpcError.ERROR_INVALID_INPUT,
                            "Invalid requestId or image descriptor",
                            false));
                }
                return;
            }
            if ("Hindi".equalsIgnoreCase(language)) {
                closeQuietly(imageFd);
                if (callback != null) {
                    callback.onError(requestId, new OcrIpcError(
                            OcrIpcError.ERROR_INVALID_INPUT,
                            "Hindi OCR must run locally via ML Kit",
                            false));
                }
                return;
            }

            if (deletionInProgress.get()) {
                closeQuietly(imageFd);
                if (callback != null) {
                    callback.onError(requestId, new OcrIpcError(
                            OcrIpcError.ERROR_MODEL_NOT_READY,
                            "PaddleOCR models are being deleted",
                            true));
                }
                return;
            }

            final AtomicBoolean cancelled = new AtomicBoolean(false);
            activeRecognitions.put(requestId, cancelled);
            try {
                // Ownership of imageFd transfers to this background task; do NOT close in Binder thread.
                ocrExecutor.execute(() -> runRecognitionTask(
                        requestId,
                        imageFd,
                        language,
                        enhanceContrast,
                        binarizeScan,
                        cancelled,
                        callback));
            } catch (RejectedExecutionException e) {
                activeRecognitions.remove(requestId, cancelled);
                closeQuietly(imageFd);
                if (callback != null) {
                    callback.onError(requestId, new OcrIpcError(
                            OcrIpcError.ERROR_INTERNAL,
                            "OCR executor unavailable",
                            true));
                }
            }
        }

        @Override
        public void cancelRecognition(String requestId) {
            enforceAuthorizedCaller();
            if (requestId == null) return;
            AtomicBoolean flag = activeRecognitions.get(requestId);
            if (flag != null) {
                flag.set(true);
            }
        }

        @Override
        public boolean deleteModels() {
            enforceAuthorizedCaller();
            if (!deletionInProgress.compareAndSet(false, true)) {
                return false;
            }
            try {
                for (PaddleOcrManager dl : activeDownloads.values()) {
                    dl.cancel();
                }
                for (AtomicBoolean flag : activeRecognitions.values()) {
                    flag.set(true);
                }
                synchronized (modelStorageLock) {
                    paddleOcrEngine.close();
                    return new PaddleOcrManager(PaddleOcrService.this).deleteManagedModels();
                }
            } finally {
                deletionInProgress.set(false);
            }
        }
    };

    private void runRecognitionTask(
            @NonNull String requestId,
            @NonNull ParcelFileDescriptor ownedFd,
            @Nullable String language,
            boolean enhanceContrast,
            boolean binarizeScan,
            @NonNull AtomicBoolean cancelled,
            @Nullable IOcrRecognizeCallback callback) {
        Bitmap bitmap = null;
        try (ParcelFileDescriptor fd = ownedFd) {
            if (cancelled.get()) {
                sendRecognizeError(callback, requestId, OcrIpcError.ERROR_CANCELLED, "OCR cancelled", true);
                return;
            }
            sendRecognizeProgress(callback, requestId, 15);

            byte[] imageBytes = readBoundedBytes(fd, MAX_IMAGE_BYTES);
            if (imageBytes.length == 0) {
                sendRecognizeError(callback, requestId, OcrIpcError.ERROR_INVALID_INPUT, "Empty image stream", false);
                return;
            }

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0
                    || bounds.outWidth > MAX_IMAGE_DIMENSION
                    || bounds.outHeight > MAX_IMAGE_DIMENSION) {
                sendRecognizeError(
                        callback,
                        requestId,
                        OcrIpcError.ERROR_INVALID_INPUT,
                        "Unsupported image dimensions: " + bounds.outWidth + "x" + bounds.outHeight,
                        false);
                return;
            }

            bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length);
            if (bitmap == null) {
                sendRecognizeError(callback, requestId, OcrIpcError.ERROR_INVALID_INPUT, "Failed to decode image", false);
                return;
            }
            if (cancelled.get()) {
                sendRecognizeError(callback, requestId, OcrIpcError.ERROR_CANCELLED, "OCR cancelled", true);
                return;
            }

            sendRecognizeProgress(callback, requestId, 45);
            String text = paddleOcrEngine.recognizePage(
                    PaddleOcrService.this,
                    bitmap,
                    language,
                    enhanceContrast,
                    binarizeScan,
                    cancelled);
            if (cancelled.get()) {
                sendRecognizeError(callback, requestId, OcrIpcError.ERROR_CANCELLED, "OCR cancelled", true);
                return;
            }

            sendRecognizeProgress(callback, requestId, 100);
            if (callback != null) {
                try {
                    callback.onSuccess(requestId, text != null ? text : "");
                } catch (RemoteException ignored) {
                }
            }
        } catch (IOException e) {
            int code = cancelled.get() ? OcrIpcError.ERROR_CANCELLED : OcrIpcError.ERROR_INTERNAL;
            String msg = e.getMessage() != null ? e.getMessage() : "OCR failed";
            sendRecognizeError(callback, requestId, code, msg, true);
        } catch (RuntimeException e) {
            sendRecognizeError(callback, requestId, OcrIpcError.ERROR_INTERNAL, "Unexpected OCR error", true);
        } finally {
            activeRecognitions.remove(requestId, cancelled);
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
    }

    @NonNull
    private static byte[] readBoundedBytes(@NonNull ParcelFileDescriptor fd, int maxBytes) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int total = 0;
        try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(fd)) {
            int read;
            while ((read = is.read(buf)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new IOException("Image stream exceeds maximum allowed size");
                }
                baos.write(buf, 0, read);
            }
        }
        return baos.toByteArray();
    }

    private static void sendRecognizeProgress(
            @Nullable IOcrRecognizeCallback callback,
            @NonNull String requestId,
            int percent) {
        if (callback != null) {
            try {
                callback.onProgress(requestId, percent);
            } catch (RemoteException ignored) {
            }
        }
    }

    private static void sendRecognizeError(
            @Nullable IOcrRecognizeCallback callback,
            @NonNull String requestId,
            int code,
            @NonNull String message,
            boolean recoverable) {
        if (callback != null) {
            try {
                callback.onError(requestId, new OcrIpcError(code, message, recoverable));
            } catch (RemoteException ignored) {
            }
        }
    }

    private static void closeQuietly(@Nullable ParcelFileDescriptor fd) {
        if (fd != null) {
            try {
                fd.close();
            } catch (IOException ignored) {
            }
        }
    }

    private boolean isAuthorizedCaller() {
        return SigningIdentityVerifier.verifyCallingUid(
                this,
                Binder.getCallingUid(),
                OcrIpcConstants.MAIN_APP_PACKAGE_NAME);
    }

    private void enforceAuthorizedCaller() {
        if (!isAuthorizedCaller()) {
            throw new SecurityException("Unauthorized IPC caller for PaddleOcrService");
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        for (AtomicBoolean flag : activeRecognitions.values()) {
            flag.set(true);
        }
        activeRecognitions.clear();
        for (PaddleOcrManager mgr : activeDownloads.values()) {
            mgr.cancel();
        }
        activeDownloads.clear();
        ocrExecutor.shutdownNow();
        downloadExecutor.shutdownNow();
        paddleOcrEngine.close();
        super.onDestroy();
    }
}
