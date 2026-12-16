package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

public class GetFileName {

    public static String getFileName(Context context, Uri uri) {
        String fileName = "Unknown file";

        if (context == null || uri == null) return fileName;

        Cursor cursor = null;
        try {
            cursor = context.getContentResolver()
                    .query(uri, null, null, null, null);
        } catch (Exception e) {
            SafeLog.w("GetFileName", "Unable to query display name for URI: " + SafeLog.redactUri(uri), e);
        }

        if (cursor != null) {
            try {
                if (cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex != -1) {
                        String queried = cursor.getString(nameIndex);
                        if (queried != null && !queried.trim().isEmpty()) {
                            fileName = queried;
                        }
                    }
                }
            } catch (Exception e) {
                android.util.Log.w("GetFileName", "Failed reading display name from cursor", e);
            } finally {
                cursor.close();
            }
        } else {
            String path = uri.getPath();
            if (path != null && !path.isEmpty()) {
                int cut = path.lastIndexOf('/');
                String segment = (cut != -1) ? path.substring(cut + 1) : path;
                if (!segment.trim().isEmpty()) {
                    fileName = segment;
                }
            }
        }

        return fileName;
    }
}
