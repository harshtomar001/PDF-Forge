package com.harsh.pdfstudio.ocr;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;

/**
 * Abstraction boundary between the OCR UI layer and concrete OCR engine implementations.
 * Allows switching between locally bundled and companion-backed PaddleOCR engines
 * without changing UI callers.
 */
public interface OcrEngineProvider {

    interface PreparationListener {
        void onProgress(int percent);

        void onReady();

        void onFailed(@NonNull String error);
    }

    interface StatusCallback {
        void onStatus(@NonNull PaddleOcrStatus status);
    }

    @NonNull
    OcrEngine createEngine(@NonNull Context context, @NonNull OcrEngineType engineType) throws IOException;

    @NonNull
    PaddleOcrStatus getPaddleOcrStatus(@NonNull Context context, @Nullable String language);

    default void refreshPaddleOcrStatusAsync(
            @NonNull Context context,
            @Nullable String language,
            @NonNull StatusCallback callback) {
        callback.onStatus(getPaddleOcrStatus(context, language));
    }

    boolean isEngineReady(
            @NonNull Context context,
            @NonNull OcrEngineType engineType,
            @Nullable String language);

    void preparePaddleOcr(
            @NonNull Context context,
            @Nullable String language,
            @NonNull PreparationListener listener);

    default void cancelPreparation() {
    }
}
