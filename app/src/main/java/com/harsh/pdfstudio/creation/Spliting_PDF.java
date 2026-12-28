package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.loader.content.Loader;

import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.utils.GenerateName;
import com.harsh.pdfstudio.utils.PdfBoxInitializer;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.vertlix.utils.file.File_Size;
import com.vertlix.utils.file.GetFileName;


import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.List;

public class Spliting_PDF {

    public static final class SplitCancelledException extends RuntimeException {
        public SplitCancelledException(InterruptedIOException cause) {
            super(cause != null ? cause.getMessage() : "PDF split cancelled", cause);
        }
    }

    public static Uri getSplitPDF(Context context,
                                  Uri pdfUri,
                                  int fromPage,
                                  int toPage ){
        if (context == null || pdfUri == null) {
            throw new IllegalArgumentException("Context and PDF Uri must not be null");
        }
        PdfBoxInitializer.ensureInitialized(context);

        File inputFile = null;
        File outputFile = null;
        boolean success = false;
        try {
            inputFile = com.harsh.pdfstudio.utils.FileCacheUtils.copyUriToCache(context, pdfUri);
            if (inputFile == null) {
                throw new IOException("Unable to open PDF input file");
            }
            try (PDDocument sourceDocument = PDDocument.load(inputFile, MemoryUsageSetting.setupTempFileOnly());
                 PDDocument outputDocument = new PDDocument(MemoryUsageSetting.setupTempFileOnly())) {

                for (int i = fromPage - 1; i < toPage; i++) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new InterruptedIOException("PDF split cancelled");
                    }
                    PDPage page = sourceDocument.getPage(i);
                    outputDocument.importPage(page);
                }

                outputFile = new File(com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context),
                        GenerateName.generateUniqueName(String.format("pg_%d_%d_splt_", fromPage, toPage)));

                outputDocument.save(outputFile);

                Uri outputUri = FileProvider.getUriForFile(
                        context, context.getPackageName() + ".provider", outputFile);
                success = true;
                return outputUri;
            }
        } catch (InterruptedIOException e) {
            Thread.currentThread().interrupt();
            throw new SplitCancelledException(e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        } finally {
            if (inputFile != null && inputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                inputFile.delete();
            }
            com.harsh.pdfstudio.processing.JobStorageLifecycleManager.unregisterProtectedSharedTempFile(inputFile);
            if (!success && outputFile != null && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
            }
        }
    }


    public interface SplitProgressCallback {
        void onPageSplit(int createdCount, int totalPages);
    }

    public static final class SplitBatchResult {
        public final ArrayList<FileItem> items;
        public final boolean partialOom;
        public final int requestedTotal;

        public SplitBatchResult(ArrayList<FileItem> items, boolean partialOom, int requestedTotal) {
            this.items = items;
            this.partialOom = partialOom;
            this.requestedTotal = requestedTotal;
        }
    }

    public static ArrayList<FileItem> getIndividualPDFs(Context context, Uri pdfUri){
        return getIndividualPDFsWithPartialOom(context, pdfUri, null).items;
    }

    public static SplitBatchResult getIndividualPDFsWithPartialOom(
            Context context,
            Uri pdfUri,
            SplitProgressCallback progressCallback
    ){
        if (context == null || pdfUri == null) {
            throw new IllegalArgumentException("Context and PDF Uri must not be null");
        }
        PdfBoxInitializer.ensureInitialized(context);

        ArrayList<FileItem> list = new ArrayList<>();
        List<File> createdFiles = new ArrayList<>();
        File inputFile = null;
        boolean success = false;
        boolean partialOom = false;
        int totalPages = 0;

        try {
            inputFile = com.harsh.pdfstudio.utils.FileCacheUtils.copyUriToCache(context, pdfUri);
            if (inputFile == null) {
                throw new IOException("Unable to open PDF input file");
            }
            try (PDDocument sourcePDF = PDDocument.load(inputFile, MemoryUsageSetting.setupMixed(4L * 1024L * 1024L))) {
                totalPages = sourcePDF.getNumberOfPages();
                if (progressCallback != null) {
                    progressCallback.onPageSplit(0, totalPages);
                }

                for (int i = 0; i < totalPages; i++) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new InterruptedIOException("Individual PDF split cancelled");
                    }
                    File outputFile = null;
                    boolean pageSaved = false;
                    PDDocument outputPDF = null;
                    try {
                        outputPDF = new PDDocument(MemoryUsageSetting.setupMixed(2L * 1024L * 1024L));
                        PDPage page = sourcePDF.getPage(i);
                        outputPDF.importPage(page);

                        String fileName = GenerateName.generateUniqueName(
                                String.format("pg_%d_splt_", i + 1)); // along with .pdf extension

                        outputFile = new File(com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context), fileName);
                        outputPDF.save(outputFile);

                        Uri uri = FileProvider.getUriForFile(
                                context, context.getPackageName() + ".provider", outputFile);

                        FileItem item = new FileItem(
                                GetFileName.getFileName(context, uri),
                                uri,
                                File_Size.getFileSize(context, uri),
                                1);

                        createdFiles.add(outputFile);
                        pageSaved = true;
                        list.add(item);
                        if (progressCallback != null) {
                            progressCallback.onPageSplit(list.size(), totalPages);
                        }
                    } catch (OutOfMemoryError oom) {
                        partialOom = true;
                        break;
                    } finally {
                        if (outputPDF != null) {
                            try {
                                outputPDF.close();
                            } catch (Throwable ignored) {
                            }
                            outputPDF = null;
                        }
                        if (!pageSaved && outputFile != null && outputFile.exists()) {
                            //noinspection ResultOfMethodCallIgnored
                            outputFile.delete();
                        }
                    }
                }

                if (partialOom) {
                    System.gc();
                }
                success = !list.isEmpty();
                return new SplitBatchResult(list, partialOom, totalPages);
            } catch (OutOfMemoryError oom) {
                System.gc();
                return new SplitBatchResult(list, true, totalPages);
            }
        } catch (InterruptedIOException e) {
            Thread.currentThread().interrupt();
            throw new SplitCancelledException(e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        } finally {
            if (inputFile != null && inputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                inputFile.delete();
            }
            com.harsh.pdfstudio.processing.JobStorageLifecycleManager.unregisterProtectedSharedTempFile(inputFile);
            if (!success && !partialOom) {
                for (File f : createdFiles) {
                    if (f != null && f.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                }
            }
        }
    }



}
