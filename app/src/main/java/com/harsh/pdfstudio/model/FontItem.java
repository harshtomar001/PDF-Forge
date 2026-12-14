package com.harsh.pdfstudio.model;

import android.graphics.Typeface;

public class FontItem {

    private final String fontName;
    private Typeface typeface;
    private boolean downloaded;
    private boolean downloading;

    public FontItem(String fontName, Typeface typeface) {
        this(fontName, typeface, true);
    }

    public FontItem(String fontName, Typeface typeface, boolean downloaded) {
        this.fontName = fontName;
        this.typeface = typeface;
        this.downloaded = downloaded;
        this.downloading = false;
    }

    public String getFontName() {
        return fontName;
    }

    public Typeface getTypeface() {
        return typeface;
    }

    public void setTypeface(Typeface typeface) {
        this.typeface = typeface;
    }

    public boolean isDownloaded() {
        return downloaded;
    }

    public void setDownloaded(boolean downloaded) {
        this.downloaded = downloaded;
    }

    public boolean isDownloading() {
        return downloading;
    }

    public void setDownloading(boolean downloading) {
        this.downloading = downloading;
    }
}
