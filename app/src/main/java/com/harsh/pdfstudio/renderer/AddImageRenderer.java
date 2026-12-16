package com.harsh.pdfstudio.renderer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;

import com.harsh.pdfstudio.model.AddImageObject;
import com.harsh.pdfstudio.utils.GenerateBitmapFromImgUri;

import java.io.IOException;
import java.util.List;

/**
 * Renders {@link AddImageObject} entries onto a target page bitmap using normalized [0..1]
 * page-relative bounds so placement and aspect ratio stay consistent across preview and export
 * resolutions.
 */
public class AddImageRenderer {

    private final List<AddImageObject> addImageObjectList;
    private final Bitmap pdfBitmap;
    private final Context context;
    private final Canvas canvas;

    public AddImageRenderer(Context context, Canvas canvas, List<AddImageObject> list, Bitmap bitmap) {
        this.addImageObjectList = list;
        this.pdfBitmap = bitmap;
        this.context = context;
        this.canvas = canvas;
    }

    public Bitmap renderImagesOnPages() throws IOException {
        if (pdfBitmap == null || pdfBitmap.isRecycled() || canvas == null) {
            throw new IOException("Target page bitmap is unavailable");
        }
        if (addImageObjectList == null || addImageObjectList.isEmpty()) {
            return this.pdfBitmap;
        }

        int targetWidth = pdfBitmap.getWidth();
        int targetHeight = pdfBitmap.getHeight();
        if (targetWidth <= 0 || targetHeight <= 0) {
            throw new IOException("Invalid target page dimensions");
        }

        for (AddImageObject obj : addImageObjectList) {
            if (obj == null) {
                continue;
            }
            if (obj.getImageUri() == null) {
                throw new IOException("Added image URI is missing");
            }

            RectF imgBounds = mapNormalizedBoundsToBitmap(obj.getBounds(), targetWidth, targetHeight);
            if (imgBounds.width() <= 0f || imgBounds.height() <= 0f) {
                throw new IOException("Invalid added image bounds");
            }

            Bitmap img = getImageBitmap(obj.getImageUri(), context);
            if (img == null || img.isRecycled()) {
                throw new IOException("Failed to decode added image: " + obj.getImageUri());
            }

            try {
                float centerX = imgBounds.centerX();
                float centerY = imgBounds.centerY();

                canvas.save();
                canvas.rotate(obj.getRotation(), centerX, centerY);
                canvas.scale(
                        obj.isFlipHorizontal() ? -1f : 1f,
                        obj.isFlipVertical() ? -1f : 1f,
                        centerX,
                        centerY
                );
                drawBitmapHighQuality(canvas, img, imgBounds, null, isSignatureUri(obj.getImageUri()));
                canvas.restore();
            } finally {
                if (!img.isRecycled()) {
                    img.recycle();
                }
            }
        }

        return this.pdfBitmap;
    }

    /**
     * Maps normalized [0..1] page-relative bounds into pixel bounds on a target bitmap.
     */
    public static RectF mapNormalizedBoundsToBitmap(RectF normalizedBounds, int bitmapWidth, int bitmapHeight) {
        if (normalizedBounds == null || bitmapWidth <= 0 || bitmapHeight <= 0) {
            return new RectF();
        }
        return new RectF(
                normalizedBounds.left * bitmapWidth,
                normalizedBounds.top * bitmapHeight,
                normalizedBounds.right * bitmapWidth,
                normalizedBounds.bottom * bitmapHeight
        );
    }

    public static boolean isSignatureUri(Uri uri) {
        if (uri == null) return false;
        String path = uri.getPath();
        return path != null && path.contains("/signatures/sig_");
    }

    /**
     * Draws {@code src} into {@code dst} with bilinear filtering and progressive 2x downsampling
     * when shrinking by more than 2x, preventing thin strokes (such as signatures) from breaking
     * into pixelated dots.
     */
    public static void drawBitmapHighQuality(Canvas canvas, Bitmap src, RectF dst, Paint basePaint) {
        drawBitmapHighQuality(canvas, src, dst, basePaint, false);
    }

    /**
     * Same as {@link #drawBitmapHighQuality(Canvas, Bitmap, RectF, Paint)}, with optional
     * {@code preserveInkDensity} to keep thin downsampled signature strokes crisp and dark
     * instead of fading to washed-out gray.
     */
    public static void drawBitmapHighQuality(
            Canvas canvas,
            Bitmap src,
            RectF dst,
            Paint basePaint,
            boolean preserveInkDensity) {
        if (canvas == null || src == null || src.isRecycled() || dst == null || dst.isEmpty()) {
            return;
        }
        Paint paint = basePaint != null ? new Paint(basePaint) : new Paint();
        paint.setAntiAlias(true);
        paint.setFilterBitmap(true);
        paint.setDither(true);

        int dstW = Math.max(1, Math.round(dst.width()));
        int dstH = Math.max(1, Math.round(dst.height()));

        if (src.getWidth() <= dstW * 2 && src.getHeight() <= dstH * 2) {
            canvas.drawBitmap(src, null, dst, paint);
            return;
        }

        Bitmap current = src;
        boolean ownsCurrent = false;
        try {
            int curW = src.getWidth();
            int curH = src.getHeight();
            while (curW > dstW * 2 || curH > dstH * 2) {
                int nextW = Math.max(dstW, curW / 2);
                int nextH = Math.max(dstH, curH / 2);
                if (nextW == curW && nextH == curH) {
                    break;
                }
                Bitmap next = Bitmap.createBitmap(nextW, nextH, Bitmap.Config.ARGB_8888);
                Canvas stepCanvas = new Canvas(next);
                stepCanvas.drawBitmap(
                        current,
                        new Rect(0, 0, curW, curH),
                        new Rect(0, 0, nextW, nextH),
                        paint
                );
                if (ownsCurrent && !current.isRecycled()) {
                    current.recycle();
                }
                current = next;
                ownsCurrent = true;
                curW = nextW;
                curH = nextH;
            }
            if (preserveInkDensity) {
                float scaleFactor = Math.max(
                        src.getWidth() / (float) dstW,
                        src.getHeight() / (float) dstH
                );
                if (scaleFactor > 2f) {
                    float alphaGain = Math.min(2.8f, 1.4f + (scaleFactor - 2f) * 0.25f);
                    ColorMatrix cm = new ColorMatrix(new float[] {
                            1f, 0f, 0f, 0f, 0f,
                            0f, 1f, 0f, 0f, 0f,
                            0f, 0f, 1f, 0f, 0f,
                            0f, 0f, 0f, alphaGain, -24f
                    });
                    paint.setColorFilter(new ColorMatrixColorFilter(cm));
                }
            }
            canvas.drawBitmap(current, null, dst, paint);
        } finally {
            if (ownsCurrent && current != null && !current.isRecycled()) {
                current.recycle();
            }
        }
    }

    private Bitmap getImageBitmap(Uri imageUri, Context context) throws IOException {
        if (context == null || imageUri == null) {
            return null;
        }
        return GenerateBitmapFromImgUri.generateBitmapFromUri(context, imageUri, 1f);
    }
}