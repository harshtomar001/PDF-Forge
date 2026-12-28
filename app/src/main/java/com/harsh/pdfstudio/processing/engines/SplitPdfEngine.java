package com.harsh.pdfstudio.processing.engines;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.harsh.pdfstudio.creation.Spliting_PDF;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.processing.JobInputReference;
import com.harsh.pdfstudio.processing.JobOutputContract;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingEngine;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class SplitPdfEngine implements PdfProcessingEngine {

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
        boolean splitIndividual = opts.optBoolean("splitIndividual", false);
        int fromPage = opts.optInt("fromPage", 1);
        int toPage = opts.optInt("toPage", 1);
        Uri inputUri = PdfEngineSupport.resolveInputUri(inputs.get(0));

        reporter.onProgress(0, 0, 0);

        if (!splitIndividual) {
            final Uri cacheOut;
            try {
                cacheOut = Spliting_PDF.getSplitPDF(context, inputUri, fromPage, toPage);
            } catch (Spliting_PDF.SplitCancelledException cancelled) {
                Thread.currentThread().interrupt();
                throw new InterruptedException("PDF split cancelled");
            }
            try {
                PdfEngineSupport.checkCancelled(reporter);
                if (cacheOut == null) {
                    throw new PermanentProcessingException(PdfProcessingContract.ERR_CORRUPT_PDF, "Failed to split PDF");
                }
                return PdfEngineSupport.validateAndPublishPdfUri(
                        context, job.getJobId(), cacheOut, attemptOutputFile, "split.pdf"
                );
            } finally {
                deleteIntermediateCacheUri(context, cacheOut);
            }
        }

        final Spliting_PDF.SplitBatchResult batch;
        try {
            batch = Spliting_PDF.getIndividualPDFsWithPartialOom(
                    context,
                    inputUri,
                    (created, total) -> {
                        int safeTotal = Math.max(1, total);
                        int pct = Math.min(90, 5 + (created * 85) / safeTotal);
                        reporter.onProgress(pct, created, safeTotal);
                    }
            );
        } catch (Spliting_PDF.SplitCancelledException cancelled) {
            Thread.currentThread().interrupt();
            throw new InterruptedException("PDF split cancelled");
        }
        PdfEngineSupport.checkCancelled(reporter);
        ArrayList<FileItem> items = batch.items;
        if (items == null || items.isEmpty()) {
            if (batch.partialOom) {
                throw new PermanentProcessingException(
                        PdfProcessingContract.ERR_OOM,
                        "Not enough memory to split this PDF."
                );
            }
            throw new PermanentProcessingException(PdfProcessingContract.ERR_CORRUPT_PDF, "Failed to split PDF pages");
        }

        JSONArray outputUris = new JSONArray();
        int createdCount = items.size();
        int reportedTotal = Math.max(createdCount, batch.requestedTotal);
        boolean[] publishedFlags = new boolean[createdCount];
        try {
            for (int i = 0; i < createdCount; i++) {
                PdfEngineSupport.checkCancelled(reporter);
                FileItem item = items.get(i);
                File tempPageFile = JobOutputContract.createAttemptStagingFile(context, job.getJobId(), i + 1, ".pdf");
                ExecutionResult published = PdfEngineSupport.validateAndPublishPdfUri(
                        context, job.getJobId(), item.getUri(), tempPageFile, "split_page_" + (i + 1) + ".pdf"
                );
                publishedFlags[i] = true;
                deleteIntermediateCacheUri(context, item.getUri());
                outputUris.put(published.outputReference);
                reporter.onProgress(Math.min(99, 90 + ((i + 1) * 9) / createdCount), createdCount, reportedTotal);
            }
        } finally {
            for (int i = 0; i < createdCount; i++) {
                if (!publishedFlags[i] && items.get(i) != null) {
                    deleteIntermediateCacheUri(context, items.get(i).getUri());
                }
            }
        }

        if (batch.partialOom) {
            try {
                JSONObject partialResult = new JSONObject();
                partialResult.put("uris", outputUris);
                partialResult.put("partialOom", true);
                partialResult.put("createdCount", createdCount);
                partialResult.put("requestedTotal", reportedTotal);
                partialResult.put(
                        "warningMessage",
                        "Due to low memory (OOM), only " + createdCount + " of " + reportedTotal
                                + " PDFs were created. The remaining PDFs could not be created."
                );
                return new ExecutionResult(partialResult.toString(), createdCount);
            } catch (Exception ignored) {
            }
        }

        return new ExecutionResult(outputUris.toString(), createdCount);
    }

    private static void deleteIntermediateCacheUri(@NonNull Context context, Uri uri) {
        if (uri == null) return;
        File file = com.harsh.pdfstudio.storage.AppStorageManager.resolveAppPrivateFile(context, uri);
        if (file == null || !file.exists() || !file.isFile()) return;
        try {
            String sharedCacheCanon = new File(context.getCacheDir(), "shared_cache").getCanonicalPath();
            if (file.getCanonicalPath().startsWith(sharedCacheCanon + File.separator)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        } catch (IOException ignored) {
        }
    }
}
