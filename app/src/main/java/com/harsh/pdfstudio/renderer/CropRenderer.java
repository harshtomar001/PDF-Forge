package com.harsh.pdfstudio.renderer;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;

public class CropRenderer {

    public static Bitmap getCroppedBitmap(Bitmap bitmap, Rect cropRect) {
        if (bitmap == null || bitmap.isRecycled()) {
            throw new IllegalArgumentException("Source bitmap is unavailable for crop");
        }
        if (cropRect == null || cropRect.width() <= 0 || cropRect.height() <= 0) {
            throw new IllegalArgumentException("Invalid crop rectangle");
        }
        if (cropRect.left < 0 || cropRect.top < 0
                || cropRect.right > bitmap.getWidth()
                || cropRect.bottom > bitmap.getHeight()) {
            throw new IllegalArgumentException("Crop rectangle exceeds bitmap bounds");
        }
        return Bitmap.createBitmap(
                bitmap,
                cropRect.left,
                cropRect.top,
                cropRect.width(),
                cropRect.height()
        );
    }

    public static Bitmap getCroppedBitmap(Bitmap bitmap, RectF normalizedRect) {
        if (bitmap == null || bitmap.isRecycled()) {
            throw new IllegalArgumentException("Source bitmap is unavailable for crop");
        }
        if (normalizedRect == null) {
            throw new IllegalArgumentException("Invalid normalized crop rectangle");
        }
        int targetW = bitmap.getWidth();
        int targetH = bitmap.getHeight();
        if (targetW <= 0 || targetH <= 0) {
            throw new IllegalArgumentException("Target bitmap has non-positive dimensions");
        }

        float leftRatio = Math.max(0f, Math.min(1f, normalizedRect.left));
        float topRatio = Math.max(0f, Math.min(1f, normalizedRect.top));
        float rightRatio = Math.max(0f, Math.min(1f, normalizedRect.right));
        float bottomRatio = Math.max(0f, Math.min(1f, normalizedRect.bottom));

        if (rightRatio <= leftRatio || bottomRatio <= topRatio) {
            throw new IllegalArgumentException("Invalid normalized crop region");
        }

        int left = Math.max(0, Math.min(targetW - 1, Math.round(leftRatio * targetW)));
        int top = Math.max(0, Math.min(targetH - 1, Math.round(topRatio * targetH)));
        int right = Math.max(left + 1, Math.min(targetW, Math.round(rightRatio * targetW)));
        int bottom = Math.max(top + 1, Math.min(targetH, Math.round(bottomRatio * targetH)));

        int width = right - left;
        int height = bottom - top;
        if (width <= 0 || height <= 0 || left + width > targetW || top + height > targetH) {
            throw new IllegalArgumentException("Computed crop rectangle is invalid");
        }

        return Bitmap.createBitmap(bitmap, left, top, width, height);
    }

}
