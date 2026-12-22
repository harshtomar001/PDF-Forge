package com.harsh.pdfstudio.ocr;

/**
 * Output payload produced by an {@link OcrEngine} run.
 */
public final class OcrResult {

    private final String text;
    private final int pagesProcessed;
    private final OcrEngineType engineUsed;

    public OcrResult(String text, int pagesProcessed, OcrEngineType engineUsed) {
        this.text = text != null ? text : "";
        this.pagesProcessed = Math.max(1, pagesProcessed);
        this.engineUsed = engineUsed != null ? engineUsed : OcrEngineType.ML_KIT;
    }

    public String getText() {
        return text;
    }

    public int getPagesProcessed() {
        return pagesProcessed;
    }

    public OcrEngineType getEngineUsed() {
        return engineUsed;
    }

    public int getWordCount() {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return 0;
        return trimmed.split("\\s+").length;
    }
}
