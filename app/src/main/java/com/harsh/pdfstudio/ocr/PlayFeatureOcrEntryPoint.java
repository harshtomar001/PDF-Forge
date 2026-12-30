package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.Closeable;
import java.io.IOException;

/**
 * Contract implemented inside the optional {@code :paddleocr-feature} dynamic feature module
 * and invoked reflectively by the base application once Play Feature Delivery installs the split.
 */
public interface PlayFeatureOcrEntryPoint extends Closeable {

    interface ModelProgressListener {
        void onProgress(int percent);
    }

    boolean isModelBundleReady(@NonNull Context context, @Nullable String language);

    void prepareModelsBlocking(
            @NonNull Context context,
            @Nullable String language,
            @Nullable ModelProgressListener listener) throws IOException;

    @NonNull
    String recognizePage(
            @NonNull Context context,
            @NonNull Bitmap bitmap,
            @Nullable String language,
            boolean enhanceContrast,
            boolean binarizeScan) throws IOException;

    @Override
    void close();
}
