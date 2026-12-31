package com.harsh.pdfstudio.ocr;

public enum OcrEngineType {
    ML_KIT("Standard OCR (ML Kit)");

    private final String displayName;

    OcrEngineType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
