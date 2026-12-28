package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import androidx.core.content.FileProvider;
import androidx.loader.content.Loader;


//import com.harsh.pdfstudio.CustomXmlParserFactory;
//import com.itextpdf.kernel.pdf.PdfDocument;
//import com.itextpdf.kernel.pdf.PdfPage;
//import com.itextpdf.kernel.pdf.PdfReader;
//import com.itextpdf.kernel.pdf.PdfWriter;
//import com.itextpdf.kernel.utils.XmlProcessorCreator;

import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

public class RotatingPDF {

    public interface ProgressCallback {
        void onPageProcessed(int pagesDone, int totalPages);
        default void onSaving() {}
    }

    public static Uri rotatePDF(
            Context context,
            Uri uri
    ) throws IOException {
        return rotatePDF(context, uri, 90, null);
    }

    /**
     * Rotates every page of the given PDF by {@code rotationDegrees} (normalized to a valid
     * PDF 90-degree multiple) and writes the result to a cache file exposed via FileProvider.
     */
    public static Uri rotatePDF(
            Context context,
            Uri uri,
            int rotationDegrees
    ) throws IOException {
        return rotatePDF(context, uri, rotationDegrees, null);
    }

    public static Uri rotatePDF(
            Context context,
            Uri uri,
            int rotationDegrees,
            ProgressCallback progressCallback
    ) throws IOException {

        int normalizedDelta = normalizeRotationDelta(rotationDegrees);
        File inputFile = copyUriToCache(context, uri);

        File outputFile = new File(
                context.getCacheDir(),
                com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("rotated_")
        );

        boolean success = false;
        try (PDDocument document = PDDocument.load(inputFile, MemoryUsageSetting.setupMixed(8L * 1024L * 1024L))) {

            int totalPages = document.getNumberOfPages();
            if (progressCallback != null) {
                progressCallback.onPageProcessed(0, totalPages);
            }

            int pagesDone = 0;
            for (PDPage page : document.getPages()) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new java.io.InterruptedIOException("PDF rotation cancelled");
                }

                int rotation = page.getRotation();

                page.setRotation((rotation + normalizedDelta) % 360);

                pagesDone++;
                if (progressCallback != null) {
                    progressCallback.onPageProcessed(pagesDone, totalPages);
                }
            }

            if (progressCallback != null) {
                progressCallback.onSaving();
            }

            document.save(outputFile);
            success = true;
        } finally {
            if (inputFile.exists()) {
                inputFile.delete();
            }
            if (!success && outputFile.exists()) {
                outputFile.delete();
            }
        }

        return FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".provider",
                outputFile
        );
    }

    /** Maps arbitrary integer degrees (including 0 and 360) to valid PDF page rotation steps. */
    public static int normalizeRotationDelta(int degrees) {
        int mod = ((degrees % 360) + 360) % 360;
        return ((mod + 45) / 90 * 90) % 360;
    }

    public static File copyUriToCache(Context context, Uri uri) throws IOException {

        String fileName = com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("input_");

        File outputFile = new File(
                context.getCacheDir(),
                fileName
        );

        try (
                InputStream inputStream =
                        context.getContentResolver()
                                .openInputStream(uri);

                FileOutputStream outputStream =
                        new FileOutputStream(outputFile)
        ) {

            if (inputStream == null) {
                throw new IOException("Unable to open input URI");
            }

            byte[] buffer = new byte[64 * 1024];

            int bytesRead;

            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }

            outputStream.flush();
        }

        return outputFile;
    }

}
