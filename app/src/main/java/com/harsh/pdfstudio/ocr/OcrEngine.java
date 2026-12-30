package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;

import com.harsh.pdfstudio.utils.AppExecutors;

import java.io.Closeable;
import java.io.IOException;

/**
 * Contract for OCR recognition engines (Standard ML Kit or Companion PaddleOCR).
 */
public interface OcrEngine extends Closeable {

    interface PageCallback {
        default void onProgress(int percent) {
        }

        void onSuccess(@NonNull String text);

        void onError(@NonNull IOException error);
    }

    String recognizePage(Context context, Bitmap bitmap, OcrOptions options) throws IOException;

    /**
     * Asynchronous page recognition path that avoids blocking executor threads
     * during remote Binder IPC. Local synchronous engines default to running on
     * {@link AppExecutors#cpu()}.
     */
    default void recognizePageAsync(
            @NonNull Context context,
            @NonNull Bitmap bitmap,
            @NonNull OcrOptions options,
            @NonNull PageCallback callback) {
        AppExecutors.cpu().execute(() -> {
            try {
                String text = recognizePage(context, bitmap, options);
                callback.onSuccess(text != null ? text : "");
            } catch (IOException e) {
                callback.onError(e);
            } catch (RuntimeException e) {
                callback.onError(new IOException(
                        e.getMessage() != null ? e.getMessage() : "OCR failed", e));
            }
        });
    }

    default void cancel() {
    }

    @Override
    default void close() {
    }
}
