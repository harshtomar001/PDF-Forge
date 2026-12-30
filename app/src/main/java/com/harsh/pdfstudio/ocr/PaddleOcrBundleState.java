package com.harsh.pdfstudio.ocr;

/**
 * Unified lifecycle states for the optional PaddleOCR bundle
 * (Play Dynamic Feature + ONNX Runtime + PaddleOCR Engine + all 5 OCR models and dictionaries).
 */
public enum PaddleOcrBundleState {
    NOT_INSTALLED,
    INSTALLING,
    DOWNLOADING_RESOURCES,
    READY,
    REMOVING,
    REMOVAL_PENDING,
    ERROR
}
