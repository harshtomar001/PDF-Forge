package com.harsh.pdfstudio.renderer;

import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Shared dimension-aware watermark fitting, rotation bounding-box, and
 * preview-to-PDF coordinate/scale math used by both {@code WatermarkOverlayController}
 * and {@code WatermarkRenderer}.
 */
public final class WatermarkLayoutMath {

    private WatermarkLayoutMath() {
    }

    public static final class SizeF {
        public final float width;
        public final float height;

        public SizeF(float width, float height) {
            this.width = Math.max(0f, width);
            this.height = Math.max(0f, height);
        }
    }

    /**
     * Computes the axis-aligned bounding box of a rectangle {@code (w, h)} rotated by {@code degrees}.
     */
    @NonNull
    public static SizeF rotatedBounds(float w, float h, float degrees) {
        if (w <= 0f || h <= 0f) {
            return new SizeF(0f, 0f);
        }
        double rad = Math.toRadians(degrees);
        double cos = Math.abs(Math.cos(rad));
        double sin = Math.abs(Math.sin(rad));
        float rotW = (float) (w * cos + h * sin);
        float rotH = (float) (w * sin + h * cos);
        return new SizeF(rotW, rotH);
    }

    /**
     * Returns a uniform scale factor <= 1.0f so that {@code (w, h)} rotated by {@code degrees}
     * fits completely within {@code (maxW, maxH)} without distorting aspect ratio.
     */
    public static float computeUniformFitScale(
            float w,
            float h,
            float maxW,
            float maxH,
            float degrees
    ) {
        if (w <= 0f || h <= 0f || maxW <= 0f || maxH <= 0f) {
            return 1f;
        }
        SizeF rot = rotatedBounds(w, h, degrees);
        if (rot.width <= 0f || rot.height <= 0f) {
            return 1f;
        }
        float scaleW = maxW / rot.width;
        float scaleH = maxH / rot.height;
        return Math.min(1f, Math.min(scaleW, scaleH));
    }

    /**
     * Fits an image of {@code (origW, origH)} at requested {@code desiredW} into {@code (availW, availH)}
     * while preserving aspect ratio and accounting for rotation.
     */
    @NonNull
    public static SizeF fitImageDimensions(
            float origW,
            float origH,
            float desiredW,
            float availW,
            float availH,
            float degrees
    ) {
        if (origW <= 0f || origH <= 0f || desiredW <= 0f) {
            return new SizeF(1f, 1f);
        }
        float aspect = origH / origW;
        float w = desiredW;
        float h = w * aspect;
        float fit = computeUniformFitScale(w, h, availW, availH, degrees);
        return new SizeF(Math.max(1f, w * fit), Math.max(1f, h * fit));
    }

    /**
     * Computes the actual drawn image rectangle for {@code fitCenter} inside an ImageView/container.
     */
    @NonNull
    public static RectF computeFitCenterBounds(
            int containerW,
            int containerH,
            int drawableW,
            int drawableH
    ) {
        if (containerW <= 0 || containerH <= 0) {
            return new RectF(0f, 0f, 0f, 0f);
        }
        if (drawableW <= 0 || drawableH <= 0) {
            return new RectF(0f, 0f, containerW, containerH);
        }
        float scale = Math.min(containerW / (float) drawableW, containerH / (float) drawableH);
        float drawnW = drawableW * scale;
        float drawnH = drawableH * scale;
        float left = (containerW - drawnW) / 2f;
        float top = (containerH - drawnH) / 2f;
        return new RectF(left, top, left + drawnW, top + drawnH);
    }

    @NonNull
    public static SizeF measureTextBounds(
            @Nullable String text,
            @NonNull TextPaint paint,
            float maxLineWidthPx
    ) {
        return measureTextBounds(text, paint, maxLineWidthPx, false);
    }

    /**
     * Measures text using {@link StaticLayout}. When {@code multiLine} is false, text is kept on a
     * single line without wrapping so {@link #fitTextSizePx} shrinks the font size to fit.
     */
    @NonNull
    public static SizeF measureTextBounds(
            @Nullable String text,
            @NonNull TextPaint paint,
            float maxLineWidthPx,
            boolean multiLine
    ) {
        if (text == null || text.isEmpty()) {
            return new SizeF(0f, 0f);
        }
        if (!multiLine) {
            String single = text.replaceAll("\\r?\\n", " ");
            float w = Math.max(1f, paint.measureText(single));
            int layoutWidth = Math.max(1, (int) Math.ceil(w));
            StaticLayout layout = StaticLayout.Builder
                    .obtain(single, 0, single.length(), paint, layoutWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setIncludePad(true)
                    .build();
            return new SizeF(w, Math.max(1f, layout.getHeight()));
        }
        String[] lines = text.split("\\r?\\n", -1);
        float maxW = 0f;
        for (String line : lines) {
            maxW = Math.max(maxW, paint.measureText(line));
        }
        int layoutWidth = Math.max(1, (int) Math.ceil(Math.min(maxW, Math.max(1f, maxLineWidthPx))));
        StaticLayout layout = StaticLayout.Builder
                .obtain(text, 0, text.length(), paint, layoutWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(true)
                .build();
        float actualW = 0f;
        for (int i = 0; i < layout.getLineCount(); i++) {
            actualW = Math.max(actualW, layout.getLineWidth(i));
        }
        return new SizeF(Math.max(1f, actualW), Math.max(1f, layout.getHeight()));
    }

    public static float fitTextSizePx(
            @Nullable String text,
            @NonNull TextPaint paint,
            float requestedSizePx,
            float minSizePx,
            float availW,
            float availH,
            float degrees
    ) {
        return fitTextSizePx(text, paint, requestedSizePx, minSizePx, availW, availH, degrees, false);
    }

    /**
     * Finds the largest text size in {@code [minSizePx, requestedSizePx]} whose rotated bounds fit
     * within {@code (availW, availH)}.
     */
    public static float fitTextSizePx(
            @Nullable String text,
            @NonNull TextPaint paint,
            float requestedSizePx,
            float minSizePx,
            float availW,
            float availH,
            float degrees,
            boolean multiLine
    ) {
        if (text == null || text.isEmpty() || availW <= 0f || availH <= 0f) {
            return Math.max(minSizePx, requestedSizePx);
        }
        float clampedMin = Math.max(1f, minSizePx);
        float high = Math.max(clampedMin, requestedSizePx);
        if (fitsTextAtSize(text, paint, high, availW, availH, degrees, multiLine)) {
            return high;
        }
        if (!fitsTextAtSize(text, paint, clampedMin, availW, availH, degrees, multiLine)) {
            return clampedMin;
        }
        float low = clampedMin;
        for (int i = 0; i < 14; i++) {
            float mid = (low + high) * 0.5f;
            if (fitsTextAtSize(text, paint, mid, availW, availH, degrees, multiLine)) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return low;
    }

    public static boolean fitsTextAtSize(
            @Nullable String text,
            @NonNull TextPaint paint,
            float sizePx,
            float availW,
            float availH,
            float degrees
    ) {
        return fitsTextAtSize(text, paint, sizePx, availW, availH, degrees, false);
    }

    public static boolean fitsTextAtSize(
            @Nullable String text,
            @NonNull TextPaint paint,
            float sizePx,
            float availW,
            float availH,
            float degrees,
            boolean multiLine
    ) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        if (availW <= 0f || availH <= 0f) {
            return false;
        }
        float prevSize = paint.getTextSize();
        paint.setTextSize(sizePx);
        try {
            SizeF measured = measureTextBounds(text, paint, Math.max(1f, availW), multiLine);
            SizeF rot = rotatedBounds(measured.width, measured.height, degrees);
            return rot.width <= availW + 0.5f && rot.height <= availH + 0.5f;
        } finally {
            paint.setTextSize(prevSize);
        }
    }

    /**
     * Clamps a watermark top-left position {@code (x, y)} so that its rotated bounding box
     * remains completely inside {@code [margin, pageW - margin] x [margin, pageH - margin]}.
     */
    @NonNull
    public static float[] clampPositionInsidePage(
            float x,
            float y,
            float watermarkW,
            float watermarkH,
            float pageW,
            float pageH,
            float margin,
            float degrees
    ) {
        SizeF rot = rotatedBounds(watermarkW, watermarkH, degrees);
        float extraW = (rot.width - watermarkW) * 0.5f;
        float extraH = (rot.height - watermarkH) * 0.5f;

        float minX = margin + extraW;
        float maxX = pageW - margin - watermarkW - extraW;
        float minY = margin + extraH;
        float maxY = pageH - margin - watermarkH - extraH;

        float clampedX = minX <= maxX ? Math.max(minX, Math.min(maxX, x)) : (pageW - watermarkW) * 0.5f;
        float clampedY = minY <= maxY ? Math.max(minY, Math.min(maxY, y)) : (pageH - watermarkH) * 0.5f;
        return new float[]{clampedX, clampedY};
    }

    /**
     * Converts preview text size (px) into PDF-page bitmap text size (px) using uniform
     * scale derived from the preview content rectangle and actual PDF page dimensions.
     */
    public static float previewTextPxToPdfPx(
            float previewTextSizePx,
            float previewContentW,
            float previewContentH,
            float pdfPageW,
            float pdfPageH
    ) {
        if (previewTextSizePx <= 0f || previewContentW <= 0f || previewContentH <= 0f
                || pdfPageW <= 0f || pdfPageH <= 0f) {
            return previewTextSizePx;
        }
        float uniformScale = Math.min(pdfPageW / previewContentW, pdfPageH / previewContentH);
        return Math.max(1f, previewTextSizePx * uniformScale);
    }
}
