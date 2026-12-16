package com.harsh.pdfstudio.operations;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Applies either vector-scaled eraser strokes or a transparent overlay bitmap onto the target
 * {@link PageRenderContext} without downgrading high-resolution export bitmaps to preview size.
 */
public class EraseOperation implements PageOperation {

    /**
     * Immutable snapshot of a single eraser stroke in source-bitmap pixel coordinates.
     */
    public static final class StrokeData {
        private final List<PointF> points;
        private final float size;
        private final int color;

        public StrokeData(List<PointF> points, float size, int color) {
            List<PointF> copy = new ArrayList<>();
            if (points != null) {
                for (PointF p : points) {
                    if (p != null) {
                        copy.add(new PointF(p.x, p.y));
                    }
                }
            }
            this.points = Collections.unmodifiableList(copy);
            this.size = size;
            this.color = color;
        }

        public List<PointF> getPoints() {
            return points;
        }

        public float getSize() {
            return size;
        }

        public int getColor() {
            return color;
        }
    }

    private final Bitmap erasedBitmap;
    private final boolean isOverlay;
    private final List<StrokeData> strokes;
    private final int sourceWidth;
    private final int sourceHeight;

    public EraseOperation(Bitmap erasedBitmap) {
        this(erasedBitmap, false);
    }

    private EraseOperation(Bitmap bitmap, boolean isOverlay) {
        this.erasedBitmap = (bitmap != null && !bitmap.isRecycled())
                ? bitmap.copy(Bitmap.Config.ARGB_8888, false)
                : null;
        this.isOverlay = isOverlay;
        this.strokes = null;
        this.sourceWidth = 0;
        this.sourceHeight = 0;
    }

    private EraseOperation(List<StrokeData> strokes, int sourceWidth, int sourceHeight) {
        this.erasedBitmap = null;
        this.isOverlay = false;
        this.strokes = strokes != null
                ? Collections.unmodifiableList(new ArrayList<>(strokes))
                : Collections.emptyList();
        this.sourceWidth = sourceWidth;
        this.sourceHeight = sourceHeight;
    }

    /**
     * Creates an operation that composites a transparent overlay bitmap (e.g. rendered text)
     * onto the target page at whatever resolution the target context uses.
     */
    public static EraseOperation fromOverlay(Bitmap overlayBitmap) {
        return new EraseOperation(overlayBitmap, true);
    }

    /**
     * Creates an operation that replays eraser strokes scaled to the target page dimensions.
     */
    public static EraseOperation fromStrokes(
            List<StrokeData> strokes,
            int sourceWidth,
            int sourceHeight) {
        return new EraseOperation(strokes, sourceWidth, sourceHeight);
    }

    @Override
    public void apply(PageRenderContext renderContext) {
        if (renderContext == null) {
            return;
        }
        Bitmap target = renderContext.getBitmap();
        if (target == null || target.isRecycled()) {
            return;
        }

        if (strokes != null) {
            if (strokes.isEmpty() || sourceWidth <= 0 || sourceHeight <= 0) {
                return;
            }
            Canvas canvas = ensureMutableCanvas(renderContext, target);
            if (canvas == null) {
                return;
            }
            float scaleX = target.getWidth() / (float) sourceWidth;
            float scaleY = target.getHeight() / (float) sourceHeight;
            canvas.save();
            canvas.scale(scaleX, scaleY);
            replayStrokes(canvas, strokes);
            canvas.restore();
            return;
        }

        if (erasedBitmap == null || erasedBitmap.isRecycled()) {
            return;
        }

        if (isOverlay || target.getWidth() > erasedBitmap.getWidth() || target.getHeight() > erasedBitmap.getHeight()) {
            Canvas canvas = ensureMutableCanvas(renderContext, target);
            if (canvas == null) {
                return;
            }
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            Rect src = new Rect(0, 0, erasedBitmap.getWidth(), erasedBitmap.getHeight());
            Rect dst = new Rect(0, 0, target.getWidth(), target.getHeight());
            canvas.drawBitmap(erasedBitmap, src, dst, paint);
            return;
        }

        Bitmap copy = erasedBitmap.copy(Bitmap.Config.ARGB_8888, true);
        if (copy != null) {
            renderContext.replaceBitmap(copy);
        }
    }

    private static Canvas ensureMutableCanvas(PageRenderContext renderContext, Bitmap target) {
        if (target.isMutable()) {
            return renderContext.getCanvas();
        }
        Bitmap mutable = target.copy(Bitmap.Config.ARGB_8888, true);
        if (mutable == null) {
            return null;
        }
        renderContext.replaceBitmap(mutable);
        return renderContext.getCanvas();
    }

    private static void replayStrokes(Canvas canvas, List<StrokeData> strokes) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);

        for (StrokeData stroke : strokes) {
            List<PointF> points = stroke.getPoints();
            if (points.isEmpty()) {
                continue;
            }
            paint.setColor(Color.alpha(stroke.getColor()) == 0 ? Color.WHITE : stroke.getColor());
            float size = stroke.getSize();
            float radius = size / 2f;
            PointF prev = points.get(0);
            canvas.drawCircle(prev.x, prev.y, radius, paint);
            for (int i = 1; i < points.size(); i++) {
                PointF curr = points.get(i);
                float distance = (float) Math.hypot(curr.x - prev.x, curr.y - prev.y);
                float step = Math.max(1f, size * 0.25f);
                int count = Math.max(1, (int) Math.ceil(distance / step));
                for (int s = 0; s <= count; s++) {
                    float t = s / (float) count;
                    float x = prev.x + (curr.x - prev.x) * t;
                    float y = prev.y + (curr.y - prev.y) * t;
                    canvas.drawCircle(x, y, radius, paint);
                }
                prev = curr;
            }
        }
    }
}
