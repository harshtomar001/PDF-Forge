package com.harsh.pdfstudio.ocr;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.ocr.ipc.IOcrRecognizeCallback;
import com.harsh.pdfstudio.ocr.ipc.IPaddleOcrService;
import com.harsh.pdfstudio.ocr.ipc.OcrCompanionCapabilities;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcError;
import com.harsh.pdfstudio.ocr.ipc.SigningIdentityVerifier;
import com.harsh.pdfstudio.utils.AppExecutors;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@link OcrEngine} backed by the external {@code com.harsh.pdfstudio.paddleocr}
 * companion service over AIDL + {@link ParcelFileDescriptor}, with local ML Kit
 * routing for Hindi/Devanagari.
 */
public final class CompanionOcrEngine implements OcrEngine {

    private static final long IPC_TIMEOUT_MS = 60_000L;

    @Nullable
    private MlKitOcrEngine localDevanagariEngine;
    private final Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    @Nullable
    private volatile String activeRequestId;
    @Nullable
    private volatile IPaddleOcrService activeService;
    @Nullable
    private volatile ServiceConnection activeConnection;
    @Nullable
    private volatile Context boundAppContext;
    @Nullable
    private volatile AtomicBoolean activeFinished;
    @Nullable
    private volatile Runnable activeTimeoutRunnable;
    @Nullable
    private volatile File activeStagedFile;

    @Override
    public String recognizePage(Context context, Bitmap bitmap, OcrOptions options) throws IOException {
        if (options != null && "Hindi".equalsIgnoreCase(options.getLanguage())) {
            return getLocalDevanagariEngine().recognizePage(context, bitmap, options);
        }
        throw new IOException("Companion PaddleOCR requires asynchronous recognizePageAsync()");
    }

    @Override
    public void recognizePageAsync(
            @NonNull Context context,
            @NonNull Bitmap bitmap,
            @NonNull OcrOptions options,
            @NonNull PageCallback callback) {
        if (cancelled.get()) {
            callback.onError(new IOException("OCR cancelled"));
            return;
        }
        if ("Hindi".equalsIgnoreCase(options.getLanguage())) {
            getLocalDevanagariEngine().recognizePageAsync(context, bitmap, options, callback);
            return;
        }

        final Context appCtx = context.getApplicationContext();
        if (!CompanionHandshakeClient.isCompanionInstalled(appCtx)) {
            callback.onError(new IOException("PaddleOCR companion app is not installed"));
            return;
        }
        if (!SigningIdentityVerifier.verifyPackageMatchesSelf(
                appCtx, OcrIpcConstants.COMPANION_PACKAGE_NAME)) {
            callback.onError(new IOException("Companion signing certificate mismatch"));
            return;
        }

        final String requestId = UUID.randomUUID().toString();
        activeRequestId = requestId;

        AppExecutors.diskIo().execute(() -> {
            File tmpFile = null;
            try {
                if (cancelled.get() || bitmap.isRecycled()) {
                    callback.onError(new IOException("OCR cancelled"));
                    return;
                }
                File tmpDir = new File(appCtx.getCacheDir(), "ocr_ipc_tmp");
                if (!tmpDir.exists() && !tmpDir.mkdirs()) {
                    throw new IOException("Unable to create IPC staging directory");
                }
                tmpFile = File.createTempFile("ocr_page_", ".png", tmpDir);
                try (FileOutputStream fos = new FileOutputStream(tmpFile)) {
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                        throw new IOException("Failed to encode page bitmap for IPC");
                    }
                    fos.flush();
                } catch (IllegalStateException recycledDuringCompress) {
                    throw new IOException("OCR cancelled before encoding finished", recycledDuringCompress);
                }
                if (cancelled.get()) {
                    deleteQuietly(tmpFile);
                    callback.onError(new IOException("OCR cancelled"));
                    return;
                }
                final File stagedFile = tmpFile;
                bindAndRecognize(appCtx, requestId, stagedFile, options, callback);
            } catch (IOException e) {
                deleteQuietly(tmpFile);
                callback.onError(e);
            }
        });
    }

    private void bindAndRecognize(
            @NonNull Context appCtx,
            @NonNull String requestId,
            @NonNull File stagedFile,
            @NonNull OcrOptions options,
            @NonNull PageCallback callback) {
        final AtomicBoolean finished = new AtomicBoolean(false);
        activeFinished = finished;
        activeStagedFile = stagedFile;
        final Runnable timeoutRunnable = () -> {
            if (finished.compareAndSet(false, true)) {
                sendCancelToActiveService(requestId);
                deleteQuietly(stagedFile);
                unbindActive();
                callback.onError(new IOException("PaddleOCR companion timed out"));
            }
        };
        activeTimeoutRunnable = timeoutRunnable;
        timeoutHandler.postDelayed(timeoutRunnable, IPC_TIMEOUT_MS);

        final ServiceConnection conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                final ServiceConnection self = this;
                AppExecutors.diskIo().execute(() -> {
                    ParcelFileDescriptor pfd = null;
                    try {
                        if (finished.get() || cancelled.get()) {
                            if (finished.compareAndSet(false, true)) {
                                timeoutHandler.removeCallbacks(timeoutRunnable);
                                deleteQuietly(stagedFile);
                                unbindActive();
                                callback.onError(new IOException("OCR cancelled"));
                            }
                            return;
                        }
                        IPaddleOcrService service = IPaddleOcrService.Stub.asInterface(binder);
                        activeService = service;
                        if (service == null) {
                            throw new IOException("Null PaddleOCR service binder");
                        }
                        OcrCompanionCapabilities caps =
                                service.getCapabilities(OcrIpcConstants.PROTOCOL_VERSION);
                        if (caps == null || !caps.isCompatibleWithClient(OcrIpcConstants.PROTOCOL_VERSION)) {
                            throw new IOException("Incompatible PaddleOCR companion protocol");
                        }
                        int status = service.getModelStatus(options.getLanguage());
                        if (status != OcrIpcConstants.STATUS_READY) {
                            throw new IOException("PaddleOCR models are not ready (status=" + status + ")");
                        }

                        pfd = ParcelFileDescriptor.open(stagedFile, ParcelFileDescriptor.MODE_READ_ONLY);
                        service.recognizePage(
                                requestId,
                                pfd,
                                options.getLanguage(),
                                options.isEnhanceContrast(),
                                options.isBinarizeScan(),
                                new IOcrRecognizeCallback.Stub() {
                                    @Override
                                    public void onProgress(String reqId, int percent) {
                                        if (!finished.get()) {
                                            callback.onProgress(percent);
                                        }
                                    }

                                    @Override
                                    public void onSuccess(String reqId, String recognizedText) {
                                        if (finished.compareAndSet(false, true)) {
                                            timeoutHandler.removeCallbacks(timeoutRunnable);
                                            deleteQuietly(stagedFile);
                                            unbindActive();
                                            callback.onSuccess(recognizedText != null ? recognizedText : "");
                                        }
                                    }

                                    @Override
                                    public void onError(String reqId, OcrIpcError error) {
                                        if (finished.compareAndSet(false, true)) {
                                            timeoutHandler.removeCallbacks(timeoutRunnable);
                                            deleteQuietly(stagedFile);
                                            unbindActive();
                                            String msg = error != null && !error.getMessage().isEmpty()
                                                    ? error.getMessage()
                                                    : "PaddleOCR companion failed";
                                            callback.onError(new IOException(msg));
                                        }
                                    }
                                });
                    } catch (IOException | RemoteException | SecurityException e) {
                        if (finished.compareAndSet(false, true)) {
                            timeoutHandler.removeCallbacks(timeoutRunnable);
                            deleteQuietly(stagedFile);
                            safeUnbind(appCtx, self);
                            callback.onError(e instanceof IOException
                                    ? (IOException) e
                                    : new IOException("Companion IPC failed", e));
                        }
                    } finally {
                        // Binder marshals a duplicate FD to the companion; close caller's FD safely.
                        if (pfd != null) {
                            try {
                                pfd.close();
                            } catch (IOException ignored) {
                            }
                        }
                    }
                });
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                if (finished.compareAndSet(false, true)) {
                    timeoutHandler.removeCallbacks(timeoutRunnable);
                    deleteQuietly(stagedFile);
                    unbindActive();
                    callback.onError(new IOException("PaddleOCR companion disconnected"));
                }
            }

            @Override
            public void onBindingDied(ComponentName name) {
                if (finished.compareAndSet(false, true)) {
                    timeoutHandler.removeCallbacks(timeoutRunnable);
                    deleteQuietly(stagedFile);
                    unbindActive();
                    callback.onError(new IOException("PaddleOCR companion binding died"));
                }
            }

            @Override
            public void onNullBinding(ComponentName name) {
                if (finished.compareAndSet(false, true)) {
                    timeoutHandler.removeCallbacks(timeoutRunnable);
                    deleteQuietly(stagedFile);
                    unbindActive();
                    callback.onError(new IOException("PaddleOCR companion returned null binding"));
                }
            }
        };

        boundAppContext = appCtx;
        activeConnection = conn;
        Intent intent = new Intent(OcrIpcConstants.SERVICE_ACTION);
        intent.setPackage(OcrIpcConstants.COMPANION_PACKAGE_NAME);
        try {
            if (!appCtx.bindService(intent, conn, Context.BIND_AUTO_CREATE)) {
                if (finished.compareAndSet(false, true)) {
                    timeoutHandler.removeCallbacks(timeoutRunnable);
                    deleteQuietly(stagedFile);
                    unbindActive();
                    callback.onError(new IOException("Unable to bind to PaddleOCR companion"));
                }
            }
        } catch (SecurityException e) {
            if (finished.compareAndSet(false, true)) {
                timeoutHandler.removeCallbacks(timeoutRunnable);
                deleteQuietly(stagedFile);
                unbindActive();
                callback.onError(new IOException("Unauthorized companion service", e));
            }
        }
    }

    private synchronized MlKitOcrEngine getLocalDevanagariEngine() {
        if (localDevanagariEngine == null) {
            localDevanagariEngine = new MlKitOcrEngine();
        }
        return localDevanagariEngine;
    }

    private void sendCancelToActiveService(@Nullable String requestId) {
        IPaddleOcrService svc = activeService;
        if (svc != null && requestId != null) {
            try {
                svc.cancelRecognition(requestId);
            } catch (RemoteException ignored) {
            }
        }
    }

    private void unbindActive() {
        Context ctx = boundAppContext;
        ServiceConnection conn = activeConnection;
        boundAppContext = null;
        activeConnection = null;
        activeService = null;
        if (ctx != null && conn != null) {
            safeUnbind(ctx, conn);
        }
    }

    private static void safeUnbind(@NonNull Context ctx, @NonNull ServiceConnection conn) {
        try {
            ctx.unbindService(conn);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static void deleteQuietly(@Nullable File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    @Override
    public void cancel() {
        cancelled.set(true);
        AtomicBoolean finished = activeFinished;
        if (finished != null) {
            finished.set(true);
        }
        Runnable timeout = activeTimeoutRunnable;
        if (timeout != null) {
            timeoutHandler.removeCallbacks(timeout);
        }
        sendCancelToActiveService(activeRequestId);
        deleteQuietly(activeStagedFile);
        activeStagedFile = null;
        unbindActive();
    }

    @Override
    public void close() {
        cancel();
        if (localDevanagariEngine != null) {
            localDevanagariEngine.close();
            localDevanagariEngine = null;
        }
    }
}
