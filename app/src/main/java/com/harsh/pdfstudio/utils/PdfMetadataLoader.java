package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lightweight, lifecycle-safe helper for loading PDF metadata (display name, byte size, page count)
 * off the main thread using {@link AppExecutors#diskIo()}.
 */
public final class PdfMetadataLoader {

    public static final class Metadata {
        public final String displayName;
        public final long sizeBytes;
        public final int pageCount;

        public Metadata(String displayName, long sizeBytes, int pageCount) {
            this.displayName = displayName;
            this.sizeBytes = sizeBytes;
            this.pageCount = pageCount;
        }
    }

    public interface Callback {
        void onLoaded(@NonNull Metadata metadata);
    }

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private PdfMetadataLoader() {
    }

    public static int loadAsync(
            @NonNull Context context,
            @NonNull Uri uri,
            @NonNull AtomicInteger generation,
            @NonNull Callback callback
    ) {
        return loadAsync(context, uri, generation, AppExecutors.diskIo(), MAIN_HANDLER, callback);
    }

    public static int loadAsync(
            @NonNull Context context,
            @NonNull Uri uri,
            @NonNull AtomicInteger generation,
            @NonNull ExecutorService executor,
            @Nullable Handler deliveryHandler,
            @NonNull Callback callback
    ) {
        final Context appCtx = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        final int requestId = generation.incrementAndGet();
        final Handler handler = deliveryHandler != null ? deliveryHandler : MAIN_HANDLER;

        executor.execute(() -> {
            if (generation.get() != requestId) {
                return;
            }
            String name = "Selected PDF";
            long size = 0L;
            int pages = 0;
            try {
                String resolved = GetFileName.getFileName(appCtx, uri);
                if (resolved != null && !resolved.trim().isEmpty()) {
                    name = resolved;
                }
            } catch (RuntimeException ignored) {
            }
            if (generation.get() != requestId) {
                return;
            }
            try {
                size = File_Size.getFileSize(appCtx, uri);
            } catch (RuntimeException ignored) {
            }
            if (generation.get() != requestId) {
                return;
            }
            try {
                pages = Page_Count.getPdfPageCount(appCtx, uri);
            } catch (RuntimeException ignored) {
            }
            if (generation.get() != requestId) {
                return;
            }
            final Metadata metadata = new Metadata(name, size, pages);
            handler.post(() -> {
                if (generation.get() == requestId) {
                    callback.onLoaded(metadata);
                }
            });
        });

        return requestId;
    }
}
