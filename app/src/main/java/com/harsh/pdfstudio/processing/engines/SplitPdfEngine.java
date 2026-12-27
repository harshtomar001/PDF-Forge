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

        reporter.onProgress(10, 0, 1);

        if (!splitIndividual) {
            Uri cacheOut = Spliting_PDF.getSplitPDF(context, inputUri, fromPage, toPage);
            PdfEngineSupport.checkCancelled(reporter);
            if (cacheOut == null) {
                throw new PermanentProcessingException(PdfProcessingContract.ERR_CORRUPT_PDF, "Failed to split PDF");
            }
            return PdfEngineSupport.validateAndPublishPdfUri(
                    context, job.getJobId(), cacheOut, attemptOutputFile, "split.pdf"
            );
        }

        ArrayList<FileItem> items = Spliting_PDF.getIndividualPDFs(context, inputUri);
        PdfEngineSupport.checkCancelled(reporter);
        if (items == null || items.isEmpty()) {
            throw new PermanentProcessingException(PdfProcessingContract.ERR_CORRUPT_PDF, "Failed to split PDF pages");
        }

        JSONArray outputUris = new JSONArray();
        int total = items.size();
        for (int i = 0; i < total; i++) {
            PdfEngineSupport.checkCancelled(reporter);
            FileItem item = items.get(i);
            File tempPageFile = JobOutputContract.createAttemptStagingFile(context, job.getJobId(), i + 1, ".pdf");
            ExecutionResult published = PdfEngineSupport.validateAndPublishPdfUri(
                    context, job.getJobId(), item.getUri(), tempPageFile, "split_page_" + (i + 1) + ".pdf"
            );
            outputUris.put(published.outputReference);
            reporter.onProgress(Math.min(99, 10 + ((i + 1) * 89) / total), i + 1, total);
        }

        return new ExecutionResult(outputUris.toString(), total);
    }
}
