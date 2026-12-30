package com.harsh.pdfstudio.processing.engines;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.processing.JobInputReference;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingEngine;
import com.harsh.pdfstudio.utils.OfficeApiConfig;
import com.harsh.pdfstudio.utils.OfficeConversionClient;
import com.harsh.pdfstudio.utils.OfficeConversionValidator;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * WorkManager engine adapter for DOCX/PPTX to PDF conversion via {@link OfficeConversionClient}.
 */
public class OfficeToPdfEngine implements PdfProcessingEngine {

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
            throw new PermanentProcessingException(
                    PdfProcessingContract.ERR_INVALID_INPUT,
                    "No Office document selected"
            );
        }
        PdfEngineSupport.checkCancelled(reporter);

        JSONObject opts = PdfEngineSupport.parseOptions(job.getOptionsJson());
        boolean isPptx = PdfProcessingContract.OP_PPTX_TO_PDF.equals(job.getOperationType())
                || "PPTX".equalsIgnoreCase(opts.optString("docType", ""));
        OfficeApiConfig.DocumentType docType = isPptx
                ? OfficeApiConfig.DocumentType.PPTX
                : OfficeApiConfig.DocumentType.DOCX;

        JobInputReference inputRef = inputs.get(0);
        Uri inputUri = PdfEngineSupport.resolveInputUri(inputRef);
        String fileName = opts.optString("fileName",
                inputRef.displayName != null ? inputRef.displayName : docType.defaultFileName);
        String outName = OfficeConversionValidator.buildOutputPdfName(fileName, docType.defaultFileName);

        final java.util.concurrent.atomic.AtomicBoolean usingFallback =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        reporter.onProgress(5, 0, 0);
        try {
            OfficeConversionClient.convertBlocking(
                    context,
                    inputUri,
                    fileName,
                    docType,
                    attemptOutputFile,
                    new OfficeConversionClient.StageCallback() {
                        @Override
                        public void onStage(int progressPercent) {
                            reporter.onProgress(progressPercent, usingFallback.get() ? 1 : 0, 0);
                        }

                        @Override
                        public boolean isCancelled() {
                            return reporter.isCancelled() || Thread.currentThread().isInterrupted();
                        }

                        @Override
                        public void onFallbackToBackup() {
                            usingFallback.set(true);
                            reporter.onProgress(60, 1, 0);
                        }
                    }
            );
        } catch (OfficeConversionClient.BlockingConversionException bce) {
            String errCode;
            if (bce.authError) {
                errCode = PdfProcessingContract.ERR_AUTH;
            } else if (bce.networkError) {
                errCode = PdfProcessingContract.ERR_NETWORK;
            } else {
                errCode = PdfProcessingContract.ERR_INVALID_INPUT;
            }
            String msg = bce.getMessage() != null ? bce.getMessage() : "Office conversion failed";
            throw new PermanentProcessingException(errCode, msg);
        }

        PdfEngineSupport.checkCancelled(reporter);
        reporter.onProgress(95, 0, 0);
        return PdfEngineSupport.validateAndPublishPdfFile(context, job.getJobId(), attemptOutputFile, outName);
    }
}
