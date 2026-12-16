package com.harsh.pdfstudio.custom_view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import com.github.chrisbanes.photoview.PhotoView;
import com.harsh.pdfstudio.operations.SignatureOperation;

import java.util.ArrayList;
import java.util.List;

/**
 * Transparent vector overlay positioned directly over {@link PhotoView} that redraws
 * {@link SignatureOperation} paths at the current zoom/pan matrix so signatures stay
 * razor-sharp at any magnification.
 */
public class SignatureOverlayView extends View {

    private final List<SignatureOperation> operations = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path scratchPath = new Path();
    private final SignatureOperation.AndroidSink scratchSink = new SignatureOperation.AndroidSink(scratchPath);
    @Nullable
    private PhotoView photoView;

    public SignatureOverlayView(Context context) {
        super(context);
        init();
    }

    public SignatureOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SignatureOverlayView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void attachPhotoView(@Nullable PhotoView photoView) {
        this.photoView = photoView;
        invalidate();
    }

    public void setOperations(@Nullable List<SignatureOperation> ops) {
        operations.clear();
        if (ops != null) {
            operations.addAll(ops);
        }
        invalidate();
    }

    public void clearOperations() {
        if (!operations.isEmpty()) {
            operations.clear();
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (operations.isEmpty() || photoView == null) {
            return;
        }
        RectF page = photoView.getDisplayRect();
        if (page == null || page.width() <= 0f || page.height() <= 0f) {
            return;
        }

        canvas.save();
        canvas.clipRect(page);
        for (SignatureOperation op : operations) {
            if (op == null) continue;
            RectF dst = op.mapTo(page);
            if (dst.width() <= 0f || dst.height() <= 0f) continue;

            scratchPath.reset();
            for (List<PointF> s : op.getStrokes()) {
                SignatureOperation.emit(s, dst, scratchSink);
            }
            paint.setColor(op.getColor());
            paint.setStrokeWidth(Math.max(0.75f, op.getStrokeWidthRatio() * dst.width()));
            canvas.drawPath(scratchPath, paint);
        }
        canvas.restore();
    }
}
