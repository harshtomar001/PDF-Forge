package com.harsh.pdfstudio.renderer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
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
                canvas.drawBitmap(img, null, imgBounds, null);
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

    private Bitmap getImageBitmap(Uri imageUri, Context context) throws IOException {
        if (context == null || imageUri == null) {
            return null;
        }
        return GenerateBitmapFromImgUri.generateBitmapFromUri(context, imageUri, 1f);
    }
}