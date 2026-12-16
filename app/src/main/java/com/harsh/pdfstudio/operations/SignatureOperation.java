package com.harsh.pdfstudio.operations;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Vector signature operation storing stroke points normalized [0..1] inside the
 * signature's own bounding box and placement bounds normalized [0..1] relative to the page.
 * Renders crisply at any zoom level in preview overlay and natively as PDF vector paths on export.
 */
public final class SignatureOperation implements PageOperation {

    public interface PathSink {
        void moveTo(float x, float y);
        void cubicTo(float x1, float y1, float x2, float y2, float x, float y);
    }

    public static final class AndroidSink implements PathSink {
        private final Path path;

        public AndroidSink(Path path) {
            this.path = path;
        }

        @Override
        public void moveTo(float x, float y) {
            path.moveTo(x, y);
        }

        @Override
        public void cubicTo(float x1, float y1, float x2, float y2, float x, float y) {
            path.cubicTo(x1, y1, x2, y2, x, y);
        }
    }

    private final List<List<PointF>> strokes;
    private final RectF bounds;
    private final float strokeWidthRatio;
    private final int color;

    public SignatureOperation(
            List<List<PointF>> strokes,
            RectF bounds,
            float strokeWidthRatio,
            int color) {
        if (strokes == null || strokes.isEmpty()) {
            this.strokes = Collections.emptyList();
        } else {
            List<List<PointF>> copy = new ArrayList<>(strokes.size());
            for (List<PointF> stroke : strokes) {
                if (stroke == null || stroke.isEmpty()) continue;
                List<PointF> pts = new ArrayList<>(stroke.size());
                for (PointF p : stroke) {
                    if (p != null) {
                        pts.add(new PointF(p.x, p.y));
                    }
                }
                if (!pts.isEmpty()) {
                    copy.add(Collections.unmodifiableList(pts));
                }
            }
            this.strokes = Collections.unmodifiableList(copy);
        }
        this.bounds = bounds != null ? new RectF(bounds) : new RectF(0f, 0f, 1f, 1f);
        this.strokeWidthRatio = Math.max(0.001f, strokeWidthRatio);
        this.color = color;
    }

    public List<List<PointF>> getStrokes() {
        return strokes;
    }

    public RectF getBounds() {
        return new RectF(bounds);
    }

    public float getStrokeWidthRatio() {
        return strokeWidthRatio;
    }

    public int getColor() {
        return color;
    }

    /**
     * Maps the normalized [0..1] page-relative bounds into {@code pageRect}.
     */
    public RectF mapTo(RectF pageRect) {
        if (pageRect == null) {
            return new RectF();
        }
        float w = pageRect.width();
        float h = pageRect.height();
        return new RectF(
                pageRect.left + bounds.left * w,
                pageRect.top + bounds.top * h,
                pageRect.left + bounds.right * w,
                pageRect.top + bounds.bottom * h
        );
    }

    /**
     * Emits a normalized stroke into {@code out} mapped to {@code dst} using
     * Catmull-Rom to cubic Bezier interpolation for smooth curves.
     */
    public static void emit(List<PointF> p, RectF dst, PathSink out) {
        if (p == null || p.isEmpty() || dst == null || out == null) {
            return;
        }
        float w = dst.width();
        float h = dst.height();
        out.moveTo(dst.left + p.get(0).x * w, dst.top + p.get(0).y * h);

        if (p.size() == 1) {
            float x = dst.left + p.get(0).x * w;
            float y = dst.top + p.get(0).y * h;
            out.cubicTo(x, y, x, y, x + 0.01f, y);
            return;
        }

        for (int i = 0; i < p.size() - 1; i++) {
            PointF a = p.get(Math.max(i - 1, 0));
            PointF b = p.get(i);
            PointF c = p.get(i + 1);
            PointF d = p.get(Math.min(i + 2, p.size() - 1));
            out.cubicTo(
                    dst.left + (b.x + (c.x - a.x) / 6f) * w,
                    dst.top + (b.y + (c.y - a.y) / 6f) * h,
                    dst.left + (c.x - (d.x - b.x) / 6f) * w,
                    dst.top + (c.y - (d.y - b.y) / 6f) * h,
                    dst.left + c.x * w,
                    dst.top + c.y * h
            );
        }
    }

    @Override
    public void apply(PageRenderContext renderContext) {
        if (renderContext == null || strokes.isEmpty()) {
            return;
        }
        Bitmap target = renderContext.getBitmap();
        Canvas canvas = renderContext.getCanvas();
        if (target == null || target.isRecycled() || canvas == null) {
            return;
        }
        RectF pageRect = new RectF(0f, 0f, target.getWidth(), target.getHeight());
        RectF dst = mapTo(pageRect);
        if (dst.width() <= 0f || dst.height() <= 0f) {
            return;
        }
        drawOnCanvas(canvas, dst);
    }

    public void drawOnCanvas(Canvas canvas, RectF dst) {
        if (canvas == null || dst == null || dst.isEmpty() || strokes.isEmpty()) {
            return;
        }
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        paint.setStrokeWidth(Math.max(0.75f, strokeWidthRatio * dst.width()));

        Path path = new Path();
        AndroidSink sink = new AndroidSink(path);
        for (List<PointF> stroke : strokes) {
            emit(stroke, dst, sink);
        }
        canvas.drawPath(path, paint);
    }
}
