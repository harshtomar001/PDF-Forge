package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

public class GetFirstPage {

    public static final int DEFAULT_MAX_THUMBNAIL_DIM = 300;

    public static Bitmap getFirstPageBitmap(Context context, Uri pdfUri) {
        return getFirstPageThumbnail(context, pdfUri, DEFAULT_MAX_THUMBNAIL_DIM);
    }

    public static Bitmap getFirstPageThumbnail(Context context, Uri pdfUri, int maxDimensionPx) {
        if (context == null || pdfUri == null || maxDimensionPx <= 0) {
            return null;
        }
        try (ParcelFileDescriptor fileDescriptor =
                     context.getContentResolver().openFileDescriptor(pdfUri, "r")) {
            if (fileDescriptor == null) {
                return null;
            }
            try (PdfRenderer renderer = new PdfRenderer(fileDescriptor)) {
                if (renderer.getPageCount() <= 0) {
                    return null;
                }
                try (PdfRenderer.Page page = renderer.openPage(0)) {
                    int pageW = Math.max(1, page.getWidth());
                    int pageH = Math.max(1, page.getHeight());
                    float scale = Math.min(1f, (float) maxDimensionPx / Math.max(pageW, pageH));
                    if (scale <= 0f) {
                        scale = 1f;
                    }
                    int targetW = Math.max(1, Math.round(pageW * scale));
                    int targetH = Math.max(1, Math.round(pageH * scale));

                    Bitmap bitmap = Bitmap.createBitmap(
                            targetW,
                            targetH,
                            Bitmap.Config.ARGB_8888
                    );
                    bitmap.eraseColor(Color.WHITE);
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    return bitmap;
                }
            }
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

}
