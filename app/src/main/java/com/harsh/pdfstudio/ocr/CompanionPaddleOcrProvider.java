package com.harsh.pdfstudio.ocr;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.ocr.ipc.IModelDownloadCallback;
import com.harsh.pdfstudio.ocr.ipc.IPaddleOcrService;
import com.harsh.pdfstudio.ocr.ipc.OcrCompanionCapabilities;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcError;
import com.harsh.pdfstudio.ocr.ipc.SigningIdentityVerifier;
import com.harsh.pdfstudio.utils.AppExecutors;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@link OcrEngineProvider} backed by local ML Kit (including Hindi/Devanagari)
 * and the external {@code com.harsh.pdfstudio.paddleocr} companion APK over AIDL.
 */
public final class CompanionPaddleOcrProvider implements OcrEngineProvider {

    private final ConcurrentHashMap<String, Integer> cachedModelStatus = new ConcurrentHashMap<>();
    @Nullable
    private volatile OcrCompanionCapabilities cachedCapabilities;
    @Nullable
    private volatile Handler mainHandler;
    @Nullable
    private volatile String activePrepRequestId;
    @Nullable
    private volatile IPaddleOcrService activePrepService;

    @NonNull
    @Override
    public OcrEngine createEngine(@NonNull Context context, @NonNull OcrEngineType engineType) {
        if (engineType == OcrEngineType.PADDLE_OCR) {
            return new CompanionOcrEngine();
        }
        return new MlKitOcrEngine();
    }

    @NonNull
    @Override
    public PaddleOcrStatus getPaddleOcrStatus(@NonNull Context context, @Nullable String language) {
        if ("Hindi".equalsIgnoreCase(language)) {
            return PaddleOcrStatus.of(PaddleOcrAvailability.READY);
        }
        if (!CompanionHandshakeClient.isCompanionInstalled(context)) {
            cachedCapabilities = null;
            cachedModelStatus.clear();
            return PaddleOcrStatus.of(
                    PaddleOcrAvailability.NOT_INSTALLED,
                    "PaddleOCR companion app is not installed");
        }
        if (!SigningIdentityVerifier.verifyPackageMatchesSelf(
                context, OcrIpcConstants.COMPANION_PACKAGE_NAME)) {
            return PaddleOcrStatus.of(
                    PaddleOcrAvailability.ERROR,
                    "Companion signing certificate does not match PDF Forge");
        }
        OcrCompanionCapabilities caps = cachedCapabilities;
        if (caps != null && !caps.isCompatibleWithClient(OcrIpcConstants.PROTOCOL_VERSION)) {
            return PaddleOcrStatus.of(
                    PaddleOcrAvailability.INCOMPATIBLE,
                    "PaddleOCR companion update required");
        }
        String key = language != null ? language : "English";
        Integer status = cachedModelStatus.get(key);
        if (status != null && status == OcrIpcConstants.STATUS_READY) {
            return PaddleOcrStatus.of(PaddleOcrAvailability.READY);
        }
        return PaddleOcrStatus.of(PaddleOcrAvailability.MODEL_DOWNLOAD_REQUIRED);
    }

    @Override
    public void refreshPaddleOcrStatusAsync(
            @NonNull Context context,
            @Nullable String language,
            @NonNull StatusCallback callback) {
        if ("Hindi".equalsIgnoreCase(language)) {
            postToMain(() -> callback.onStatus(PaddleOcrStatus.of(PaddleOcrAvailability.READY)));
            return;
        }
        final Context appCtx = context.getApplicationContext();
        final String langKey = language != null ? language : "English";
        AppExecutors.diskIo().execute(() -> {
            if (!CompanionHandshakeClient.isCompanionInstalled(appCtx)) {
                cachedCapabilities = null;
                cachedModelStatus.clear();
                postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                        PaddleOcrAvailability.NOT_INSTALLED,
                        "Optional PaddleOCR companion app is not installed")));
                return;
            }
            if (!SigningIdentityVerifier.verifyPackageMatchesSelf(
                    appCtx, OcrIpcConstants.COMPANION_PACKAGE_NAME)) {
                postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                        PaddleOcrAvailability.INCOMPATIBLE,
                        "Companion signing certificate does not match PDF Forge")));
                return;
            }
            final AtomicBoolean finished = new AtomicBoolean(false);
            final ServiceConnection conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder binder) {
                    final ServiceConnection self = this;
                    AppExecutors.diskIo().execute(() -> {
                        try {
                            IPaddleOcrService service = IPaddleOcrService.Stub.asInterface(binder);
                            if (service == null) {
                                if (finished.compareAndSet(false, true)) {
                                    safeUnbind(appCtx, self);
                                    postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                                            PaddleOcrAvailability.ERROR,
                                            "Unable to connect to companion OCR service")));
                                }
                                return;
                            }
                            OcrCompanionCapabilities caps =
                                    service.getCapabilities(OcrIpcConstants.PROTOCOL_VERSION);
                            cachedCapabilities = caps;
                            if (caps == null || !caps.isCompatibleWithClient(OcrIpcConstants.PROTOCOL_VERSION)) {
                                if (finished.compareAndSet(false, true)) {
                                    safeUnbind(appCtx, self);
                                    postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                                            PaddleOcrAvailability.INCOMPATIBLE,
                                            "PaddleOCR companion update required")));
                                }
                                return;
                            }
                            int status = service.getModelStatus(langKey);
                            cachedModelStatus.put(langKey, status);
                            PaddleOcrStatus result = status == OcrIpcConstants.STATUS_READY
                                    ? PaddleOcrStatus.of(PaddleOcrAvailability.READY)
                                    : PaddleOcrStatus.of(PaddleOcrAvailability.MODEL_DOWNLOAD_REQUIRED);
                            if (finished.compareAndSet(false, true)) {
                                safeUnbind(appCtx, self);
                                postToMain(() -> callback.onStatus(result));
                            }
                        } catch (RemoteException | SecurityException e) {
                            if (finished.compareAndSet(false, true)) {
                                safeUnbind(appCtx, self);
                                postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                                        PaddleOcrAvailability.ERROR,
                                        e.getMessage() != null ? e.getMessage() : "Companion IPC error")));
                            }
                        }
                    });
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, this);
                        postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                                PaddleOcrAvailability.ERROR, "Companion service disconnected")));
                    }
                }

                @Override
                public void onBindingDied(ComponentName name) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, this);
                        postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                                PaddleOcrAvailability.ERROR, "Companion binding died")));
                    }
                }

                @Override
                public void onNullBinding(ComponentName name) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, this);
                        postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                                PaddleOcrAvailability.ERROR, "Companion returned null binding")));
                    }
                }
            };
            Intent intent = new Intent(OcrIpcConstants.SERVICE_ACTION);
            intent.setPackage(OcrIpcConstants.COMPANION_PACKAGE_NAME);
            try {
                if (!appCtx.bindService(intent, conn, Context.BIND_AUTO_CREATE)) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, conn);
                        postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                                PaddleOcrAvailability.ERROR, "Unable to bind to companion")));
                    }
                }
            } catch (SecurityException e) {
                if (finished.compareAndSet(false, true)) {
                    postToMain(() -> callback.onStatus(PaddleOcrStatus.of(
                            PaddleOcrAvailability.INCOMPATIBLE,
                            e.getMessage() != null ? e.getMessage() : "Unauthorized companion")));
                }
            }
        });
    }

    @Override
    public boolean isEngineReady(
            @NonNull Context context,
            @NonNull OcrEngineType engineType,
            @Nullable String language) {
        if (engineType == OcrEngineType.PADDLE_OCR) {
            if ("Hindi".equalsIgnoreCase(language)) {
                return true;
            }
            return CompanionHandshakeClient.isCompanionInstalled(context)
                    && SigningIdentityVerifier.verifyPackageMatchesSelf(
                            context, OcrIpcConstants.COMPANION_PACKAGE_NAME);
        }
        return true;
    }

    @Override
    public void preparePaddleOcr(
            @NonNull Context context,
            @Nullable String language,
            @NonNull PreparationListener listener) {
        if ("Hindi".equalsIgnoreCase(language)) {
            postToMain(listener::onReady);
            return;
        }
        final Context appCtx = context.getApplicationContext();
        AppExecutors.diskIo().execute(() -> {
            if (!CompanionHandshakeClient.isCompanionInstalled(appCtx)) {
                postFailed(listener, "PaddleOCR companion app is not installed");
                return;
            }
            if (!SigningIdentityVerifier.verifyPackageMatchesSelf(
                    appCtx, OcrIpcConstants.COMPANION_PACKAGE_NAME)) {
                postFailed(listener, "Companion signing certificate mismatch");
                return;
            }

            final String langKey = language != null ? language : "English";
            final String requestId = UUID.randomUUID().toString();
            activePrepRequestId = requestId;
            final AtomicBoolean finished = new AtomicBoolean(false);

            final ServiceConnection conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder binder) {
                    final ServiceConnection self = this;
                    AppExecutors.diskIo().execute(() -> {
                        try {
                            IPaddleOcrService service = IPaddleOcrService.Stub.asInterface(binder);
                            activePrepService = service;
                            if (service == null) {
                                if (finished.compareAndSet(false, true)) {
                                    safeUnbind(appCtx, self);
                                    postFailed(listener, "Null PaddleOCR service binder");
                                }
                                return;
                            }
                            OcrCompanionCapabilities caps =
                                    service.getCapabilities(OcrIpcConstants.PROTOCOL_VERSION);
                            cachedCapabilities = caps;
                            if (caps == null || !caps.isCompatibleWithClient(OcrIpcConstants.PROTOCOL_VERSION)) {
                                if (finished.compareAndSet(false, true)) {
                                    safeUnbind(appCtx, self);
                                    postFailed(listener, "Incompatible PaddleOCR companion version");
                                }
                                return;
                            }

                            int status = service.getModelStatus(langKey);
                            cachedModelStatus.put(langKey, status);
                            if (status == OcrIpcConstants.STATUS_READY) {
                                if (finished.compareAndSet(false, true)) {
                                    safeUnbind(appCtx, self);
                                    postToMain(listener::onReady);
                                }
                                return;
                            }

                            service.prepareModels(requestId, langKey, new IModelDownloadCallback.Stub() {
                                @Override
                                public void onProgress(String reqId, int percent) {
                                    postToMain(() -> listener.onProgress(percent));
                                }

                                @Override
                                public void onReady(String reqId) {
                                    cachedModelStatus.put(langKey, OcrIpcConstants.STATUS_READY);
                                    if (finished.compareAndSet(false, true)) {
                                        safeUnbind(appCtx, self);
                                        postToMain(listener::onReady);
                                    }
                                }

                                @Override
                                public void onError(String reqId, OcrIpcError error) {
                                    cachedModelStatus.put(langKey, OcrIpcConstants.STATUS_ERROR);
                                    if (finished.compareAndSet(false, true)) {
                                        safeUnbind(appCtx, self);
                                        String msg = error != null && !error.getMessage().isEmpty()
                                                ? error.getMessage()
                                                : "Model preparation failed";
                                        postFailed(listener, msg);
                                    }
                                }
                            });
                        } catch (RemoteException | SecurityException e) {
                            if (finished.compareAndSet(false, true)) {
                                safeUnbind(appCtx, self);
                                postFailed(listener, e.getMessage() != null
                                        ? e.getMessage()
                                        : "Companion IPC error");
                            }
                        }
                    });
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, this);
                        postFailed(listener, "Companion service disconnected");
                    }
                }

                @Override
                public void onBindingDied(ComponentName name) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, this);
                        postFailed(listener, "Companion binding died");
                    }
                }

                @Override
                public void onNullBinding(ComponentName name) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, this);
                        postFailed(listener, "Companion returned null binding");
                    }
                }
            };

            Intent intent = new Intent(OcrIpcConstants.SERVICE_ACTION);
            intent.setPackage(OcrIpcConstants.COMPANION_PACKAGE_NAME);
            try {
                if (!appCtx.bindService(intent, conn, Context.BIND_AUTO_CREATE)) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, conn);
                        postFailed(listener, "Unable to bind to PaddleOCR companion");
                    }
                }
            } catch (SecurityException e) {
                if (finished.compareAndSet(false, true)) {
                    postFailed(listener, e.getMessage() != null ? e.getMessage() : "Unauthorized");
                }
            }
        });
    }

    public interface ModelDeletionListener {
        void onDeleted();

        void onFailed(@NonNull String error);
    }

    private static final long MIN_DELETE_MODELS_COMPANION_VERSION_CODE = 2L;

    public void deleteCompanionModels(
            @NonNull Context context,
            @NonNull ModelDeletionListener listener) {
        final Context appCtx = context.getApplicationContext();
        AppExecutors.diskIo().execute(() -> {
            if (!CompanionHandshakeClient.isCompanionInstalled(appCtx)) {
                cachedCapabilities = null;
                cachedModelStatus.clear();
                postToMain(() -> listener.onFailed("PaddleOCR companion app is not installed"));
                return;
            }
            if (!SigningIdentityVerifier.verifyPackageMatchesSelf(
                    appCtx, OcrIpcConstants.COMPANION_PACKAGE_NAME)) {
                postToMain(() -> listener.onFailed("Companion signing certificate does not match PDF Forge"));
                return;
            }

            final AtomicBoolean finished = new AtomicBoolean(false);
            final ServiceConnection conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder binder) {
                    final ServiceConnection self = this;
                    AppExecutors.diskIo().execute(() -> {
                        try {
                            IPaddleOcrService service = IPaddleOcrService.Stub.asInterface(binder);
                            if (service == null) {
                                if (finished.compareAndSet(false, true)) {
                                    safeUnbind(appCtx, self);
                                    postToMain(() -> listener.onFailed("Unable to connect to companion OCR service"));
                                }
                                return;
                            }
                            OcrCompanionCapabilities caps =
                                    service.getCapabilities(OcrIpcConstants.PROTOCOL_VERSION);
                            cachedCapabilities = caps;
                            if (caps == null || !caps.isCompatibleWithClient(OcrIpcConstants.PROTOCOL_VERSION)) {
                                if (finished.compareAndSet(false, true)) {
                                    safeUnbind(appCtx, self);
                                    postToMain(() -> listener.onFailed("PaddleOCR companion update required"));
                                }
                                return;
                            }
                            if (caps.getCompanionVersionCode() < MIN_DELETE_MODELS_COMPANION_VERSION_CODE) {
                                if (finished.compareAndSet(false, true)) {
                                    safeUnbind(appCtx, self);
                                    postToMain(() -> listener.onFailed(
                                            "Installed PaddleOCR Companion v"
                                                    + caps.getCompanionVersionName()
                                                    + " does not support in-app model deletion; please update Companion"));
                                }
                                return;
                            }
                            boolean deleted = service.deleteModels();
                            if (deleted) {
                                cachedModelStatus.clear();
                            }
                            if (finished.compareAndSet(false, true)) {
                                safeUnbind(appCtx, self);
                                if (deleted) {
                                    postToMain(listener::onDeleted);
                                } else {
                                    postToMain(() -> listener.onFailed(
                                            "Failed to delete all PaddleOCR model files"));
                                }
                            }
                        } catch (RemoteException | SecurityException e) {
                            if (finished.compareAndSet(false, true)) {
                                safeUnbind(appCtx, self);
                                postToMain(() -> listener.onFailed(
                                        e.getMessage() != null ? e.getMessage() : "Companion IPC error"));
                            }
                        }
                    });
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, this);
                        postToMain(() -> listener.onFailed("PaddleOCR companion disconnected during model deletion"));
                    }
                }

                @Override
                public void onBindingDied(ComponentName name) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, this);
                        postToMain(() -> listener.onFailed("PaddleOCR companion process terminated"));
                    }
                }

                @Override
                public void onNullBinding(ComponentName name) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, this);
                        postToMain(() -> listener.onFailed("Companion returned null binding"));
                    }
                }
            };

            Intent intent = new Intent(OcrIpcConstants.SERVICE_ACTION);
            intent.setPackage(OcrIpcConstants.COMPANION_PACKAGE_NAME);
            try {
                if (!appCtx.bindService(intent, conn, Context.BIND_AUTO_CREATE)) {
                    if (finished.compareAndSet(false, true)) {
                        safeUnbind(appCtx, conn);
                        postToMain(() -> listener.onFailed("Unable to bind to PaddleOCR companion"));
                    }
                }
            } catch (SecurityException e) {
                if (finished.compareAndSet(false, true)) {
                    postToMain(() -> listener.onFailed(
                            e.getMessage() != null ? e.getMessage() : "Unauthorized"));
                }
            }
        });
    }

    @Override
    public void cancelPreparation() {
        IPaddleOcrService service = activePrepService;
        String reqId = activePrepRequestId;
        activePrepService = null;
        activePrepRequestId = null;
        if (service != null && reqId != null) {
            AppExecutors.diskIo().execute(() -> {
                try {
                    service.cancelModelPreparation(reqId);
                } catch (RemoteException ignored) {
                }
            });
        }
    }

    private static void safeUnbind(@NonNull Context ctx, @NonNull ServiceConnection conn) {
        try {
            ctx.unbindService(conn);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void postToMain(@NonNull Runnable r) {
        Handler h = mainHandler;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            mainHandler = h;
        }
        h.post(r);
    }

    private void postFailed(@NonNull PreparationListener listener, @NonNull String message) {
        postToMain(() -> listener.onFailed(message));
    }
}
