package com.harsh.pdfstudio.utils;

import android.content.Context;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;

/**
 * Centralized, thread-safe PDFBox Android initialization helper.
 * Always initializes with the Application context to avoid Activity/Fragment leaks
 * and guarantees safe initialization across process recreation and WorkManager workers.
 */
public final class PdfBoxInitializer {

    private static final Object INIT_LOCK = new Object();

    private PdfBoxInitializer() {
    }

    public static void ensureInitialized(Context context) {
        if (context == null) {
            return;
        }
        if (PDFBoxResourceLoader.isReady()) {
            return;
        }
        synchronized (INIT_LOCK) {
            if (!PDFBoxResourceLoader.isReady()) {
                Context appCtx = context.getApplicationContext();
                PDFBoxResourceLoader.init(appCtx != null ? appCtx : context);
            }
        }
    }
}
