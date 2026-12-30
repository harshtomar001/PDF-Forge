package com.harsh.pdfstudio.paddleocr.feature;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.ocr.PlayFeatureOcrEntryPoint;

import java.io.IOException;

/**
 * Reflective entry point instantiated by {@code PlayFeaturePaddleOcrInstaller}
 * after Google Play installs the {@code paddleocr_feature} split.
 */
public final class FeaturePaddleOcrEntryPointImpl implements PlayFeatureOcrEntryPoint {

    private final FeaturePaddleOcrEngine engine = new FeaturePaddleOcrEngine();

    @Override
    public boolean isModelBundleReady(@NonNull Context context, @Nullable String language) {
        return new FeaturePaddleOcrManager(context).isModelBundleReady(language);
    }

    @Override
    public void prepareModelsBlocking(
            @NonNull Context context,
            @Nullable String language,
            @Nullable ModelProgressListener listener) throws IOException {
        new FeaturePaddleOcrManager(context).downloadModelsBlocking(language, listener);
    }

    @NonNull
    @Override
    public String recognizePage(
            @NonNull Context context,
            @NonNull Bitmap bitmap,
            @Nullable String language,
            boolean enhanceContrast,
            boolean binarizeScan) throws IOException {
        return engine.recognizePage(context, bitmap, language, enhanceContrast, binarizeScan);
    }

    @Override
    public void close() {
        engine.close();
    }
}
