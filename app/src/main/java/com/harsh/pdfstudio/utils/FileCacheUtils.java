package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public class FileCacheUtils {

    private static final String TAG = "FileCacheUtils";

    public static File getSharedCacheDir(Context context) {
        File dir = new File(context.getCacheDir(), "shared_cache");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File getSharedExportsDir(Context context) {
        File ext = context.getExternalFilesDir(null);
        File dir = ext != null
                ? new File(ext, "PDFStudio")
                : new File(context.getFilesDir(), "generated_pdfs");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File copyUriToCache(
            Context context,
            Uri uri
    ) throws IOException {
        return copyUriToCache(context, uri, "input_");
    }

    public static File copyUriToCache(
            Context context,
            Uri uri,
            String prefix
    ) throws IOException {

        String safePrefix = (prefix == null || prefix.isEmpty()) ? "input_" : prefix;
        String fileName = GenerateName.generateUniqueName(safePrefix);

        File inputFile = new File(
                context.getCacheDir(),
                fileName
        );
        com.harsh.pdfstudio.processing.JobStorageLifecycleManager.registerProtectedSharedTempFile(inputFile);

        boolean copied = false;
        try (
                InputStream inputStream =
                        context.getContentResolver()
                                .openInputStream(uri);

                OutputStream outputStream =
                        new FileOutputStream(inputFile)
        ) {

            if (inputStream == null) {
                throw new IOException(
                        "Unable to open input URI"
                );
            }

            byte[] buffer = new byte[64 * 1024];

            int bytesRead;

            while ((bytesRead =
                    inputStream.read(buffer)) != -1) {

                outputStream.write(
                        buffer,
                        0,
                        bytesRead
                );
            }

            outputStream.flush();
            copied = true;
        } finally {
            if (!copied) {
                if (inputFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    inputFile.delete();
                }
                com.harsh.pdfstudio.processing.JobStorageLifecycleManager.unregisterProtectedSharedTempFile(inputFile);
            }
        }

        return inputFile;
    }
}