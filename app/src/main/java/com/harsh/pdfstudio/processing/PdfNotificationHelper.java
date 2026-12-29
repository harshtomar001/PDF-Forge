package com.harsh.pdfstudio.processing;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.work.ForegroundInfo;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.managers.SettingsManager;
import com.harsh.pdfstudio.ui.MainActivity;

/**
 * Centralized notification channel, ForegroundInfo, progress throttling,
 * terminal notification, and non-exported cancellation PendingIntent builder.
 */
public final class PdfNotificationHelper {

    public static final String CHANNEL_PROGRESS = "pdf_forge_processing_progress";
    public static final String CHANNEL_RESULTS = "pdf_forge_processing_results";
    public static final String CHANNEL_RESULTS_SILENT = "pdf_forge_processing_results_silent";
    public static final String ACTION_CANCEL_JOB = "com.harsh.pdfstudio.processing.ACTION_CANCEL_JOB";
    private static final int NOTIFICATION_ID_BASE = 10000;
    private static final long PROGRESS_THROTTLE_MS = 400L;
    private static final int PROGRESS_MIN_DELTA = 5;

    private PdfNotificationHelper() {
    }

    public static void ensureChannels(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        if (nm.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            NotificationChannel progressChannel = new NotificationChannel(
                    CHANNEL_PROGRESS,
                    "PDF Processing Progress",
                    NotificationManager.IMPORTANCE_LOW
            );
            progressChannel.setDescription("Shows ongoing background PDF processing progress");
            progressChannel.setShowBadge(false);
            nm.createNotificationChannel(progressChannel);
        }
        if (nm.getNotificationChannel(CHANNEL_RESULTS) == null) {
            NotificationChannel resultChannel = new NotificationChannel(
                    CHANNEL_RESULTS,
                    "PDF Processing Results",
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            resultChannel.setDescription("Notifies when background PDF jobs complete or fail");
            nm.createNotificationChannel(resultChannel);
        }
        if (nm.getNotificationChannel(CHANNEL_RESULTS_SILENT) == null) {
            NotificationChannel silentResultChannel = new NotificationChannel(
                    CHANNEL_RESULTS_SILENT,
                    "PDF Processing Results (Silent)",
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            silentResultChannel.setDescription("Notifies silently when background PDF jobs complete or fail");
            silentResultChannel.setSound(null, null);
            silentResultChannel.enableVibration(false);
            nm.createNotificationChannel(silentResultChannel);
        }
    }

    public static int progressNotificationId(int notificationBaseId) {
        return notificationBaseId >= NOTIFICATION_ID_BASE ? notificationBaseId : NOTIFICATION_ID_BASE;
    }

    public static int terminalNotificationId(int notificationBaseId) {
        return progressNotificationId(notificationBaseId) + 1;
    }

    public static int pendingIntentRequestCode(int notificationBaseId) {
        return 100000 + progressNotificationId(notificationBaseId);
    }

    public static boolean canPostNotifications(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean shouldDispatchProgressUpdate(
            int lastDispatchedPercent,
            int newPercent,
            long lastDispatchedMs,
            long nowMs
    ) {
        if (newPercent < lastDispatchedPercent) {
            return false;
        }
        if (newPercent == 100 && lastDispatchedPercent < 100) {
            return true;
        }
        if (newPercent - lastDispatchedPercent >= PROGRESS_MIN_DELTA) {
            return true;
        }
        return (nowMs - lastDispatchedMs) >= PROGRESS_THROTTLE_MS && newPercent > lastDispatchedPercent;
    }

    @NonNull
    public static String getOperationTitle(@Nullable String operationType) {
        if (operationType == null) return "Processing PDF";
        switch (operationType) {
            case PdfProcessingContract.OP_MERGE:
                return "Merging PDFs";
            case PdfProcessingContract.OP_COMPRESS:
                return "Compressing PDF";
            case PdfProcessingContract.OP_ROTATE:
                return "Rotating PDF";
            case PdfProcessingContract.OP_REVERSE:
                return "Reversing PDF";
            case PdfProcessingContract.OP_SPLIT:
                return "Splitting PDF";
            case PdfProcessingContract.OP_EXTRACT_IMAGES:
                return "Extracting Images";
            case PdfProcessingContract.OP_IMAGE_TO_PDF:
                return "Creating PDF";
            case PdfProcessingContract.OP_DOCX_TO_PDF:
                return "Converting DOCX to PDF";
            case PdfProcessingContract.OP_PPTX_TO_PDF:
                return "Converting PPTX to PDF";
            default:
                return "Processing PDF";
        }
    }

    @NonNull
    public static PendingIntent createCancelPendingIntent(
            @NonNull Context context,
            @NonNull String jobId,
            int notificationBaseId
    ) {
        Intent cancelIntent = new Intent(context, PdfCancelJobReceiver.class);
        cancelIntent.setAction(ACTION_CANCEL_JOB);
        cancelIntent.setPackage(context.getPackageName());
        cancelIntent.setData(Uri.parse("pdfstudio://cancel/" + jobId));
        cancelIntent.putExtra(PdfProcessingContract.KEY_JOB_ID, jobId);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(
                context,
                pendingIntentRequestCode(notificationBaseId),
                cancelIntent,
                flags
        );
    }

    @NonNull
    public static PendingIntent createOpenAppPendingIntent(
            @NonNull Context context,
            @NonNull String jobId,
            int notificationBaseId
    ) {
        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setPackage(context.getPackageName());
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        openIntent.setData(Uri.parse("pdfstudio://open/" + jobId));
        openIntent.putExtra(PdfProcessingContract.KEY_JOB_ID, jobId);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(
                context,
                pendingIntentRequestCode(notificationBaseId) + 1,
                openIntent,
                flags
        );
    }

    @NonNull
    public static Notification buildProgressNotification(
            @NonNull Context context,
            @NonNull String jobId,
            int notificationBaseId,
            @Nullable String operationType,
            int progress,
            int pagesDone,
            int totalPages,
            boolean indeterminate
    ) {
        ensureChannels(context);
        String title = "PDF Forge — " + getOperationTitle(operationType);
        String content;
        if (indeterminate || totalPages <= 0) {
            content = "Preparing document...";
        } else {
            content = progress + "% • " + pagesDone + " / " + totalPages + " pages";
        }

        return new NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_pdf_file_badge)
                .setContentTitle(title)
                .setContentText(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setProgress(100, Math.max(0, Math.min(100, progress)), indeterminate)
                .setContentIntent(createOpenAppPendingIntent(context, jobId, notificationBaseId))
                .addAction(0, "Cancel", createCancelPendingIntent(context, jobId, notificationBaseId))
                .build();
    }

    @NonNull
    public static ForegroundInfo createForegroundInfo(
            @NonNull Context context,
            @NonNull String jobId,
            int notificationBaseId,
            @Nullable String operationType,
            int progress,
            int pagesDone,
            int totalPages,
            boolean indeterminate
    ) {
        Notification notification = buildProgressNotification(
                context, jobId, notificationBaseId, operationType, progress, pagesDone, totalPages, indeterminate
        );
        int id = progressNotificationId(notificationBaseId);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return new ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        }
        return new ForegroundInfo(id, notification);
    }

    public static void updateProgressNotification(
            @NonNull Context context,
            @NonNull String jobId,
            int notificationBaseId,
            @Nullable String operationType,
            int progress,
            int pagesDone,
            int totalPages
    ) {
        if (!canPostNotifications(context)) {
            return;
        }
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            Notification notification = buildProgressNotification(
                    context, jobId, notificationBaseId, operationType, progress, pagesDone, totalPages, false
            );
            nm.notify(progressNotificationId(notificationBaseId), notification);
        } catch (SecurityException ignored) {
        }
    }

    public static void showCompletedNotification(
            @NonNull Context context,
            @NonNull String jobId,
            int notificationBaseId,
            @Nullable String operationType
    ) {
        cancelProgressNotification(context, notificationBaseId);
        SettingsManager settings = new SettingsManager(context);
        if (!settings.isPdfCompletionNotificationEnabled()) {
            return;
        }
        if (AppVisibilityTracker.isAppInForeground() || !canPostNotifications(context)) {
            return;
        }
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        ensureChannels(context);
        boolean playSound = settings.isNotificationSoundEnabled();
        String channelId = playSound ? CHANNEL_RESULTS : CHANNEL_RESULTS_SILENT;
        try {
            String title = PdfProcessingContract.OP_MERGE.equals(operationType)
                    ? "PDF Merge Completed"
                    : getOperationTitle(operationType) + " Completed";
            String body = PdfProcessingContract.OP_MERGE.equals(operationType)
                    ? "Your merged PDF is ready. Tap to view the result."
                    : "Your PDF is ready. Tap to view the result.";
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_pdf_file_badge)
                    .setContentTitle("PDF Forge — " + title)
                    .setContentText(body)
                    .setAutoCancel(true)
                    .setSilent(!playSound)
                    .setContentIntent(createOpenAppPendingIntent(context, jobId, notificationBaseId));
            nm.notify(terminalNotificationId(notificationBaseId), builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void showFailedNotification(
            @NonNull Context context,
            @NonNull String jobId,
            int notificationBaseId,
            @Nullable String operationType,
            @Nullable String safeErrorMessage
    ) {
        cancelProgressNotification(context, notificationBaseId);
        SettingsManager settings = new SettingsManager(context);
        if (!settings.isErrorNotificationEnabled()) {
            return;
        }
        if (AppVisibilityTracker.isAppInForeground() || !canPostNotifications(context)) {
            return;
        }
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        ensureChannels(context);
        boolean playSound = settings.isNotificationSoundEnabled();
        String channelId = playSound ? CHANNEL_RESULTS : CHANNEL_RESULTS_SILENT;
        try {
            String msg = (safeErrorMessage != null && !safeErrorMessage.trim().isEmpty())
                    ? safeErrorMessage
                    : "PDF processing failed.";
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_pdf_file_badge)
                    .setContentTitle("PDF Forge — " + getOperationTitle(operationType) + " failed")
                    .setContentText(msg)
                    .setAutoCancel(true)
                    .setSilent(!playSound)
                    .setContentIntent(createOpenAppPendingIntent(context, jobId, notificationBaseId));
            nm.notify(terminalNotificationId(notificationBaseId), builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void cancelProgressNotification(@NonNull Context context, int notificationBaseId) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(progressNotificationId(notificationBaseId));
        }
    }

    @VisibleForTesting
    public static int getThrottleMinDelta() {
        return PROGRESS_MIN_DELTA;
    }
}
