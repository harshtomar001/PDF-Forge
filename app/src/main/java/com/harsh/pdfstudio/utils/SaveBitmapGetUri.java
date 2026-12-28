package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;

public class SaveBitmapGetUri {

    public static Uri getBitmapUri(Context context, Bitmap bitmap) throws IOException {
        if (context == null || bitmap == null || bitmap.isRecycled()) {
            throw new IOException("Context or bitmap is invalid");
        }

        File outputFile = new File(FileCacheUtils.getSharedCacheDir(context), System.currentTimeMillis() + ".jpg");
        boolean success = false;
        try (FileOutputStream out = new FileOutputStream(outputFile)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                throw new IOException("Failed to compress bitmap");
            }
            out.flush();
            Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".provider", outputFile);
            success = true;
            return uri;
        } finally {
            if (!success && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
            }
        }
    }


}
