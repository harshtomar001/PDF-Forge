package com.harsh.pdfstudio.utils;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Toast;

import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Type;
import java.util.ArrayList;



public class SaveFile {

    public static void savePDF(Context context, Uri uri, String fileName, int pageCount, String fileSize) {
        savePDF(context, uri, fileName, pageCount, fileSize, true, null);
    }

    public static void savePDF(Context context, Uri uri, String fileName, int pageCount, String fileSize, boolean makeToast) {
        savePDF(context, uri, fileName, pageCount, fileSize, makeToast, null);
    }

    public static void savePDF(Context context, Uri uri, String fileName, int pageCount, String fileSize, boolean makeToast, String toolSource) {
        if (context == null || uri == null) {
            return;
        }

        ContentResolver resolver = context.getContentResolver();
        try (InputStream inputStream = resolver.openInputStream(uri)) {
            if (inputStream == null) {
                throw new java.io.IOException("Unable to open PDF input stream");
            }

            // Prepare to save in Downloads using MediaStore
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);

            Uri downloadUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (downloadUri == null) {
                throw new java.io.IOException("Unable to create MediaStore destination");
            }

            boolean saved = false;
            try (OutputStream outputStream = resolver.openOutputStream(downloadUri)) {
                if (outputStream == null) {
                    throw new java.io.IOException("Unable to open MediaStore output stream");
                }

                byte[] buffer = new byte[64 * 1024];
                int length;

                while ((length = inputStream.read(buffer)) > 0) {
                    outputStream.write(buffer, 0, length);
                }

                outputStream.flush();
                saved = true;
            } finally {
                if (!saved) {
                    try {
                        resolver.delete(downloadUri, null, null);
                    } catch (Exception ignored) {
                    }
                }
            }

            // Record the source tool for PDF History badge display.
            String resolvedSource = (toolSource != null && !toolSource.trim().isEmpty())
                    ? toolSource.trim()
                    : HistorySourceStore.inferFromString(fileName, uri.toString());
            if (!"PDF Document".equals(resolvedSource)) {
                HistorySourceStore.record(context, downloadUri.toString(), fileName, resolvedSource);
            }

            // Save the successfully created PDF to Room history.
            String pdfDate = FormattedDate.date();

            RecentFileItem newFile = new RecentFileItem(
                    fileName,
                    fileSize,
                    pdfDate,
                    pageCount,
                    downloadUri.toString()
            );

            HistoryRepository.getInstance(context).saveRecentFile(
                    newFile,
                    new HistoryRepository.ResultCallback<Long>() {

                        @Override
                        public void onSuccess(Long id) {
                            android.util.Log.d(
                                    "SaveFile",
                                    "PDF added to Room history. ID: " + id
                            );
                        }

                        @Override
                        public void onError(Exception exception) {
                            android.util.Log.e(
                                    "SaveFile",
                                    "PDF saved, but history insertion failed.",
                                    exception
                            );
                        }
                    }
            );


            if (!makeToast) return;
            new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(context, "Saved to Downloads", Toast.LENGTH_SHORT).show()
            );

        }
        catch (Exception e) {
            e.printStackTrace();
            if (!makeToast) return;
            new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(context, "Failed to save PDF", Toast.LENGTH_SHORT).show()
            );
        }
    }

    public static boolean saveImageFromUri(Context context, Uri sourceUri, String fileName, String format) {
        if (context == null || sourceUri == null) {
            return false;
        }
        String safeName = (fileName == null || fileName.trim().isEmpty())
                ? "Img_" + System.currentTimeMillis()
                : fileName.trim();
        String safeFormat = format == null ? "jpg" : format.toLowerCase(java.util.Locale.ROOT);
        try {
            String mimeType;
            switch (safeFormat) {
                case "png":
                    mimeType = "image/png";
                    if (!safeName.toLowerCase(java.util.Locale.ROOT).endsWith(".png")) safeName += ".png";
                    break;
                case "webp":
                    mimeType = "image/webp";
                    if (!safeName.toLowerCase(java.util.Locale.ROOT).endsWith(".webp")) safeName += ".webp";
                    break;
                case "bmp":
                    mimeType = "image/bmp";
                    if (!safeName.toLowerCase(java.util.Locale.ROOT).endsWith(".bmp")) safeName += ".bmp";
                    break;
                case "jpeg":
                case "jpg":
                default:
                    mimeType = "image/jpeg";
                    String lower = safeName.toLowerCase(java.util.Locale.ROOT);
                    if (!lower.endsWith(".jpg") && !lower.endsWith(".jpeg")) {
                        safeName += ".jpg";
                    }
                    break;
            }

            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, safeName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES);

            Uri destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (destUri == null) {
                return false;
            }

            boolean saved = false;
            try (InputStream inputStream = resolver.openInputStream(sourceUri);
                 OutputStream outputStream = resolver.openOutputStream(destUri)) {
                if (inputStream == null || outputStream == null) {
                    return false;
                }

                byte[] buffer = new byte[1024 * 44];
                int length;
                while ((length = inputStream.read(buffer)) > 0) {
                    outputStream.write(buffer, 0, length);
                }
                outputStream.flush();
                saved = true;
                return true;
            } finally {
                if (!saved) {
                    try {
                        resolver.delete(destUri, null, null);
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }



}
