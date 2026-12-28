package com.harsh.pdfstudio.renderer;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.Log;

import androidx.core.content.FileProvider;

import com.harsh.pdfstudio.utils.WhiteBG;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

public class ExtractRenderer {

    private static final String TAG = "ExtractRenderer";

    private static String sanitizeBaseName(String rawName) {
        if (rawName == null) {
            return String.valueOf(System.nanoTime());
        }
        String cleaned = rawName.trim()
                .replaceAll("[\\\\/:*?\"<>|]+", "_")
                .replaceAll("\\.\\.+", "_");
        return cleaned.isEmpty() ? String.valueOf(System.nanoTime()) : cleaned;
    }

    public static Uri saveBitmapAsPng(
            Context context,
            Bitmap bitmap,
            String fileName) {
        if (context == null || bitmap == null || bitmap.isRecycled()) return null;
        com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(context);

        Bitmap whiteBitmap = null;
        File file = null;
        boolean saved = false;
        try {
            File dir = new File(context.getCacheDir(), context.getPackageName());
            if (!dir.exists() && !dir.mkdirs()) {
                return null;
            }

            String base = sanitizeBaseName(fileName);
            if (!base.toLowerCase(Locale.ROOT).endsWith(".png")) {
                base += ".png";
            }
            file = new File(dir, base);

            whiteBitmap = WhiteBG.addWhiteBackground(bitmap);
            try (FileOutputStream out = new FileOutputStream(file)) {
                boolean success = whiteBitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                if (!success) {
                    return null;
                }
                out.flush();
            }

            Uri uri = FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".provider",
                    file
            );
            saved = true;
            return uri;
        } catch (IOException e) {
            Log.e(TAG, "Failed exporting PNG", e);
            return null;
        } finally {
            if (!saved && file != null && file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            if (whiteBitmap != null && whiteBitmap != bitmap && !whiteBitmap.isRecycled()) {
                whiteBitmap.recycle();
            }
        }
    }

    public static Uri saveBitmapAsJpg(
            Context context,
            Bitmap bitmap,
            String fileName) {
        if (context == null || bitmap == null || bitmap.isRecycled()) return null;
        com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(context);

        Bitmap whiteBitmap = null;
        File file = null;
        boolean saved = false;
        try {
            File dir = new File(context.getCacheDir(), context.getPackageName());
            if (!dir.exists() && !dir.mkdirs()) {
                return null;
            }

            String base = sanitizeBaseName(fileName);
            String lower = base.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".jpg") && !lower.endsWith(".jpeg")) {
                base += ".jpg";
            }
            file = new File(dir, base);

            whiteBitmap = WhiteBG.addWhiteBackground(bitmap);
            try (FileOutputStream out = new FileOutputStream(file)) {
                boolean success = whiteBitmap.compress(Bitmap.CompressFormat.JPEG, 100, out);
                if (!success) {
                    return null;
                }
                out.flush();
            }

            Uri uri = FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".provider",
                    file
            );
            saved = true;
            return uri;
        } catch (IOException e) {
            Log.e(TAG, "Failed exporting JPG", e);
            return null;
        } finally {
            if (!saved && file != null && file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            if (whiteBitmap != null && whiteBitmap != bitmap && !whiteBitmap.isRecycled()) {
                whiteBitmap.recycle();
            }
        }
    }

    public static Uri exportBitmapToPdf(
            Context context,
            Bitmap bitmap,
            String fileName) {
        if (context == null || bitmap == null || bitmap.isRecycled()) return null;
        com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(context);

        File outputFile = null;
        boolean saved = false;
        try {
            File dir = new File(context.getCacheDir(), context.getPackageName());
            if (!dir.exists() && !dir.mkdirs()) {
                return null;
            }

            String base = sanitizeBaseName(fileName);
            if (!base.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                base += ".pdf";
            }
            outputFile = new File(dir, base);

            try (OutputStream outputStream = new FileOutputStream(outputFile);
                 PDDocument document = new PDDocument(MemoryUsageSetting.setupTempFileOnly())) {

                PDPage page = new PDPage(new PDRectangle(bitmap.getWidth(), bitmap.getHeight()));
                document.addPage(page);

                PDImageXObject image = LosslessFactory.createFromImage(document, bitmap);
                try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                    stream.drawImage(image, 0, 0, bitmap.getWidth(), bitmap.getHeight());
                }
                document.save(outputStream);
            }

            Uri uri = FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".provider",
                    outputFile
            );
            saved = true;
            return uri;
        } catch (IOException e) {
            Log.e(TAG, "Failed exporting PDF", e);
            return null;
        } finally {
            if (!saved && outputFile != null && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
            }
        }
    }
}
