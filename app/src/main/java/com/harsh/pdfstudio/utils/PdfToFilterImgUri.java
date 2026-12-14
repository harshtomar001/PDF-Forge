package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;

public class PdfToFilterImgUri {

    public static ArrayList<Uri> filteredImages(Context context, Uri uri, ArrayList<Integer> index) throws IOException {
        ArrayList<Uri> imgUri = new ArrayList<>();
        if (context == null || uri == null || index == null || index.isEmpty()) {
            return imgUri;
        }

        boolean success = false;
        try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd == null) {
                return imgUri;
            }
            try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                for (int i : index) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new InterruptedIOException("Filter image rendering cancelled");
                    }
                    Bitmap bitmap = null;
                    try (PdfRenderer.Page page = renderer.openPage(i - 1)) {
                        int srcW = Math.max(1, page.getWidth());
                        int srcH = Math.max(1, page.getHeight());
                        int targetW = Math.min(600, Math.max(srcW, 480));
                        int targetH = Math.max(1, Math.round((float) srcH * targetW / srcW));
                        if (targetH > 1000) {
                            targetW = Math.max(1, Math.round((float) targetW * 1000f / targetH));
                            targetH = 1000;
                        }
                        bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
                        Canvas canvas = new Canvas(bitmap);
                        canvas.drawColor(Color.WHITE);
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        imgUri.add(SaveBitmapGetUri.getBitmapUri(context, bitmap));
                    } finally {
                        if (bitmap != null && !bitmap.isRecycled()) {
                            bitmap.recycle();
                        }
                    }
                }
            }
            success = true;
            return imgUri;
        } finally {
            if (!success) {
                for (Uri created : imgUri) {
                    if (created != null) {
                        try {
                            context.getContentResolver().delete(created, null, null);
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        }
    }
}