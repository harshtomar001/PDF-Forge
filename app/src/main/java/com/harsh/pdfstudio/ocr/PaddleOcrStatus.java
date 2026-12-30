package com.harsh.pdfstudio.ocr;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Immutable status snapshot describing whether PaddleOCR is ready for inference
 * or requires installation/model download.
 */
public final class PaddleOcrStatus {

    @NonNull
    private final PaddleOcrAvailability availability;
    @Nullable
    private final String message;

    public PaddleOcrStatus(@NonNull PaddleOcrAvailability availability, @Nullable String message) {
        this.availability = availability;
        this.message = message;
    }

    @NonNull
    public static PaddleOcrStatus of(@NonNull PaddleOcrAvailability availability) {
        return new PaddleOcrStatus(availability, null);
    }

    @NonNull
    public static PaddleOcrStatus of(@NonNull PaddleOcrAvailability availability, @Nullable String message) {
        return new PaddleOcrStatus(availability, message);
    }

    @NonNull
    public PaddleOcrAvailability getAvailability() {
        return availability;
    }

    @Nullable
    public String getMessage() {
        return message;
    }

    public boolean isReady() {
        return availability == PaddleOcrAvailability.READY;
    }

    public boolean requiresSetup() {
        return availability == PaddleOcrAvailability.NOT_INSTALLED
                || availability == PaddleOcrAvailability.INSTALL_AVAILABLE
                || availability == PaddleOcrAvailability.INSTALLED
                || availability == PaddleOcrAvailability.MODEL_DOWNLOAD_REQUIRED;
    }
}
