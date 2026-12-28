package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import androidx.core.content.FileProvider;
//import com.harsh.pdfstudio.CustomXmlParserFactory;
//import com.itextpdf.kernel.pdf.PdfDocument;
//import com.itextpdf.kernel.pdf.PdfReader;
//import com.itextpdf.kernel.pdf.PdfWriter;
//import com.itextpdf.kernel.utils.PdfMerger;
//import com.itextpdf.kernel.utils.XmlProcessorCreator;
import com.harsh.pdfstudio.utils.FileCacheUtils;
import com.harsh.pdfstudio.utils.GenerateName;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public class ReversingPDF {

    private static final String TAG = "ReversingPDF";

    public interface ProgressCallback {
        void onPageProcessed(int pagesDone, int totalPages);
        default void onSaving() {}
    }

    public static Uri reversePDF(
            Context context,
            Uri uri
    ) {
        return reversePDF(context, uri, null);
    }

    public static Uri reversePDF(
            Context context,
            Uri uri,
            ProgressCallback progressCallback
    ) {

        File inputFile = null;
        File outputFile = null;
        boolean success = false;

        try {
            com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(context);


            inputFile =
                    FileCacheUtils.copyUriToCache(
                            context,
                            uri
                    );


            outputFile = new File(
                    FileCacheUtils.getSharedCacheDir(context),
                    GenerateName.generateUniqueName("rev_")
                    );



            try (
                    PDDocument sourceDocument =
                            PDDocument.load(inputFile, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupMixed(8L * 1024L * 1024L));

                    PDDocument outputDocument =
                            new PDDocument(com.tom_roush.pdfbox.io.MemoryUsageSetting.setupMixed(8L * 1024L * 1024L))
            ) {

                int totalPages =
                        sourceDocument.getNumberOfPages();

                if (progressCallback != null) {
                    progressCallback.onPageProcessed(0, totalPages);
                }

                int pagesDone = 0;
                for (
                        int i = totalPages - 1;
                        i >= 0;
                        i--
                ) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new java.io.InterruptedIOException("PDF reversal cancelled");
                    }

                    PDPage sourcePage =
                            sourceDocument.getPage(i);

                    PDPage importedPage =
                            outputDocument.importPage(
                                    sourcePage
                            );

                    importedPage.setRotation(
                            sourcePage.getRotation()
                    );

                    pagesDone++;
                    if (progressCallback != null) {
                        progressCallback.onPageProcessed(pagesDone, totalPages);
                    }
                }

                if (progressCallback != null) {
                    progressCallback.onSaving();
                }

                outputDocument.save(
                        outputFile
                );
            }


            if (
                    !outputFile.exists()
                            || outputFile.length() == 0
            ) {

                com.harsh.pdfstudio.utils.SafeLog.e(
                        TAG,
                        "Output PDF is empty",
                        null
                );

                return null;
            }

            success = true;
            return FileProvider.getUriForFile(
                    context,
                    context.getPackageName()
                            + ".provider",
                    outputFile
            );


        } catch (Exception | OutOfMemoryError e) {

            com.harsh.pdfstudio.utils.SafeLog.e(
                    TAG,
                    "PDF reversal failed",
                    e
            );

            return null;
        } finally {
            if (inputFile != null && inputFile.exists()) {
                inputFile.delete();
            }
            com.harsh.pdfstudio.processing.JobStorageLifecycleManager.unregisterProtectedSharedTempFile(inputFile);
            if (!success && outputFile != null && outputFile.exists()) {
                outputFile.delete();
            }
        }
    }
}