package com.harsh.pdfstudio.processing;

/**
 * Shared constants, operation identifiers, machine-readable error codes,
 * and progress callback contract for background PDF processing.
 */
public final class PdfProcessingContract {

    private PdfProcessingContract() {
    }

    public static final String KEY_JOB_ID = "job_id";
    public static final String EXTRA_RESULT_JOB_ID = "extra_result_job_id";
    public static final String KEY_PROGRESS = "progress";
    public static final String KEY_PAGES_DONE = "pages_done";
    public static final String KEY_TOTAL_PAGES = "total_pages";

    public static final String HEAVY_QUEUE_WORK_NAME = "pdf_forge_heavy_queue";
    public static final String TAG_PREFIX_JOB = "job:";
    public static final String TAG_HEAVY_PDF = "pdf_heavy_job";
    public static final String TAG_LIGHT_PDF = "pdf_light_job";

    public static final String OP_MERGE = "MERGE";
    public static final String OP_COMPRESS = "COMPRESS";
    public static final String OP_ROTATE = "ROTATE";
    public static final String OP_REVERSE = "REVERSE";
    public static final String OP_SPLIT = "SPLIT";
    public static final String OP_EXTRACT_IMAGES = "EXTRACT_IMAGES";
    public static final String OP_IMAGE_TO_PDF = "IMAGE_TO_PDF";
    public static final String OP_DOCX_TO_PDF = "DOCX_TO_PDF";
    public static final String OP_PPTX_TO_PDF = "PPTX_TO_PDF";

    public static final String ERR_MISSING_JOB_ID = "ERR_MISSING_JOB_ID";
    public static final String ERR_MISSING_JOB_RECORD = "ERR_MISSING_JOB_RECORD";
    public static final String ERR_INVALID_INPUT = "ERR_INVALID_INPUT";
    public static final String ERR_REVOKED_URI = "ERR_REVOKED_URI";
    public static final String ERR_CORRUPT_PDF = "ERR_CORRUPT_PDF";
    public static final String ERR_PASSWORD_PROTECTED = "ERR_PASSWORD_PROTECTED";
    public static final String ERR_STORAGE = "ERR_STORAGE";
    public static final String ERR_OOM = "ERR_OOM";
    public static final String ERR_TRANSIENT_IO = "ERR_TRANSIENT_IO";
    public static final String ERR_NETWORK = "ERR_NETWORK";
    public static final String ERR_AUTH = "ERR_AUTH";
    public static final String ERR_UNSUPPORTED_OP = "ERR_UNSUPPORTED_OP";
    public static final String ERR_CANCELLED = "ERR_CANCELLED";

    public static final int MAX_TRANSIENT_RETRIES = 2;

    public interface ProgressReporter {
        void onProgress(int percent, int pagesDone, int totalPages);
        boolean isCancelled();
    }
}
