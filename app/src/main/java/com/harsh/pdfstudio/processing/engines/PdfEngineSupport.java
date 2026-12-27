package com.harsh.pdfstudio.processing.engines;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.processing.JobInputReference;
import com.harsh.pdfstudio.processing.JobOutputContract;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingEngine;
import com.harsh.pdfstudio.utils.Page_Count;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Shared input/output resolution, PDF validation, and final publication helpers
 * used by all 7 background PDF operation adapters.
 */
public final class PdfEngineSupport {

    private PdfEngineSupport() {
    }

    @NonNull
    public static Uri resolveInputUri(@NonNull JobInputReference ref) {
        if (ref.stagedFilePath != null && !ref.stagedFilePath.isEmpty()) {
            return Uri.fromFile(new File(ref.stagedFilePath));
        }
        return Uri.parse(ref.uriString);
    }

    @NonNull
    public static JSONObject parseOptions(@Nullable String optionsJson) {
        if (optionsJson == null || optionsJson.trim().isEmpty()) {
            return new JSONObject();
        }
        try {
            return new JSONObject(optionsJson);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public static void checkCancelled(@NonNull PdfProcessingContract.ProgressReporter reporter)
            throws InterruptedException {
        if (reporter.isCancelled() || Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Job cancelled");
        }
    }

    @NonNull
    public static PdfProcessingEngine.ExecutionResult validateAndPublishPdfFile(
            @NonNull Context context,
            @NonNull String jobId,
            @NonNull File sourcePdfFile,
            @NonNull String finalFileName
    ) throws PdfProcessingEngine.PermanentProcessingException, IOException {
        if (!JobOutputContract.isValidOutputFile(sourcePdfFile)) {
            throw new PdfProcessingEngine.PermanentProcessingException(
                    PdfProcessingContract.ERR_CORRUPT_PDF,
                    "Generated PDF output is missing or empty."
            );
        }
        File finalFile = JobOutputContract.promoteValidatedPdfToFinal(
                context, jobId, sourcePdfFile, finalFileName
        );
        String uriString = JobOutputContract.toFileProviderUriString(context, finalFile);
        int pageCount = Page_Count.getPdfPageCount(context, Uri.parse(uriString));
        if (pageCount <= 0) {
            //noinspection ResultOfMethodCallIgnored
            finalFile.delete();
            throw new PdfProcessingEngine.PermanentProcessingException(
                    PdfProcessingContract.ERR_CORRUPT_PDF,
                    "Generated PDF failed integrity validation."
            );
        }
        return new PdfProcessingEngine.ExecutionResult(uriString, pageCount);
    }

    @NonNull
    public static PdfProcessingEngine.ExecutionResult validateAndPublishPdfUri(
            @NonNull Context context,
            @NonNull String jobId,
            @NonNull Uri sourcePdfUri,
            @NonNull File attemptStagingFile,
            @NonNull String finalFileName
    ) throws PdfProcessingEngine.PermanentProcessingException, IOException {
        copyUriToFile(context, sourcePdfUri, attemptStagingFile);
        try {
            context.getContentResolver().delete(sourcePdfUri, null, null);
        } catch (Exception ignored) {
        }
        return validateAndPublishPdfFile(context, jobId, attemptStagingFile, finalFileName);
    }

    public static void copyUriToFile(
            @NonNull Context context,
            @NonNull Uri srcUri,
            @NonNull File dstFile
    ) throws IOException {
        try (InputStream is = context.getContentResolver().openInputStream(srcUri);
             FileOutputStream fos = new FileOutputStream(dstFile)) {
            if (is == null) {
                throw new IOException("Unable to open source URI stream");
            }
            byte[] buf = new byte[64 * 1024];
            int len;
            while ((len = is.read(buf)) > 0) {
                fos.write(buf, 0, len);
            }
            fos.flush();
        }
    }
}
