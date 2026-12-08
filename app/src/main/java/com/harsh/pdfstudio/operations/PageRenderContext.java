package com.harsh.pdfstudio.operations;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the active bitmap and canvas for a single sequential {@link PageOperation} pipeline.
 *
 * <p>Ownership semantics:
 * <ul>
 *   <li>{@code initialBitmap} is owned by the pipeline caller and is never recycled by this context.</li>
 *   <li>Any subsequent bitmap installed via {@link #replaceBitmap(Bitmap)} and later superseded by
 *       another {@code replaceBitmap} call is tracked as a pipeline-owned intermediate bitmap
 *       (unless it aliases {@code initialBitmap} or the active {@code bitmap}) and recycled when
 *       {@link #releaseOwnedIntermediates()} is called.</li>
 * </ul>
 */
public class PageRenderContext {

    private final Bitmap initialBitmap;
    private final List<Bitmap> replacedIntermediates = new ArrayList<>();
    private Bitmap bitmap;
    private Canvas canvas;

    public PageRenderContext(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            throw new IllegalArgumentException("Initial bitmap must be non-null and unrecycled");
        }
        this.initialBitmap = bitmap;
        this.bitmap = bitmap;
        this.canvas = new Canvas(bitmap);
    }

    public Bitmap getBitmap() {
        return bitmap;
    }

    public Canvas getCanvas() {
        return canvas;
    }

    /**
     * Replaces the active bitmap with {@code nextBitmap}. Ignores null, recycled, or same-reference
     * inputs. The previous bitmap (if distinct from {@code initialBitmap} and {@code nextBitmap})
     * is queued for deterministic cleanup via {@link #releaseOwnedIntermediates()}.
     */
    public void replaceBitmap(Bitmap nextBitmap) {
        if (nextBitmap == null || nextBitmap.isRecycled() || nextBitmap == this.bitmap) {
            return;
        }
        Bitmap previous = this.bitmap;
        if (previous != null && previous != initialBitmap) {
            replacedIntermediates.add(previous);
        }
        this.bitmap = nextBitmap;
        this.canvas = new Canvas(nextBitmap);
    }

    /**
     * Recycles all superseded intermediate bitmaps owned by this context, excluding
     * {@code initialBitmap} and the current active {@code bitmap}.
     */
    public void releaseOwnedIntermediates() {
        Map<Bitmap, Boolean> seen = new IdentityHashMap<>();
        for (Bitmap intermediate : replacedIntermediates) {
            if (intermediate == null
                    || intermediate == initialBitmap
                    || intermediate == bitmap
                    || seen.containsKey(intermediate)) {
                continue;
            }
            seen.put(intermediate, Boolean.TRUE);
            if (!intermediate.isRecycled()) {
                intermediate.recycle();
            }
        }
        replacedIntermediates.clear();
    }
}