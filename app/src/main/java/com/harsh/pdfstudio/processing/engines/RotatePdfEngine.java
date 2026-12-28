package com.harsh.pdfstudio.processing.engines;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.harsh.pdfstudio.creation.RotatingPDF;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.processing.JobInputReference;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingEngine;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.List;

public class RotatePdfEngine implements PdfProcessingEngine {

    @NonNull
    @Override
    public ExecutionResult execute(
            @NonNull Context context,
            @NonNull ProcessingJobEntity job,
            @NonNull List<JobInputReference> inputs,
            @NonNull File attemptOutputFile,
            @NonNull PdfProcessingContract.ProgressReporter reporter
    ) throws PermanentProcessingException, IOException, InterruptedException {
        if (inputs.isEmpty()) {
            throw new PermanentProcessingException(PdfProcessingContract.ERR_INVALID_INPUT, "No PDF provided");
        }
        PdfEngineSupport.checkCancelled(reporter);

        JSONObject opts = PdfEngineSupport.parseOptions(job.getOptionsJson());
        int degrees = opts.optInt("degrees", 90);
        Uri inputUri = PdfEngineSupport.resolveInputUri(inputs.get(0));

        Uri cacheOutput = RotatingPDF.rotatePDF(
                context,
                inputUri,
                degrees,
                new RotatingPDF.ProgressCallback() {
                    @Override
                    public void onPageProcessed(int pagesDone, int totalPages) {
                        int pct = totalPages > 0 ? Math.min(95, (pagesDone * 95) / totalPages) : 0;
                        reporter.onProgress(pct, pagesDone, totalPages);
                        if (reporter.isCancelled()) {
                            Thread.currentThread().interrupt();
                        }
                    }

                    @Override
                    public void onSaving() {
                        reporter.onProgress(96, job.getTotalPages(), job.getTotalPages());
                    }
                }
        );

        PdfEngineSupport.checkCancelled(reporter);
        if (cacheOutput == null) {
            throw new PermanentProcessingException(PdfProcessingContract.ERR_CORRUPT_PDF, "Unable to rotate PDF");
        }

        String origName = inputs.get(0).displayName;
        String baseName = (origName != null && !origName.trim().isEmpty())
                ? origName.trim().replaceAll("(?i)\\.pdf$", "")
                : "document";
        String outFileName = baseName + "_rotated.pdf";

        return PdfEngineSupport.validateAndPublishPdfUri(
                context, job.getJobId(), cacheOutput, attemptOutputFile, outFileName
        );
    }
}
