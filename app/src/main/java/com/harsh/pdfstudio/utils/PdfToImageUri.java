package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.List;

public class PdfToImageUri {

    public static ArrayList<Uri> convertPdfPagesToImageUris(Context context, Uri pdfUri) {
        ArrayList<Uri> imageUris = new ArrayList<>();
        if (context == null || pdfUri == null) {
            return imageUris;
        }

        List<File> createdFiles = new ArrayList<>();
        boolean success = false;
        try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(pdfUri, "r")) {
            if (pfd == null) return imageUris;

            try (PdfRenderer pdfRenderer = new PdfRenderer(pfd)) {
                int pageCount = pdfRenderer.getPageCount();

                for (int i = 0; i < pageCount; i++) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new InterruptedIOException("PDF to image conversion cancelled");
                    }

                    File tempFile = new File(FileCacheUtils.getSharedCacheDir(context),
                            "pdf_page_" + System.currentTimeMillis() + (i + 1) + ".png");
                    boolean pageSaved = false;
                    try (PdfRenderer.Page page = pdfRenderer.openPage(i)) {
                        int width = page.getWidth() * 2;
                        int height = page.getHeight() * 2;

                        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                        Canvas canvas = new Canvas(bitmap);
                        canvas.drawColor(Color.WHITE);

                        Matrix matrix = new Matrix();
                        matrix.setScale(2f, 2f);

                        page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);

                        try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)) {
                                throw new IOException("Failed to compress page bitmap");
                            }
                            fos.flush();
                        }

                        Uri imageUri = FileProvider.getUriForFile(
                                context,
                                context.getPackageName() + ".provider",
                                tempFile
                        );
                        createdFiles.add(tempFile);
                        pageSaved = true;
                        imageUris.add(imageUri);
                    } finally {
                        if (!pageSaved && tempFile.exists()) {
                            //noinspection ResultOfMethodCallIgnored
                            tempFile.delete();
                        }
                    }
                }
            }
            success = true;
        } catch (Exception e) {
            e.printStackTrace();
            imageUris.clear();
        } finally {
            if (!success) {
                for (File f : createdFiles) {
                    if (f != null && f.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                }
            }
        }

        return imageUris;
    }
}