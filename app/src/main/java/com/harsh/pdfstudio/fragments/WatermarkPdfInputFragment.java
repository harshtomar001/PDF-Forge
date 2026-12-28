package com.harsh.pdfstudio.fragments;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.PdfWatermarkHelper;
import com.harsh.pdfstudio.creation.PdfWatermarkHelper.PositionPreset;
import com.harsh.pdfstudio.creation.PdfWatermarkHelper.WatermarkType;
import com.harsh.pdfstudio.custom_view.ColorPickerView;
import com.harsh.pdfstudio.ui.WatermarkPdfActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WatermarkPdfInputFragment extends Fragment {

    private Uri selectedPdfUri;
    private int totalPdfPages = 1;
    private int currentPreviewPageIndex = 0;

    private final PdfWatermarkHelper.Options options = new PdfWatermarkHelper.Options();

    private TextView fileNameTv;
    private TextView fileMetaTv;
    private TextView pickPdfBtn;
    private TextView ratioBadgeTv;
    private FrameLayout previewStage;
    private ImageView previewImage;
    private View previewPlaceholder;
    private TextView previewTextBadge;
    private ImageView previewImgBadge;
    private View pageNavBar;
    private ImageButton prevPageBtn;
    private ImageButton nextPageBtn;
    private TextView pageIndicatorTv;
    private TextView zoomLabelTv;

    private TextView tabText;
    private TextView tabImage;
    private View textSection;
    private View imageSection;
    private EditText textInput;
    private TextView imgNameTv;

    private TextView valScopeTv;
    private TextView valPositionTv;
    private TextView valSizeTv;
    private View rowColor;
    private View dividerColor;
    private View valColorDot;
    private TextView valColorTv;
    private TextView valOpacityTv;
    private TextView valRotationTv;

    private float previewZoom = 1.0f;
    private float panX = 0f;
    private float panY = 0f;
    private float downRawX = 0f;
    private float downRawY = 0f;
    private float lastPanRawX = 0f;
    private float lastPanRawY = 0f;
    private boolean isDraggingBadge = false;
    private boolean movedBeyondSlop = false;
    private boolean wasMultiTouch = false;
    private int touchSlopPx = 12;
    private ScaleGestureDetector scaleGestureDetector;

    private final ExecutorService previewExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<String[]> pdfPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null && isAdded()) {
                    try {
                        requireContext().getContentResolver().takePersistableUriPermission(
                                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        );
                    } catch (Exception ignored) {
                    }
                    onPdfSelected(uri);
                }
            });

    private final ActivityResultLauncher<String[]> imagePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null && isAdded()) {
                    try {
                        requireContext().getContentResolver().takePersistableUriPermission(
                                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        );
                    } catch (Exception ignored) {
                    }
                    options.imageUri = uri;
                    String imgName = GetFileName.getFileName(requireContext(), uri);
                    if (imgNameTv != null) {
                        imgNameTv.setText(imgName != null ? imgName : "Image selected");
                    }
                    if (previewImgBadge != null) {
                        previewImgBadge.setImageURI(uri);
                    }
                    refreshPreviewWatermark();
                }
            });

    public WatermarkPdfInputFragment() {
        super(R.layout.fragment_watermark_pdf_input);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        applySystemInsets(view);

        View backBtn = view.findViewById(R.id.wm_back_btn);
        if (backBtn != null) backBtn.setOnClickListener(v -> requireActivity().finish());

        fileNameTv = view.findViewById(R.id.wm_file_name);
        fileMetaTv = view.findViewById(R.id.wm_file_meta);
        pickPdfBtn = view.findViewById(R.id.wm_pick_pdf_btn);
        ratioBadgeTv = view.findViewById(R.id.wm_ratio_badge);
        previewStage = view.findViewById(R.id.wm_preview_stage);
        previewImage = view.findViewById(R.id.wm_preview_image);
        previewPlaceholder = view.findViewById(R.id.wm_preview_placeholder);
        previewTextBadge = view.findViewById(R.id.wm_preview_text_badge);
        previewImgBadge = view.findViewById(R.id.wm_preview_img_badge);
        pageNavBar = view.findViewById(R.id.wm_page_nav);
        prevPageBtn = view.findViewById(R.id.wm_prev_page_btn);
        nextPageBtn = view.findViewById(R.id.wm_next_page_btn);
        pageIndicatorTv = view.findViewById(R.id.wm_page_indicator);
        zoomLabelTv = view.findViewById(R.id.wm_zoom_label);

        tabText = view.findViewById(R.id.wm_tab_text);
        tabImage = view.findViewById(R.id.wm_tab_image);
        textSection = view.findViewById(R.id.wm_text_section);
        imageSection = view.findViewById(R.id.wm_image_section);
        textInput = view.findViewById(R.id.wm_text_input);
        imgNameTv = view.findViewById(R.id.wm_img_name);

        valScopeTv = view.findViewById(R.id.wm_val_scope);
        valPositionTv = view.findViewById(R.id.wm_val_position);
        valSizeTv = view.findViewById(R.id.wm_val_size);
        rowColor = view.findViewById(R.id.wm_row_color);
        dividerColor = view.findViewById(R.id.wm_divider_color);
        valColorDot = view.findViewById(R.id.wm_val_color_dot);
        valColorTv = view.findViewById(R.id.wm_val_color);
        valOpacityTv = view.findViewById(R.id.wm_val_opacity);
        valRotationTv = view.findViewById(R.id.wm_val_rotation);

        View.OnClickListener pickPdf = v -> pdfPickerLauncher.launch(new String[]{"application/pdf"});
        if (pickPdfBtn != null) pickPdfBtn.setOnClickListener(pickPdf);
        View fileCard = view.findViewById(R.id.wm_file_card);
        if (fileCard != null) fileCard.setOnClickListener(pickPdf);

        View pickImgBtn = view.findViewById(R.id.wm_pick_img_btn);
        if (pickImgBtn != null) {
            pickImgBtn.setOnClickListener(v -> imagePickerLauncher.launch(new String[]{"image/*"}));
        }

        View zoomIn = view.findViewById(R.id.wm_zoom_in_btn);
        View zoomOut = view.findViewById(R.id.wm_zoom_out_btn);
        if (zoomIn != null) zoomIn.setOnClickListener(v -> setPreviewZoom(previewZoom + 0.5f));
        if (zoomOut != null) zoomOut.setOnClickListener(v -> setPreviewZoom(previewZoom - 0.5f));
        if (zoomLabelTv != null) zoomLabelTv.setOnClickListener(v -> setPreviewZoom(1.0f));

        setupTypeTabs();
        setupPageNavigation();
        setupSettingRows(view);
        setupPreviewDrag();

        if (textInput != null) {
            textInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    options.text = s != null ? s.toString() : "";
                    refreshPreviewWatermark();
                }
                @Override public void afterTextChanged(Editable s) {}
            });
        }

        View applyBtn = view.findViewById(R.id.wm_apply_btn);
        if (applyBtn != null) {
            applyBtn.setOnClickListener(v -> {
                if (selectedPdfUri == null) {
                    Toast.makeText(requireContext(), "Select a PDF file first.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (options.type == WatermarkType.TEXT && options.text.trim().isEmpty()) {
                    Toast.makeText(requireContext(), "Enter watermark text.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (options.type == WatermarkType.IMAGE && options.imageUri == null) {
                    Toast.makeText(requireContext(), "Choose a watermark image.", Toast.LENGTH_SHORT).show();
                    return;
                }
                options.targetPageIndex = currentPreviewPageIndex;
                if (getActivity() instanceof WatermarkPdfActivity) {
                    ((WatermarkPdfActivity) getActivity()).applyWatermark(selectedPdfUri, options);
                }
            });
        }

        refreshSettingLabels();
        refreshPreviewWatermark();
    }

    private void applySystemInsets(View root) {
        View toolbar = root.findViewById(R.id.wm_toolbar);
        if (toolbar != null) {
            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars());
                v.setPadding(v.getPaddingLeft(), (int) (bars.top / 2f), v.getPaddingRight(), v.getPaddingBottom());
                return insets;
            });
        }
        View bottomBar = root.findViewById(R.id.wm_bottom_bar);
        if (bottomBar != null) {
            final int baseBottom = bottomBar.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(bottomBar, (v, insets) -> {
                Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), baseBottom + nav.bottom);
                return insets;
            });
        }
    }

    private void setupTypeTabs() {
        if (tabText != null) {
            tabText.setOnClickListener(v -> {
                options.type = WatermarkType.TEXT;
                updateTypeUi();
            });
        }
        if (tabImage != null) {
            tabImage.setOnClickListener(v -> {
                options.type = WatermarkType.IMAGE;
                updateTypeUi();
            });
        }
        updateTypeUi();
    }

    private void updateTypeUi() {
        if (!isAdded()) return;
        boolean isText = options.type == WatermarkType.TEXT;
        int selColor = ContextCompat.getColor(requireContext(), R.color.color_on_primary_button);
        int unselColor = ContextCompat.getColor(requireContext(), R.color.color_text_secondary);

        if (tabText != null) {
            tabText.setBackgroundResource(isText ? R.drawable.history_chip_selected_bg : 0);
            tabText.setTextColor(isText ? selColor : unselColor);
        }
        if (tabImage != null) {
            tabImage.setBackgroundResource(!isText ? R.drawable.history_chip_selected_bg : 0);
            tabImage.setTextColor(!isText ? selColor : unselColor);
        }
        if (textSection != null) textSection.setVisibility(isText ? View.VISIBLE : View.GONE);
        if (imageSection != null) imageSection.setVisibility(!isText ? View.VISIBLE : View.GONE);
        if (rowColor != null) rowColor.setVisibility(isText ? View.VISIBLE : View.GONE);
        if (dividerColor != null) dividerColor.setVisibility(isText ? View.VISIBLE : View.GONE);

        refreshSettingLabels();
        refreshPreviewWatermark();
    }

    private void setupPageNavigation() {
        if (prevPageBtn != null) {
            prevPageBtn.setOnClickListener(v -> {
                if (selectedPdfUri != null && currentPreviewPageIndex > 0) {
                    currentPreviewPageIndex--;
                    options.targetPageIndex = currentPreviewPageIndex;
                    updatePageNavUi();
                    refreshSettingLabels();
                    refreshPreviewWatermark();
                    renderPagePreview(selectedPdfUri, currentPreviewPageIndex);
                }
            });
        }
        if (nextPageBtn != null) {
            nextPageBtn.setOnClickListener(v -> {
                if (selectedPdfUri != null && currentPreviewPageIndex < totalPdfPages - 1) {
                    currentPreviewPageIndex++;
                    options.targetPageIndex = currentPreviewPageIndex;
                    updatePageNavUi();
                    refreshSettingLabels();
                    refreshPreviewWatermark();
                    renderPagePreview(selectedPdfUri, currentPreviewPageIndex);
                }
            });
        }
    }

    private void updatePageNavUi() {
        if (pageNavBar == null) return;
        if (selectedPdfUri == null) {
            pageNavBar.setVisibility(View.GONE);
            return;
        }
        pageNavBar.setVisibility(View.VISIBLE);
        if (pageIndicatorTv != null) {
            pageIndicatorTv.setText(String.format(Locale.US, "Page %d of %d", currentPreviewPageIndex + 1, totalPdfPages));
        }
        if (prevPageBtn != null) {
            prevPageBtn.setAlpha(currentPreviewPageIndex > 0 ? 1f : 0.4f);
            prevPageBtn.setEnabled(currentPreviewPageIndex > 0);
        }
        if (nextPageBtn != null) {
            nextPageBtn.setAlpha(currentPreviewPageIndex < totalPdfPages - 1 ? 1f : 0.4f);
            nextPageBtn.setEnabled(currentPreviewPageIndex < totalPdfPages - 1);
        }
    }

    private void setupSettingRows(View root) {
        View rowScope = root.findViewById(R.id.wm_row_scope);
        View rowPos = root.findViewById(R.id.wm_row_position);
        View rowSize = root.findViewById(R.id.wm_row_size);
        View rowOpacity = root.findViewById(R.id.wm_row_opacity);
        View rowRotation = root.findViewById(R.id.wm_row_rotation);

        if (rowScope != null) rowScope.setOnClickListener(v -> showScopeBottomSheet());
        if (rowPos != null) rowPos.setOnClickListener(v -> showPositionBottomSheet());
        if (rowSize != null) rowSize.setOnClickListener(v -> showSizeBottomSheet());
        if (rowColor != null) rowColor.setOnClickListener(v -> showColorBottomSheet());
        if (rowOpacity != null) rowOpacity.setOnClickListener(v -> showOpacityBottomSheet());
        if (rowRotation != null) rowRotation.setOnClickListener(v -> showRotationBottomSheet());
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupPreviewDrag() {
        if (previewStage == null) return;
        touchSlopPx = ViewConfiguration.get(requireContext()).getScaledTouchSlop();
        scaleGestureDetector = new ScaleGestureDetector(
                requireContext(),
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(@NonNull ScaleGestureDetector detector) {
                        setPreviewZoom(previewZoom * detector.getScaleFactor());
                        return true;
                    }
                }
        );

        previewStage.setOnTouchListener((v, event) -> {
            if (scaleGestureDetector != null) scaleGestureDetector.onTouchEvent(event);
            int action = event.getActionMasked();
            if (event.getPointerCount() >= 2) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
                isDraggingBadge = false;
                if (!wasMultiTouch) {
                    wasMultiTouch = true;
                    lastPanRawX = event.getRawX();
                    lastPanRawY = event.getRawY();
                } else if (action == MotionEvent.ACTION_MOVE && previewZoom > 1.0f) {
                    panX += (event.getRawX() - lastPanRawX);
                    panY += (event.getRawY() - lastPanRawY);
                    clampAndApplyPan();
                    lastPanRawX = event.getRawX();
                    lastPanRawY = event.getRawY();
                }
                return true;
            }
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    wasMultiTouch = false;
                    movedBeyondSlop = false;
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    lastPanRawX = downRawX;
                    lastPanRawY = downRawY;
                    isDraggingBadge = isTouchNearActiveBadge(event.getX(), event.getY());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (wasMultiTouch) return true;
                    if (Math.hypot(event.getRawX() - downRawX, event.getRawY() - downRawY) > touchSlopPx) {
                        movedBeyondSlop = true;
                    }
                    if (isDraggingBadge && movedBeyondSlop) {
                        placeBadgeAtLocalPoint(event.getX(), event.getY());
                    } else if (!isDraggingBadge && previewZoom > 1.0f && movedBeyondSlop) {
                        panX += (event.getRawX() - lastPanRawX);
                        panY += (event.getRawY() - lastPanRawY);
                        clampAndApplyPan();
                        lastPanRawX = event.getRawX();
                        lastPanRawY = event.getRawY();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!wasMultiTouch && !movedBeyondSlop) {
                        placeBadgeAtLocalPoint(event.getX(), event.getY());
                    }
                    isDraggingBadge = false;
                    wasMultiTouch = false;
                    movedBeyondSlop = false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    isDraggingBadge = false;
                    wasMultiTouch = false;
                    movedBeyondSlop = false;
                    return true;
            }
            return false;
        });
    }

    private View getActivePreviewBadge() {
        return options.type == WatermarkType.IMAGE ? previewImgBadge : previewTextBadge;
    }

    private boolean isTouchNearActiveBadge(float localX, float localY) {
        View badge = getActivePreviewBadge();
        if (badge == null || badge.getVisibility() != View.VISIBLE) return false;
        float pad = 24f * getResources().getDisplayMetrics().density;
        return localX >= badge.getX() - pad && localX <= badge.getX() + badge.getWidth() + pad
                && localY >= badge.getY() - pad && localY <= badge.getY() + badge.getHeight() + pad;
    }

    private void placeBadgeAtLocalPoint(float localX, float localY) {
        int w = previewStage.getWidth();
        int h = previewStage.getHeight();
        if (w <= 0 || h <= 0) return;
        options.positionPreset = PositionPreset.CUSTOM;
        options.xRatio = Math.max(0f, Math.min(1f, localX / w));
        options.yRatio = Math.max(0f, Math.min(1f, localY / h));
        refreshSettingLabels();
        positionActiveBadge();
    }

    private void setPreviewZoom(float newZoom) {
        previewZoom = Math.max(1.0f, Math.min(4.0f, newZoom));
        if (previewStage != null) {
            previewStage.setScaleX(previewZoom);
            previewStage.setScaleY(previewZoom);
        }
        if (previewZoom <= 1.0f) {
            panX = 0f;
            panY = 0f;
        }
        clampAndApplyPan();
        if (zoomLabelTv != null) {
            zoomLabelTv.setText(String.format(Locale.US, "%.1f×", previewZoom));
        }
    }

    private void clampAndApplyPan() {
        if (previewStage == null) return;
        float maxPanX = Math.max(0f, (previewStage.getWidth() * (previewZoom - 1f)) / 2f);
        float maxPanY = Math.max(0f, (previewStage.getHeight() * (previewZoom - 1f)) / 2f);
        panX = Math.max(-maxPanX, Math.min(maxPanX, panX));
        panY = Math.max(-maxPanY, Math.min(maxPanY, panY));
        previewStage.setTranslationX(panX);
        previewStage.setTranslationY(panY);
    }

    private void showScopeBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_pn_picker, null);
        dialog.setContentView(sheet);
        ((TextView) sheet.findViewById(R.id.pn_sheet_title)).setText("Apply Watermark To");
        ((TextView) sheet.findViewById(R.id.pn_sheet_subtitle))
                .setText("Apply to every page at the same % ratio, or only the current page");
        LinearLayout container = sheet.findViewById(R.id.pn_sheet_options_container);

        boolean[] choices = new boolean[]{true, false};
        String[] titles = new String[]{"All Pages (" + totalPdfPages + " pages)", "Current Page Only (Page " + (currentPreviewPageIndex + 1) + ")"};
        String[] subs = new String[]{"Same % position & orientation across different page sizes", "Only applies to the page currently shown in preview"};

        for (int i = 0; i < 2; i++) {
            final boolean all = choices[i];
            View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
            ((TextView) row.findViewById(R.id.pn_option_title)).setText(titles[i]);
            TextView sub = row.findViewById(R.id.pn_option_sub);
            sub.setVisibility(View.VISIBLE);
            sub.setText(subs[i]);
            boolean selected = options.applyToAllPages == all;
            ((RadioButton) row.findViewById(R.id.pn_option_radio)).setChecked(selected);
            row.setBackgroundResource(selected ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            row.setOnClickListener(v -> {
                options.applyToAllPages = all;
                refreshSettingLabels();
                refreshPreviewWatermark();
                dialog.dismiss();
            });
            container.addView(row);
        }
        dialog.show();
    }

    private void showPositionBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_pn_picker, null);
        dialog.setContentView(sheet);
        ((TextView) sheet.findViewById(R.id.pn_sheet_title)).setText("Watermark Position");
        ((TextView) sheet.findViewById(R.id.pn_sheet_subtitle)).setText("Choose a preset or drag anywhere on the preview");
        LinearLayout container = sheet.findViewById(R.id.pn_sheet_options_container);

        for (PositionPreset preset : PositionPreset.values()) {
            View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
            ((TextView) row.findViewById(R.id.pn_option_title)).setText(getPresetName(preset));
            if (preset == PositionPreset.CUSTOM) {
                TextView sub = row.findViewById(R.id.pn_option_sub);
                sub.setVisibility(View.VISIBLE);
                sub.setText(String.format(Locale.US, "Drag on preview (%d%% left, %d%% top)",
                        Math.round(options.xRatio * 100f), Math.round(options.yRatio * 100f)));
            }
            boolean selected = options.positionPreset == preset;
            ((RadioButton) row.findViewById(R.id.pn_option_radio)).setChecked(selected);
            row.setBackgroundResource(selected ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            row.setOnClickListener(v -> {
                options.positionPreset = preset;
                if (preset != PositionPreset.CUSTOM) {
                    options.xRatio = preset.defaultXRatio;
                    options.yRatio = preset.defaultYRatio;
                }
                refreshSettingLabels();
                positionActiveBadge();
                dialog.dismiss();
            });
            container.addView(row);
        }
        dialog.show();
    }

    private void showSizeBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_pn_picker, null);
        dialog.setContentView(sheet);
        boolean isText = options.type == WatermarkType.TEXT;
        ((TextView) sheet.findViewById(R.id.pn_sheet_title)).setText(isText ? "Text Size" : "Image Width");
        ((TextView) sheet.findViewById(R.id.pn_sheet_subtitle)).setText(isText ? "Font size in points" : "Percentage of page width");
        LinearLayout container = sheet.findViewById(R.id.pn_sheet_options_container);
        View customBox = sheet.findViewById(R.id.pn_sheet_custom_container);
        TextView customLabel = sheet.findViewById(R.id.pn_sheet_custom_label);
        EditText customInput = sheet.findViewById(R.id.pn_sheet_custom_input);
        View customApply = sheet.findViewById(R.id.pn_sheet_custom_apply);

        float[] vals = isText ? new float[]{18f, 28f, 44f, -1f} : new float[]{0.20f, 0.35f, 0.55f, 1.0f, -1f};
        String[] labels = isText
                ? new String[]{"Small (18 pt)", "Medium (28 pt)", "Large (44 pt)", "Custom Size"}
                : new String[]{"Small (20% width)", "Medium (35% width)", "Large (55% width)", "Full Page Width (100%)", "Custom %"};
        float current = isText ? options.fontSizePt : options.imageWidthPercent;
        boolean isCustom = isText
                ? (current != vals[0] && current != vals[1] && current != vals[2])
                : (current != vals[0] && current != vals[1] && current != vals[2] && current != vals[3]);

        customLabel.setText(isText ? "Custom Size (8 – 240 pt, auto-fits page)" : "Custom Width (10 – 100 % of page)");
        customInput.setHint(isText ? "e.g. 64" : "e.g. 75");
        customInput.setInputType(InputType.TYPE_CLASS_NUMBER);

        List<RadioButton> radios = new ArrayList<>();
        List<View> rows = new ArrayList<>();

        for (int i = 0; i < vals.length; i++) {
            final float v = vals[i];
            View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
            ((TextView) row.findViewById(R.id.pn_option_title)).setText(labels[i]);
            RadioButton rb = row.findViewById(R.id.pn_option_radio);
            boolean sel = (v > 0 && current == v) || (v < 0 && isCustom);
            rb.setChecked(sel);
            row.setBackgroundResource(sel ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            radios.add(rb);
            rows.add(row);
            row.setOnClickListener(view -> {
                if (v > 0) {
                    if (isText) options.fontSizePt = v; else options.imageWidthPercent = v;
                    refreshSettingLabels();
                    refreshPreviewWatermark();
                    dialog.dismiss();
                } else {
                    for (int j = 0; j < radios.size(); j++) {
                        boolean me = j == radios.size() - 1;
                        radios.get(j).setChecked(me);
                        rows.get(j).setBackgroundResource(me ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
                    }
                    customBox.setVisibility(View.VISIBLE);
                    customInput.setText(String.valueOf(Math.round(isText ? current : current * 100f)));
                }
            });
            container.addView(row);
        }
        if (isCustom) {
            customBox.setVisibility(View.VISIBLE);
            customInput.setText(String.valueOf(Math.round(isText ? current : current * 100f)));
        }
        customApply.setOnClickListener(v -> {
            try {
                float parsed = Float.parseFloat(customInput.getText().toString().trim());
                if (isText) {
                    if (parsed < 8f || parsed > 240f) {
                        Toast.makeText(requireContext(), "Enter 8–240 pt", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    options.fontSizePt = parsed;
                } else {
                    if (parsed < 10f || parsed > 100f) {
                        Toast.makeText(requireContext(), "Enter 10–100 %", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    options.imageWidthPercent = parsed / 100f;
                }
                refreshSettingLabels();
                refreshPreviewWatermark();
                dialog.dismiss();
            } catch (Exception e) {
                Toast.makeText(requireContext(), "Enter a valid number", Toast.LENGTH_SHORT).show();
            }
        });
        dialog.show();
    }

    private void showColorBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        ColorPickerView colorPicker = new ColorPickerView(requireContext());
        int sheetHeight = Math.round(getResources().getDisplayMetrics().heightPixels * 0.82f);
        colorPicker.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                sheetHeight
        ));
        colorPicker.setColor(options.colorInt);

        View applyBtn = colorPicker.findViewById(R.id.apply_add_img);
        View cancelBtn = colorPicker.findViewById(R.id.cancel_add_img);
        if (applyBtn != null) {
            applyBtn.setOnClickListener(v -> {
                options.colorInt = colorPicker.getSelectedColor();
                colorPicker.commitCurrentColorToRecents();
                refreshSettingLabels();
                refreshPreviewWatermark();
                dialog.dismiss();
            });
        }
        if (cancelBtn != null) {
            cancelBtn.setOnClickListener(v -> dialog.dismiss());
        }

        dialog.setContentView(colorPicker);
        dialog.setOnDismissListener(d -> colorPicker.releaseResources());
        dialog.getBehavior().setPeekHeight(sheetHeight);
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setDraggable(false);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();
    }

    private void showOpacityBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_pn_picker, null);
        dialog.setContentView(sheet);
        ((TextView) sheet.findViewById(R.id.pn_sheet_title)).setText("Opacity");
        ((TextView) sheet.findViewById(R.id.pn_sheet_subtitle)).setText("Select a preset or enter custom transparency (5–100%)");
        LinearLayout container = sheet.findViewById(R.id.pn_sheet_options_container);
        View customBox = sheet.findViewById(R.id.pn_sheet_custom_container);
        TextView customLabel = sheet.findViewById(R.id.pn_sheet_custom_label);
        EditText customInput = sheet.findViewById(R.id.pn_sheet_custom_input);
        View customApply = sheet.findViewById(R.id.pn_sheet_custom_apply);

        customLabel.setText("Custom Opacity (5 – 100 %)");
        customInput.setHint("e.g. 42");
        customInput.setInputType(InputType.TYPE_CLASS_NUMBER);

        float[] vals = new float[]{0.15f, 0.35f, 0.55f, 0.80f, 1.0f};
        boolean matchedPreset = false;
        for (float v : vals) {
            if (Math.abs(options.opacity - v) < 0.01f) {
                matchedPreset = true;
                break;
            }
        }

        List<RadioButton> radios = new ArrayList<>();
        List<View> rows = new ArrayList<>();
        for (float v : vals) {
            View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
            ((TextView) row.findViewById(R.id.pn_option_title)).setText(Math.round(v * 100f) + "%");
            RadioButton rb = row.findViewById(R.id.pn_option_radio);
            boolean sel = Math.abs(options.opacity - v) < 0.01f;
            rb.setChecked(sel);
            row.setBackgroundResource(sel ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            radios.add(rb);
            rows.add(row);
            row.setOnClickListener(view -> {
                options.opacity = v;
                refreshSettingLabels();
                refreshPreviewWatermark();
                dialog.dismiss();
            });
            container.addView(row);
        }

        View customRow = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
        ((TextView) customRow.findViewById(R.id.pn_option_title)).setText("Custom Opacity");
        RadioButton customRb = customRow.findViewById(R.id.pn_option_radio);
        customRb.setChecked(!matchedPreset);
        customRow.setBackgroundResource(!matchedPreset ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
        radios.add(customRb);
        rows.add(customRow);

        customRow.setOnClickListener(v -> {
            for (int j = 0; j < radios.size(); j++) {
                boolean me = j == radios.size() - 1;
                radios.get(j).setChecked(me);
                rows.get(j).setBackgroundResource(me ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            }
            customBox.setVisibility(View.VISIBLE);
            customInput.setText(String.valueOf(Math.round(options.opacity * 100f)));
            customInput.requestFocus();
        });
        container.addView(customRow);

        if (!matchedPreset) {
            customBox.setVisibility(View.VISIBLE);
            customInput.setText(String.valueOf(Math.round(options.opacity * 100f)));
        }

        customApply.setOnClickListener(v -> {
            try {
                float parsed = Float.parseFloat(customInput.getText().toString().trim());
                if (parsed < 5f || parsed > 100f) {
                    Toast.makeText(requireContext(), "Enter opacity between 5% and 100%", Toast.LENGTH_SHORT).show();
                    return;
                }
                options.opacity = parsed / 100f;
                refreshSettingLabels();
                refreshPreviewWatermark();
                dialog.dismiss();
            } catch (Exception e) {
                Toast.makeText(requireContext(), "Enter a valid percentage", Toast.LENGTH_SHORT).show();
            }
        });
        dialog.show();
    }

    private void showRotationBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_pn_picker, null);
        dialog.setContentView(sheet);
        ((TextView) sheet.findViewById(R.id.pn_sheet_title)).setText("Rotation Angle");
        ((TextView) sheet.findViewById(R.id.pn_sheet_subtitle)).setText("Select a preset or enter any custom angle (-360° to 360°)");
        LinearLayout container = sheet.findViewById(R.id.pn_sheet_options_container);
        View customBox = sheet.findViewById(R.id.pn_sheet_custom_container);
        TextView customLabel = sheet.findViewById(R.id.pn_sheet_custom_label);
        EditText customInput = sheet.findViewById(R.id.pn_sheet_custom_input);
        View customApply = sheet.findViewById(R.id.pn_sheet_custom_apply);

        customLabel.setText("Custom Rotation (-360° to 360°)");
        customInput.setHint("e.g. -25");
        customInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        float[] vals = new float[]{-45f, -30f, 0f, 30f, 45f};
        boolean matchedPreset = false;
        for (float v : vals) {
            if (Math.abs(options.rotationDegrees - v) < 0.5f) {
                matchedPreset = true;
                break;
            }
        }

        List<RadioButton> radios = new ArrayList<>();
        List<View> rows = new ArrayList<>();
        for (float v : vals) {
            View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
            ((TextView) row.findViewById(R.id.pn_option_title)).setText(Math.round(v) + "°");
            RadioButton rb = row.findViewById(R.id.pn_option_radio);
            boolean sel = Math.abs(options.rotationDegrees - v) < 0.5f;
            rb.setChecked(sel);
            row.setBackgroundResource(sel ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            radios.add(rb);
            rows.add(row);
            row.setOnClickListener(view -> {
                options.rotationDegrees = v;
                refreshSettingLabels();
                refreshPreviewWatermark();
                dialog.dismiss();
            });
            container.addView(row);
        }

        View customRow = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
        ((TextView) customRow.findViewById(R.id.pn_option_title)).setText("Custom Angle");
        RadioButton customRb = customRow.findViewById(R.id.pn_option_radio);
        customRb.setChecked(!matchedPreset);
        customRow.setBackgroundResource(!matchedPreset ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
        radios.add(customRb);
        rows.add(customRow);

        customRow.setOnClickListener(v -> {
            for (int j = 0; j < radios.size(); j++) {
                boolean me = j == radios.size() - 1;
                radios.get(j).setChecked(me);
                rows.get(j).setBackgroundResource(me ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            }
            customBox.setVisibility(View.VISIBLE);
            customInput.setText(String.valueOf(Math.round(options.rotationDegrees)));
            customInput.requestFocus();
        });
        container.addView(customRow);

        if (!matchedPreset) {
            customBox.setVisibility(View.VISIBLE);
            customInput.setText(String.valueOf(Math.round(options.rotationDegrees)));
        }

        customApply.setOnClickListener(v -> {
            try {
                float parsed = Float.parseFloat(customInput.getText().toString().trim());
                if (parsed < -360f || parsed > 360f) {
                    Toast.makeText(requireContext(), "Enter an angle between -360° and 360°", Toast.LENGTH_SHORT).show();
                    return;
                }
                options.rotationDegrees = parsed;
                refreshSettingLabels();
                refreshPreviewWatermark();
                dialog.dismiss();
            } catch (Exception e) {
                Toast.makeText(requireContext(), "Enter a valid angle", Toast.LENGTH_SHORT).show();
            }
        });
        dialog.show();
    }

    private final java.util.concurrent.atomic.AtomicInteger pickGeneration = new java.util.concurrent.atomic.AtomicInteger(0);

    private void onPdfSelected(Uri uri) {
        selectedPdfUri = uri;
        currentPreviewPageIndex = 0;
        options.targetPageIndex = 0;
        if (fileNameTv != null) fileNameTv.setText("Loading PDF...");
        if (fileMetaTv != null) fileMetaTv.setText("");
        if (pickPdfBtn != null) pickPdfBtn.setText("Change");

        com.harsh.pdfstudio.utils.PdfMetadataLoader.loadAsync(
                requireContext(),
                uri,
                pickGeneration,
                metadata -> {
                    if (!isAdded() || isRemoving() || getView() == null) return;
                    totalPdfPages = Math.max(1, metadata.pageCount);
                    if (fileNameTv != null) {
                        fileNameTv.setText(metadata.displayName != null ? metadata.displayName : "Selected PDF");
                    }
                    if (fileMetaTv != null) {
                        fileMetaTv.setText(Byte_MB.convertByte(metadata.sizeBytes) + " • " + totalPdfPages + " Pages");
                    }
                    updatePageNavUi();
                    refreshSettingLabels();
                }
        );
        renderPagePreview(uri, currentPreviewPageIndex);
    }

    private void renderPagePreview(Uri uri, int pageIndex) {
        previewExecutor.execute(() -> {
            try (ParcelFileDescriptor pfd = requireContext().getContentResolver().openFileDescriptor(uri, "r")) {
                if (pfd == null) return;
                try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                    if (renderer.getPageCount() <= 0) return;
                    int safeIdx = Math.max(0, Math.min(pageIndex, renderer.getPageCount() - 1));
                    try (PdfRenderer.Page page = renderer.openPage(safeIdx)) {
                        int pageW = Math.max(1, page.getWidth());
                        int pageH = Math.max(1, page.getHeight());
                        int targetW = 480;
                        int targetH = Math.max(1, Math.round(targetW * (pageH / (float) pageW)));
                        Bitmap bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
                        bmp.eraseColor(Color.WHITE);
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);

                        mainHandler.post(() -> {
                            if (!isAdded() || previewImage == null || previewStage == null) {
                                bmp.recycle();
                                return;
                            }
                            if (previewPlaceholder != null) previewPlaceholder.setVisibility(View.GONE);
                            resizePreviewStage(pageW, pageH);
                            previewImage.setImageBitmap(bmp);
                            previewStage.post(this::refreshPreviewWatermark);
                        });
                    }
                }
            } catch (Exception ignored) {
            }
        });
    }

    private void resizePreviewStage(int pageW, int pageH) {
        float density = getResources().getDisplayMetrics().density;
        float maxW = 228f * density;
        float maxH = 276f * density;
        float ratio = pageW / (float) pageH;
        int stageW = (maxW / ratio <= maxH) ? Math.round(maxW) : Math.round(maxH * ratio);
        int stageH = (maxW / ratio <= maxH) ? Math.round(maxW / ratio) : Math.round(maxH);
        ViewGroup.LayoutParams lp = previewStage.getLayoutParams();
        lp.width = Math.max(120, stageW);
        lp.height = Math.max(120, stageH);
        previewStage.setLayoutParams(lp);
    }

    private void refreshPreviewWatermark() {
        if (previewTextBadge == null || previewImgBadge == null) return;
        boolean hiddenOnThisPage = !options.applyToAllPages && currentPreviewPageIndex != options.targetPageIndex;
        boolean isText = options.type == WatermarkType.TEXT;

        previewTextBadge.setVisibility(isText && !hiddenOnThisPage ? View.VISIBLE : View.GONE);
        previewImgBadge.setVisibility(!isText && options.imageUri != null && !hiddenOnThisPage ? View.VISIBLE : View.GONE);

        if (isText) {
            previewTextBadge.setText(options.text.isEmpty() ? "WATERMARK" : options.text);
            previewTextBadge.setTextColor(options.colorInt);
            previewTextBadge.setAlpha(options.opacity);
            previewTextBadge.setRotation(options.rotationDegrees);
            float sp = Math.max(8f, Math.min(28f, options.fontSizePt * 0.45f));
            previewTextBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        } else {
            previewImgBadge.setAlpha(options.opacity);
            previewImgBadge.setRotation(options.rotationDegrees);
            int stageW = previewStage != null && previewStage.getWidth() > 0 ? previewStage.getWidth() : 360;
            int targetW = Math.max(32, Math.round(stageW * options.imageWidthPercent));
            ViewGroup.LayoutParams lp = previewImgBadge.getLayoutParams();
            lp.width = targetW;
            lp.height = targetW;
            previewImgBadge.setLayoutParams(lp);
        }
        if (previewStage != null) previewStage.post(this::positionActiveBadge);
    }

    private void positionActiveBadge() {
        if (previewStage == null) return;
        int stageW = previewStage.getWidth();
        int stageH = previewStage.getHeight();
        if (stageW <= 0 || stageH <= 0) return;

        float xRatio = options.positionPreset == PositionPreset.CUSTOM
                ? options.xRatio : options.positionPreset.defaultXRatio;
        float yRatio = options.positionPreset == PositionPreset.CUSTOM
                ? options.yRatio : options.positionPreset.defaultYRatio;

        View badge = getActivePreviewBadge();
        if (badge != null) {
            int bw = badge.getWidth();
            int bh = badge.getHeight();
            float x = Math.max(0f, Math.min(Math.max(0f, stageW - bw), xRatio * stageW - bw / 2f));
            float y = Math.max(0f, Math.min(Math.max(0f, stageH - bh), yRatio * stageH - bh / 2f));
            badge.setX(x);
            badge.setY(y);
        }

        if (ratioBadgeTv != null) {
            ratioBadgeTv.setText(String.format(Locale.US, "%d%% left • %d%% top",
                    Math.round(xRatio * 100f), Math.round(yRatio * 100f)));
        }
    }

    private void refreshSettingLabels() {
        if (valScopeTv != null) {
            valScopeTv.setText(options.applyToAllPages
                    ? "All Pages"
                    : "Page " + (currentPreviewPageIndex + 1) + " Only");
        }
        if (valPositionTv != null) {
            if (options.positionPreset == PositionPreset.CUSTOM) {
                valPositionTv.setText(String.format(Locale.US, "Custom (%d%%, %d%%)",
                        Math.round(options.xRatio * 100f), Math.round(options.yRatio * 100f)));
            } else {
                valPositionTv.setText(getPresetName(options.positionPreset));
            }
        }
        if (valSizeTv != null) {
            valSizeTv.setText(options.type == WatermarkType.TEXT
                    ? Math.round(options.fontSizePt) + " pt"
                    : Math.round(options.imageWidthPercent * 100f) + "% width");
        }
        if (valColorDot != null) valColorDot.setBackgroundTintList(ColorStateList.valueOf(options.colorInt));
        if (valColorTv != null) valColorTv.setText(String.format(Locale.US, "#%06X", (0xFFFFFF & options.colorInt)));
        if (valOpacityTv != null) valOpacityTv.setText(Math.round(options.opacity * 100f) + "%");
        if (valRotationTv != null) valRotationTv.setText(Math.round(options.rotationDegrees) + "°");
    }

    private static String getPresetName(PositionPreset p) {
        switch (p) {
            case TOP_LEFT: return "Top Left";
            case TOP_CENTER: return "Top Center";
            case TOP_RIGHT: return "Top Right";
            case MIDDLE_LEFT: return "Middle Left";
            case CENTER: return "Center";
            case MIDDLE_RIGHT: return "Middle Right";
            case BOTTOM_LEFT: return "Bottom Left";
            case BOTTOM_CENTER: return "Bottom Center";
            case BOTTOM_RIGHT: return "Bottom Right";
            case CUSTOM:
            default: return "Custom (Drag on Page)";
        }
    }

    @Override
    public void onDestroyView() {
        previewExecutor.shutdownNow();
        super.onDestroyView();
    }
}
