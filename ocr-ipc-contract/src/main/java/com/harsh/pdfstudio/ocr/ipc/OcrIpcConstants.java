package com.harsh.pdfstudio.ocr.ipc;

/**
 * Shared IPC protocol constants, explicit status codes, and package/permission identifiers
 * for PDF Forge <-> PaddleOCR Companion communication.
 */
public final class OcrIpcConstants {

    public static final int PROTOCOL_VERSION = 1;
    public static final int MIN_SUPPORTED_PROTOCOL_VERSION = 1;

    public static final String MAIN_APP_PACKAGE_NAME = "com.harsh.pdfstudio";
    public static final String COMPANION_PACKAGE_NAME = "com.harsh.pdfstudio.paddleocr";
    public static final String SERVICE_ACTION = "com.harsh.pdfstudio.paddleocr.ACTION_OCR_SERVICE";
    public static final String PERMISSION_ACCESS_PADDLE_OCR = "com.harsh.pdfstudio.permission.ACCESS_PADDLE_OCR";

    // Explicit stable integer status codes (never enum ordinals)
    public static final int STATUS_READY = 1;
    public static final int STATUS_MODEL_DOWNLOAD_REQUIRED = 2;
    public static final int STATUS_INSTALLING = 3;
    public static final int STATUS_INCOMPATIBLE = 4;
    public static final int STATUS_ERROR = 5;
    public static final int STATUS_NOT_INITIALIZED = 6;

    private OcrIpcConstants() {
    }
}
