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
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.fragments.Edit_Pdf_Edit_Page.WatermarkPosition;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.WatermarkOperation;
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

    private final ArrayList<Uri> watermarkLogoList = new ArrayList<>();
    private boolean isImageWatermark = false;
    private Bitmap logoWatermarkBitmap = null;
    private WatermarkPosition currentPosition = WatermarkPosition.CENTER;
    private float customXRatio = 0.5f;
    private float customYRatio = 0.5f;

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
        loadTargetPagePreview();
        setupCustomDragTouch();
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
                    customYRatio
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

        edtText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                previewWatermarkText.setText(s.toString());
                if (edtText.getText().toString().trim().length() == 0) {
                    previewWatermarkText.setText("Watermark");
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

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
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }

        selectedImageCard.setVisibility(View.VISIBLE);
        btnSelectImage.setVisibility(View.GONE);
    }

    private void modifyWatermark(float opacity, int size, int rotation, boolean imageMode) {
        if (imageMode) {
            float scale = size / 100f;
            watermarkLogoImageView.setAlpha(opacity);
            watermarkLogoImageView.setRotation(rotation);
            watermarkLogoImageView.setScaleX(scale);
            watermarkLogoImageView.setScaleY(scale);
            sizeValue.setText(size + "%");
        } else {
            previewWatermarkText.setAlpha(opacity);
            previewWatermarkText.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
            previewWatermarkText.setRotation(rotation);
            sizeValue.setText(size + "px");
        }
        DecimalFormat df = new DecimalFormat("#.##");
        opacityValue.setText(df.format(opacity));
        rotationValue.setText(rotation + "°");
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
            sizeSlider.setValueFrom(1);
            sizeSlider.setValueTo(64);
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

        sizeSlider.setValueFrom(1);
        sizeSlider.setValueTo(64);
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
        previewWatermarkText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        currentPosition = WatermarkPosition.CENTER;
        previewWatermarkText.setAlpha(0.3f);
        updateWatermarkPosition();
    }

    private void imageWatermarkClick() {
        Context uiCtx = host.getUiContext();
        if (uiCtx == null) return;

        edtText.setVisibility(View.GONE);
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
            updateWatermarkPosition();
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
                    float newX = Math.max(pageRect.left, Math.min(pageRect.right - w, event.getX() - downOffset[0]));
                    float newY = Math.max(pageRect.top, Math.min(pageRect.bottom - h, event.getY() - downOffset[1]));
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
            View watermark = isImageWatermark ? watermarkLogoImageView : previewWatermarkText;
            watermark.setPivotX(0f);
            watermark.setPivotY(0f);
            float w = watermark.getWidth() * watermark.getScaleX();
            float h = watermark.getHeight() * watermark.getScaleY();

            switch (currentPosition) {
                case TOP_LEFT:
                    watermark.setX(pageRect.left + margin);
                    watermark.setY(pageRect.top + margin);
                    break;
                case TOP_CENTER:
                    watermark.setX(pageRect.left + (pageRect.width() - w) / 2f);
                    watermark.setY(pageRect.top + margin);
                    break;
                case TOP_RIGHT:
                    watermark.setX(pageRect.right - w - margin);
                    watermark.setY(pageRect.top + margin);
                    break;
                case CENTER_LEFT:
                    watermark.setX(pageRect.left + margin);
                    watermark.setY(pageRect.top + (pageRect.height() - h) / 2f);
                    break;
                case CENTER:
                    watermark.setX(pageRect.left + (pageRect.width() - w) / 2f);
                    watermark.setY(pageRect.top + (pageRect.height() - h) / 2f);
                    break;
                case CENTER_RIGHT:
                    watermark.setX(pageRect.right - w - margin);
                    watermark.setY(pageRect.top + (pageRect.height() - h) / 2f);
                    break;
                case BOTTOM_LEFT:
                    watermark.setX(pageRect.left + margin);
                    watermark.setY(pageRect.bottom - h - margin);
                    break;
                case BOTTOM_CENTER:
                    watermark.setX(pageRect.left + (pageRect.width() - w) / 2f);
                    watermark.setY(pageRect.bottom - h - margin);
                    break;
                case BOTTOM_RIGHT:
                    watermark.setX(pageRect.right - w - margin);
                    watermark.setY(pageRect.bottom - h - margin);
                    break;
                case CUSTOM:
                    float cx = Math.max(pageRect.left + margin,
                            Math.min(pageRect.right - w - margin,
                                    pageRect.left + (pageRect.width() * customXRatio) - w / 2f));
                    float cy = Math.max(pageRect.top + margin,
                            Math.min(pageRect.bottom - h - margin,
                                    pageRect.top + (pageRect.height() * customYRatio) - h / 2f));
                    watermark.setX(cx);
                    watermark.setY(cy);
                    break;
            }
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
