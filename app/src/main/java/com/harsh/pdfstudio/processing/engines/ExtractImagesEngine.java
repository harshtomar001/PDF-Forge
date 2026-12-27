package com.harsh.pdfstudio.processing.engines;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.harsh.pdfstudio.creation.ExtractPDF;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.processing.JobInputReference;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingEngine;
import com.harsh.pdfstudio.utils.Page_Count;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Background adapter for PDF-to-Image extraction via {@link ExtractPDF}.
 * Publishes extracted image URIs as a JSON array string in {@link ExecutionResult#outputReference}.
 */
public class ExtractImagesEngine implements PdfProcessingEngine {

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

        Uri inputUri = PdfEngineSupport.resolveInputUri(inputs.get(0));
        int pageCount = Page_Count.getPdfPageCount(context, inputUri);
        if (pageCount <= 0) {
            throw new PermanentProcessingException(
                    PdfProcessingContract.ERR_CORRUPT_PDF,
                    "Unable to read PDF page count"
            );
        }

        JSONObject opts = PdfEngineSupport.parseOptions(job.getOptionsJson());
        int first = Math.max(1, opts.optInt("firstPage", 1));
        int last = Math.min(pageCount, opts.optInt("lastPage", pageCount));
        if (first > last) {
            throw new PermanentProcessingException(
                    PdfProcessingContract.ERR_INVALID_INPUT,
                    "Invalid page range: " + first + "-" + last
            );
        }

        String format = opts.optString("format", "PNG");
        String quality = opts.optString("quality", "HIGH");
        int threadCount = Math.max(1, Math.min(4, opts.optInt("threadCount", 2)));
        int totalToExtract = (last - first) + 1;

        AtomicInteger doneCounter = new AtomicInteger(0);
        reporter.onProgress(5, 0, totalToExtract);

        ArrayList<Uri> extractedUris = ExtractPDF.extractImages(
                context,
                inputUri,
                first,
                last,
                format,
                quality,
                threadCount,
                () -> {
                    int done = doneCounter.incrementAndGet();
                    int pct = Math.min(95, 5 + (int) Math.round((done * 90.0) / totalToExtract));
                    reporter.onProgress(pct, Math.min(done, totalToExtract), totalToExtract);
                }
        );

        PdfEngineSupport.checkCancelled(reporter);

        if (extractedUris == null || extractedUris.isEmpty()) {
            throw new PermanentProcessingException(
                    PdfProcessingContract.ERR_CORRUPT_PDF,
                    "No images were extracted from the PDF"
            );
        }

        JSONArray array = new JSONArray();
        for (Uri uri : extractedUris) {
            if (uri != null) {
                array.put(uri.toString());
            }
        }
        reporter.onProgress(100, totalToExtract, totalToExtract);
        return new ExecutionResult(array.toString(), extractedUris.size());
    }
}
