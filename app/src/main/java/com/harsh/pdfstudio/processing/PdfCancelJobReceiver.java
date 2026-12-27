package com.harsh.pdfstudio.processing;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.harsh.pdfstudio.utils.AppExecutors;

/**
 * Non-exported BroadcastReceiver handling notification Cancel action clicks.
 * Routes cancellation through {@link PdfProcessingManager#cancelJob(String)} so
 * Room status, WorkManager execution, and staging cleanup stay synchronized.
 */
public class PdfCancelJobReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        if (!PdfNotificationHelper.ACTION_CANCEL_JOB.equals(intent.getAction())) {
            return;
        }
        String jobId = intent.getStringExtra(PdfProcessingContract.KEY_JOB_ID);
        if (jobId == null || jobId.trim().isEmpty()) {
            return;
        }

        final Context appContext = context.getApplicationContext();
        final PendingResult pendingResult = goAsync();
        AppExecutors.diskIo().execute(() -> {
            try {
                PdfProcessingManager.getInstance(appContext).cancelJob(jobId);
            } finally {
                pendingResult.finish();
            }
        });
    }
}
