package com.harsh.pdfstudio.viewer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.SparseArray;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.Closeable;
import java.io.IOException;

/**
 * Owns the {@link ParcelFileDescriptor} and {@link PdfRenderer} for a single PDF viewing session,
 * serializing page access on {@code renderLock} as required by Android's PdfRenderer contract.
 */
public final class PdfRenderSession implements Closeable {

    public static final class PageSize {
        public final int widthPt;
        public final int heightPt;

        public PageSize(int widthPt, int heightPt) {
            this.widthPt = Math.max(1, widthPt);
            this.heightPt = Math.max(1, heightPt);
        }
    }

    private static final int MAX_BITMAP_DIMENSION_PX = 2400;

    private final Object renderLock = new Object();
    private final Object sizeCacheLock = new Object();
    private final SparseArray<PageSize> pageSizeCache = new SparseArray<>();
    private PageSize defaultPageSize = new PageSize(595, 842);
    private ParcelFileDescriptor pfd;
    private PdfRenderer renderer;
    private final int pageCount;
    private volatile boolean closed = false;

    private PdfRenderSession(@NonNull ParcelFileDescriptor pfd, @NonNull PdfRenderer renderer) {
        this.pfd = pfd;
        this.renderer = renderer;
        this.pageCount = Math.max(0, renderer.getPageCount());
        if (this.pageCount > 0) {
            try (PdfRenderer.Page first = renderer.openPage(0)) {
                PageSize firstSize = new PageSize(first.getWidth(), first.getHeight());
                this.defaultPageSize = firstSize;
                this.pageSizeCache.put(0, firstSize);
            } catch (Exception ignored) {
            }
        }
    }

    @NonNull
    public static PdfRenderSession open(
            @NonNull Context context,
            @NonNull Uri uri,
            @Nullable String password
    ) throws IOException {
        ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r");
        if (pfd == null) {
            throw new IOException("Unable to open file descriptor for PDF URI");
        }
        try {
            PdfRenderer renderer;
            if (Build.VERSION.SDK_INT >= 35 && password != null && !password.isEmpty()) {
                android.graphics.pdf.LoadParams params = new android.graphics.pdf.LoadParams.Builder()
                        .setPassword(password)
                        .build();
                renderer = new PdfRenderer(pfd, params);
            } else {
                renderer = new PdfRenderer(pfd);
            }
            return new PdfRenderSession(pfd, renderer);
        } catch (Throwable t) {
            try {
                pfd.close();
            } catch (IOException ignored) {
            }
            if (t instanceof IOException) {
                throw (IOException) t;
            }
            if (t instanceof SecurityException) {
                throw (SecurityException) t;
            }
            throw new IOException("Failed to initialize PdfRenderer", t);
        }
    }

    public int getPageCount() {
        return pageCount;
    }

    public boolean isClosed() {
        return closed;
    }

    /**
     * Non-blocking page size lookup for UI-thread layout/binding. Never acquires {@code renderLock}
     * so scrolling never stalls waiting for an in-flight {@link PdfRenderer} render.
     */
    @NonNull
    public PageSize getCachedPageSizeOrDefault(int pageIndex, int rotationDegrees) {
        PageSize raw;
        synchronized (sizeCacheLock) {
            raw = pageSizeCache.get(pageIndex);
            if (raw == null) {
                raw = defaultPageSize;
            }
        }
        return applyRotation(raw, rotationDegrees);
    }

    @NonNull
    public PageSize getPageSize(int pageIndex, int rotationDegrees) {
        PageSize cached;
        synchronized (sizeCacheLock) {
            cached = pageSizeCache.get(pageIndex);
        }
        if (cached != null) {
            return applyRotation(cached, rotationDegrees);
        }
        PageSize raw;
        synchronized (renderLock) {
            if (closed || renderer == null || pageIndex < 0 || pageIndex >= pageCount) {
                return applyRotation(defaultPageSize, rotationDegrees);
            }
            synchronized (sizeCacheLock) {
                raw = pageSizeCache.get(pageIndex);
            }
            if (raw == null) {
                try (PdfRenderer.Page page = renderer.openPage(pageIndex)) {
                    raw = new PageSize(page.getWidth(), page.getHeight());
                    synchronized (sizeCacheLock) {
                        pageSizeCache.put(pageIndex, raw);
                        defaultPageSize = raw;
                    }
                } catch (Exception e) {
                    raw = defaultPageSize;
                }
            }
        }
        return applyRotation(raw, rotationDegrees);
    }

    @NonNull
    private static PageSize applyRotation(@NonNull PageSize raw, int rotationDegrees) {
        int normalizedRot = ((rotationDegrees % 360) + 360) % 360;
        if (normalizedRot == 90 || normalizedRot == 270) {
            return new PageSize(raw.heightPt, raw.widthPt);
        }
        return raw;
    }

    @Nullable
    public Bitmap renderPage(int pageIndex, int targetWidthPx, int rotationDegrees) {
        if (closed || targetWidthPx <= 0 || pageIndex < 0 || pageIndex >= pageCount) {
            return null;
        }
        synchronized (renderLock) {
            if (closed || renderer == null) {
                return null;
            }
            try (PdfRenderer.Page page = renderer.openPage(pageIndex)) {
                int rawW = Math.max(1, page.getWidth());
                int rawH = Math.max(1, page.getHeight());
                synchronized (sizeCacheLock) {
                    if (pageSizeCache.get(pageIndex) == null) {
                        pageSizeCache.put(pageIndex, new PageSize(rawW, rawH));
                    }
                }
                int normalizedRot = ((rotationDegrees % 360) + 360) % 360;

                float baseW = (normalizedRot == 90 || normalizedRot == 270) ? rawH : rawW;
                float baseH = (normalizedRot == 90 || normalizedRot == 270) ? rawW : rawH;

                float scale = Math.min(
                        targetWidthPx / baseW,
                        MAX_BITMAP_DIMENSION_PX / Math.max(baseW, baseH)
                );
                scale = Math.max(0.1f, scale);

                int outW = Math.max(1, Math.min(MAX_BITMAP_DIMENSION_PX, Math.round(baseW * scale)));
                int outH = Math.max(1, Math.min(MAX_BITMAP_DIMENSION_PX, Math.round(baseH * scale)));

                Bitmap bitmap = null;
                try {
                    bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
                } catch (OutOfMemoryError oom) {
                    // Retry at half resolution so large/compressed pages never stay blank
                    int halfW = Math.max(1, outW / 2);
                    int halfH = Math.max(1, outH / 2);
                    scale *= 0.5f;
                    outW = halfW;
                    outH = halfH;
                    bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
                }
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(Color.WHITE);

                Matrix matrix = new Matrix();
                matrix.postScale(scale, scale);
                if (normalizedRot == 90) {
                    matrix.postRotate(90f);
                    matrix.postTranslate(outW, 0f);
                } else if (normalizedRot == 180) {
                    matrix.postRotate(180f);
                    matrix.postTranslate(outW, outH);
                } else if (normalizedRot == 270) {
                    matrix.postRotate(270f);
                    matrix.postTranslate(0f, outH);
                }

                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bitmap;
            } catch (OutOfMemoryError | Exception e) {
                return null;
            }
        }
    }

    @Override
    public void close() {
        synchronized (renderLock) {
            if (closed) return;
            closed = true;
            if (renderer != null) {
                try {
                    renderer.close();
                } catch (Exception ignored) {
                }
                renderer = null;
            }
            if (pfd != null) {
                try {
                    pfd.close();
                } catch (IOException ignored) {
                }
                pfd = null;
            }
            synchronized (sizeCacheLock) {
                pageSizeCache.clear();
            }
        }
    }
}
