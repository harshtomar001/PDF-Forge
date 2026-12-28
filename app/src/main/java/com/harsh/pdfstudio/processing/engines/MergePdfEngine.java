package com.harsh.pdfstudio.processing.engines;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.MergePdfErrorItem;
import com.harsh.pdfstudio.model.MergePdfItem;
import com.harsh.pdfstudio.model.MergePdfOptions;
import com.harsh.pdfstudio.model.MergeResult;
import com.harsh.pdfstudio.processing.JobInputReference;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingEngine;
import com.harsh.pdfstudio.renderer.MergePdfRenderer;
import com.harsh.pdfstudio.ui.MergePdfActivity;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Background adapter for PDF merging via {@link MergePdfRenderer}.
 */
public class MergePdfEngine implements PdfProcessingEngine {

    @NonNull
    @Override
    public ExecutionResult execute(
            @NonNull Context context,
            @NonNull ProcessingJobEntity job,
            @NonNull List<JobInputReference> inputs,
            @NonNull File attemptOutputFile,
            @NonNull PdfProcessingContract.ProgressReporter reporter
    ) throws PermanentProcessingException, IOException, InterruptedException {
        if (inputs.size() < 2) {
            throw new PermanentProcessingException(
                    PdfProcessingContract.ERR_INVALID_INPUT,
                    "At least 2 PDF files are required to merge"
            );
        }
        PdfEngineSupport.checkCancelled(reporter);

        JSONObject opts = PdfEngineSupport.parseOptions(job.getOptionsJson());
        String outName = opts.optString("outputFileName", com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("merged_"));
        if (!outName.endsWith(".pdf")) {
            outName = outName + ".pdf";
        }

        MergePdfActivity.PageSizeMode sizeMode = parseEnum(
                opts.optString("pageSizeMode", MergePdfActivity.PageSizeMode.ORIGINAL.name()),
                MergePdfActivity.PageSizeMode.class,
                MergePdfActivity.PageSizeMode.ORIGINAL
        );
        MergePdfActivity.PageMargin margin = parseEnum(
                opts.optString("margin", MergePdfActivity.PageMargin.NONE.name()),
                MergePdfActivity.PageMargin.class,
                MergePdfActivity.PageMargin.NONE
        );

        List<MergePdfItem> items = new ArrayList<>(inputs.size());
        for (JobInputReference ref : inputs) {
            Uri resolved = PdfEngineSupport.resolveInputUri(ref);
            items.add(new MergePdfItem(resolved, ref.displayName, 0L));
        }

        reporter.onProgress(0, 0, 0);
        MergePdfRenderer renderer = new MergePdfRenderer();
        MergeResult result;
        try {
            result = renderer.render(
                    context,
                    items,
                    new MergePdfOptions(sizeMode, margin),
                    (pagesDone, totalPages) -> {
                        int safeTotal = Math.max(1, totalPages);
                        int pct = Math.min(95, 5 + (int) Math.round((pagesDone * 90.0) / safeTotal));
                        reporter.onProgress(pct, pagesDone, safeTotal);
                    }
            );
        } catch (InterruptedIOException ie) {
            InterruptedException interrupted = new InterruptedException("Merge cancelled");
            interrupted.initCause(ie);
            throw interrupted;
        } catch (InterruptedException ie) {
            throw ie;
        } catch (IOException ioe) {
            throw ioe;
        } catch (OutOfMemoryError oom) {
            throw oom;
        } catch (Throwable e) {
            throw new PermanentProcessingException(
                    PdfProcessingContract.ERR_CORRUPT_PDF,
                    e.getMessage() != null ? e.getMessage() : "PDF merge failed"
            );
        }

        PdfEngineSupport.checkCancelled(reporter);

        if (result == null || result.getStatus() == MergeResult.Status.ERROR || result.getFileItem() == null) {
            MergePdfErrorItem err = result != null ? result.getErrorItem() : null;
            String msg = err != null && err.getMessage() != null ? err.getMessage() : "PDF merge failed";
            String errorCode = mapMergeErrorCode(err != null ? err.getErrorType() : null);
            throw new PermanentProcessingException(errorCode, msg);
        }

        FileItem item = result.getFileItem();
        Uri outUri = item.getUri();
        if (outUri == null) {
            throw new PermanentProcessingException(PdfProcessingContract.ERR_CORRUPT_PDF, "Merged PDF URI is null");
        }

        reporter.onProgress(96, Math.max(1, item.getPageCount()), Math.max(1, item.getPageCount()));
        if ("file".equalsIgnoreCase(outUri.getScheme()) && outUri.getPath() != null) {
            return PdfEngineSupport.validateAndPublishPdfFile(
                    context, job.getJobId(), new File(outUri.getPath()), outName
            );
        }
        return PdfEngineSupport.validateAndPublishPdfUri(
                context, job.getJobId(), outUri, attemptOutputFile, outName
        );
    }

    private static String mapMergeErrorCode(MergePdfRenderer.MergeErrorType errorType) {
        if (errorType == null) {
            return PdfProcessingContract.ERR_CORRUPT_PDF;
        }
        switch (errorType) {
            case PASSWORD_PROTECTED:
                return PdfProcessingContract.ERR_PASSWORD_PROTECTED;
            case OUT_OF_MEMORY:
                return PdfProcessingContract.ERR_OOM;
            case INPUT_FILE_READ_ERROR:
                return PdfProcessingContract.ERR_INVALID_INPUT;
            case OUTPUT_DIRECTORY_ERROR:
            case OUTPUT_CREATION_ERROR:
                return PdfProcessingContract.ERR_STORAGE;
            case CORRUPTED_PDF:
            case UNKNOWN:
            default:
                return PdfProcessingContract.ERR_CORRUPT_PDF;
        }
    }

    private static <E extends Enum<E>> E parseEnum(String name, Class<E> enumClass, E fallback) {
        try {
            return Enum.valueOf(enumClass, name);
        } catch (Exception e) {
            return fallback;
        }
    }
}
