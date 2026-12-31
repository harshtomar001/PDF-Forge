package com.harsh.pdfstudio.ocr;

import android.app.Activity;
import android.content.Context;
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.play.core.splitcompat.SplitCompat;
import com.google.android.play.core.splitinstall.SplitInstallException;
import com.google.android.play.core.splitinstall.SplitInstallHelper;
import com.google.android.play.core.splitinstall.SplitInstallManager;
import com.google.android.play.core.splitinstall.SplitInstallManagerFactory;
import com.google.android.play.core.splitinstall.SplitInstallRequest;
import com.google.android.play.core.splitinstall.SplitInstallSessionState;
import com.google.android.play.core.splitinstall.SplitInstallStateUpdatedListener;
import com.google.android.play.core.splitinstall.model.SplitInstallSessionStatus;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Play Feature Delivery controller for the on-demand {@code paddleocr_feature} dynamic module.
 * Handles SplitInstallManager lifecycle, SplitCompat activation, native library loading,
 * cancellation, retry, and reflective instantiation of {@link PlayFeatureOcrEntryPoint}.
 */
public final class PlayFeaturePaddleOcrInstaller {

    public static final String FEATURE_MODULE_NAME = "paddleocr_feature";
    private static final String PREFS_NAME = "paddleocr_feature_prefs";
    private static final String KEY_UNINSTALL_PENDING = "feature_uninstall_pending";
    private static final String ENTRY_POINT_CLASS =
            "com.harsh.pdfstudio.paddleocr.feature.FeaturePaddleOcrEntryPointImpl";

    public interface InstallCallback {
        void onProgress(int percent, int sessionStatus);

        void onRequiresUserConfirmation(@NonNull SplitInstallSessionState state)
                throws IntentSender.SendIntentException;

        void onInstalled();

        void onCanceled();

        void onFailed(int errorCode, @NonNull String message);
    }

    public interface UninstallCallback {
        void onUninstallPending();

        void onUninstalled();

        void onFailed(@NonNull String message);
    }

    private final SplitInstallManager splitInstallManager;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean installInFlight = new AtomicBoolean(false);
    private final AtomicBoolean uninstallInFlight = new AtomicBoolean(false);
    private volatile int activeSessionId = 0;
    @Nullable
    private SplitInstallStateUpdatedListener activeListener;

    public PlayFeaturePaddleOcrInstaller(@NonNull Context context) {
        Context appCtx = context.getApplicationContext();
        this.splitInstallManager = SplitInstallManagerFactory.create(appCtx);
        this.prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public boolean isFeatureInstalled() {
        boolean installed = splitInstallManager.getInstalledModules().contains(FEATURE_MODULE_NAME);
        if (!installed && prefs.getBoolean(KEY_UNINSTALL_PENDING, false)) {
            prefs.edit().putBoolean(KEY_UNINSTALL_PENDING, false).apply();
        }
        return installed;
    }

    public boolean isFeatureEffectivelyInstalled() {
        return isFeatureInstalled() && !prefs.getBoolean(KEY_UNINSTALL_PENDING, false);
    }

    public boolean isUninstallPending() {
        return isFeatureInstalled() && prefs.getBoolean(KEY_UNINSTALL_PENDING, false);
    }

    public void clearUninstallPending() {
        prefs.edit().putBoolean(KEY_UNINSTALL_PENDING, false).apply();
    }

    public boolean isInstallInFlight() {
        return installInFlight.get();
    }

    public long getInstalledFeatureSizeBytes(@NonNull Context context) {
        if (!isFeatureInstalled()) {
            return 0L;
        }
        String[] splitDirs = context.getApplicationInfo().splitSourceDirs;
        if (splitDirs == null) {
            return 0L;
        }
        long sum = 0L;
        for (String path : splitDirs) {
            if (path != null && path.contains(FEATURE_MODULE_NAME)) {
                File f = new File(path);
                if (f.exists() && f.isFile()) {
                    sum += f.length();
                }
            }
        }
        return sum;
    }

    public void deferredUninstallFeature() {
        deferredUninstallFeature(null);
    }

    public void deferredUninstallFeature(@Nullable UninstallCallback callback) {
        if (!isFeatureInstalled()) {
            prefs.edit().putBoolean(KEY_UNINSTALL_PENDING, false).apply();
            if (callback != null) {
                mainHandler.post(callback::onUninstalled);
            }
            return;
        }
        if (!uninstallInFlight.compareAndSet(false, true)) {
            if (callback != null) {
                mainHandler.post(callback::onUninstallPending);
            }
            return;
        }
        prefs.edit().putBoolean(KEY_UNINSTALL_PENDING, true).apply();
        splitInstallManager.deferredUninstall(Collections.singletonList(FEATURE_MODULE_NAME))
                .addOnSuccessListener(unused -> {
                    uninstallInFlight.set(false);
                    if (!isFeatureInstalled()) {
                        prefs.edit().putBoolean(KEY_UNINSTALL_PENDING, false).apply();
                        if (callback != null) {
                            mainHandler.post(callback::onUninstalled);
                        }
                    } else {
                        prefs.edit().putBoolean(KEY_UNINSTALL_PENDING, true).apply();
                        if (callback != null) {
                            mainHandler.post(callback::onUninstallPending);
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    uninstallInFlight.set(false);
                    prefs.edit().putBoolean(KEY_UNINSTALL_PENDING, false).apply();
                    String msg = e.getMessage() != null
                            ? e.getMessage()
                            : "Play Feature uninstall request failed";
                    if (callback != null) {
                        mainHandler.post(() -> callback.onFailed(msg));
                    }
                });
    }

    public void requestInstall(
            @NonNull Context context,
            @NonNull InstallCallback callback) {
        prefs.edit().putBoolean(KEY_UNINSTALL_PENDING, false).apply();
        if (isFeatureInstalled()) {
            SplitCompat.install(context.getApplicationContext());
            mainHandler.post(callback::onInstalled);
            return;
        }
        if (!installInFlight.compareAndSet(false, true)) {
            return;
        }

        final Context appCtx = context.getApplicationContext();
        final SplitInstallStateUpdatedListener listener = state -> {
            if (state.sessionId() != activeSessionId && activeSessionId != 0) {
                return;
            }
            int status = state.status();
            long total = state.totalBytesToDownload();
            int pct = total > 0
                    ? (int) Math.min(100L, (100L * state.bytesDownloaded()) / total)
                    : 0;

            switch (status) {
                case SplitInstallSessionStatus.PENDING:
                case SplitInstallSessionStatus.DOWNLOADING:
                case SplitInstallSessionStatus.INSTALLING:
                    callback.onProgress(pct, status);
                    break;
                case SplitInstallSessionStatus.REQUIRES_USER_CONFIRMATION:
                    try {
                        callback.onRequiresUserConfirmation(state);
                    } catch (IntentSender.SendIntentException e) {
                        cleanupListener();
                        callback.onFailed(-1, "Confirmation launch failed: " + e.getMessage());
                    }
                    break;
                case SplitInstallSessionStatus.INSTALLED:
                    SplitCompat.install(appCtx);
                    if (context instanceof Activity) {
                        SplitCompat.installActivity(context);
                    }
                    cleanupListener();
                    callback.onInstalled();
                    break;
                case SplitInstallSessionStatus.CANCELED:
                    cleanupListener();
                    callback.onCanceled();
                    break;
                case SplitInstallSessionStatus.FAILED:
                    int errCode = state.errorCode();
                    cleanupListener();
                    callback.onFailed(errCode, "Play Feature install failed (code=" + errCode + ")");
                    break;
                default:
                    break;
            }
        };

        activeListener = listener;
        splitInstallManager.registerListener(listener);

        SplitInstallRequest request = SplitInstallRequest.newBuilder()
                .addModule(FEATURE_MODULE_NAME)
                .build();

        splitInstallManager.startInstall(request)
                .addOnSuccessListener(sessionId -> activeSessionId = sessionId)
                .addOnFailureListener(e -> {
                    cleanupListener();
                    int code = e instanceof SplitInstallException
                            ? ((SplitInstallException) e).getErrorCode()
                            : -1;
                    String msg = e.getMessage() != null ? e.getMessage() : "SplitInstall start failed";
                    callback.onFailed(code, msg);
                });
    }

    public void cancelInstall() {
        int id = activeSessionId;
        if (id != 0) {
            splitInstallManager.cancelInstall(id);
        }
    }

    @NonNull
    public PlayFeatureOcrEntryPoint loadFeatureEntryPoint(@NonNull Context context) throws IOException {
        if (!isFeatureInstalled()) {
            throw new IOException("PaddleOCR dynamic feature is not installed");
        }
        Context appCtx = context.getApplicationContext();
        SplitCompat.install(appCtx);
        try {
            SplitInstallHelper.loadLibrary(appCtx, "onnxruntime");
            SplitInstallHelper.loadLibrary(appCtx, "onnxruntime4j_jni");
        } catch (UnsatisfiedLinkError e) {
            throw new IOException("Failed to load ONNX Runtime native libraries from feature", e);
        }
        try {
            Class<?> cls = Class.forName(ENTRY_POINT_CLASS);
            return (PlayFeatureOcrEntryPoint) cls.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IOException("Failed to instantiate PaddleOCR feature entry point", e);
        }
    }

    public void release() {
        cleanupListener();
    }

    private void cleanupListener() {
        SplitInstallStateUpdatedListener listener = activeListener;
        activeListener = null;
        activeSessionId = 0;
        installInFlight.set(false);
        if (listener != null) {
            splitInstallManager.unregisterListener(listener);
        }
    }
}
