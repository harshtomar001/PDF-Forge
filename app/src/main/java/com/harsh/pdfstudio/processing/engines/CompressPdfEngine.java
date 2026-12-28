package com.harsh.pdfstudio.processing.engines;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.harsh.pdfstudio.creation.PDF_Compression;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.processing.JobInputReference;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingEngine;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class CompressPdfEngine implements PdfProcessingEngine {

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
        String modeName = opts.optString("mode", PDF_Compression.CompressMode.LARGE.name());
        String outName = opts.optString("outputFileName", com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("compressed_"));
        PDF_Compression.CompressMode mode;
        try {
            mode = PDF_Compression.CompressMode.valueOf(modeName);
        } catch (Exception e) {
            mode = PDF_Compression.CompressMode.LARGE;
        }

        Uri inputUri = PdfEngineSupport.resolveInputUri(inputs.get(0));
        ArrayList<FileItem> list = new ArrayList<>();
        list.add(new FileItem(inputs.get(0).displayName, inputUri, 0L, 0));

        reporter.onProgress(15, 0, 1);
        File compressed = PDF_Compression.compressPdf(context, list, outName, mode);
        PdfEngineSupport.checkCancelled(reporter);
        reporter.onProgress(90, 1, 1);

        return PdfEngineSupport.validateAndPublishPdfFile(
                context, job.getJobId(), compressed, "compressed.pdf"
        );
    }
}
