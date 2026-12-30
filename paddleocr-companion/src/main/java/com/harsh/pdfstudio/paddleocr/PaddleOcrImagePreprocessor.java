package com.harsh.pdfstudio.paddleocr;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;

/**
 * Image preprocessing pipeline for PaddleOCR inference inside the companion app.
 */
final class PaddleOcrImagePreprocessor {

    private static final int MAX_DIMENSION = 2200;
    private static final int MIN_READABLE_DIM = 900;

    private PaddleOcrImagePreprocessor() {
    }

    static Bitmap preprocess(Bitmap source, boolean enhanceContrast, boolean binarize) {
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

    private static void applyOtsuBinarization(Bitmap bitmap) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int total = w * h;
        if (total <= 0) return;

        int[] pixels = new int[total];
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h);

        int[] hist = new int[256];
        for (int i = 0; i < total; i++) {
            hist[pixels[i] & 0xFF]++;
        }

        double sum = 0;
        for (int t = 0; t < 256; t++) {
            sum += t * (double) hist[t];
        }

        double sumB = 0;
        int wB = 0;
        double maxVar = 0;
        int threshold = 128;

        for (int t = 0; t < 256; t++) {
            wB += hist[t];
            if (wB == 0) continue;
            int wF = total - wB;
            if (wF == 0) break;

            sumB += t * (double) hist[t];
            double mB = sumB / wB;
            double mF = (sum - sumB) / wF;
            double between = (double) wB * wF * (mB - mF) * (mB - mF);
            if (between > maxVar) {
                maxVar = between;
                threshold = t;
            }
        }

        for (int i = 0; i < total; i++) {
            int lum = pixels[i] & 0xFF;
            pixels[i] = lum > threshold ? 0xFFFFFFFF : 0xFF000000;
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h);
    }
}
