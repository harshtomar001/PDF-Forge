package com.harsh.pdfstudio.custom_view;

import android.content.Context;
import android.graphics.Bitmap;
import  android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class EraserView extends View {

    private static final class EraseStroke {
        final List<PointF> points = new ArrayList<>();
        final float size;
        final int color;

        EraseStroke(float size, int color) {
            this.size = size;
            this.color = color;
        }
    }

    private final List<EraseStroke> strokeHistory = new ArrayList<>();
    private final List<EraseStroke> redoHistory = new ArrayList<>();
    private EraseStroke activeStroke;

    private ZoomController zoomController;
    private ScaleGestureDetector scaleDetector;

    private final Path eraserPath = new Path();

    private int activePointerId = MotionEvent.INVALID_POINTER_ID;

    private Bitmap workingBitmap;
    private Canvas eraseCanvas;
    private Paint erasePaint;
    private int currentEraserColor = Color.WHITE;

    private Bitmap pageBitmap;

    private float eraserSize = 30f;

    private float lastX;
    private float lastY;

    private float eraserX;
    private float eraserY;
    private boolean showEraserCursor = false;

    Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    Paint tipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);


    public EraserView(Context context ) {
        super(context);
        init();
    }

    public EraserView(Context context, AttributeSet attrs ) {
        super(context, attrs);
        init();
    }

    public EraserView(Context context, AttributeSet attrs, int defStyleAttr ) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {

        zoomController = new ZoomController();

        erasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        erasePaint.setStyle(Paint.Style.FILL);
        applyErasePaintColor(erasePaint, currentEraserColor);

        initGesture();

        setFocusable(true);
        setFocusableInTouchMode(true);

    }


    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        fitBitmapToView();
    }

    private void fitBitmapToView() {
        if (workingBitmap == null || workingBitmap.isRecycled()) {
            return;
        }
        int vw = getWidth();
        int vh = getHeight();
        int bw = workingBitmap.getWidth();
        int bh = workingBitmap.getHeight();
        if (vw <= 0 || vh <= 0 || bw <= 0 || bh <= 0) {
            return;
        }
        float scale = Math.min((float) vw / bw, (float) vh / bh);
        float panX = (vw - bw * scale) / 2f;
        float panY = (vh - bh * scale) / 2f;
        zoomController.setBaseFit(scale, panX, panY);
    }

    @Override
    protected void onDraw(Canvas canvas) {

        super.onDraw(canvas);

        canvas.save();

        canvas.concat(
                zoomController.getMatrix()
        );

        if (workingBitmap != null) {
            canvas.drawBitmap(
                    workingBitmap,
                    0,
                    0,
                    null
            );
        }

        if (showEraserCursor) {

            drawEraserCursor(canvas, eraserX, eraserY, eraserSize);

        }

        canvas.restore();

    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {

        // Always give events to zoom detector.
        scaleDetector.onTouchEvent(event);

        switch (event.getActionMasked()) {

            case MotionEvent.ACTION_DOWN: {
                activePointerId = event.getPointerId(0);
                lastX = event.getX(0);
                lastY = event.getY(0);

                PointF start = zoomController.screenToPage(lastX, lastY);
                eraserX = start.x;
                eraserY = start.y;
                showEraserCursor = true;

                eraserPath.reset();
                eraserPath.moveTo(start.x, start.y);

                activeStroke = new EraseStroke(eraserSize, erasePaint.getColor());
                activeStroke.points.add(new PointF(start.x, start.y));

                // erase a dot immediately so a tap actually erases something
                eraseAt(start.x, start.y);

                invalidate();
                return true;
            }


            case MotionEvent.ACTION_POINTER_DOWN:

                // Second finger means the user is starting
                // a pinch gesture.

                showEraserCursor = false;

                // Cancel the current eraser stroke.
                eraserPath.reset();

                return true;


            case MotionEvent.ACTION_MOVE: {

                // Never erase while zooming.
                if (event.getPointerCount() > 1
                        || scaleDetector.isInProgress()) {

                    return true;
                }

                int pointerIndex =
                        event.findPointerIndex(activePointerId);

                if (pointerIndex < 0) {
                    return true;
                }

                float currentX =
                        event.getX(pointerIndex);

                float currentY =
                        event.getY(pointerIndex);


                PointF start =
                        zoomController.screenToPage(
                                lastX,
                                lastY
                        );

                PointF end =
                        zoomController.screenToPage(
                                currentX,
                                currentY
                        );


                // Add the movement to the stroke.
                eraserPath.lineTo(
                        end.x,
                        end.y
                );

                showEraserCursor = true;

                if (activeStroke != null) {
                    activeStroke.points.add(new PointF(end.x, end.y));
                }

                // Actually erase this segment.
                eraseLine(
                        start.x,
                        start.y,
                        end.x,
                        end.y,
                        erasePaint
                );

                eraserX = end.x;
                eraserY = end.y;


                lastX = currentX;
                lastY = currentY;

                invalidate();

                return true;
            }


            case MotionEvent.ACTION_POINTER_UP: {

                int releasedPointer =
                        event.getPointerId(event.getActionIndex());

                if (releasedPointer == activePointerId) {

                    // Active finger was released — hand off to another one.
                    activePointerId = MotionEvent.INVALID_POINTER_ID;

                    for (int i = 0; i < event.getPointerCount(); i++) {
                        if (event.getPointerId(i) != releasedPointer) {
                            activePointerId = event.getPointerId(i);
                            lastX = event.getX(i);
                            lastY = event.getY(i);
                            break;
                        }
                    }

                } else {


                    int activeIndex = event.findPointerIndex(activePointerId);

                    if (activeIndex >= 0) {
                        lastX = event.getX(activeIndex);
                        lastY = event.getY(activeIndex);
                    }
                }

                // Don't continue the old eraser stroke after a pinch.
                eraserPath.reset();

                PointF resync = zoomController.screenToPage(lastX, lastY);
                eraserPath.moveTo(resync.x, resync.y);

                return true;
            }


            case MotionEvent.ACTION_UP:

                // Finish the stroke.
                commitActiveStroke();
                eraserPath.reset();

                showEraserCursor = false;

                activePointerId = MotionEvent.INVALID_POINTER_ID;

                performClick();
                invalidate();

                return true;


            case MotionEvent.ACTION_CANCEL:

                commitActiveStroke();
                eraserPath.reset();

                showEraserCursor = false;

                activePointerId = MotionEvent.INVALID_POINTER_ID;

                invalidate();

                return true;
        }

        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void commitActiveStroke() {
        if (activeStroke != null && !activeStroke.points.isEmpty()) {
            strokeHistory.add(activeStroke);
            redoHistory.clear();
        }
        activeStroke = null;
    }

    private void drawEraserCursor(Canvas canvas, float cx, float cy, float size) {

        bodyPaint.setStyle(Paint.Style.FILL);
        bodyPaint.setColor(Color.parseColor("#FFB6C1")); // pink body


        tipPaint.setStyle(Paint.Style.FILL);
        tipPaint.setColor(Color.WHITE);


        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(Math.max(2f, size * 0.04f));
        outlinePaint.setColor(Color.DKGRAY);

        canvas.save();
        canvas.translate(cx, cy);

        float halfW = size / 2f;
        float halfH = size / 3.5f; // eraser is wider than tall
        float corner = halfH * 0.4f;

        RectF bodyRect = new RectF(-halfW, -halfH, halfW, halfH);

        // main body
        canvas.drawRoundRect(bodyRect, corner, corner, bodyPaint);

        // white tip on right side
        RectF tipRect = new RectF(halfW * 0.35f, -halfH, halfW, halfH);
        canvas.drawRoundRect(tipRect, corner, corner, tipPaint);
        // square off the inner edge so it blends with body
        canvas.drawRect(halfW * 0.35f, -halfH, halfW * 0.35f + corner, halfH, tipPaint);

        // outline
        canvas.drawRoundRect(bodyRect, corner, corner, outlinePaint);

        // divider line between body and tip
        canvas.drawLine(halfW * 0.35f, -halfH, halfW * 0.35f, halfH, outlinePaint);

        canvas.restore();
    }

    private void initGesture() {

        scaleDetector =
                new ScaleGestureDetector(
                        getContext(),

                        new ScaleGestureDetector
                                .SimpleOnScaleGestureListener() {

                            @Override
                            public boolean onScale(
                                    ScaleGestureDetector detector) {

                                zoomController.zoomAt(
                                        detector.getScaleFactor(),
                                        detector.getFocusX(),
                                        detector.getFocusY()
                                );

                                invalidate();

                                return true;
                            }
                        }
                );
    }

    private void eraseAt(float pageX, float pageY) {
        eraseAt(pageX, pageY, eraserSize / 2f, erasePaint);
    }

    private void eraseAt(float pageX, float pageY, float radius, Paint paint) {
        if (eraseCanvas == null || paint == null) {
            return;
        }
        eraseCanvas.drawCircle(pageX, pageY, radius, paint);
        invalidate();
    }

    public void setPageBitmap(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return;
        }

        pageBitmap = bitmap;
        strokeHistory.clear();
        redoHistory.clear();
        activeStroke = null;

        Bitmap copy = bitmap.copy(Bitmap.Config.ARGB_8888, true);
        if (copy == null) {
            return;
        }
        copy.setHasAlpha(true);
        workingBitmap = copy;
        eraseCanvas = new Canvas(workingBitmap);
        fitBitmapToView();

        if (erasePaint == null) {
            erasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            erasePaint.setStyle(Paint.Style.FILL);
        }
        applyErasePaintColor(erasePaint, currentEraserColor);

        invalidate();
    }

    private void eraseLine(float x1, float y1, float x2, float y2, Paint paint) {
        eraseLine(x1, y1, x2, y2, eraserSize, paint);
    }

    private void eraseLine(float x1, float y1, float x2, float y2, float size, Paint paint) {

        float distance = (float) Math.hypot(x2 - x1, y2 - y1);

        float step = Math.max(1f, size * 0.25f);

        int count = Math.max(1, (int) Math.ceil(distance / step));

        float radius = size / 2f;
        for (int i = 0; i <= count; i++) {

            float t = i / (float) count;

            float x = x1 + (x2 - x1) * t;

            float y = y1 + (y2 - y1) * t;

            eraseAt(x, y, radius, paint);
        }
    }

    public void setEraserSize(float size) {

        eraserSize = size;

        invalidate();

    }

    public void resetEraser() {

        if (pageBitmap == null) {
            return;
        }

        // 1. Stop current eraser stroke
        strokeHistory.clear();
        redoHistory.clear();
        activeStroke = null;
        eraserPath.reset();

        // 2. Reset touch state
        activePointerId = MotionEvent.INVALID_POINTER_ID;

        lastX = 0f;
        lastY = 0f;

        // 3. Create a completely fresh bitmap
        Bitmap newBitmap = pageBitmap.copy(
                Bitmap.Config.ARGB_8888,
                true
        );

        if (newBitmap == null) {
            return;
        }

        // 4. Replace old working bitmap
        Bitmap oldBitmap = workingBitmap;

        newBitmap.setHasAlpha(true);
        workingBitmap = newBitmap;

        // 5. Create a NEW canvas attached to the new bitmap
        eraseCanvas = new Canvas(workingBitmap);

        // 6. Recreate erase paint if necessary
        if (erasePaint == null) {

            erasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            erasePaint.setStyle(Paint.Style.FILL);
        }

        // 7. Old bitmap is no longer needed
        if (oldBitmap != null
                && oldBitmap != pageBitmap
                && !oldBitmap.isRecycled()) {

            oldBitmap.recycle();
        }

        // 8. Redraw
        fitBitmapToView();
        invalidate();
    }

    public boolean undo() {
        if (strokeHistory.isEmpty() || pageBitmap == null) {
            return false;
        }
        EraseStroke last = strokeHistory.remove(strokeHistory.size() - 1);
        redoHistory.add(last);
        replayStrokes();
        return true;
    }

    public boolean redo() {
        if (redoHistory.isEmpty() || pageBitmap == null) {
            return false;
        }
        EraseStroke restored = redoHistory.remove(redoHistory.size() - 1);
        strokeHistory.add(restored);
        replayStrokes();
        return true;
    }

    private void replayStrokes() {
        if (pageBitmap == null) {
            return;
        }
        Bitmap fresh = pageBitmap.copy(Bitmap.Config.ARGB_8888, true);
        if (fresh == null) {
            return;
        }
        fresh.setHasAlpha(true);
        Bitmap oldBitmap = workingBitmap;
        workingBitmap = fresh;
        eraseCanvas = new Canvas(workingBitmap);

        Paint replayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        replayPaint.setStyle(Paint.Style.FILL);

        for (EraseStroke stroke : strokeHistory) {
            applyErasePaintColor(replayPaint, stroke.color);
            if (stroke.points.isEmpty()) {
                continue;
            }
            PointF prev = stroke.points.get(0);
            eraseAt(prev.x, prev.y, stroke.size / 2f, replayPaint);
            for (int i = 1; i < stroke.points.size(); i++) {
                PointF curr = stroke.points.get(i);
                eraseLine(prev.x, prev.y, curr.x, curr.y, stroke.size, replayPaint);
                prev = curr;
            }
        }

        if (oldBitmap != null && oldBitmap != pageBitmap && !oldBitmap.isRecycled()) {
            oldBitmap.recycle();
        }
        invalidate();
    }

    public com.harsh.pdfstudio.operations.EraseOperation createEraseOperation() {
        if (pageBitmap == null || pageBitmap.isRecycled() || strokeHistory.isEmpty()) {
            return null;
        }
        List<com.harsh.pdfstudio.operations.EraseOperation.StrokeData> exported =
                new ArrayList<>(strokeHistory.size());
        for (EraseStroke stroke : strokeHistory) {
            exported.add(new com.harsh.pdfstudio.operations.EraseOperation.StrokeData(
                    stroke.points, stroke.size, stroke.color));
        }
        return com.harsh.pdfstudio.operations.EraseOperation.fromStrokes(
                exported, pageBitmap.getWidth(), pageBitmap.getHeight());
    }

    public Bitmap getWorkingBitmap() {
        return workingBitmap;
    }

    /**
     * Recycles the exclusively-owned {@link #workingBitmap} (only when distinct from borrowed
     * {@link #pageBitmap}) and clears borrowed references without recycling {@link #pageBitmap}.
     * Safe to invoke multiple times.
     */
    public void releaseResources() {
        if (workingBitmap != null && workingBitmap != pageBitmap && !workingBitmap.isRecycled()) {
            workingBitmap.recycle();
        }
        workingBitmap = null;
        eraseCanvas = null;
        pageBitmap = null;
        strokeHistory.clear();
        redoHistory.clear();
        activeStroke = null;
        invalidate();
    }

    public boolean hasEdits() {
        return !strokeHistory.isEmpty();
    }

    public void setEraserColor(int color) {
        currentEraserColor = color;
        if (erasePaint == null) {
            erasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            erasePaint.setStyle(Paint.Style.FILL);
        }
        applyErasePaintColor(erasePaint, color);
    }

    public int getEraserColor() {
        return currentEraserColor;
    }

    private static void applyErasePaintColor(Paint paint, int color) {
        paint.setAntiAlias(true);
        paint.setXfermode(null);
        paint.setColor(Color.alpha(color) == 0 ? Color.WHITE : color);
    }

}