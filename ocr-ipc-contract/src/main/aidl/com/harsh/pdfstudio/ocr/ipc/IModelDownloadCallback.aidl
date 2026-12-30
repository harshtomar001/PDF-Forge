package com.harsh.pdfstudio.ocr.ipc;

import com.harsh.pdfstudio.ocr.ipc.OcrIpcError;

oneway interface IModelDownloadCallback {
    void onProgress(String requestId, int percent);
    void onReady(String requestId);
    void onError(String requestId, in OcrIpcError error);
}
