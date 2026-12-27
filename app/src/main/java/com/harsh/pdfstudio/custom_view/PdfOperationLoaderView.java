package com.harsh.pdfstudio.custom_view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import androidx.annotation.ColorInt;
import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.google.android.material.color.MaterialColors;
import com.harsh.pdfstudio.R;

/**
 * 100% native Android Canvas/ValueAnimator operation loader supporting the 13 selected
 * PDF Forge animations without any WebView, HTML, CSS, or JavaScript.
 *
 * All drawing uses a virtual 180x116 coordinate stage centered at (0,0) and scaled
 * uniformly to fit the measured view bounds without double-applying display density.
 */
public class PdfOperationLoaderView extends View {

    public enum LoaderType {
        CRT_1, // Create PDF: Page builder
        CMP_1, // Compress PDF: Press plates
        MRG_1, // Merge PDF: Two into one
        OCR_1, // OCR: Laser scan
        ROT_1, // Rotate PDF: Quarter turns
        PPT_1, // PPT to PDF: Slide to page
        DOC_3, // DOCX to PDF: Conveyor
        WTM_2, // Watermark PDF: Diagonal reveal
        EDT_1, // Edit PDF: Pencil writing
        NUM_1, // Number PDF: Page counter
        LCK_1, // Lock PDF: Snap shut
        UNL_1, // Unlock PDF: Shake and open
        IMG_1, // PDF to Image: Photo pop
        SPL_2  // Split PDF: Deal pages
    }

    private static final float STAGE_W = 180f;
    private static final float STAGE_H = 116f;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF rect2 = new RectF();
    private final Path path = new Path();

    private final float density;
    private LoaderType loaderType = LoaderType.CRT_1;
    private @Nullable Integer accentColorOverride = null;
    private ValueAnimator animator;
    private float phase = 0f;
    private boolean isRunning = false;
    private int determinateProgress = -1;

    private int colorPrimary;
    private int colorSurface;
    private int colorOnPrimary;
    private int colorLineMuted;
    private int colorTextMuted;

    public PdfOperationLoaderView(@NonNull Context context) {
        this(context, null);
    }

    public PdfOperationLoaderView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PdfOperationLoaderView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = context.getResources().getDisplayMetrics().density;
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.PdfOperationLoaderView);
            int idx = a.getInt(R.styleable.PdfOperationLoaderView_loaderType, 0);
            LoaderType[] values = LoaderType.values();
            if (idx >= 0 && idx < values.length) {
                loaderType = values[idx];
            }
            if (a.hasValue(R.styleable.PdfOperationLoaderView_loaderAccentColor)) {
                accentColorOverride = a.getColor(R.styleable.PdfOperationLoaderView_loaderAccentColor, 0);
            }
            a.recycle();
        }
        resolveThemeColors(context);
        initPaints();
    }

    private void resolveThemeColors(@NonNull Context context) {
        int themePrimary = MaterialColors.getColor(
                context, androidx.appcompat.R.attr.colorPrimary,
                ContextCompat.getColor(context, R.color.color_primary));
        colorPrimary = accentColorOverride != null ? accentColorOverride : themePrimary;
        colorSurface = MaterialColors.getColor(
                context, com.google.android.material.R.attr.colorSurface,
                ContextCompat.getColor(context, R.color.color_surface));
        colorOnPrimary = accentColorOverride != null
                ? Color.WHITE
                : MaterialColors.getColor(
                        context, com.google.android.material.R.attr.colorOnPrimary,
                        ContextCompat.getColor(context, R.color.color_on_primary));
        colorLineMuted = ContextCompat.getColor(context, R.color.color_border);
        colorTextMuted = ContextCompat.getColor(context, R.color.color_text_secondary);
    }

    private void initPaints() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        linePaint.setStyle(Paint.Style.FILL);
        glowPaint.setStyle(Paint.Style.FILL);
    }

    public void setLoaderType(@NonNull LoaderType type) {
        if (this.loaderType != type) {
            this.loaderType = type;
            if (isRunning) {
                stopAnimation();
                startAnimation();
            } else {
                invalidate();
            }
        }
    }

    @NonNull
    public LoaderType getLoaderType() {
        return loaderType;
    }

    public void setAccentColor(@ColorInt int color) {
        this.accentColorOverride = color;
        resolveThemeColors(getContext());
        invalidate();
    }

    public void setAccentColorRes(@ColorRes int colorRes) {
        setAccentColor(ContextCompat.getColor(getContext(), colorRes));
    }

    @ColorInt
    public int getAccentColor() {
        return colorPrimary;
    }

    public void setProgress(int percent) {
        this.determinateProgress = Math.max(0, Math.min(100, percent));
        invalidate();
    }

    public void clearDeterminateProgress() {
        this.determinateProgress = -1;
        invalidate();
    }

    public void setAnimationPhaseForTest(float testPhase) {
        this.phase = Math.max(0f, Math.min(1f, testPhase));
        invalidate();
    }

    public void startAnimation() {
        isRunning = true;
        resolveThemeColors(getContext());
        if (isReducedMotionEnabled() || getVisibility() != VISIBLE || !isAttachedToWindow()) {
            phase = 0.5f;
            invalidate();
            return;
        }
        ensureAnimatorRunning();
    }

    public void stopAnimation() {
        isRunning = false;
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    public boolean isAnimating() {
        return isRunning && animator != null && animator.isRunning();
    }

    private void ensureAnimatorRunning() {
        if (animator != null && animator.isRunning()) {
            return;
        }
        if (animator != null) {
            animator.cancel();
        }
        long durationMs = durationFor(loaderType);
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(durationMs);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setRepeatMode(ValueAnimator.RESTART);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(anim -> {
            phase = (float) anim.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private static long durationFor(LoaderType type) {
        switch (type) {
            case ROT_1: return 2600L;
            case OCR_1: return 1900L;
            case IMG_1: return 1800L;
            case MRG_1: return 1600L;
            case CRT_1:
            case SPL_2: return 1800L;
            case NUM_1: return 1800L;
            case WTM_2: return 2000L;
            case EDT_1: return 1600L;
            case LCK_1:
            case UNL_1: return 2200L;
            case CMP_1: return 1300L;
            case PPT_1:
            case DOC_3: return 1500L;
            default: return 1600L;
        }
    }

    private boolean isReducedMotionEnabled() {
        try {
            if (!ValueAnimator.areAnimatorsEnabled()) {
                return true;
            }
            float scale = Settings.Global.getFloat(
                    getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
            );
            return scale == 0f;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (isRunning && getVisibility() == VISIBLE && !isReducedMotionEnabled()) {
            ensureAnimatorRunning();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        } else if (isRunning && isAttachedToWindow() && !isReducedMotionEnabled()) {
            ensureAnimatorRunning();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        } else if (isRunning && getVisibility() == VISIBLE && isAttachedToWindow() && !isReducedMotionEnabled()) {
            ensureAnimatorRunning();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredW = Math.round(164f * density);
        int desiredH = Math.round(108f * density);
        setMeasuredDimension(
                resolveSize(desiredW, widthMeasureSpec),
                resolveSize(desiredH, heightMeasureSpec)
        );
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;

        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float s = Math.min(w / STAGE_W, h / STAGE_H);

        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(s, s);

        switch (loaderType) {
            case CRT_1: drawPageBuilder(canvas); break;
            case CMP_1: drawPressPlates(canvas); break;
            case MRG_1: drawTwoIntoOne(canvas); break;
            case OCR_1: drawLaserScan(canvas); break;
            case ROT_1: drawQuarterTurns(canvas); break;
            case PPT_1: drawSlideToPage(canvas); break;
            case DOC_3: drawConveyor(canvas); break;
            case WTM_2: drawDiagonalReveal(canvas); break;
            case EDT_1: drawPencilWriting(canvas); break;
            case NUM_1: drawPageCounter(canvas); break;
            case LCK_1: drawLock(canvas, false); break;
            case UNL_1: drawLock(canvas, true); break;
            case IMG_1: drawPhotoPop(canvas); break;
            case SPL_2: drawDealPages(canvas); break;
        }
        canvas.restore();
    }

    private void drawPageBox(Canvas canvas, float cx, float cy, float pw, float ph, boolean withLines) {
        float r = 6f;
        rect.set(cx - pw * 0.5f, cy - ph * 0.5f, cx + pw * 0.5f, cy + ph * 0.5f);
        fillPaint.setColor(colorSurface);
        canvas.drawRoundRect(rect, r, r, fillPaint);

        strokePaint.setColor(colorPrimary);
        strokePaint.setStrokeWidth(2.4f);
        canvas.drawRoundRect(rect, r, r, strokePaint);

        if (withLines) {
            linePaint.setColor(colorLineMuted);
            float pad = 7f;
            float lineH = 3.2f;
            float top = rect.top + 12f;
            for (int i = 0; i < 3; i++) {
                float y = top + i * 8.5f;
                if (y + lineH < rect.bottom - 6f) {
                    rect2.set(rect.left + pad, y, rect.right - pad, y + lineH);
                    canvas.drawRoundRect(rect2, lineH * 0.5f, lineH * 0.5f, linePaint);
                }
            }
        }
    }

    private void drawPageBuilder(Canvas canvas) {
        float pw = 54f;
        float ph = 72f;
        drawPageBox(canvas, 0f, 0f, pw, ph, false);

        float maxLineW = 34f;
        float lineH = 4f;
        float left = -maxLineW * 0.5f;
        fillPaint.setColor(colorPrimary);
        for (int i = 0; i < 3; i++) {
            float p = (phase + i * 0.14f) % 1.0f;
            float frac = p < 0.75f ? (p / 0.75f) : 1f;
            float y = -12f + i * 11f;
            rect.set(left, y, left + maxLineW * frac, y + lineH);
            canvas.drawRoundRect(rect, lineH * 0.5f, lineH * 0.5f, fillPaint);
        }
    }

    private void drawPressPlates(Canvas canvas) {
        float plateW = 84f;
        float plateH = 11f;
        float bob = (float) Math.sin(phase * Math.PI * 2.0) * 0.5f + 0.5f; // 0..1
        float topY = -40f + bob * 10f;
        float bottomY = 29f;

        // Squashing page in center
        float scaleY = 1f - 0.38f * bob;
        canvas.save();
        canvas.scale(1f, scaleY, 0f, 0f);
        drawPageBox(canvas, 0f, 0f, 48f, 54f, true);
        canvas.restore();

        // Top & bottom plates
        fillPaint.setColor(colorPrimary);
        rect.set(-plateW * 0.5f, topY, plateW * 0.5f, topY + plateH);
        canvas.drawRoundRect(rect, 4f, 4f, fillPaint);

        rect.set(-plateW * 0.5f, bottomY, plateW * 0.5f, bottomY + plateH);
        canvas.drawRoundRect(rect, 4f, 4f, fillPaint);
    }

    private void drawTwoIntoOne(Canvas canvas) {
        // Two complete PDF pages converging smoothly toward center without leaving [-90..+90]
        float pw = 42f;
        float ph = 56f;
        float t = phase < 0.65f ? (phase / 0.65f) : 1f;
        float ease = 1f - (1f - t) * (1f - t);
        float centerDist = 48f - ease * 38f; // starts at +/-48 (outer edge +/-69 inside +/-90), ends at +/-10
        int alpha = Math.round((0.45f + 0.55f * Math.min(1f, t * 2f)) * 255f);

        canvas.save();
        fillPaint.setAlpha(alpha);
        strokePaint.setAlpha(alpha);
        linePaint.setAlpha(alpha);
        drawPageBox(canvas, -centerDist, 0f, pw, ph, true);
        drawPageBox(canvas, centerDist, 0f, pw, ph, true);
        fillPaint.setAlpha(255);
        strokePaint.setAlpha(255);
        linePaint.setAlpha(255);
        canvas.restore();
    }

    private void drawLaserScan(Canvas canvas) {
        float pw = 62f;
        float ph = 80f;
        drawPageBox(canvas, 0f, 0f, pw, ph, true);

        float scanFrac = phase < 0.5f ? (phase * 2f) : (2f - phase * 2f);
        float scanY = -ph * 0.42f + scanFrac * (ph * 0.84f);

        glowPaint.setShader(new LinearGradient(
                0f, scanY - 10f, 0f, scanY + 10f,
                new int[]{Color.TRANSPARENT, withAlpha(colorPrimary, 140), Color.TRANSPARENT},
                null, Shader.TileMode.CLAMP));
        rect.set(-pw * 0.56f, scanY - 10f, pw * 0.56f, scanY + 10f);
        canvas.drawRect(rect, glowPaint);
        glowPaint.setShader(null);

        fillPaint.setColor(colorPrimary);
        rect.set(-pw * 0.58f, scanY - 1.8f, pw * 0.58f, scanY + 1.8f);
        canvas.drawRoundRect(rect, 2f, 2f, fillPaint);
    }

    private void drawQuarterTurns(Canvas canvas) {
        float deg;
        if (phase < 0.15f) deg = 0f;
        else if (phase < 0.35f) deg = 90f * ((phase - 0.15f) / 0.20f);
        else if (phase < 0.50f) deg = 90f;
        else if (phase < 0.65f) deg = 90f + 90f * ((phase - 0.50f) / 0.15f);
        else if (phase < 0.80f) deg = 180f;
        else deg = 180f + 180f * ((phase - 0.80f) / 0.20f);

        canvas.save();
        canvas.rotate(deg);
        drawPageBox(canvas, 0f, 0f, 50f, 64f, true);
        canvas.restore();
    }

    private void drawSlideToPage(Canvas canvas) {
        // Left PPT card
        float leftCx = -50f;
        rect.set(leftCx - 24f, -18f, leftCx + 24f, 18f);
        fillPaint.setColor(colorSurface);
        canvas.drawRoundRect(rect, 6f, 6f, fillPaint);
        strokePaint.setColor(colorPrimary);
        strokePaint.setStrokeWidth(2.2f);
        canvas.drawRoundRect(rect, 6f, 6f, strokePaint);

        textPaint.setColor(colorPrimary);
        textPaint.setTextSize(12f);
        canvas.drawText("PPT", leftCx, 4.5f, textPaint);

        // Right PDF page
        drawPageBox(canvas, 50f, 0f, 44f, 58f, true);

        // 3 flying blocks
        for (int i = 0; i < 3; i++) {
            float p = (phase + i / 3f) % 1f;
            float x = -20f + p * 48f;
            float scale = 1f - 0.4f * p;
            int alpha = Math.round((p < 0.18f ? p / 0.18f : (p > 0.82f ? (1f - p) / 0.18f : 1f)) * 255f);
            fillPaint.setColor(withAlpha(colorPrimary, alpha));
            float half = 5.5f * scale;
            rect.set(x - half, -half, x + half, half);
            canvas.drawRoundRect(rect, 2.5f, 2.5f, fillPaint);
        }
    }

    private void drawConveyor(Canvas canvas) {
        // Flying pages
        for (int i = 0; i < 3; i++) {
            float p = (phase + i / 3f) % 1f;
            float x = -56f + p * 82f;
            float scale = 1f - 0.38f * p;
            int alpha = Math.round((p < 0.18f ? p / 0.18f : (p > 0.82f ? (1f - p) / 0.18f : 1f)) * 255f);
            canvas.save();
            canvas.translate(x, 0f);
            canvas.scale(scale, scale);
            fillPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
            linePaint.setAlpha(alpha);
            drawPageBox(canvas, 0f, 0f, 34f, 44f, true);
            fillPaint.setAlpha(255);
            strokePaint.setAlpha(255);
            linePaint.setAlpha(255);
            canvas.restore();
        }

        // Solid PDF target badge on right
        float rx = 48f;
        rect.set(rx - 25f, -34f, rx + 25f, 34f);
        fillPaint.setColor(colorPrimary);
        canvas.drawRoundRect(rect, 10f, 10f, fillPaint);
        textPaint.setColor(colorOnPrimary);
        textPaint.setTextSize(14f);
        canvas.drawText("PDF", rx, 5f, textPaint);
    }

    private void drawDiagonalReveal(Canvas canvas) {
        float pw = 62f;
        float ph = 82f;
        drawPageBox(canvas, 0f, 0f, pw, ph, false);

        float revealFrac = determinateProgress >= 0
                ? (determinateProgress / 100f)
                : (phase < 0.7f ? (phase / 0.7f) : 1f);

        // Subtle fill rise inside page
        fillPaint.setColor(withAlpha(colorPrimary, 38));
        float topFill = ph * 0.5f - ph * revealFrac;
        rect.set(-pw * 0.5f + 2f, topFill, pw * 0.5f - 2f, ph * 0.5f - 2f);
        canvas.drawRoundRect(rect, 4f, 4f, fillPaint);

        // Diagonal clipped watermark text
        canvas.save();
        canvas.clipRect(-pw * 0.65f, -ph * 0.5f, -pw * 0.65f + (pw * 1.3f) * revealFrac, ph * 0.5f);
        canvas.rotate(-35f);
        textPaint.setColor(colorPrimary);
        textPaint.setTextSize(13f);
        canvas.drawText("© FORGE", 0f, 5f, textPaint);
        canvas.restore();
    }

    private void drawPencilWriting(Canvas canvas) {
        float pw = 62f;
        float ph = 80f;
        drawPageBox(canvas, 0f, 0f, pw, ph, true);

        float sweep = phase < 0.5f ? (phase * 2f) : (2f - phase * 2f);
        float px = -18f + sweep * 36f;
        float py = 12f;

        // Active ink stroke beneath pencil
        strokePaint.setColor(colorPrimary);
        strokePaint.setStrokeWidth(2.6f);
        canvas.drawLine(-18f, py + 12f, px, py + 12f, strokePaint);

        // Vector pencil
        canvas.save();
        canvas.translate(px, py);
        canvas.rotate(35f);
        fillPaint.setColor(colorPrimary);
        rect.set(-4f, -15f, 4f, 6f);
        canvas.drawRoundRect(rect, 2f, 2f, fillPaint);
        path.reset();
        path.moveTo(-4f, 6f);
        path.lineTo(4f, 6f);
        path.lineTo(0f, 13f);
        path.close();
        fillPaint.setColor(colorTextMuted);
        canvas.drawPath(path, fillPaint);
        canvas.restore();
    }

    private void drawPageCounter(Canvas canvas) {
        float pw = 40f;
        float ph = 54f;
        float spacing = 50f;
        for (int i = 0; i < 3; i++) {
            float cx = (i - 1) * spacing;
            float p = (phase + i * 0.28f) % 1f;
            float pulse = (float) Math.sin(p * Math.PI);
            int alpha = Math.round((0.35f + 0.65f * pulse) * 255f);

            drawPageBox(canvas, cx, 0f, pw, ph, true);
            textPaint.setColor(withAlpha(colorPrimary, alpha));
            textPaint.setTextSize(14f);
            canvas.drawText(String.valueOf(i + 1), cx, 19f, textPaint);
        }
    }

    private void drawLock(Canvas canvas, boolean unlock) {
        // 0.00..0.45: processing (subtle shake + transition to target state)
        // 0.45..0.85: hold steady in target state (locked for LCK_1, unlocked for UNL_1)
        // 0.85..1.00: smooth reset for next loop
        float shakeDeg;
        float openFrac; // 0 = closed/locked, 1 = open/unlocked

        if (phase < 0.45f) {
            shakeDeg = (float) Math.sin((phase / 0.45f) * Math.PI * 6.0) * 3.5f;
            float trans = Math.max(0f, Math.min(1f, (phase - 0.15f) / 0.30f));
            float ease = 1f - (1f - trans) * (1f - trans);
            openFrac = unlock ? ease : (1f - ease);
        } else if (phase < 0.85f) {
            shakeDeg = 0f;
            openFrac = unlock ? 1f : 0f;
        } else {
            shakeDeg = 0f;
            float reset = (phase - 0.85f) / 0.15f;
            openFrac = unlock ? (1f - reset) : reset;
        }

        canvas.save();
        canvas.rotate(shakeDeg, 0f, 8f);

        // Shackle
        canvas.save();
        float lift = -10f * openFrac;
        canvas.translate(0f, lift);
        if (unlock) {
            canvas.rotate(-28f * openFrac, 12f, -4f);
        }
        strokePaint.setColor(colorPrimary);
        strokePaint.setStrokeWidth(5.5f);
        path.reset();
        path.moveTo(-12f, -2f);
        path.lineTo(-12f, -20f);
        rect.set(-12f, -32f, 12f, -8f);
        path.arcTo(rect, 180f, 180f, false);
        path.lineTo(12f, -2f);
        canvas.drawPath(path, strokePaint);
        canvas.restore();

        // Lock body
        fillPaint.setColor(colorPrimary);
        rect.set(-26f, -6f, 26f, 32f);
        canvas.drawRoundRect(rect, 9f, 9f, fillPaint);

        // Keyhole
        fillPaint.setColor(colorOnPrimary);
        rect2.set(-3.5f, 6f, 3.5f, 20f);
        canvas.drawRoundRect(rect2, 3.5f, 3.5f, fillPaint);

        canvas.restore();
    }

    private void drawPhotoPop(Canvas canvas) {
        // Left PDF page inside [-90..+90, -58..+58]
        drawPageBox(canvas, -50f, 0f, 42f, 56f, true);

        // 3 staggered photo cards matching HTML IMG-1 (Photo pop):
        // Sequential inL slide from PDF page into a 3-card cascade, hold together, then fade reset.
        float pPhase = (!isRunning && phase == 0f) ? 0.75f : phase;
        float cw = 48f;
        float ch = 40f;
        int skyColor = Color.rgb(142, 208, 255); // #8ED0FF
        float fadeOut = pPhase > 0.90f ? Math.max(0f, 1f - (pPhase - 0.90f) / 0.10f) : 1f;

        for (int i = 0; i < 3; i++) {
            float tStart = i * 0.16f;
            float tDur = 0.36f;
            float local = Math.max(0f, Math.min(1f, (pPhase - tStart) / tDur));
            float ease = 1f - (1f - local) * (1f - local);

            float startX = -38f;
            float endX = 8f + i * 13f; // max cx = 34 -> right edge = 58 <= 90
            float cx = startX + ease * (endX - startX);
            float cy = -10f + i * 8f;  // max cy = +6 -> bottom edge = 26 <= 58
            int alpha = Math.round(Math.min(1f, local * 2.4f) * fadeOut * 255f);
            if (alpha <= 2) continue;

            canvas.save();
            canvas.translate(cx, cy);

            // Subtle drop shadow
            rect.set(-cw * 0.5f + 1.5f, -ch * 0.5f + 2f, cw * 0.5f + 1.5f, ch * 0.5f + 2f);
            fillPaint.setColor(withAlpha(Color.BLACK, Math.round(alpha * 0.25f)));
            canvas.drawRoundRect(rect, 5f, 5f, fillPaint);

            // Diagonal 160deg gradient fill (#8ED0FF 55%, colorPrimary 56%)
            rect.set(-cw * 0.5f, -ch * 0.5f, cw * 0.5f, ch * 0.5f);
            fillPaint.setAlpha(255);
            fillPaint.setShader(new LinearGradient(
                    -cw * 0.18f, -ch * 0.5f, cw * 0.18f, ch * 0.5f,
                    new int[]{
                            withAlpha(skyColor, alpha),
                            withAlpha(skyColor, alpha),
                            withAlpha(colorPrimary, alpha),
                            withAlpha(colorPrimary, alpha)
                    },
                    new float[]{0f, 0.54f, 0.56f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(rect, 5f, 5f, fillPaint);
            fillPaint.setShader(null);

            // Crisp white 2.8dp border matching HTML border: 3px solid #fff
            strokePaint.setColor(withAlpha(Color.WHITE, alpha));
            strokePaint.setStrokeWidth(2.8f);
            canvas.drawRoundRect(rect, 5f, 5f, strokePaint);

            canvas.restore();
        }
    }

    private void drawDealPages(Canvas canvas) {
        // HTML SPL-2 (Deal pages): 3 numbered pages stacked at center,
        // page 1 deals left (-50), page 2 stays center (0), page 3 deals right (+50).
        float pw = 42f;
        float ph = 56f;
        float spreadFrac;
        if (phase < 0.20f) {
            spreadFrac = 0f;
        } else if (phase < 0.65f) {
            float t = (phase - 0.20f) / 0.45f;
            spreadFrac = 1f - (1f - t) * (1f - t);
        } else if (phase < 0.90f) {
            spreadFrac = 1f;
        } else {
            spreadFrac = 1f - (phase - 0.90f) / 0.10f;
        }

        float offset = 50f * spreadFrac; // max outer edge: 50 + 21 = 71 <= 90
        float[] xs = new float[] { -offset, offset, 0f };
        int[] labels = new int[] { 1, 3, 2 };

        for (int i = 0; i < 3; i++) {
            float cx = xs[i];
            drawPageBox(canvas, cx, 0f, pw, ph, true);
            textPaint.setColor(colorPrimary);
            textPaint.setTextSize(13f);
            canvas.drawText(String.valueOf(labels[i]), cx, 21f, textPaint);
        }
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }
}
