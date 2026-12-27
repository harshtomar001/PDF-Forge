package com.harsh.pdfstudio.processing;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tracks whether any Activity in the application process is currently started (visible).
 * Used to suppress redundant completion/failure notifications while the user is actively
 * viewing the app, without interfering with required foreground-service notifications.
 */
public final class AppVisibilityTracker implements Application.ActivityLifecycleCallbacks {

    private static final AppVisibilityTracker INSTANCE = new AppVisibilityTracker();
    private static final AtomicInteger STARTED_ACTIVITIES = new AtomicInteger(0);
    private static volatile boolean initialized = false;
    @Nullable
    private static volatile Boolean foregroundOverrideForTest = null;

    private AppVisibilityTracker() {
    }

    public static void register(@NonNull Application application) {
        if (!initialized) {
            synchronized (AppVisibilityTracker.class) {
                if (!initialized) {
                    application.registerActivityLifecycleCallbacks(INSTANCE);
                    initialized = true;
                }
            }
        }
    }

    /**
     * Returns {@code true} if an Activity is currently started/visible in this process.
     * Defaults to {@code false} if the process was started purely in the background (e.g. WorkManager)
     * with no visible UI.
     */
    public static boolean isAppInForeground() {
        Boolean override = foregroundOverrideForTest;
        if (override != null) {
            return override;
        }
        return STARTED_ACTIVITIES.get() > 0;
    }

    @VisibleForTesting
    public static void setForegroundOverrideForTest(@Nullable Boolean isForeground) {
        foregroundOverrideForTest = isForeground;
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
        STARTED_ACTIVITIES.incrementAndGet();
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
        STARTED_ACTIVITIES.updateAndGet(current -> Math.max(0, current - 1));
    }

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
    }
}
