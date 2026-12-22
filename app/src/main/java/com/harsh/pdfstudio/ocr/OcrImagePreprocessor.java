package com.harsh.pdfstudio.ocr;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;

/**
 * On-device image preprocessing pipeline for OCR:
 * 1. Bounds resolution (upscales tiny inputs, caps large inputs at 2200px to avoid OOM).
 * 2. Auto-contrast & grayscale normalization (improves faint text & shadows).
 * 3. Optional Otsu-threshold binarization for camera/scanned documents.
 */
public final class OcrImagePreprocessor {

    private static final int MAX_DIMENSION = 2200;
    private static final int MIN_READABLE_DIM = 900;

    private OcrImagePreprocessor() {
    }

    /**
     * Returns a newly allocated preprocessed {@link Bitmap} (never mutates {@code source}).
     * Caller owns the returned bitmap and should recycle it when finished.
     */
    public static Bitmap preprocess(Bitmap source, boolean enhanceContrast, boolean binarize) {
        if (source == null || source.isRecycled()) {
            return null;
        }

        int srcW = Math.max(1, source.getWidth());
        int srcH = Math.max(1, source.getHeight());
        int maxSide = Math.max(srcW, srcH);

        float scale = 1f;
        if (maxSide > MAX_DIMENSION) {
            scale = MAX_DIMENSION / (float) maxSide;
        } else if (maxSide < MIN_READABLE_DIM) {
            scale = Math.min(2f, MIN_READABLE_DIM / (float) maxSide);
        }

        int dstW = Math.max(1, Math.round(srcW * scale));
        int dstH = Math.max(1, Math.round(srcH * scale));

        Bitmap out = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

        if (enhanceContrast || binarize) {
            // Convert to luminance grayscale + boost contrast (1.35x) and slight brightness lift
            ColorMatrix gray = new ColorMatrix();
            gray.setSaturation(0f);

            float contrast = enhanceContrast ? 1.35f : 1.15f;
            float translate = (-0.5f * contrast + 0.5f) * 255f + 8f;
            ColorMatrix contrastMatrix = new ColorMatrix(new float[]{
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
            });
            gray.postConcat(contrastMatrix);
            paint.setColorFilter(new ColorMatrixColorFilter(gray));
        }

        canvas.drawBitmap(
                source,
                new android.graphics.Rect(0, 0, srcW, srcH),
                new android.graphics.Rect(0, 0, dstW, dstH),
                paint
        );

        if (binarize) {
            applyOtsuBinarization(out);
        }

        return out;
    }

    /**
     * Computes an Otsu global threshold on the luminance channel and binarizes pixels
     * to crisp black ink on pure white paper.
     */
    private static void applyOtsuBinarization(Bitmap bitmap) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int total = w * h;
        if (total <= 0) return;

        int[] pixels = new int[total];
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h);

        int[] hist = new int[256];
        for (int i = 0; i < total; i++) {
            int lum = pixels[i] & 0xFF;
            hist[lum]++;
        }

        double sum = 0;
        for (int t = 0; t < 256; t++) {
            sum += t * (double) hist[t];
        }

        double sumB = 0;
        int wB = 0;
        double maxVar = -1;
        int threshold = 128;

        for (int t = 0; t < 256; t++) {
            wB += hist[t];
            if (wB == 0) continue;
            int wF = total - wB;
            if (wF == 0) break;

            sumB += t * (double) hist[t];
            double mB = sumB / wB;
            double mF = (sum - sumB) / wF;
            double varBetween = (double) wB * (double) wF * (mB - mF) * (mB - mF);
            if (varBetween > maxVar) {
                maxVar = varBetween;
                threshold = t;
            }
        }

        for (int i = 0; i < total; i++) {
            int lum = pixels[i] & 0xFF;
            pixels[i] = (lum <= threshold) ? 0xFF000000 : 0xFFFFFFFF;
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h);
    }
}
