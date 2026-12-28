package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.util.Pair;
import com.harsh.pdfstudio.model.PageItem;
import java.io.IOException;
import java.io.InputStream;

public class GenerateBitmapFromPDF {

    public Bitmap renderPage(int pageIndex, PdfRenderer pdfRenderer) {
        Object lock = PdfRendererLock.forRenderer(pdfRenderer);
        if (lock == null || pageIndex < 0) {
            return null;
        }
        synchronized (lock) {
            if (PdfRendererLock.isClosed(pdfRenderer)) {
                return null;
            }
            try {
                if (pageIndex >= pdfRenderer.getPageCount()) {
                    return null;
                }
                try (PdfRenderer.Page page = pdfRenderer.openPage(pageIndex)) {
                    int maxDim = Math.max(page.getWidth(), page.getHeight());
                    float scale = maxDim > 0 ? Math.min(2.0f, 600f / maxDim) : 1.0f;

                    int width = Math.max(1, Math.round(page.getWidth() * scale));
                    int height = Math.max(1, Math.round(page.getHeight() * scale));

                    Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(android.graphics.Color.WHITE);

                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);

                    return bitmap;
                }
            } catch (IllegalStateException | IllegalArgumentException e) {
                return null;
            }
        }
    }

    public Bitmap renderPageForPreview(int pageIndex, PdfRenderer pdfRenderer, int targetShortSidePx) {
        Object lock = PdfRendererLock.forRenderer(pdfRenderer);
        if (lock == null || pageIndex < 0) {
            return null;
        }
        synchronized (lock) {
            if (PdfRendererLock.isClosed(pdfRenderer)) {
                return null;
            }
            try {
                if (pageIndex >= pdfRenderer.getPageCount()) {
                    return null;
                }
                try (PdfRenderer.Page page = pdfRenderer.openPage(pageIndex)) {
                    int pw = Math.max(1, page.getWidth());
                    int ph = Math.max(1, page.getHeight());
                    int minDim = Math.min(pw, ph);
                    int maxDim = Math.max(pw, ph);

                    int desiredShort = Math.max(480, targetShortSidePx);
                    float scale = (float) desiredShort / (float) minDim;
                    // Cap longest side at 1600px to keep thumbnails sharp without OOM on extreme aspect ratios
                    if (maxDim * scale > 1600f) {
                        scale = 1600f / (float) maxDim;
                    }
                    scale = Math.min(3.0f, scale);

                    int width = Math.max(1, Math.round(pw * scale));
                    int height = Math.max(1, Math.round(ph * scale));

                    Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(android.graphics.Color.WHITE);

                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);

                    return bitmap;
                }
            } catch (IllegalStateException | IllegalArgumentException | OutOfMemoryError e) {
                return null;
            }
        }
    }

    public Bitmap renderHighQualPage(int pageIndex, PdfRenderer pdfRenderer, int width) {
        Object lock = PdfRendererLock.forRenderer(pdfRenderer);
        if (lock == null || pageIndex < 0 || width <= 0) {
            return null;
        }
        synchronized (lock) {
            if (PdfRendererLock.isClosed(pdfRenderer)) {
                return null;
            }
            try {
                if (pageIndex >= pdfRenderer.getPageCount()) {
                    return null;
                }
                try (PdfRenderer.Page page = pdfRenderer.openPage(pageIndex)) {
                    float scale = (float) width / Math.max(1, page.getWidth());

                    int height = Math.max(1, (int) (page.getHeight() * scale));

                    Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(android.graphics.Color.WHITE);

                    Matrix matrix = new Matrix();

                    matrix.setScale(scale, scale);

                    page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);

                    return bitmap;
                }
            } catch (IllegalStateException | IllegalArgumentException e) {
                return null;
            }
        }
    }

    public float getScaleFactor(PageItem item, PdfRenderer pdfRenderer, Context context) {

        if (item.getSource() == PageItem.Source.IMAGE) {

            Uri imageUri = item.getImageUri();

            if (context == null) throw new IllegalArgumentException("Context cannot be null");

            if (imageUri == null) throw new IllegalArgumentException("Image Uri cannot be null");

            Pair<Float, Float> pair = getImageSize(context, imageUri);

            if ((pair.first == 0) || (pair.second == 0)) return -1f;

            return pair.first.floatValue() / pair.second.floatValue();

        } else if (item.getSource() == PageItem.Source.PDF) {
            Object lock = PdfRendererLock.forRenderer(pdfRenderer);
            if (lock == null) {
                return -1f;
            }
            synchronized (lock) {
                if (PdfRendererLock.isClosed(pdfRenderer)) {
                    return -1f;
                }
                try {
                    int pageIndex = item.getPdfPageIndex();
                    if (pageIndex < 0 || pageIndex >= pdfRenderer.getPageCount()) {
                        return -1f;
                    }
                    try (PdfRenderer.Page page = pdfRenderer.openPage(pageIndex)) {
                        float width = page.getWidth();
                        float height = page.getHeight();
                        if (width == 0 || height == 0) return -1f;
                        return width / height;
                    }
                } catch (IllegalStateException | IllegalArgumentException e) {
                    return -1f;
                }
            }
        }

        return -1f;
    }

    private static Pair<Float, Float> getImageSize(Context context, Uri imageUri) {

        try (InputStream is = context.getContentResolver().openInputStream(imageUri)) {

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;

            BitmapFactory.decodeStream(is, null, options);

            float width = options.outWidth;
            float height = options.outHeight;

            return new Pair<>(width,height);




        }
        catch (IOException e) {

            e.printStackTrace();

        }

        return new Pair<>(0f, 0f);
    }

}