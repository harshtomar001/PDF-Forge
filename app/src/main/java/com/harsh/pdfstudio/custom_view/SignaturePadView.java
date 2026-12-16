package com.harsh.pdfstudio.custom_view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Freehand signature drawing view backed by vector {@link Path} strokes so strokes
 * redraw cleanly across size changes and export to a trimmed transparent {@code ARGB_8888} bitmap.
 */
public class SignaturePadView extends View {

    private static final float DEFAULT_STROKE_DP = 4.0f;
    private static final float DEFAULT_PADDING_DP = 12f;

    public static final class VectorSignature {
        public final List<List<PointF>> strokes;
        public final float strokeWidthRatio;
        public final int color;
        public final float aspectRatio;

        public VectorSignature(
                List<List<PointF>> strokes,
                float strokeWidthRatio,
                int color,
                float aspectRatio) {
            this.strokes = strokes;
            this.strokeWidthRatio = strokeWidthRatio;
            this.color = color;
            this.aspectRatio = aspectRatio;
        }
    }

    private static final class Stroke {
        final Path path;
        final List<PointF> points;
        final int color;
        final float strokeWidth;

        Stroke(Path path, List<PointF> points, int color, float strokeWidth) {
            this.path = path;
            this.points = points;
            this.color = color;
            this.strokeWidth = strokeWidth;
        }
    }

    private final List<Stroke> strokes = new ArrayList<>();
    private final Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

    @Nullable
    private Stroke currentStroke;
    private float lastX;
    private float lastY;
    private int inkColor = Color.BLACK;
    private float strokeWidthPx;

    public SignaturePadView(Context context) {
        super(context);
        init(context);
    }

    public SignaturePadView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public SignaturePadView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        strokeWidthPx = DEFAULT_STROKE_DP * density;
        drawPaint.setStyle(Paint.Style.STROKE);
        drawPaint.setStrokeCap(Paint.Cap.ROUND);
        drawPaint.setStrokeJoin(Paint.Join.ROUND);
        drawPaint.setColor(inkColor);
        drawPaint.setStrokeWidth(strokeWidthPx);
    }

    public void setInkColor(int color) {
        this.inkColor = color;
        drawPaint.setColor(color);
        invalidate();
    }

    public int getInkColor() {
        return inkColor;
    }

    public void setStrokeWidth(float widthPx) {
        if (widthPx > 0f) {
            this.strokeWidthPx = widthPx;
            drawPaint.setStrokeWidth(widthPx);
            invalidate();
        }
    }

    public boolean hasSignature() {
        return !strokes.isEmpty();
    }

    public boolean undoLastStroke() {
        if (strokes.isEmpty()) {
            return false;
        }
        strokes.remove(strokes.size() - 1);
        currentStroke = null;
        invalidate();
        return true;
    }

    public void clear() {
        strokes.clear();
        currentStroke = null;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (Stroke stroke : strokes) {
            drawPaint.setColor(stroke.color);
            drawPaint.setStrokeWidth(stroke.strokeWidth);
            canvas.drawPath(stroke.path, drawPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }
        float x = clampX(event.getX());
        float y = clampY(event.getY());

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                Path path = new Path();
                path.moveTo(x, y);
                // Tiny segment ensures a tap still renders a visible ink dot
                path.lineTo(x + 0.1f, y + 0.1f);
                List<PointF> pts = new ArrayList<>();
                pts.add(new PointF(x, y));
                currentStroke = new Stroke(path, pts, inkColor, strokeWidthPx);
                strokes.add(currentStroke);
                lastX = x;
                lastY = y;
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (currentStroke != null) {
                    float midX = (lastX + x) / 2f;
                    float midY = (lastY + y) / 2f;
                    currentStroke.path.quadTo(lastX, lastY, midX, midY);
                    if (Math.hypot(x - lastX, y - lastY) >= 2f) {
                        currentStroke.points.add(new PointF(x, y));
                    }
                    lastX = x;
                    lastY = y;
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (currentStroke != null) {
                    currentStroke.path.lineTo(x, y);
                    PointF lastPt = currentStroke.points.isEmpty()
                            ? null
                            : currentStroke.points.get(currentStroke.points.size() - 1);
                    if (lastPt == null || Math.hypot(x - lastPt.x, y - lastPt.y) >= 0.5f) {
                        currentStroke.points.add(new PointF(x, y));
                    }
                    currentStroke = null;
                    invalidate();
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;

            case MotionEvent.ACTION_CANCEL:
                if (currentStroke != null) {
                    strokes.remove(currentStroke);
                    currentStroke = null;
                    invalidate();
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }

    private float clampX(float x) {
        if (getWidth() <= 0) return Math.max(0f, x);
        return Math.max(0f, Math.min(x, getWidth()));
    }

    private float clampY(float y) {
        if (getHeight() <= 0) return Math.max(0f, y);
        return Math.max(0f, Math.min(y, getHeight()));
    }

    /**
     * Exports all drawn strokes onto a trimmed transparent {@link Bitmap.Config#ARGB_8888} bitmap.
     * Returns {@code null} if no strokes exist or bitmap allocation fails.
     */
    @Nullable
    public Bitmap exportTrimmedBitmap() {
        int defaultPad = Math.round(DEFAULT_PADDING_DP * getResources().getDisplayMetrics().density);
        return exportTrimmedBitmap(defaultPad);
    }

    @Nullable
    public Bitmap exportTrimmedBitmap(int paddingPx) {
        if (strokes.isEmpty()) {
            return null;
        }
        int pad = Math.max(0, paddingPx);
        RectF union = new RectF();
        RectF strokeBounds = new RectF();
        boolean hasBounds = false;

        for (Stroke stroke : strokes) {
            stroke.path.computeBounds(strokeBounds, true);
            float halfStroke = stroke.strokeWidth / 2f + 1f;
            strokeBounds.inset(-halfStroke, -halfStroke);
            if (!hasBounds) {
                union.set(strokeBounds);
                hasBounds = true;
            } else {
                union.union(strokeBounds);
            }
        }

        if (!hasBounds) {
            return null;
        }

        int outWidth = Math.max(1, (int) Math.ceil(union.width()) + pad * 2);
        int outHeight = Math.max(1, (int) Math.ceil(union.height()) + pad * 2);

        try {
            Bitmap bitmap = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.TRANSPARENT);

            Canvas canvas = new Canvas(bitmap);
            canvas.translate(-union.left + pad, -union.top + pad);

            Paint exportPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            exportPaint.setStyle(Paint.Style.STROKE);
            exportPaint.setStrokeCap(Paint.Cap.ROUND);
            exportPaint.setStrokeJoin(Paint.Join.ROUND);

            for (Stroke stroke : strokes) {
                exportPaint.setColor(stroke.color);
                exportPaint.setStrokeWidth(stroke.strokeWidth);
                canvas.drawPath(stroke.path, exportPaint);
            }
            return bitmap;
        } catch (OutOfMemoryError | IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Exports all drawn strokes as normalized [0..1] vector point lists relative to the
     * signature's tight bounding box, preserving proportional stroke width and aspect ratio.
     */
    @Nullable
    public VectorSignature exportVectorSignature() {
        if (strokes.isEmpty()) {
            return null;
        }
        RectF union = new RectF();
        RectF strokeBounds = new RectF();
        boolean hasBounds = false;
        float maxStrokeWidth = strokeWidthPx;
        int sigColor = inkColor;

        for (Stroke stroke : strokes) {
            stroke.path.computeBounds(strokeBounds, true);
            float halfStroke = stroke.strokeWidth / 2f + 1f;
            strokeBounds.inset(-halfStroke, -halfStroke);
            if (!hasBounds) {
                union.set(strokeBounds);
                hasBounds = true;
            } else {
                union.union(strokeBounds);
            }
            maxStrokeWidth = Math.max(maxStrokeWidth, stroke.strokeWidth);
            sigColor = stroke.color;
        }

        if (!hasBounds) {
            return null;
        }

        float boxW = Math.max(12f, union.width());
        float boxH = Math.max(12f, union.height());
        List<List<PointF>> normalized = new ArrayList<>(strokes.size());
        for (Stroke stroke : strokes) {
            if (stroke.points == null || stroke.points.isEmpty()) continue;
            List<PointF> pts = new ArrayList<>(stroke.points.size());
            for (PointF p : stroke.points) {
                float nx = Math.max(0f, Math.min(1f, (p.x - union.left) / boxW));
                float ny = Math.max(0f, Math.min(1f, (p.y - union.top) / boxH));
                pts.add(new PointF(nx, ny));
            }
            normalized.add(pts);
        }
        if (normalized.isEmpty()) {
            return null;
        }
        float strokeWidthRatio = Math.max(0.004f, maxStrokeWidth / boxW);
        float aspectRatio = Math.max(0.1f, boxW / boxH);
        return new VectorSignature(normalized, strokeWidthRatio, sigColor, aspectRatio);
    }
}
