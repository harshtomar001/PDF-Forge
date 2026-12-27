package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.Locale;

/**
 * Lightweight SharedPreferences-backed store mapping saved PDF URIs and filenames
 * to the PDF Forge tool that created them (e.g., "Image to PDF", "Compress PDF", "OCR PDF").
 */
public final class HistorySourceStore {

    private static final String PREFS_NAME = "history_source_prefs";
    private static final String KEY_URI_PREFIX = "uri:";
    private static final String KEY_NAME_PREFIX = "name:";

    private HistorySourceStore() {
    }

    public static void record(
            @Nullable Context context,
            @Nullable String pdfUri,
            @Nullable String fileName,
            @Nullable String toolSource
    ) {
        if (context == null || toolSource == null || toolSource.trim().isEmpty()) {
            return;
        }
        String normalized = toolSource.trim();
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        if (pdfUri != null && !pdfUri.trim().isEmpty()) {
            editor.putString(KEY_URI_PREFIX + pdfUri.trim(), normalized);
        }
        if (fileName != null && !fileName.trim().isEmpty()) {
            editor.putString(KEY_NAME_PREFIX + fileName.trim(), normalized);
        }
        editor.apply();
    }

    @NonNull
    public static String resolveSourceLabel(
            @Nullable Context context,
            @Nullable String pdfUri,
            @Nullable String fileName
    ) {
        if (context != null) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (pdfUri != null && !pdfUri.trim().isEmpty()) {
                String byUri = prefs.getString(KEY_URI_PREFIX + pdfUri.trim(), null);
                if (byUri != null && !byUri.trim().isEmpty()) {
                    return byUri;
                }
            }
            if (fileName != null && !fileName.trim().isEmpty()) {
                String byName = prefs.getString(KEY_NAME_PREFIX + fileName.trim(), null);
                if (byName != null && !byName.trim().isEmpty()) {
                    return byName;
                }
            }
        }
        return inferFromString(fileName, pdfUri);
    }

    @NonNull
    public static String inferFromString(@Nullable String fileName, @Nullable String uriString) {
        String combined = ((fileName != null ? fileName : "") + " " + (uriString != null ? uriString : ""))
                .toLowerCase(Locale.US);
        if (combined.contains("watermark")) return "Watermark PDF";
        if (combined.contains("unlock")) return "Unlock PDF";
        if (combined.contains("lock")) return "Lock PDF";
        if (combined.contains("number") || combined.contains("pg_num")) return "Page Numbers";
        if (combined.contains("ocr")) return "OCR PDF";
        if (combined.contains("merge") || combined.contains("mrg_")) return "Merge PDF";
        if (combined.contains("compress") || combined.contains("cmp_")) return "Compress PDF";
        if (combined.contains("split") || combined.contains("splt_")) return "Split PDF";
        if (combined.contains("rotate") || combined.contains("rot_")) return "Rotate PDF";
        if (combined.contains("reverse") || combined.contains("rev_")) return "Reverse PDF";
        if (combined.contains("edit") || combined.contains("sign")) return "Edit PDF";
        if (combined.contains("docx")) return "DOC to PDF";
        if (combined.contains("pptx")) return "PPT to PDF";
        if (combined.contains("img") || combined.contains("image") || combined.contains("crt_")
                || combined.contains("scan") || combined.contains("receipt")) {
            return "Image to PDF";
        }
        return "PDF Document";
    }
}
