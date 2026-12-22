package com.harsh.pdfstudio.ocr;

/**
 * Immutable configuration for a single OCR run.
 */
public final class OcrOptions {

    private final OcrEngineType engineType;
    private final String language;
    private final String outputFormat;
    private final String pageRange;
    private final boolean enhanceContrast;
    private final boolean binarizeScan;

    public OcrOptions(
            OcrEngineType engineType,
            String language,
            String outputFormat,
            String pageRange,
            boolean enhanceContrast,
            boolean binarizeScan) {
        this.engineType = engineType != null ? engineType : OcrEngineType.ML_KIT;
        this.language = language != null ? language : "English";
        this.outputFormat = outputFormat != null ? outputFormat : "Searchable PDF";
        this.pageRange = pageRange != null ? pageRange : "All Pages";
        this.enhanceContrast = enhanceContrast;
        this.binarizeScan = binarizeScan;
    }

    public OcrEngineType getEngineType() {
        return engineType;
    }

    public String getLanguage() {
        return language;
    }

    public String getOutputFormat() {
        return outputFormat;
    }

    public String getPageRange() {
        return pageRange;
    }

    public boolean isEnhanceContrast() {
        return enhanceContrast;
    }

    public boolean isBinarizeScan() {
        return binarizeScan;
    }
}
