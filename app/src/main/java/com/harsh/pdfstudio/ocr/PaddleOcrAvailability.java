package com.harsh.pdfstudio.ocr;

/**
 * Availability lifecycle states for the optional PaddleOCR engine.
 */
public enum PaddleOcrAvailability {
    NOT_INSTALLED,
    INSTALL_AVAILABLE,
    INSTALLING,
    INSTALLED,
    MODEL_DOWNLOAD_REQUIRED,
    READY,
    INCOMPATIBLE,
    ERROR
}
