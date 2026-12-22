package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.graphics.Bitmap;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.IOException;
import java.util.concurrent.ExecutionException;

/**
 * Standard on-device OCR engine backed by bundled Google ML Kit Text Recognition,
 * supporting Latin scripts (English, Spanish, French, German, Italian, Portuguese)
 * and Devanagari (Hindi).
 */
public final class MlKitOcrEngine implements OcrEngine {

    private final TextRecognizer latinRecognizer;
    private TextRecognizer devanagariRecognizer;

    public MlKitOcrEngine() {
        this.latinRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    }

    private TextRecognizer getRecognizer(OcrOptions options) {
        if (options != null && "Hindi".equalsIgnoreCase(options.getLanguage())) {
            if (devanagariRecognizer == null) {
                devanagariRecognizer = TextRecognition.getClient(
                        new DevanagariTextRecognizerOptions.Builder().build());
            }
            return devanagariRecognizer;
        }
        return latinRecognizer;
    }

    @Override
    public String recognizePage(Context context, Bitmap bitmap, OcrOptions options) throws IOException {
        if (bitmap == null || bitmap.isRecycled()) {
            return "";
        }
        Bitmap preprocessed = OcrImagePreprocessor.preprocess(
                bitmap,
                options != null && options.isEnhanceContrast(),
                options != null && options.isBinarizeScan()
        );
        Bitmap inputBmp = preprocessed != null ? preprocessed : bitmap;
        try {
            TextRecognizer recognizer = getRecognizer(options);
            Text result = Tasks.await(recognizer.process(InputImage.fromBitmap(inputBmp, 0)));
            return result != null && result.getText() != null ? result.getText().trim() : "";
        } catch (ExecutionException e) {
            throw new IOException("ML Kit OCR failed", e.getCause() != null ? e.getCause() : e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("OCR interrupted", e);
        } finally {
            if (preprocessed != null && preprocessed != bitmap && !preprocessed.isRecycled()) {
                preprocessed.recycle();
            }
        }
    }

    @Override
    public void close() {
        latinRecognizer.close();
        if (devanagariRecognizer != null) {
            devanagariRecognizer.close();
        }
    }
}
