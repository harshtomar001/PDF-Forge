package com.harsh.pdfstudio.processing;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.processing.engines.CompressPdfEngine;
import com.harsh.pdfstudio.processing.engines.ExtractImagesEngine;
import com.harsh.pdfstudio.processing.engines.ImageToPdfEngine;
import com.harsh.pdfstudio.processing.engines.MergePdfEngine;
import com.harsh.pdfstudio.processing.engines.OfficeToPdfEngine;
import com.harsh.pdfstudio.processing.engines.ReversePdfEngine;
import com.harsh.pdfstudio.processing.engines.RotatePdfEngine;
import com.harsh.pdfstudio.processing.engines.SplitPdfEngine;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Execution abstraction invoked by {@link PdfProcessingWorker}.
 * Phase 4B keeps actual PDF algorithm integration decoupled; Phase 4D will register
 * concrete adapters for Merge, Compress, Rotate, Reverse, Split, Extract, and Image-to-PDF.
 */
public interface PdfProcessingEngine {

    final class ExecutionResult {
        @NonNull
        public final String outputReference;
        public final int totalPages;

        public ExecutionResult(@NonNull String outputReference, int totalPages) {
            this.outputReference = outputReference;
            this.totalPages = totalPages;
        }
    }

    final class PermanentProcessingException extends Exception {
        @NonNull
        public final String errorCode;

        public PermanentProcessingException(@NonNull String errorCode, @NonNull String message) {
            super(message);
            this.errorCode = errorCode;
        }
    }

    final class TransientProcessingException extends IOException {
        public TransientProcessingException(@NonNull String message) {
            super(message);
        }
    }

    @NonNull
    ExecutionResult execute(
            @NonNull Context context,
            @NonNull ProcessingJobEntity job,
            @NonNull List<JobInputReference> inputs,
            @NonNull File attemptOutputFile,
            @NonNull PdfProcessingContract.ProgressReporter reporter
    ) throws PermanentProcessingException, TransientProcessingException, IOException, InterruptedException;

    final class Registry {
        private static volatile PdfProcessingEngine testEngine;

        private Registry() {
        }

        @VisibleForTesting
        public static void setEngineForTest(@Nullable PdfProcessingEngine engine) {
            testEngine = engine;
        }

        @Nullable
        public static PdfProcessingEngine resolve(@NonNull String operationType) {
            if (testEngine != null) {
                return testEngine;
            }
            switch (operationType) {
                case PdfProcessingContract.OP_MERGE:
                    return new MergePdfEngine();
                case PdfProcessingContract.OP_COMPRESS:
                    return new CompressPdfEngine();
                case PdfProcessingContract.OP_ROTATE:
                    return new RotatePdfEngine();
                case PdfProcessingContract.OP_REVERSE:
                    return new ReversePdfEngine();
                case PdfProcessingContract.OP_SPLIT:
                    return new SplitPdfEngine();
                case PdfProcessingContract.OP_EXTRACT_IMAGES:
                    return new ExtractImagesEngine();
                case PdfProcessingContract.OP_IMAGE_TO_PDF:
                    return new ImageToPdfEngine();
                case PdfProcessingContract.OP_DOCX_TO_PDF:
                case PdfProcessingContract.OP_PPTX_TO_PDF:
                    return new OfficeToPdfEngine();
                default:
                    return null;
            }
        }
    }
}
