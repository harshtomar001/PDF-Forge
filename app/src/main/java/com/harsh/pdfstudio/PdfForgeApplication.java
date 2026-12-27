package com.harsh.pdfstudio;

import android.app.Application;

import com.harsh.pdfstudio.processing.AppVisibilityTracker;
import com.harsh.pdfstudio.processing.PdfNotificationHelper;

public class PdfForgeApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        AppVisibilityTracker.register(this);
        PdfNotificationHelper.ensureChannels(this);
    }
}
