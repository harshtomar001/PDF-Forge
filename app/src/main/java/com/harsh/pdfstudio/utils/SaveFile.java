package com.harsh.pdfstudio.utils;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;



public class SaveFile {

    private static final java.util.Set<String> PENDING_OVERWRITE_NAMES =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static void markPendingOverwrite(String fileName) {
        if (fileName != null && !fileName.trim().isEmpty()) {
            PENDING_OVERWRITE_NAMES.add(fileName.trim());
        }
    }

    private static boolean consumePendingOverwrite(String fileName) {
        return fileName != null && PENDING_OVERWRITE_NAMES.remove(fileName.trim());
    }

    public static boolean doesDownloadExist(Context context, String fileName) {
        if (context == null || fileName == null || fileName.trim().isEmpty()) {
            return false;
        }
        String safeName = fileName.trim();
        if (!safeName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
            safeName += ".pdf";
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            String[] projection = { MediaStore.Downloads._ID };
            String selection = MediaStore.Downloads.DISPLAY_NAME + " = ?";
            String[] selectionArgs = { safeName };
            try (android.database.Cursor cursor = resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    null
            )) {
                return cursor != null && cursor.moveToFirst();
            } catch (Exception e) {
                return false;
            }
        } else {
            File targetDir = resolveLegacyDestinationDir(context, Environment.DIRECTORY_DOWNLOADS);
            return targetDir != null && new File(targetDir, safeName).exists();
        }
    }

    public static void savePDF(Context context, Uri uri, String fileName, int pageCount, String fileSize) {
        savePDF(context, uri, fileName, pageCount, fileSize, true, null, false);
    }

    public static void savePDF(Context context, Uri uri, String fileName, int pageCount, String fileSize, boolean makeToast) {
        savePDF(context, uri, fileName, pageCount, fileSize, makeToast, null, false);
    }

    public static void savePDF(Context context, Uri uri, String fileName, int pageCount, String fileSize, boolean makeToast, String toolSource) {
        savePDF(context, uri, fileName, pageCount, fileSize, makeToast, toolSource, false);
    }

    public static void savePDF(Context context, Uri uri, String fileName, int pageCount, String fileSize, boolean makeToast, String toolSource, boolean replaceExisting) {
        if (context == null || uri == null) {
            return;
        }
        boolean shouldReplace = replaceExisting || consumePendingOverwrite(fileName);

        ContentResolver resolver = context.getContentResolver();
        try (InputStream inputStream = resolver.openInputStream(uri)) {
            if (inputStream == null) {
                throw new java.io.IOException("Unable to open PDF input stream");
            }

            Uri downloadUri;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Prepare to save in Downloads using MediaStore on API 29+
                String tempDisplayName = shouldReplace
                        ? (".tmp_" + System.currentTimeMillis() + "_" + fileName)
                        : fileName;
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, tempDisplayName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                if (shouldReplace) {
                    values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                }

                downloadUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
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

                if (shouldReplace) {
                    try {
                        resolver.delete(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                MediaStore.Downloads.DISPLAY_NAME + " = ?",
                                new String[]{fileName}
                        );
                    } catch (Exception ignored) {
                    }
                    ContentValues publish = new ContentValues();
                    publish.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                    publish.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    resolver.update(downloadUri, publish, null, null);
                }
            } else {
                // API 26-28 fallback: MediaStore.Downloads & RELATIVE_PATH require API 29+.
                File destFile = saveLegacyFile(context, inputStream, fileName, Environment.DIRECTORY_DOWNLOADS, "application/pdf", shouldReplace);
                downloadUri = Uri.fromFile(destFile);
            }

            // Mark the source app-private PDF as downloaded (no duplicate copy needed) and map history URI.
            com.harsh.pdfstudio.storage.AppStorageManager.markDownloadedByUri(context, uri, downloadUri);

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
        return saveImageFromUri(context, sourceUri, fileName, format, null);
    }

    public static boolean saveImageFromUri(
            Context context,
            Uri sourceUri,
            String fileName,
            String format,
            String toolSource
    ) {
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
            Uri savedUri = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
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
                    savedUri = destUri;
                } finally {
                    if (!saved) {
                        try {
                            resolver.delete(destUri, null, null);
                        } catch (Exception ignored) {
                        }
                    }
                }
            } else {
                try (InputStream inputStream = resolver.openInputStream(sourceUri)) {
                    if (inputStream == null) {
                        return false;
                    }
                    File legacyFile = saveLegacyFile(context, inputStream, safeName, Environment.DIRECTORY_PICTURES, mimeType);
                    savedUri = Uri.fromFile(legacyFile);
                }
            }

            if (savedUri != null) {
                com.harsh.pdfstudio.storage.AppStorageManager.markDownloadedByUri(context, sourceUri, savedUri);
                long bytes = File_Size.getFileSize(context, savedUri);
                if (bytes <= 0L) {
                    bytes = File_Size.getFileSize(context, sourceUri);
                }
                String resolvedSource = (toolSource != null && !toolSource.trim().isEmpty())
                        ? toolSource.trim()
                        : "Saved Image";
                recordNonPdfHistory(context, savedUri, safeName, bytes, resolvedSource);
                return true;
            }
            return false;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public static Uri saveTextFile(
            Context context,
            String fileName,
            String content,
            String toolSource
    ) {
        if (context == null) {
            return null;
        }
        String safeName = (fileName == null || fileName.trim().isEmpty())
                ? "ocr_" + System.currentTimeMillis() + ".txt"
                : fileName.trim().replace('/', '_').replace('\\', '_');
        if (!safeName.toLowerCase(java.util.Locale.ROOT).endsWith(".txt")) {
            safeName += ".txt";
        }
        byte[] data = (content != null ? content : "").getBytes(StandardCharsets.UTF_8);

        try {
            ContentResolver resolver = context.getContentResolver();
            Uri savedUri = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, safeName);
                values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);

                Uri destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (destUri == null) {
                    return null;
                }
                boolean saved = false;
                try (OutputStream outputStream = resolver.openOutputStream(destUri)) {
                    if (outputStream == null) {
                        return null;
                    }
                    outputStream.write(data);
                    outputStream.flush();
                    saved = true;
                    savedUri = destUri;
                } finally {
                    if (!saved) {
                        try {
                            resolver.delete(destUri, null, null);
                        } catch (Exception ignored) {
                        }
                    }
                }
            } else {
                try (InputStream inputStream = new ByteArrayInputStream(data)) {
                    File legacyFile = saveLegacyFile(context, inputStream, safeName, Environment.DIRECTORY_DOWNLOADS, "text/plain");
                    savedUri = Uri.fromFile(legacyFile);
                    com.harsh.pdfstudio.storage.AppStorageManager.markDownloadedPdf(context, legacyFile);
                }
            }

            if (savedUri != null) {
                String resolvedSource = (toolSource != null && !toolSource.trim().isEmpty())
                        ? toolSource.trim()
                        : "OCR";
                recordNonPdfHistory(context, savedUri, safeName, data.length, resolvedSource);
            }
            return savedUri;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private static void recordNonPdfHistory(
            Context context,
            Uri fileUri,
            String fileName,
            long byteSize,
            String toolSource
    ) {
        if (context == null || fileUri == null) {
            return;
        }
        HistorySourceStore.record(context, fileUri.toString(), fileName, toolSource);
        RecentFileItem item = new RecentFileItem(
                fileName,
                Byte_MB.convertByte(Math.max(0L, byteSize)),
                FormattedDate.date(),
                0,
                fileUri.toString()
        );
        HistoryRepository.getInstance(context).saveRecentFile(
                item,
                new HistoryRepository.ResultCallback<Long>() {
                    @Override
                    public void onSuccess(Long id) {
                        android.util.Log.d("SaveFile", "Non-PDF added to Room history. ID: " + id);
                    }

                    @Override
                    public void onError(Exception exception) {
                        android.util.Log.e("SaveFile", "File saved, but history insertion failed.", exception);
                    }
                }
        );
    }

    private static File resolveLegacyDestinationDir(Context context, String directoryType) {
        boolean hasLegacyWritePermission = ContextCompat.checkSelfPermission(
                context, Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED;

        if (hasLegacyWritePermission) {
            @SuppressWarnings("deprecation")
            File publicDir = Environment.getExternalStoragePublicDirectory(directoryType);
            if (publicDir != null && (publicDir.exists() || publicDir.mkdirs()) && publicDir.canWrite()) {
                return publicDir;
            }
        }

        File appExternalDir = context.getExternalFilesDir(directoryType);
        if (appExternalDir != null && (appExternalDir.exists() || appExternalDir.mkdirs())) {
            return appExternalDir;
        }
        File internalDir = new File(context.getFilesDir(), directoryType);
        if (internalDir.exists() || internalDir.mkdirs()) {
            return internalDir;
        }
        return null;
    }

    private static File saveLegacyFile(
            Context context,
            InputStream inputStream,
            String fileName,
            String directoryType,
            String mimeType
    ) throws java.io.IOException {
        return saveLegacyFile(context, inputStream, fileName, directoryType, mimeType, false);
    }

    private static File saveLegacyFile(
            Context context,
            InputStream inputStream,
            String fileName,
            String directoryType,
            String mimeType,
            boolean replaceExisting
    ) throws java.io.IOException {
        String safeName = (fileName == null || fileName.trim().isEmpty())
                ? GenerateName.generateUniqueName("document_")
                : fileName.trim().replace('/', '_').replace('\\', '_');

        boolean hasLegacyWritePermission = ContextCompat.checkSelfPermission(
                context, Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED;

        File targetDir = resolveLegacyDestinationDir(context, directoryType);
        if (targetDir == null) {
            throw new java.io.IOException("Unable to create legacy destination directory");
        }

        File destFile = replaceExisting
                ? new File(targetDir, safeName)
                : createUniqueFile(targetDir, safeName);
        File tempFile = replaceExisting
                ? new File(targetDir, ".tmp_" + System.currentTimeMillis() + "_" + safeName)
                : destFile;
        boolean saved = false;
        try (OutputStream outputStream = new FileOutputStream(tempFile)) {
            byte[] buffer = new byte[64 * 1024];
            int length;
            while ((length = inputStream.read(buffer)) > 0) {
                outputStream.write(buffer, 0, length);
            }
            outputStream.flush();
            if (replaceExisting && !tempFile.equals(destFile)) {
                if (destFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    destFile.delete();
                }
                if (!tempFile.renameTo(destFile)) {
                    throw new java.io.IOException("Unable to replace destination file");
                }
            }
            saved = true;
        } finally {
            if (!saved && tempFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
        }

        if (hasLegacyWritePermission) {
            MediaScannerConnection.scanFile(
                    context.getApplicationContext(),
                    new String[]{destFile.getAbsolutePath()},
                    new String[]{mimeType},
                    null
            );
        }
        return destFile;
    }

    private static File createUniqueFile(File dir, String fileName) {
        File candidate = new File(dir, fileName);
        if (!candidate.exists()) {
            return candidate;
        }
        int dotIdx = fileName.lastIndexOf('.');
        String base = dotIdx > 0 ? fileName.substring(0, dotIdx) : fileName;
        String ext = dotIdx > 0 ? fileName.substring(dotIdx) : "";
        int index = 1;
        while (candidate.exists()) {
            candidate = new File(dir, base + " (" + index + ")" + ext);
            index++;
        }
        return candidate;
    }



}
