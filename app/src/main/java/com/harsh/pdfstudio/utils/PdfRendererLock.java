package com.harsh.pdfstudio.utils;

import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.WeakHashMap;

/**
 * Provides a shared per-instance monitor and safe close coordination for {@link PdfRenderer}
 * so all callers (thumbnail adapters, page editors, and PDF exporters) serialize
 * {@code openPage()}, {@code render()}, {@code Page.close()}, and {@code close()} on the same
 * renderer without blocking unrelated {@link PdfRenderer} instances.
 */
public final class PdfRendererLock {

    private static final WeakHashMap<PdfRenderer, Object> LOCKS = new WeakHashMap<>();
    private static final WeakHashMap<PdfRenderer, Boolean> CLOSED_RENDERERS = new WeakHashMap<>();

    private PdfRendererLock() {
    }

    public static Object forRenderer(PdfRenderer renderer) {
        if (renderer == null) {
            return null;
        }
        synchronized (LOCKS) {
            Object lock = LOCKS.get(renderer);
            if (lock == null) {
                lock = new Object();
                LOCKS.put(renderer, lock);
            }
            return lock;
        }
    }

    /**
     * Marks a renderer as closed immediately once closure starts so newly scheduled tasks can
     * bail out without waiting on {@code close()}, while holding the per-renderer lock guarantees
     * in-flight page operations finish before {@link PdfRenderer#close()} and PFD closure.
     */
    public static boolean isClosed(@Nullable PdfRenderer renderer) {
        if (renderer == null) {
            return true;
        }
        synchronized (LOCKS) {
            return Boolean.TRUE.equals(CLOSED_RENDERERS.get(renderer));
        }
    }

    /**
     * Atomically marks {@code renderer} closed, waits for active renders via
     * {@link #forRenderer(PdfRenderer)}, closes {@code renderer} before {@code pfd}, and ensures
     * {@code pfd} is always closed even if {@code renderer.close()} throws or {@code renderer} is null.
     */
    public static void closeSafely(
            @Nullable PdfRenderer renderer,
            @Nullable ParcelFileDescriptor pfd) {
        if (renderer != null) {
            boolean alreadyClosed;
            Object lock;
            synchronized (LOCKS) {
                alreadyClosed = Boolean.TRUE.equals(CLOSED_RENDERERS.get(renderer));
                CLOSED_RENDERERS.put(renderer, Boolean.TRUE);
                lock = LOCKS.get(renderer);
                if (lock == null) {
                    lock = new Object();
                    LOCKS.put(renderer, lock);
                }
            }
            synchronized (lock) {
                try {
                    if (!alreadyClosed) {
                        renderer.close();
                    }
                } catch (Exception ignored) {
                    // Already closed externally or invalid native handle; proceed to PFD cleanup.
                } finally {
                    closePfdQuietly(pfd);
                }
            }
        } else {
            closePfdQuietly(pfd);
        }
    }

    private static void closePfdQuietly(@Nullable ParcelFileDescriptor pfd) {
        if (pfd != null) {
            try {
                pfd.close();
            } catch (IOException | IllegalStateException ignored) {
            }
        }
    }
}
