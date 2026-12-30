package com.harsh.pdfstudio.fragments.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.fragments.Edit_Pdf_Edit_Page.WatermarkPosition;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.WatermarkOperation;
import com.harsh.pdfstudio.renderer.WatermarkLayoutMath;
import com.harsh.pdfstudio.utils.Dp_to_Px;

import java.io.IOException;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;

/**
 * Coordinates the Watermark overlay UI inside {@code Edit_Pdf_Edit_Page} while leaving
 * shared undo/redo, overlay-stack, rendering, and export ownership on the host.
 */
public final class WatermarkOverlayController {

    public interface Host {
        @NonNull
        Context getAppContext();

        @Nullable
        Context getUiContext();

        boolean isUiAlive();

        boolean isBackgroundExecutorAvailable();

        void executeBackground(@NonNull Runnable task);

        void postToMain(@NonNull Runnable task);

        void pushOverlay(@NonNull View overlay);

        void popOverlayIfTop(@NonNull View overlay);

        void commitWatermarkOperation(@NonNull WatermarkOperation operation);

        void launchWatermarkImagePicker();

        @Nullable
        PageItem getCurrentPageItem();

        @NonNull
        CompletableFuture<Bitmap> loadPageBitmap(@NonNull PageItem item);
    }

    private final Host host;
    private final View watermarkOverlay;
    private final TextView btnText;
    private final TextView btnImage;
    private final EditText edtText;
    private final TextView btnSelectImage;
    private final MaterialButton btnApplyWatermark;
    private final Slider opacitySlider;
    private final Slider sizeSlider;
    private final Slider rotationSlider;
    private final ImageView backArrowWatermark;
    private final ImageView watermarkLogoImageView;
    private final TextView previewWatermarkText;
    private final TextView opacityValue;
    private final TextView sizeValue;
    private final TextView rotationValue;
    private final TextView sizeTextView;
    private final View selectedImageCard;
    private final ImageView selectedImgPreview;
    private final TextView changeImgTv;
    private final MaterialAutoCompleteTextView dropdownPosition;
    private final FrameLayout watermarkPreviewContainer;
    private final ImageView ivWatermarkPageBg;
    private final TextView tvCustomHint;
    private final MaterialSwitch switchMultiLine;

    private static final float MIN_WATERMARK_FONT_SP = 10f;
    private static final float MAX_WATERMARK_FONT_SP = 64f;
    private static final long OVERFLOW_TOAST_COOLDOWN_MS = 2500L;

    private final ArrayList<Uri> watermarkLogoList = new ArrayList<>();
    private boolean isImageWatermark = false;
    private boolean isMultiLine = false;
    private Bitmap logoWatermarkBitmap = null;
    private WatermarkPosition currentPosition = WatermarkPosition.CENTER;
    private float customXRatio = 0.5f;
    private float customYRatio = 0.5f;
    private float lastEffectiveTextSizePx = 0f;
    private float lastDisplayedPageW = 0f;
    private float lastDisplayedPageH = 0f;
    private long lastOverflowToastMs = 0L;
    private TextWatcher watermarkTextWatcher;
    private View.OnLayoutChangeListener previewLayoutListener;

    public WatermarkOverlayController(@NonNull View rootView, @NonNull Host host) {
        this.host = host;
        this.btnText = rootView.findViewById(R.id.btn_text_watermark);
        this.btnImage = rootView.findViewById(R.id.btn_image_watermark);
        this.edtText = rootView.findViewById(R.id.edt_watermark_text);
        this.btnSelectImage = rootView.findViewById(R.id.upload_watermark_image);
        this.btnApplyWatermark = rootView.findViewById(R.id.btn_apply_watermark);
        this.opacitySlider = rootView.findViewById(R.id.slider_opacity);
        this.sizeSlider = rootView.findViewById(R.id.slider_size);
        this.rotationSlider = rootView.findViewById(R.id.slider_rotation);
        this.watermarkOverlay = rootView.findViewById(R.id.watermark_overlay);
        this.backArrowWatermark = rootView.findViewById(R.id.backArrow_watermark);
        this.watermarkLogoImageView = rootView.findViewById(R.id.watermark_logo_image);
        this.previewWatermarkText = rootView.findViewById(R.id.preview_watermark_text);
        this.opacityValue = rootView.findViewById(R.id.opacity_value);
        this.sizeValue = rootView.findViewById(R.id.size_value);
        this.rotationValue = rootView.findViewById(R.id.rotation_value);
        this.sizeTextView = rootView.findViewById(R.id.size_textview);
        this.selectedImageCard = rootView.findViewById(R.id.cardSelectedWatermarkImage);
        this.selectedImgPreview = rootView.findViewById(R.id.imgSelectedWatermark);
        this.changeImgTv = rootView.findViewById(R.id.tvChangeWatermarkImage);
        this.dropdownPosition = rootView.findViewById(R.id.dropdown_position);
        this.watermarkPreviewContainer = rootView.findViewById(R.id.preview_container);
        this.ivWatermarkPageBg = rootView.findViewById(R.id.iv_watermark_page_bg);
        this.tvCustomHint = rootView.findViewById(R.id.tv_watermark_custom_hint);
        this.switchMultiLine = rootView.findViewById(R.id.switch_watermark_multiline);
    }

    public void show() {
        Context uiCtx = host.getUiContext();
        if (uiCtx == null || watermarkOverlay == null) {
            return;
        }

        watermarkOverlay.setVisibility(View.VISIBLE);
        host.pushOverlay(watermarkOverlay);

        watermarkLogoList.clear();
        clearWatermarkPreviewBitmap();
        customXRatio = 0.5f;
        customYRatio = 0.5f;
        isMultiLine = false;
        if (switchMultiLine != null) {
            switchMultiLine.setOnCheckedChangeListener(null);
            switchMultiLine.setChecked(false);
            switchMultiLine.setOnCheckedChangeListener((btn, checked) -> {
                isMultiLine = checked;
                applyMultiLineMode();
                modifyWatermark(
                        opacitySlider.getValue(),
                        Math.round(sizeSlider.getValue()),
                        Math.round(rotationSlider.getValue()),
                        isImageWatermark
                );
            });
        }
        applyMultiLineMode();
        loadTargetPagePreview();
        setupCustomDragTouch();
        setupPreviewLayoutListener();
        textWatermarkClick();

        btnText.setOnClickListener(v -> {
            if (!isImageWatermark) return;
            textWatermarkClick();
        });

        btnImage.setOnClickListener(v -> {
            if (isImageWatermark) return;
            imageWatermarkClick();
        });

        btnApplyWatermark.setOnClickListener(v -> {
            Context ctx = host.getUiContext();
            if (ctx == null) return;

            String watermarkText = null;
            if (isImageWatermark) {
                if (logoWatermarkBitmap == null) {
                    Toast.makeText(ctx, "Select Watermark Image", Toast.LENGTH_LONG).show();
                    return;
                }
            } else {
                watermarkText = edtText.getText().toString();
                if (watermarkText.trim().isEmpty()) {
                    Toast.makeText(ctx, "Enter Watermark text", Toast.LENGTH_LONG).show();
                    return;
                }
            }

            float opacity = opacitySlider.getValue();
            float size = sizeSlider.getValue();
            int rotation = (int) rotationSlider.getValue();
            RectF pageRect = getDisplayedPageBounds();
            float previewW = pageRect.width() > 0f ? pageRect.width() : lastDisplayedPageW;
            float previewH = pageRect.height() > 0f ? pageRect.height() : lastDisplayedPageH;

            WatermarkOperation watermarkOperation = new WatermarkOperation(
                    ctx,
                    !watermarkLogoList.isEmpty() ? watermarkLogoList.get(0) : null,
                    isImageWatermark,
                    watermarkText,
                    currentPosition,
                    size,
                    rotation,
                    opacity,
                    customXRatio,
                    customYRatio,
                    previewW,
                    previewH,
                    isImageWatermark ? 0f : lastEffectiveTextSizePx,
                    !isImageWatermark && isMultiLine
            );

            host.commitWatermarkOperation(watermarkOperation);
            watermarkOverlay.setVisibility(View.GONE);
            host.popOverlayIfTop(watermarkOverlay);
        });

        backArrowWatermark.setOnClickListener(v -> {
            watermarkOverlay.setVisibility(View.GONE);
            host.popOverlayIfTop(watermarkOverlay);
        });

        btnSelectImage.setOnClickListener(v -> host.launchWatermarkImagePicker());

        opacitySlider.clearOnChangeListeners();
        opacitySlider.addOnChangeListener((slider, value, fromUser) -> {
            int size = (int) sizeSlider.getValue();
            int rotation = (int) rotationSlider.getValue();
            modifyWatermark(value, size, rotation, isImageWatermark);
        });

        sizeSlider.clearOnChangeListeners();
        sizeSlider.addOnChangeListener((slider, value, fromUser) -> {
            int size = Math.round(value);
            float opacity = opacitySlider.getValue();
            int rotation = (int) rotationSlider.getValue();
            modifyWatermark(opacity, size, rotation, isImageWatermark);
        });

        rotationSlider.clearOnChangeListeners();
        rotationSlider.addOnChangeListener((slider, value, fromUser) -> {
            int rotation = Math.round(value);
            float opacity = opacitySlider.getValue();
            int size = (int) sizeSlider.getValue();
            modifyWatermark(opacity, size, rotation, isImageWatermark);
        });

        if (watermarkTextWatcher != null) {
            edtText.removeTextChangedListener(watermarkTextWatcher);
        }
        edtText.setFilters(new InputFilter[]{(source, start, end, dest, dstart, dend) -> {
            if (isImageWatermark) {
                return null;
            }
            if (end - start == 0 && dend > dstart) {
                return null;
            }
            RectF pageRect = getDisplayedPageBounds();
            if (pageRect.width() <= 0f || pageRect.height() <= 0f) {
                return null;
            }
            String candidate = new StringBuilder(dest)
                    .replace(dstart, dend, source.subSequence(start, end).toString())
                    .toString();
            if (candidate.isEmpty()) {
                return null;
            }
            float margin = getPreviewMarginPx(pageRect);
            float availW = Math.max(1f, pageRect.width() - 2f * margin);
            float availH = Math.max(1f, pageRect.height() - 2f * margin);
            float minPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    MIN_WATERMARK_FONT_SP,
                    previewWatermarkText.getResources().getDisplayMetrics()
            );
            TextPaint tp = new TextPaint(previewWatermarkText.getPaint());
            int rotation = (int) rotationSlider.getValue();
            if (WatermarkLayoutMath.fitsTextAtSize(
                    candidate, tp, minPx, availW, availH, rotation, isMultiLine)) {
                return null;
            }
            showOverflowToast();
            return "";
        }});
        watermarkTextWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s.toString().trim().isEmpty()) {
                    previewWatermarkText.setText(R.string.watermark);
                } else {
                    previewWatermarkText.setText(s.toString());
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
                modifyWatermark(
                        opacitySlider.getValue(),
                        Math.round(sizeSlider.getValue()),
                        Math.round(rotationSlider.getValue()),
                        isImageWatermark
                );
            }
        };
        edtText.addTextChangedListener(watermarkTextWatcher);

        changeImgTv.setOnClickListener(v -> host.launchWatermarkImagePicker());

        WatermarkPosition[] positions = WatermarkPosition.values();
        ArrayAdapter<WatermarkPosition> arrayAdapter = new ArrayAdapter<>(
                uiCtx,
                R.layout.edit_pdf_dropdown_item,
                positions
        );
        dropdownPosition.setAdapter(arrayAdapter);
        dropdownPosition.setText("Center", false);
        dropdownPosition.setOnItemClickListener((parent, view, position, id) -> {
            currentPosition = (WatermarkPosition) parent.getItemAtPosition(position);
            updateWatermarkPosition();
        });
        dropdownPosition.setDropDownBackgroundResource(R.drawable.dropdown_bg);
        dropdownPosition.setDropDownVerticalOffset(Dp_to_Px.dpToPx(8));
        dropdownPosition.setOnClickListener(v -> dropdownPosition.showDropDown());
    }

    public void onImagePicked(@NonNull Uri selectedUri) {
        watermarkLogoList.clear();
        watermarkLogoList.add(selectedUri);
        handleImageSelection(selectedUri);
    }

    public void release() {
        watermarkLogoList.clear();
        clearWatermarkPreviewBitmap();
    }

    private void handleImageSelection(@NonNull Uri selectedUri) {
        if (!host.isBackgroundExecutorAvailable()) {
            return;
        }
        final Context appContext = host.getAppContext();

        try {
            host.executeBackground(() -> {
                Bitmap bitmap;
                try {
                    bitmap = generateBitmapFromUri(appContext, selectedUri);
                } catch (IOException | RuntimeException e) {
                    host.postToMain(() -> {
                        Context uiCtx = host.getUiContext();
                        if (!host.isUiAlive() || uiCtx == null) return;
                        Toast.makeText(uiCtx, "Unable to load watermark image", Toast.LENGTH_SHORT).show();
                    });
                    return;
                }

                final Bitmap finalBitmap = bitmap;
                host.postToMain(() -> {
                    if (!host.isUiAlive() || finalBitmap == null || finalBitmap.isRecycled()) {
                        if (finalBitmap != null && !finalBitmap.isRecycled()) {
                            finalBitmap.recycle();
                        }
                        return;
                    }
                    clearWatermarkPreviewBitmap();
                    logoWatermarkBitmap = finalBitmap;
                    watermarkLogoImageView.setImageBitmap(finalBitmap);
                    selectedImgPreview.setImageBitmap(finalBitmap);
                    modifyWatermark(
                            opacitySlider.getValue(),
                            Math.round(sizeSlider.getValue()),
                            Math.round(rotationSlider.getValue()),
                            true
                    );
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }

        selectedImageCard.setVisibility(View.VISIBLE);
        btnSelectImage.setVisibility(View.GONE);
    }

    private void modifyWatermark(float opacity, int size, int rotation, boolean imageMode) {
        RectF pageRect = getDisplayedPageBounds();
        float margin = getPreviewMarginPx(pageRect);
        float availW = Math.max(1f, pageRect.width() - 2f * margin);
        float availH = Math.max(1f, pageRect.height() - 2f * margin);
        if (pageRect.width() > 0f && pageRect.height() > 0f) {
            lastDisplayedPageW = pageRect.width();
            lastDisplayedPageH = pageRect.height();
        }

        if (imageMode) {
            watermarkLogoImageView.setAlpha(opacity);
            watermarkLogoImageView.setRotation(rotation);
            watermarkLogoImageView.setScaleX(1f);
            watermarkLogoImageView.setScaleY(1f);
            if (logoWatermarkBitmap != null && !logoWatermarkBitmap.isRecycled()
                    && pageRect.width() > 0f && pageRect.height() > 0f) {
                float desiredW = Math.max(1f, pageRect.width() * (size / 100f));
                WatermarkLayoutMath.SizeF fitted = WatermarkLayoutMath.fitImageDimensions(
                        logoWatermarkBitmap.getWidth(),
                        logoWatermarkBitmap.getHeight(),
                        desiredW,
                        availW,
                        availH,
                        rotation
                );
                FrameLayout.LayoutParams lp =
                        (FrameLayout.LayoutParams) watermarkLogoImageView.getLayoutParams();
                if (lp != null) {
                    lp.width = Math.max(1, Math.round(fitted.width));
                    lp.height = Math.max(1, Math.round(fitted.height));
                    watermarkLogoImageView.setLayoutParams(lp);
                }
            }
            sizeValue.setText(size + "%");
        } else {
            previewWatermarkText.setAlpha(opacity);
            previewWatermarkText.setRotation(rotation);
            String displayText = getDisplayWatermarkText();
            float requestedPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    size,
                    previewWatermarkText.getResources().getDisplayMetrics()
            );
            float minPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    MIN_WATERMARK_FONT_SP,
                    previewWatermarkText.getResources().getDisplayMetrics()
            );
            float fittedPx = requestedPx;
            if (pageRect.width() > 0f && pageRect.height() > 0f) {
                TextPaint tp = new TextPaint(previewWatermarkText.getPaint());
                fittedPx = WatermarkLayoutMath.fitTextSizePx(
                        displayText, tp, requestedPx, 2f, availW, availH, rotation, isMultiLine
                );
                previewWatermarkText.setMaxWidth(
                        isMultiLine ? Math.max(1, Math.round(availW)) : Integer.MAX_VALUE
                );
            }
            previewWatermarkText.setTextSize(TypedValue.COMPLEX_UNIT_PX, fittedPx);
            lastEffectiveTextSizePx = fittedPx;
            sizeValue.setText(size + "px");
        }
        DecimalFormat df = new DecimalFormat("#.##");
        opacityValue.setText(df.format(opacity));
        rotationValue.setText(rotation + "°");
        updateWatermarkPosition();
    }

    private void applyMultiLineMode() {
        if (edtText != null) {
            if (isMultiLine) {
                edtText.setSingleLine(false);
                edtText.setMaxLines(4);
            } else {
                edtText.setSingleLine(true);
                edtText.setMaxLines(1);
                Editable current = edtText.getText();
                if (current != null && current.toString().contains("\n")) {
                    edtText.setText(current.toString().replaceAll("\\r?\\n", " "));
                }
            }
        }
        if (previewWatermarkText != null) {
            if (isMultiLine) {
                previewWatermarkText.setSingleLine(false);
                previewWatermarkText.setMaxLines(Integer.MAX_VALUE);
            } else {
                previewWatermarkText.setSingleLine(true);
                previewWatermarkText.setMaxLines(1);
                previewWatermarkText.setMaxWidth(Integer.MAX_VALUE);
            }
        }
    }

    private String getDisplayWatermarkText() {
        CharSequence current = edtText != null ? edtText.getText() : null;
        if (current != null && !current.toString().trim().isEmpty()) {
            return current.toString();
        }
        return previewWatermarkText != null && previewWatermarkText.getText() != null
                ? previewWatermarkText.getText().toString()
                : "";
    }

    private float getPreviewMarginPx(RectF pageRect) {
        return Math.min(Dp_to_Px.dpToPx(8), Math.min(pageRect.width(), pageRect.height()) * 0.05f);
    }

    private void showOverflowToast() {
        long now = System.currentTimeMillis();
        if (now - lastOverflowToastMs < OVERFLOW_TOAST_COOLDOWN_MS) {
            return;
        }
        Context uiCtx = host.getUiContext();
        if (uiCtx == null || !host.isUiAlive()) {
            return;
        }
        lastOverflowToastMs = now;
        Toast.makeText(
                uiCtx,
                "Watermark text cannot exceed the available preview area.",
                Toast.LENGTH_SHORT
        ).show();
    }

    private void setupPreviewLayoutListener() {
        if (watermarkPreviewContainer == null) {
            return;
        }
        if (previewLayoutListener != null) {
            watermarkPreviewContainer.removeOnLayoutChangeListener(previewLayoutListener);
        }
        previewLayoutListener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (watermarkOverlay.getVisibility() != View.VISIBLE) {
                return;
            }
            int newW = right - left;
            int newH = bottom - top;
            int oldW = oldRight - oldLeft;
            int oldH = oldBottom - oldTop;
            if (newW > 0 && newH > 0 && (newW != oldW || newH != oldH)) {
                watermarkPreviewContainer.post(() -> modifyWatermark(
                        opacitySlider.getValue(),
                        Math.round(sizeSlider.getValue()),
                        Math.round(rotationSlider.getValue()),
                        isImageWatermark
                ));
            }
        };
        watermarkPreviewContainer.addOnLayoutChangeListener(previewLayoutListener);
    }

    private void setUpSlider(boolean imageMode) {
        if (imageMode) {
            sizeSlider.setValueFrom(10);
            sizeSlider.setValueTo(300);
            sizeSlider.setValue(100);
            sizeSlider.setStepSize(1);
            sizeValue.setText("100%");
            sizeTextView.setText("Size (%)");
            watermarkLogoImageView.setScaleX(1);
            watermarkLogoImageView.setScaleY(1);
            selectedImageCard.setVisibility(View.GONE);
        } else {
            sizeSlider.setValueFrom(MIN_WATERMARK_FONT_SP);
            sizeSlider.setValueTo(MAX_WATERMARK_FONT_SP);
            sizeSlider.setStepSize(1);
            sizeSlider.setValue(24);
            sizeTextView.setText("Size (px)");
            previewWatermarkText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            watermarkLogoList.clear();
            clearWatermarkPreviewBitmap();
            selectedImageCard.setVisibility(View.GONE);
        }

        rotationSlider.setValue(0);
        opacitySlider.setValue(0.3f);
        opacityValue.setText("0.3");
        rotationValue.setText("0°");
    }

    private void textWatermarkClick() {
        Context uiCtx = host.getUiContext();
        if (uiCtx == null) return;

        edtText.setVisibility(View.VISIBLE);
        if (switchMultiLine != null) {
            switchMultiLine.setVisibility(View.VISIBLE);
        }
        btnSelectImage.setVisibility(View.GONE);
        setUpSlider(false);
        isImageWatermark = false;
        sizeValue.setText("24px");
        watermarkLogoList.clear();
        watermarkLogoImageView.setVisibility(View.GONE);
        previewWatermarkText.setVisibility(View.VISIBLE);

        btnText.setBackgroundResource(R.drawable.bg_segment_selected);
        btnText.setTextColor(ContextCompat.getColor(uiCtx, R.color.blue_color));
        btnText.setAlpha(1);

        btnImage.setBackgroundResource(R.drawable.bg_segment_container);
        btnImage.setTextColor(ContextCompat.getColor(uiCtx, R.color.color_text_secondary));
        btnImage.setAlpha(.3f);

        sizeSlider.setValueFrom(MIN_WATERMARK_FONT_SP);
        sizeSlider.setValueTo(MAX_WATERMARK_FONT_SP);
        sizeSlider.setStepSize(1);
        sizeSlider.setValue(24);
        sizeTextView.setText(R.string.size_px);

        watermarkLogoList.clear();
        clearWatermarkPreviewBitmap();
        selectedImageCard.setVisibility(View.GONE);
        rotationSlider.setValue(0);
        opacitySlider.setValue(0.3f);
        opacityValue.setText("0.3");
        rotationValue.setText("0°");
        edtText.setText("");
        previewWatermarkText.setText(R.string.watermark);
        currentPosition = WatermarkPosition.CENTER;
        modifyWatermark(0.3f, 24, 0, false);
    }

    private void imageWatermarkClick() {
        Context uiCtx = host.getUiContext();
        if (uiCtx == null) return;

        edtText.setVisibility(View.GONE);
        if (switchMultiLine != null) {
            switchMultiLine.setVisibility(View.GONE);
        }
        btnSelectImage.setVisibility(View.VISIBLE);
        watermarkLogoImageView.setVisibility(View.VISIBLE);
        watermarkLogoImageView.setImageBitmap(null);
        previewWatermarkText.setVisibility(View.GONE);

        setUpSlider(true);
        isImageWatermark = true;
        sizeValue.setText("100%");

        btnImage.setBackgroundResource(R.drawable.bg_segment_selected);
        btnImage.setTextColor(ContextCompat.getColor(uiCtx, R.color.blue_color));
        btnImage.setAlpha(1f);

        btnText.setBackgroundResource(R.drawable.bg_segment_container);
        btnText.setTextColor(ContextCompat.getColor(uiCtx, R.color.color_text_secondary));
        btnText.setAlpha(.3f);
    }

    private void clearWatermarkPreviewBitmap() {
        if (watermarkLogoImageView != null) {
            watermarkLogoImageView.setImageBitmap(null);
        }
        if (selectedImgPreview != null) {
            selectedImgPreview.setImageBitmap(null);
        }
        Bitmap old = logoWatermarkBitmap;
        logoWatermarkBitmap = null;
        if (old != null && !old.isRecycled()) {
            old.recycle();
        }
    }

    private void loadTargetPagePreview() {
        if (ivWatermarkPageBg == null) return;
        ivWatermarkPageBg.setImageDrawable(null);
        PageItem item = host.getCurrentPageItem();
        if (item == null) return;
        host.loadPageBitmap(item).thenAccept(bitmap -> host.postToMain(() -> {
            if (!host.isUiAlive()
                    || watermarkOverlay.getVisibility() != View.VISIBLE
                    || bitmap == null
                    || bitmap.isRecycled()) {
                return;
            }
            ivWatermarkPageBg.setImageBitmap(bitmap);
            watermarkPreviewContainer.post(() -> modifyWatermark(
                    opacitySlider.getValue(),
                    Math.round(sizeSlider.getValue()),
                    Math.round(rotationSlider.getValue()),
                    isImageWatermark
            ));
        }));
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupCustomDragTouch() {
        if (watermarkPreviewContainer == null) return;
        final float[] downOffset = new float[2];
        watermarkPreviewContainer.setOnTouchListener((v, event) -> {
            if (currentPosition != WatermarkPosition.CUSTOM) {
                return false;
            }
            View watermark = isImageWatermark ? watermarkLogoImageView : previewWatermarkText;
            if (watermark == null || watermark.getVisibility() != View.VISIBLE) {
                return false;
            }
            RectF pageRect = getDisplayedPageBounds();
            float w = watermark.getWidth() * watermark.getScaleX();
            float h = watermark.getHeight() * watermark.getScaleY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    downOffset[0] = event.getX() - watermark.getX();
                    downOffset[1] = event.getY() - watermark.getY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float margin = getPreviewMarginPx(pageRect);
                    WatermarkLayoutMath.SizeF rotBounds =
                            WatermarkLayoutMath.rotatedBounds(w, h, watermark.getRotation());
                    float padX = (rotBounds.width - w) / 2f;
                    float padY = (rotBounds.height - h) / 2f;
                    float minX = pageRect.left + margin + padX;
                    float maxX = pageRect.right - margin - w - padX;
                    float minY = pageRect.top + margin + padY;
                    float maxY = pageRect.bottom - margin - h - padY;
                    float newX = minX <= maxX
                            ? Math.max(minX, Math.min(maxX, event.getX() - downOffset[0]))
                            : (minX + maxX) / 2f;
                    float newY = minY <= maxY
                            ? Math.max(minY, Math.min(maxY, event.getY() - downOffset[1]))
                            : (minY + maxY) / 2f;
                    watermark.setX(newX);
                    watermark.setY(newY);
                    if (pageRect.width() > 0f) {
                        customXRatio = Math.max(0f, Math.min(1f, ((newX + w / 2f) - pageRect.left) / pageRect.width()));
                    }
                    if (pageRect.height() > 0f) {
                        customYRatio = Math.max(0f, Math.min(1f, ((newY + h / 2f) - pageRect.top) / pageRect.height()));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return false;
            }
        });
    }

    private RectF getDisplayedPageBounds() {
        int containerW = watermarkPreviewContainer.getWidth();
        int containerH = watermarkPreviewContainer.getHeight();
        if (ivWatermarkPageBg != null && ivWatermarkPageBg.getDrawable() != null
                && containerW > 0 && containerH > 0) {
            int dw = ivWatermarkPageBg.getDrawable().getIntrinsicWidth();
            int dh = ivWatermarkPageBg.getDrawable().getIntrinsicHeight();
            if (dw > 0 && dh > 0) {
                float scale = Math.min(containerW / (float) dw, containerH / (float) dh);
                float drawnW = dw * scale;
                float drawnH = dh * scale;
                float left = (containerW - drawnW) / 2f;
                float top = (containerH - drawnH) / 2f;
                return new RectF(left, top, left + drawnW, top + drawnH);
            }
        }
        return new RectF(0f, 0f, containerW, containerH);
    }

    private void updateWatermarkPosition() {
        if (tvCustomHint != null) {
            tvCustomHint.setVisibility(currentPosition == WatermarkPosition.CUSTOM ? View.VISIBLE : View.GONE);
        }
        final int margin = Dp_to_Px.dpToPx(8);
        watermarkPreviewContainer.post(() -> {
            RectF pageRect = getDisplayedPageBounds();
            if (pageRect.width() <= 0f || pageRect.height() <= 0f) {
                return;
            }
            float effectiveMargin = getPreviewMarginPx(pageRect);
            View watermark = isImageWatermark ? watermarkLogoImageView : previewWatermarkText;
            float w = watermark.getWidth();
            float h = watermark.getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            watermark.setPivotX(w / 2f);
            watermark.setPivotY(h / 2f);

            float rawX;
            float rawY;
            switch (currentPosition) {
                case TOP_LEFT:
                    rawX = pageRect.left + effectiveMargin;
                    rawY = pageRect.top + effectiveMargin;
                    break;
                case TOP_CENTER:
                    rawX = pageRect.left + (pageRect.width() - w) / 2f;
                    rawY = pageRect.top + effectiveMargin;
                    break;
                case TOP_RIGHT:
                    rawX = pageRect.right - w - effectiveMargin;
                    rawY = pageRect.top + effectiveMargin;
                    break;
                case CENTER_LEFT:
                    rawX = pageRect.left + effectiveMargin;
                    rawY = pageRect.top + (pageRect.height() - h) / 2f;
                    break;
                case CENTER:
                    rawX = pageRect.left + (pageRect.width() - w) / 2f;
                    rawY = pageRect.top + (pageRect.height() - h) / 2f;
                    break;
                case CENTER_RIGHT:
                    rawX = pageRect.right - w - effectiveMargin;
                    rawY = pageRect.top + (pageRect.height() - h) / 2f;
                    break;
                case BOTTOM_LEFT:
                    rawX = pageRect.left + effectiveMargin;
                    rawY = pageRect.bottom - h - effectiveMargin;
                    break;
                case BOTTOM_CENTER:
                    rawX = pageRect.left + (pageRect.width() - w) / 2f;
                    rawY = pageRect.bottom - h - effectiveMargin;
                    break;
                case BOTTOM_RIGHT:
                    rawX = pageRect.right - w - effectiveMargin;
                    rawY = pageRect.bottom - h - effectiveMargin;
                    break;
                case CUSTOM:
                    rawX = pageRect.left + (pageRect.width() * customXRatio) - w / 2f;
                    rawY = pageRect.top + (pageRect.height() * customYRatio) - h / 2f;
                    break;
                default:
                    rawX = pageRect.left + effectiveMargin;
                    rawY = pageRect.top + effectiveMargin;
                    break;
            }
            float[] clamped = WatermarkLayoutMath.clampPositionInsidePage(
                    rawX - pageRect.left,
                    rawY - pageRect.top,
                    w,
                    h,
                    pageRect.width(),
                    pageRect.height(),
                    effectiveMargin,
                    watermark.getRotation()
            );
            watermark.setX(pageRect.left + clamped[0]);
            watermark.setY(pageRect.top + clamped[1]);
        });
    }

    @SuppressWarnings("deprecation")
    private static Bitmap generateBitmapFromUri(Context appContext, Uri imageUri) throws IOException {
        if (appContext == null || imageUri == null) {
            throw new IOException("Invalid image URI or context");
        }
        final int maxPreviewDim = 1024;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.Source source =
                    ImageDecoder.createSource(appContext.getContentResolver(), imageUri);
            return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setMutableRequired(true);
                int origW = info.getSize().getWidth();
                int origH = info.getSize().getHeight();
                if (origW > maxPreviewDim || origH > maxPreviewDim) {
                    float scale = Math.min(maxPreviewDim / (float) origW, maxPreviewDim / (float) origH);
                    decoder.setTargetSize(
                            Math.max(1, Math.round(origW * scale)),
                            Math.max(1, Math.round(origH * scale)));
                }
            });
        } else {
            Bitmap raw = MediaStore.Images.Media.getBitmap(
                    appContext.getContentResolver(),
                    imageUri
            );
            if (raw == null) {
                throw new IOException("Failed to decode watermark image");
            }
            try {
                return raw.copy(Bitmap.Config.ARGB_8888, true);
            } finally {
                if (!raw.isRecycled()) {
                    raw.recycle();
                }
            }
        }
    }
}
