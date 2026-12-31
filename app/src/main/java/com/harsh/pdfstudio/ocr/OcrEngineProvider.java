package com.harsh.pdfstudio.ocr;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;

/**
 * Abstraction boundary between the OCR UI layer and the bundled ML Kit OCR engine.
 */
public interface OcrEngineProvider {

    @NonNull
    OcrEngine createEngine(@NonNull Context context, @NonNull OcrEngineType engineType) throws IOException;

    boolean isEngineReady(
            @NonNull Context context,
            @NonNull OcrEngineType engineType,
            @Nullable String language);
}
