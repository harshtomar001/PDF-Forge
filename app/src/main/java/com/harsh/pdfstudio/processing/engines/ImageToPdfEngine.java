package com.harsh.pdfstudio.processing.engines;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.harsh.pdfstudio.creation.GeneratePDF;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.processing.JobInputReference;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingEngine;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Background adapter for Image-to-PDF creation via {@link GeneratePDF}.
 */
public class ImageToPdfEngine implements PdfProcessingEngine {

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
            throw new PermanentProcessingException(PdfProcessingContract.ERR_INVALID_INPUT, "No images provided");
        }
        PdfEngineSupport.checkCancelled(reporter);

        ArrayList<Uri> imageUris = new ArrayList<>(inputs.size());
        for (JobInputReference ref : inputs) {
            imageUris.add(PdfEngineSupport.resolveInputUri(ref));
        }

        JSONObject opts = PdfEngineSupport.parseOptions(job.getOptionsJson());
        String outName = opts.optString("outputFileName", com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("images_"));
        if (!outName.endsWith(".pdf")) {
            outName = outName + ".pdf";
        }

        GeneratePDF.PageSizeOption pageSize = parseEnum(
                opts.optString("pageSize", GeneratePDF.PageSizeOption.ORIGINAL.name()),
                GeneratePDF.PageSizeOption.class,
                GeneratePDF.PageSizeOption.ORIGINAL
        );
        GeneratePDF.PageMarginOption pageMargin = parseEnum(
                opts.optString("pageMargin", GeneratePDF.PageMarginOption.NONE.name()),
                GeneratePDF.PageMarginOption.class,
                GeneratePDF.PageMarginOption.NONE
        );
        GeneratePDF.QualityOption quality = parseEnum(
                opts.optString("quality", GeneratePDF.QualityOption.BALANCED.name()),
                GeneratePDF.QualityOption.class,
                GeneratePDF.QualityOption.BALANCED
        );

        int total = imageUris.size();
        reporter.onProgress(5, 0, total);

        File generated = GeneratePDF.createPdf(
                context,
                imageUris,
                outName,
                pageSize,
                pageMargin,
                quality,
                (pagesDone, totalPages) -> {
                    int safeTotal = Math.max(1, totalPages);
                    int pct = Math.min(95, 5 + (int) Math.round((pagesDone * 90.0) / safeTotal));
                    reporter.onProgress(pct, pagesDone, safeTotal);
                }
        );

        PdfEngineSupport.checkCancelled(reporter);
        reporter.onProgress(96, total, total);

        return PdfEngineSupport.validateAndPublishPdfFile(
                context, job.getJobId(), generated, outName
        );
    }

    private static <E extends Enum<E>> E parseEnum(String name, Class<E> enumClass, E fallback) {
        try {
            return Enum.valueOf(enumClass, name);
        } catch (Exception e) {
            return fallback;
        }
    }
}
