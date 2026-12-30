package com.harsh.pdfstudio.ocr.ipc;

import com.harsh.pdfstudio.ocr.ipc.OcrIpcError;

oneway interface IOcrRecognizeCallback {
    void onProgress(String requestId, int percent);
    void onSuccess(String requestId, String recognizedText);
    void onError(String requestId, in OcrIpcError error);
}
