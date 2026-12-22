package com.harsh.pdfstudio.ocr;

import android.graphics.Bitmap;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Shared state across {@code OcrInputFragment} and {@code OcrOutputFragment}
 * inside {@code OcrActivity}.
 */
public class OcrViewModel extends ViewModel {

    @Nullable
    private Uri sourceUri;
    private boolean sourceIsPdf = true;
    private String sourceFileName = "";
    private long sourceFileSizeBytes = 0L;
    private int sourcePageCount = 1;

    private OcrEngineType engineType = OcrEngineType.ML_KIT;
    private String language = "English";
    private String outputFormat = "Searchable PDF";
    private String pageRange = "All Pages";
    private boolean enhanceContrast = true;
    private boolean binarizeScan = false;

    @Nullable
    private OcrResult lastResult;
    private final List<Bitmap> previewPages = new ArrayList<>();

    @Nullable
    public Uri getSourceUri() {
        return sourceUri;
    }

    public void setSource(
            @Nullable Uri uri,
            boolean isPdf,
            String fileName,
            long fileSizeBytes,
            int pageCount) {
        this.sourceUri = uri;
        this.sourceIsPdf = isPdf;
        this.sourceFileName = fileName != null ? fileName : "";
        this.sourceFileSizeBytes = Math.max(0L, fileSizeBytes);
        this.sourcePageCount = Math.max(1, pageCount);
    }

    public void clearSource() {
        this.sourceUri = null;
        this.sourceFileName = "";
        this.sourceFileSizeBytes = 0L;
        this.sourcePageCount = 1;
        setPreviewPages(null);
        this.lastResult = null;
    }

    public boolean isSourcePdf() {
        return sourceIsPdf;
    }

    public String getSourceFileName() {
        return sourceFileName;
    }

    public long getSourceFileSizeBytes() {
        return sourceFileSizeBytes;
    }

    public int getSourcePageCount() {
        return sourcePageCount;
    }

    public OcrEngineType getEngineType() {
        return engineType;
    }

    public void setEngineType(OcrEngineType engineType) {
        this.engineType = engineType != null ? engineType : OcrEngineType.ML_KIT;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language != null ? language : "English";
    }

    public String getOutputFormat() {
        return outputFormat;
    }

    public void setOutputFormat(String outputFormat) {
        this.outputFormat = outputFormat != null ? outputFormat : "Searchable PDF";
    }

    public String getPageRange() {
        return pageRange;
    }

    public void setPageRange(String pageRange) {
        this.pageRange = pageRange != null ? pageRange : "All Pages";
    }

    public boolean isEnhanceContrast() {
        return enhanceContrast;
    }

    public void setEnhanceContrast(boolean enhanceContrast) {
        this.enhanceContrast = enhanceContrast;
    }

    public boolean isBinarizeScan() {
        return binarizeScan;
    }

    public void setBinarizeScan(boolean binarizeScan) {
        this.binarizeScan = binarizeScan;
    }

    @Nullable
    public OcrResult getLastResult() {
        return lastResult;
    }

    public void setLastResult(@Nullable OcrResult lastResult) {
        this.lastResult = lastResult;
    }

    public List<Bitmap> getPreviewPages() {
        return Collections.unmodifiableList(previewPages);
    }

    public void setPreviewPages(@Nullable List<Bitmap> pages) {
        for (Bitmap bmp : previewPages) {
            if (bmp != null && !bmp.isRecycled() && (pages == null || !pages.contains(bmp))) {
                bmp.recycle();
            }
        }
        previewPages.clear();
        if (pages != null) {
            for (Bitmap bmp : pages) {
                if (bmp != null && !bmp.isRecycled()) {
                    previewPages.add(bmp);
                }
            }
        }
    }

    @Nullable
    public Bitmap getPreviewBitmap() {
        return previewPages.isEmpty() ? null : previewPages.get(0);
    }

    public void setPreviewBitmap(@Nullable Bitmap newBitmap) {
        if (newBitmap == null) {
            setPreviewPages(null);
        } else {
            setPreviewPages(Collections.singletonList(newBitmap));
        }
    }

    public OcrOptions buildOptions() {
        return new OcrOptions(
                engineType,
                language,
                outputFormat,
                pageRange,
                enhanceContrast,
                binarizeScan
        );
    }

    @Override
    protected void onCleared() {
        setPreviewBitmap(null);
        super.onCleared();
    }
}
