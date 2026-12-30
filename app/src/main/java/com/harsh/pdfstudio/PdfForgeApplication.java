package com.harsh.pdfstudio;

import android.app.Application;
import android.content.Context;

import com.google.android.play.core.splitcompat.SplitCompat;
import com.harsh.pdfstudio.processing.AppVisibilityTracker;
import com.harsh.pdfstudio.processing.PdfNotificationHelper;
import com.harsh.pdfstudio.utils.PdfBoxInitializer;

public class PdfForgeApplication extends Application {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        SplitCompat.install(this);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        PdfBoxInitializer.ensureInitialized(this);
        AppVisibilityTracker.register(this);
        PdfNotificationHelper.ensureChannels(this);
        com.harsh.pdfstudio.utils.AppExecutors.diskIo().execute(() ->
                com.harsh.pdfstudio.processing.JobStorageLifecycleManager.cleanupAbandonedFiles(
                        this,
                        com.harsh.pdfstudio.data.repository.ProcessingJobRepository.getInstance(this),
                        com.harsh.pdfstudio.processing.JobStorageLifecycleManager.DEFAULT_ORPHAN_AGE_MS
                )
        );
    }
}
