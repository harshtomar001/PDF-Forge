package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.Closeable;
import java.io.IOException;

/**
 * Contract for OCR recognition engines (Standard ML Kit or Advanced PaddleOCR).
 */
public interface OcrEngine extends Closeable {

    String recognizePage(Context context, Bitmap bitmap, OcrOptions options) throws IOException;

    @Override
    default void close() {
    }
}
