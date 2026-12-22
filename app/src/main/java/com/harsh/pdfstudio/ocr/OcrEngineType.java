package com.harsh.pdfstudio.ocr;

/**
 * Available OCR recognition engines.
 */
public enum OcrEngineType {
    ML_KIT("Standard OCR (ML Kit)"),
    PADDLE_OCR("Advanced OCR (PaddleOCR)");

    private final String displayName;

    OcrEngineType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
