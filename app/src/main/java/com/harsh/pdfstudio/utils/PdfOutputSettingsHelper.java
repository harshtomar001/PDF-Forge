package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.harsh.pdfstudio.managers.SettingsManager;
import com.harsh.pdfstudio.ui.PdfViewerActivity;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Centralized post-generation pipeline enforcing:
 * - Save Generated PDFs Automatically (without overwriting existing files)
 * - Open PDF After Creation (navigates directly to the generated output)
 */
public final class PdfOutputSettingsHelper {

    private static final Set<String> HANDLED_KEYS = ConcurrentHashMap.newKeySet();

    private PdfOutputSettingsHelper() {
    }

    public static void applyOnOutputReady(
            @NonNull Fragment fragment,
            @Nullable Uri pdfUri,
            @Nullable String fileName,
            int pageCount,
            @Nullable String fileSize,
            @Nullable String toolSource
    ) {
        if (!fragment.isAdded() || pdfUri == null) {
            return;
        }
        String key = fragment.getClass().getName() + "::" + pdfUri;
        if (!HANDLED_KEYS.add(key)) {
            return;
        }
        if (HANDLED_KEYS.size() > 200) {
            HANDLED_KEYS.clear();
            HANDLED_KEYS.add(key);
        }

        Context context = fragment.requireContext();
        Context appCtx = context.getApplicationContext();
        SettingsManager settings = new SettingsManager(appCtx);

        if (settings.isSaveGeneratedPdfsEnabled()) {
            String safeName = (fileName != null && !fileName.trim().isEmpty())
                    ? fileName.trim()
                    : GenerateName.generateUniqueName("document_");
            if (!safeName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
                safeName += ".pdf";
            }
            String safeSize = fileSize != null ? fileSize : Byte_MB.convertByte(File_Size.getFileSize(appCtx, pdfUri));
            int safePages = Math.max(1, pageCount);
            final String finalName = safeName;
            AppExecutors.diskIo().execute(() ->
                    SaveFile.savePDF(appCtx, pdfUri, finalName, safePages, safeSize, false, toolSource, false)
            );
        }

        if (settings.isOpenPdfAfterCreationEnabled()) {
            Intent viewer = new Intent(context, PdfViewerActivity.class);
            viewer.putExtra("pdf_uri", pdfUri);
            viewer.putExtra("mode", "view");
            viewer.setData(pdfUri);
            viewer.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            fragment.startActivity(viewer);
        }
    }
}
