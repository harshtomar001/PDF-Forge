package com.harsh.pdfstudio.utils;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.ui.ImageViewActivity;
import com.harsh.pdfstudio.ui.PdfViewerActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Resolves file types (PDF, Image, Text) for History & Recent Files items,
 * formats type-specific labels/badges, and routes clicks to the appropriate viewer.
 */
public final class HistoryFileTypeHelper {

    public enum FileKind {
        PDF,
        IMAGE,
        TEXT
    }

    private static final int MAX_TEXT_PREVIEW_BYTES = 64 * 1024;

    private HistoryFileTypeHelper() {
    }

    @NonNull
    public static FileKind detectKind(@Nullable String fileName, @Nullable String uriStr) {
        String nameLower = fileName != null ? fileName.trim().toLowerCase(Locale.ROOT) : "";
        String uriLower = uriStr != null ? uriStr.trim().toLowerCase(Locale.ROOT) : "";

        if (nameLower.endsWith(".txt") || nameLower.endsWith(".text")
                || nameLower.endsWith(".log") || nameLower.endsWith(".csv")
                || uriLower.endsWith(".txt")) {
            return FileKind.TEXT;
        }

        if (nameLower.endsWith(".jpg") || nameLower.endsWith(".jpeg")
                || nameLower.endsWith(".png") || nameLower.endsWith(".webp")
                || nameLower.endsWith(".bmp") || nameLower.endsWith(".gif")
                || nameLower.endsWith(".heic")
                || uriLower.contains("/images/media")) {
            return FileKind.IMAGE;
        }

        return FileKind.PDF;
    }

    @NonNull
    public static String getCornerBadgeText(@Nullable String fileName, @NonNull FileKind kind) {
        if (kind == FileKind.TEXT) {
            return "TXT";
        }
        if (kind == FileKind.IMAGE) {
            String ext = extractUpperExtension(fileName);
            if ("JPEG".equals(ext)) return "JPG";
            return ext.isEmpty() ? "IMG" : ext;
        }
        return "PDF";
    }

    @NonNull
    public static String getSecondaryMetaLabel(
            @Nullable String fileName,
            @NonNull FileKind kind,
            int pdfPages
    ) {
        if (kind == FileKind.TEXT) {
            return "Text File";
        }
        if (kind == FileKind.IMAGE) {
            String ext = extractUpperExtension(fileName);
            if ("JPEG".equals(ext)) ext = "JPG";
            return ext.isEmpty() ? "Image" : ext + " Image";
        }
        return pdfPages + " Pages";
    }

    public static void openHistoryItem(
            @NonNull Context context,
            @NonNull Uri uri,
            @Nullable String fileName,
            @NonNull FileKind kind
    ) {
        if (!SafUriPermissionHelper.isUriReadable(context, uri)) {
            Toast.makeText(
                    context,
                    "File is no longer accessible or permission was revoked",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (kind == FileKind.IMAGE) {
            Intent intent = new Intent(context, ImageViewActivity.class);
            intent.putExtra("image_uri", uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(intent);
            return;
        }

        if (kind == FileKind.TEXT) {
            openTextPreviewDialog(context, uri, fileName);
            return;
        }

        Intent intent = new Intent(context, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", uri);
        intent.putExtra("mode", "view");
        intent.setData(uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(intent);
    }

    private static void openTextPreviewDialog(
            @NonNull Context context,
            @NonNull Uri uri,
            @Nullable String fileName
    ) {
        final Context appCtx = context.getApplicationContext();
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final String title = (fileName != null && !fileName.trim().isEmpty()) ? fileName : "Text File";

        AppExecutors.diskIo().execute(() -> {
            String content = readTextPreview(appCtx, uri);
            mainHandler.post(() -> {
                if (content == null) {
                    openExternalTextViewer(context, uri);
                    return;
                }
                new MaterialAlertDialogBuilder(context)
                        .setTitle(title)
                        .setMessage(content.isEmpty() ? "(Empty file)" : content)
                        .setPositiveButton("Close", null)
                        .setNeutralButton("Copy", (d, w) -> {
                            ClipboardManager cb = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cb != null) {
                                cb.setPrimaryClip(ClipData.newPlainText(title, content));
                                Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Open With", (d, w) -> openExternalTextViewer(context, uri))
                        .show();
            });
        });
    }

    private static void openExternalTextViewer(@NonNull Context context, @NonNull Uri uri) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "text/plain");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(Intent.createChooser(intent, "Open Text File"));
        } catch (Exception e) {
            Toast.makeText(context, "No app available to open text file", Toast.LENGTH_SHORT).show();
        }
    }

    @Nullable
    private static String readTextPreview(@NonNull Context context, @NonNull Uri uri) {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int read;
            boolean truncated = false;
            while ((read = is.read(buf)) != -1) {
                int toWrite = Math.min(read, MAX_TEXT_PREVIEW_BYTES - total);
                if (toWrite > 0) {
                    baos.write(buf, 0, toWrite);
                    total += toWrite;
                }
                if (total >= MAX_TEXT_PREVIEW_BYTES) {
                    truncated = true;
                    break;
                }
            }
            String text = new String(baos.toByteArray(), StandardCharsets.UTF_8);
            return truncated ? text + "\n\n… (truncated)" : text;
        } catch (Exception e) {
            return null;
        }
    }

    @NonNull
    private static String extractUpperExtension(@Nullable String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot >= fileName.length() - 1) return "";
        String ext = fileName.substring(dot + 1).trim().toUpperCase(Locale.ROOT);
        return ext.length() > 4 ? "" : ext;
    }
}
