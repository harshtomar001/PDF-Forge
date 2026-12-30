package com.harsh.pdfstudio.paddleocr.feature;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.ocr.PaddleOcrModelRepository;
import com.harsh.pdfstudio.ocr.PlayFeatureOcrEntryPoint;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Delegates all PaddleOCR model storage, download, and SHA-256 verification
 * to the canonical {@link PaddleOcrModelRepository} in {@code :app}.
 */
final class FeaturePaddleOcrManager {

    private final PaddleOcrModelRepository repository;

    FeaturePaddleOcrManager(@NonNull Context context) {
        this.repository = new PaddleOcrModelRepository(context);
    }

    static boolean isEnglishOnly(@Nullable String language) {
        return PaddleOcrModelRepository.isEnglishOnly(language);
    }

    boolean isModelBundleReady(@Nullable String language) {
        return repository.isBundleReady(language);
    }

    File getDetectionModelFile() {
        return repository.getDetectionModelFile();
    }

    File getRecognitionModelFile(@Nullable String language) {
        return repository.getRecognitionModelFile(language);
    }

    List<String> loadDictionary(@Nullable String language) throws IOException {
        return repository.loadDictionary(language);
    }

    void downloadModelsBlocking(
            @Nullable String language,
            @Nullable PlayFeatureOcrEntryPoint.ModelProgressListener listener) throws IOException {
        repository.downloadBundleBlocking(language, listener == null ? null : listener::onProgress);
    }
}
