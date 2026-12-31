package com.harsh.pdfstudio.ocr.ipc;

import android.os.ParcelFileDescriptor;
import com.harsh.pdfstudio.ocr.ipc.IModelDownloadCallback;
import com.harsh.pdfstudio.ocr.ipc.IOcrRecognizeCallback;
import com.harsh.pdfstudio.ocr.ipc.OcrCompanionCapabilities;

interface IPaddleOcrService {
    OcrCompanionCapabilities getCapabilities(int clientProtocolVersion);
    int getModelStatus(String language);
    void prepareModels(String requestId, String language, IModelDownloadCallback callback);
    void cancelModelPreparation(String requestId);
    void recognizePage(
        String requestId,
        in ParcelFileDescriptor imageFd,
        String language,
        boolean enhanceContrast,
        boolean binarizeScan,
        IOcrRecognizeCallback callback
    );
    void cancelRecognition(String requestId);
    boolean deleteModels();
}
