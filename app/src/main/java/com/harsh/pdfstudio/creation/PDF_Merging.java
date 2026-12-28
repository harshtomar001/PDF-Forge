package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.core.content.FileProvider;

import com.harsh.pdfstudio.model.FileItem;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;

public class PDF_Merging {

    private static final String TAG = "PDF_MERGE";

    public static FileItem mergePDFs(Context context, ArrayList<FileItem> pdfUris) {
        if (context == null || pdfUris == null || pdfUris.isEmpty()) {
            return null;
        }
        com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(context);

        ArrayList<InputStream> inputStreams = new ArrayList<>();
        File outputFile = null;
        boolean success = false;

        try {
            File outputDir = new File(context.getExternalFilesDir(null), "PDFStudio");
            if (!outputDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputDir.mkdirs();
            }

            outputFile = new File(outputDir, com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("mrg_"));

            PDFMergerUtility merger = new PDFMergerUtility();
            boolean hasMerged = false;

            for (FileItem item : pdfUris) {
                if (Thread.currentThread().isInterrupted()) {
                    return null;
                }
                if (item == null || item.getUri() == null) {
                    continue;
                }
                Uri uri = item.getUri();
                try {
                    InputStream is = context.getContentResolver().openInputStream(uri);
                    if (is == null) {
                        com.harsh.pdfstudio.utils.SafeLog.e(TAG, "InputStream null: " + com.harsh.pdfstudio.utils.SafeLog.redactUri(uri), null);
                        continue;
                    }
                    // PDFBox 2.0 PDFMergerUtility requires InputStreams to remain open
                    // until mergeDocuments() finishes consuming all COS streams.
                    merger.addSource(is);
                    inputStreams.add(is);
                    hasMerged = true;
                } catch (Exception e) {
                    com.harsh.pdfstudio.utils.SafeLog.e(TAG, "Error reading PDF: " + com.harsh.pdfstudio.utils.SafeLog.redactUri(uri), e);
                }
            }

            if (!hasMerged || Thread.currentThread().isInterrupted()) {
                return null;
            }

            try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                merger.setDestinationStream(fos);
                merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly());
                fos.flush();
            } finally {
                // Close all source streams immediately after mergeDocuments() completes,
                // before any page-count inspection or FileProvider URI publication.
                closeStreams(inputStreams);
            }

            if (Thread.currentThread().isInterrupted()
                    || !outputFile.exists()
                    || outputFile.length() == 0) {
                com.harsh.pdfstudio.utils.SafeLog.e(TAG, "Merge failed, cancelled, or produced empty file", null);
                return null;
            }

            int pageCount = countPagesDirect(outputFile);
            long fileSize = outputFile.length();

            Uri outputUri = FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".provider",
                    outputFile
            );

            String filename = outputFile.getName();
            int lastIndex = filename.lastIndexOf('.');
            String fileName = lastIndex > 0 ? filename.substring(0, lastIndex) : filename;

            success = true;
            return new FileItem(fileName, outputUri, fileSize, pageCount);

        } catch (Exception e) {
            com.harsh.pdfstudio.utils.SafeLog.e(TAG, "Fatal error", e);
        } finally {
            closeStreams(inputStreams);
            if (!success && outputFile != null && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
            }
        }

        return null;
    }

    private static int countPagesDirect(File pdfFile) {
        try (ParcelFileDescriptor pfd =
                     ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {
            return renderer.getPageCount();
        } catch (Exception e) {
            com.harsh.pdfstudio.utils.SafeLog.e(TAG, "Unable to count merged pages directly", e);
            return 0;
        }
    }

    private static void closeStreams(ArrayList<InputStream> inputStreams) {
        for (InputStream is : inputStreams) {
            try {
                if (is != null) {
                    is.close();
                }
            } catch (Exception ignored) {
            }
        }
        inputStreams.clear();
    }
}
