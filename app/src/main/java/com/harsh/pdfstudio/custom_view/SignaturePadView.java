package com.harsh.pdfstudio.custom_view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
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

    private static final float DEFAULT_STROKE_DP = 3.5f;
    private static final float DEFAULT_PADDING_DP = 12f;

    private static final class Stroke {
        final Path path;
        final int color;
        final float strokeWidth;

        Stroke(Path path, int color, float strokeWidth) {
            this.path = path;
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
                currentStroke = new Stroke(path, inkColor, strokeWidthPx);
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
                    lastX = x;
                    lastY = y;
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (currentStroke != null) {
                    currentStroke.path.lineTo(x, y);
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
}
