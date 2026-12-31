package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.content.IntentSender;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.play.core.splitinstall.SplitInstallSessionState;
import com.harsh.pdfstudio.utils.AppExecutors;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@link OcrEngineProvider} backed by local ML Kit (including Hindi/Devanagari),
 * Google Play Feature Delivery ({@code :paddleocr_feature}) for executable ONNX Runtime,
 * and {@link PaddleOcrModelRepository} for external .onnx/.txt data files.
 */
public final class PlayFeaturePaddleOcrProvider implements OcrEngineProvider {

    public interface RemovalListener {
        void onResult(@NonNull PaddleOcrBundleState state);

        void onFailed(@NonNull String error);
    }

    @Nullable
    private volatile PlayFeaturePaddleOcrInstaller installer;
    @Nullable
    private volatile Handler mainHandler;
    private final AtomicBoolean downloadInFlight = new AtomicBoolean(false);
    private volatile boolean removalInFlight = false;
    @Nullable
    private volatile String lastErrorMessage;

    @NonNull
    private PlayFeaturePaddleOcrInstaller getInstaller(@NonNull Context context) {
        PlayFeaturePaddleOcrInstaller inst = installer;
        if (inst == null) {
            synchronized (this) {
                inst = installer;
                if (inst == null) {
                    inst = new PlayFeaturePaddleOcrInstaller(context);
                    installer = inst;
                }
            }
        }
        return inst;
    }

    @NonNull
    @Override
    public OcrEngine createEngine(@NonNull Context context, @NonNull OcrEngineType engineType) {
        if (engineType == OcrEngineType.PADDLE_OCR) {
            return new PlayFeatureOcrEngine(getInstaller(context));
        }
        return new MlKitOcrEngine();
    }

    @NonNull
    public static PaddleOcrBundleState resolveBundleState(
            boolean featureInstalled,
            boolean uninstallPending,
            boolean allResourcesReady,
            boolean anyVerificationFailed,
            boolean installInFlight,
            boolean resourceDownloadInFlight,
            boolean removalInFlight,
            @Nullable String errorMessage) {
        if (removalInFlight) {
            return PaddleOcrBundleState.REMOVING;
        }
        if (installInFlight) {
            return PaddleOcrBundleState.INSTALLING;
        }
        if (resourceDownloadInFlight) {
            return PaddleOcrBundleState.DOWNLOADING_RESOURCES;
        }
        if (featureInstalled && allResourcesReady) {
            return PaddleOcrBundleState.READY;
        }
        if (uninstallPending && featureInstalled) {
            return PaddleOcrBundleState.REMOVAL_PENDING;
        }
        if ((errorMessage != null && !errorMessage.isEmpty()) || anyVerificationFailed) {
            return PaddleOcrBundleState.ERROR;
        }
        return PaddleOcrBundleState.NOT_INSTALLED;
    }

    @NonNull
    public PaddleOcrBundleState getBundleState(@NonNull Context context) {
        PlayFeaturePaddleOcrInstaller inst = getInstaller(context);
        PaddleOcrModelRepository repo = new PaddleOcrModelRepository(context);
        return resolveBundleState(
                inst.isFeatureInstalled(),
                inst.isUninstallPending(),
                repo.areAllResourcesReady(),
                repo.hasAnyVerificationFailure(),
                inst.isInstallInFlight(),
                downloadInFlight.get() || PaddleOcrModelRepository.isAnyDownloadInProgress(),
                removalInFlight,
                lastErrorMessage);
    }

    @NonNull
    public PaddleOcrModelRepository.FeatureAndModelState getDetailedState(
            @NonNull Context context,
            @Nullable String language) {
        boolean featureInstalled = getInstaller(context).isFeatureInstalled();
        return new PaddleOcrModelRepository(context)
                .computeFeatureAndModelState(featureInstalled, language);
    }

    @NonNull
    @Override
    public PaddleOcrStatus getPaddleOcrStatus(@NonNull Context context, @Nullable String language) {
        if ("Hindi".equalsIgnoreCase(language)) {
            return PaddleOcrStatus.of(PaddleOcrAvailability.READY);
        }
        PaddleOcrBundleState state = getBundleState(context);
        switch (state) {
            case READY:
                return PaddleOcrStatus.of(PaddleOcrAvailability.READY);
            case INSTALLING:
            case DOWNLOADING_RESOURCES:
                return PaddleOcrStatus.of(
                        PaddleOcrAvailability.INSTALLING,
                        "Downloading PaddleOCR bundle...");
            case REMOVING:
                return PaddleOcrStatus.of(
                        PaddleOcrAvailability.ERROR,
                        "Removing PaddleOCR bundle...");
            case REMOVAL_PENDING:
                return PaddleOcrStatus.of(
                        PaddleOcrAvailability.MODEL_DOWNLOAD_REQUIRED,
                        "Optional PaddleOCR models are not downloaded");
            case ERROR:
                return PaddleOcrStatus.of(
                        PaddleOcrAvailability.ERROR,
                        lastErrorMessage != null
                                ? lastErrorMessage
                                : "PaddleOCR bundle verification failed; tap to retry");
            case NOT_INSTALLED:
            default:
                return PaddleOcrStatus.of(
                        PaddleOcrAvailability.NOT_INSTALLED,
                        "Optional PaddleOCR bundle is not installed");
        }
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
        AppExecutors.diskIo().execute(() -> {
            PaddleOcrStatus status = getPaddleOcrStatus(appCtx, language);
            postToMain(() -> callback.onStatus(status));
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
            return getBundleState(context) == PaddleOcrBundleState.READY;
        }
        return true;
    }

    public enum PreparationDecision {
        PROCEED_FRESH_INSTALL,
        REUSE_INSTALLED_FEATURE,
        BLOCKED_REMOVAL_IN_PROGRESS,
        BLOCKED_REMOVAL_PENDING,
        BLOCKED_ALREADY_IN_FLIGHT
    }

    @NonNull
    public static PreparationDecision decidePreparation(
            boolean featureInstalled,
            boolean uninstallPending,
            boolean installInFlight,
            boolean resourceDownloadInFlight,
            boolean removalInFlight) {
        if (removalInFlight) {
            return PreparationDecision.BLOCKED_REMOVAL_IN_PROGRESS;
        }
        if (installInFlight || resourceDownloadInFlight) {
            return PreparationDecision.BLOCKED_ALREADY_IN_FLIGHT;
        }
        if (featureInstalled) {
            return PreparationDecision.REUSE_INSTALLED_FEATURE;
        }
        return PreparationDecision.PROCEED_FRESH_INSTALL;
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
        final PlayFeaturePaddleOcrInstaller inst = getInstaller(appCtx);
        boolean featureInstalled = inst.isFeatureInstalled();
        boolean uninstallPending = inst.isUninstallPending();
        PreparationDecision decision = decidePreparation(
                featureInstalled,
                uninstallPending,
                inst.isInstallInFlight(),
                downloadInFlight.get() || PaddleOcrModelRepository.isAnyDownloadInProgress(),
                removalInFlight || PlayFeatureOcrEngine.isRemovalBlockingOcr());

        if (decision == PreparationDecision.BLOCKED_REMOVAL_IN_PROGRESS) {
            postToMain(() -> listener.onFailed("PaddleOCR removal is in progress"));
            return;
        }
        if (decision == PreparationDecision.BLOCKED_ALREADY_IN_FLIGHT) {
            postToMain(() -> listener.onFailed("PaddleOCR installation is already in progress"));
            return;
        }

        lastErrorMessage = null;
        if (decision == PreparationDecision.REUSE_INSTALLED_FEATURE) {
            downloadAllModelsFromRepository(appCtx, inst, 0, 100, listener);
            return;
        }

        inst.requestInstall(context, new PlayFeaturePaddleOcrInstaller.InstallCallback() {
            @Override
            public void onProgress(int percent, int sessionStatus) {
                int scaled = Math.min(50, percent / 2);
                postToMain(() -> listener.onProgress(scaled));
            }

            @Override
            public void onRequiresUserConfirmation(@NonNull SplitInstallSessionState state)
                    throws IntentSender.SendIntentException {
                lastErrorMessage = "Play Store confirmation required";
                postToMain(() -> listener.onFailed(lastErrorMessage));
            }

            @Override
            public void onInstalled() {
                downloadAllModelsFromRepository(appCtx, inst, 50, 100, listener);
            }

            @Override
            public void onCanceled() {
                postToMain(() -> listener.onFailed("Feature download cancelled"));
            }

            @Override
            public void onFailed(int errorCode, @NonNull String message) {
                lastErrorMessage = message;
                postToMain(() -> listener.onFailed(message));
            }
        });
    }

    private void downloadAllModelsFromRepository(
            @NonNull Context appCtx,
            @NonNull PlayFeaturePaddleOcrInstaller inst,
            int basePct,
            int maxPct,
            @NonNull PreparationListener listener) {
        if (!downloadInFlight.compareAndSet(false, true)) {
            postToMain(() -> listener.onFailed("PaddleOCR installation is already in progress"));
            return;
        }
        AppExecutors.networkIo().execute(() -> {
            try {
                PaddleOcrModelRepository repo = new PaddleOcrModelRepository(appCtx);
                repo.downloadAllResourcesBlocking(pct -> {
                    int scaled = basePct + ((maxPct - basePct) * pct) / 100;
                    postToMain(() -> listener.onProgress(Math.min(maxPct, scaled)));
                });
                if (!inst.isFeatureInstalled()) {
                    downloadInFlight.set(false);
                    String msg = "PaddleOCR runtime was removed; please reinstall PaddleOCR";
                    lastErrorMessage = msg;
                    postToMain(() -> listener.onFailed(msg));
                    return;
                }
                inst.clearUninstallPending();
                downloadInFlight.set(false);
                lastErrorMessage = null;
                postToMain(() -> {
                    listener.onProgress(100);
                    listener.onReady();
                });
            } catch (IOException e) {
                downloadInFlight.set(false);
                String msg = e.getMessage() != null ? e.getMessage() : "Model preparation failed";
                lastErrorMessage = msg;
                postToMain(() -> listener.onFailed(msg));
            }
        });
    }

    public void removePaddleOcrBundle(
            @NonNull Context context,
            @NonNull RemovalListener listener) {
        if (removalInFlight) {
            return;
        }
        removalInFlight = true;
        lastErrorMessage = null;
        final Context appCtx = context.getApplicationContext();
        final PlayFeaturePaddleOcrInstaller inst = getInstaller(appCtx);

        AppExecutors.diskIo().execute(() -> {
            try {
                PlayFeatureOcrEngine.beginBundleRemovalAndReleaseAll(2000L);
                new PaddleOcrModelRepository(appCtx).deleteAllResources();
                inst.deferredUninstallFeature(new PlayFeaturePaddleOcrInstaller.UninstallCallback() {
                    @Override
                    public void onUninstallPending() {
                        removalInFlight = false;
                        PlayFeatureOcrEngine.endBundleRemoval();
                        postToMain(() -> listener.onResult(PaddleOcrBundleState.REMOVAL_PENDING));
                    }

                    @Override
                    public void onUninstalled() {
                        removalInFlight = false;
                        PlayFeatureOcrEngine.endBundleRemoval();
                        postToMain(() -> listener.onResult(PaddleOcrBundleState.NOT_INSTALLED));
                    }

                    @Override
                    public void onFailed(@NonNull String error) {
                        removalInFlight = false;
                        PlayFeatureOcrEngine.endBundleRemoval();
                        lastErrorMessage = error;
                        postToMain(() -> listener.onFailed(error));
                    }
                });
            } catch (RuntimeException e) {
                removalInFlight = false;
                PlayFeatureOcrEngine.endBundleRemoval();
                String msg = e.getMessage() != null ? e.getMessage() : "Failed to remove PaddleOCR bundle";
                lastErrorMessage = msg;
                postToMain(() -> listener.onFailed(msg));
            }
        });
    }

    @Override
    public void cancelPreparation() {
        PlayFeaturePaddleOcrInstaller inst = installer;
        if (inst != null) {
            inst.cancelInstall();
        }
        PaddleOcrModelRepository.cancelAllDownloads();
    }

    private void postToMain(@NonNull Runnable r) {
        Handler h = mainHandler;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            mainHandler = h;
        }
        h.post(r);
    }
}
