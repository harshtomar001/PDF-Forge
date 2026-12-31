package com.harsh.pdfstudio.ocr;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

/**
 * Registry/locator for the active {@link OcrEngineProvider}.
 */
public final class OcrEngineProviders {

    @Nullable
    private static volatile OcrEngineProvider defaultProvider;
    @Nullable
    private static volatile OcrEngineProvider overrideProvider;

    private OcrEngineProviders() {
    }

    @NonNull
    public static OcrEngineProvider getDefault() {
        OcrEngineProvider override = overrideProvider;
        if (override != null) {
            return override;
        }
        OcrEngineProvider def = defaultProvider;
        if (def == null) {
            def = new OcrEngineProvider() {
                @NonNull
                @Override
                public OcrEngine createEngine(@NonNull Context context, @NonNull OcrEngineType engineType) {
                    return new MlKitOcrEngine();
                }

                @Override
                public boolean isEngineReady(
                        @NonNull Context context,
                        @NonNull OcrEngineType engineType,
                        @Nullable String language) {
                    return true;
                }
            };
            defaultProvider = def;
        }
        return def;
    }

    @VisibleForTesting
    public static void setOverride(@Nullable OcrEngineProvider provider) {
        overrideProvider = provider;
    }

    @VisibleForTesting
    public static void reset() {
        overrideProvider = null;
    }
}
