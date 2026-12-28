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
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.PageNumberAdder;
import com.harsh.pdfstudio.creation.PageNumberAdder.Format;
import com.harsh.pdfstudio.creation.PageNumberAdder.PositionPreset;
import com.harsh.pdfstudio.ui.PageNumbersActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PageNumbersInputFragment extends Fragment {

    private Uri selectedPdfUri;
    private int totalPdfPages = 1;
    private int currentPreviewPageIndex = 0;

    private final PageNumberAdder.Options options = new PageNumberAdder.Options();

    private TextView fileNameTv;
    private TextView fileMetaTv;
    private TextView pickPdfBtn;
    private TextView ratioBadgeTv;
    private FrameLayout previewStage;
    private ImageView previewImage;
    private View previewPlaceholder;
    private TextView previewBadge;
    private View pageNavBar;
    private ImageButton prevPageBtn;
    private ImageButton nextPageBtn;
    private TextView pageIndicatorTv;
    private TextView zoomLabelTv;

    private float previewZoom = 1.0f;
    private float panX = 0f;
    private float panY = 0f;
    private float downLocalX = 0f;
    private float downLocalY = 0f;
    private float downRawX = 0f;
    private float downRawY = 0f;
    private float lastPanRawX = 0f;
    private float lastPanRawY = 0f;
    private boolean isDraggingBadge = false;
    private boolean movedBeyondSlop = false;
    private boolean wasMultiTouch = false;
    private int touchSlopPx = 12;
    private ScaleGestureDetector scaleGestureDetector;

    private TextView valPositionTv;
    private TextView valFormatTv;
    private TextView valSizeTv;
    private TextView valColorTv;
    private View valColorDot;
    private TextView startValueTv;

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

    public PageNumbersInputFragment() {
        super(R.layout.fragment_page_numbers_input);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        applySystemInsets(view);

        View backBtn = view.findViewById(R.id.pn_back_btn);
        if (backBtn != null) {
            backBtn.setOnClickListener(v -> requireActivity().finish());
        }

        fileNameTv = view.findViewById(R.id.pn_file_name);
        fileMetaTv = view.findViewById(R.id.pn_file_meta);
        pickPdfBtn = view.findViewById(R.id.pn_pick_pdf_btn);
        ratioBadgeTv = view.findViewById(R.id.pn_ratio_badge);
        previewStage = view.findViewById(R.id.pn_preview_stage);
        previewImage = view.findViewById(R.id.pn_preview_image);
        previewPlaceholder = view.findViewById(R.id.pn_preview_placeholder);
        previewBadge = view.findViewById(R.id.pn_preview_badge);
        pageNavBar = view.findViewById(R.id.pn_page_nav);
        prevPageBtn = view.findViewById(R.id.pn_prev_page_btn);
        nextPageBtn = view.findViewById(R.id.pn_next_page_btn);
        pageIndicatorTv = view.findViewById(R.id.pn_page_indicator);
        zoomLabelTv = view.findViewById(R.id.pn_zoom_label);

        View zoomInBtn = view.findViewById(R.id.pn_zoom_in_btn);
        View zoomOutBtn = view.findViewById(R.id.pn_zoom_out_btn);
        if (zoomInBtn != null) zoomInBtn.setOnClickListener(v -> setPreviewZoom(previewZoom + 0.5f));
        if (zoomOutBtn != null) zoomOutBtn.setOnClickListener(v -> setPreviewZoom(previewZoom - 0.5f));
        if (zoomLabelTv != null) zoomLabelTv.setOnClickListener(v -> setPreviewZoom(1.0f));

        valPositionTv = view.findViewById(R.id.pn_val_position);
        valFormatTv = view.findViewById(R.id.pn_val_format);
        valSizeTv = view.findViewById(R.id.pn_val_size);
        valColorTv = view.findViewById(R.id.pn_val_color);
        valColorDot = view.findViewById(R.id.pn_val_color_dot);
        startValueTv = view.findViewById(R.id.pn_start_value);

        if (pickPdfBtn != null) {
            pickPdfBtn.setOnClickListener(v -> pdfPickerLauncher.launch(new String[]{"application/pdf"}));
        }
        View fileCard = view.findViewById(R.id.pn_file_card);
        if (fileCard != null) {
            fileCard.setOnClickListener(v -> pdfPickerLauncher.launch(new String[]{"application/pdf"}));
        }

        setupPageNavigation();
        setupSettingRows(view);
        setupOptionsControls(view);
        setupPreviewDrag();

        View applyBtn = view.findViewById(R.id.pn_apply_btn);
        if (applyBtn != null) {
            applyBtn.setOnClickListener(v -> {
                if (selectedPdfUri == null) {
                    Toast.makeText(requireContext(), "Select a PDF file first.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (getActivity() instanceof PageNumbersActivity) {
                    ((PageNumbersActivity) getActivity()).applyPageNumbers(selectedPdfUri, options);
                }
            });
        }

        refreshSettingLabels();
        applyPreviewTextStyle();
        previewStage.post(this::updatePreviewBadgePosition);
        updatePreviewBadgeText();
    }

    private void applySystemInsets(View root) {
        View toolbar = root.findViewById(R.id.pn_toolbar);
        if (toolbar != null) {
            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars());
                v.setPadding(v.getPaddingLeft(), (int) (bars.top / 2f), v.getPaddingRight(), v.getPaddingBottom());
                return insets;
            });
        }
        View bottomBar = root.findViewById(R.id.pn_bottom_bar);
        if (bottomBar != null) {
            final int baseBottom = bottomBar.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(bottomBar, (v, insets) -> {
                Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), baseBottom + nav.bottom);
                return insets;
            });
        }
    }

    private void setupPageNavigation() {
        if (prevPageBtn != null) {
            prevPageBtn.setOnClickListener(v -> {
                if (selectedPdfUri != null && currentPreviewPageIndex > 0) {
                    currentPreviewPageIndex--;
                    updatePageNavUi();
                    updatePreviewBadgeText();
                    renderPagePreview(selectedPdfUri, currentPreviewPageIndex);
                }
            });
        }
        if (nextPageBtn != null) {
            nextPageBtn.setOnClickListener(v -> {
                if (selectedPdfUri != null && currentPreviewPageIndex < totalPdfPages - 1) {
                    currentPreviewPageIndex++;
                    updatePageNavUi();
                    updatePreviewBadgeText();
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
        View rowPosition = root.findViewById(R.id.pn_row_position);
        View rowFormat = root.findViewById(R.id.pn_row_format);
        View rowSize = root.findViewById(R.id.pn_row_size);
        View rowColor = root.findViewById(R.id.pn_row_color);

        if (rowPosition != null) rowPosition.setOnClickListener(v -> showPositionBottomSheet());
        if (rowFormat != null) rowFormat.setOnClickListener(v -> showFormatBottomSheet());
        if (rowSize != null) rowSize.setOnClickListener(v -> showTextSizeBottomSheet());
        if (rowColor != null) rowColor.setOnClickListener(v -> showTextColorBottomSheet());
    }

    private void setupOptionsControls(View root) {
        View minusBtn = root.findViewById(R.id.pn_start_minus);
        View plusBtn = root.findViewById(R.id.pn_start_plus);
        if (minusBtn != null) {
            minusBtn.setOnClickListener(v -> {
                if (options.startingNumber > 1) {
                    options.startingNumber--;
                    startValueTv.setText(String.valueOf(options.startingNumber));
                    updatePreviewBadgeText();
                }
            });
        }
        if (plusBtn != null) {
            plusBtn.setOnClickListener(v -> {
                options.startingNumber++;
                startValueTv.setText(String.valueOf(options.startingNumber));
                updatePreviewBadgeText();
            });
        }

        MaterialSwitch skipSwitch = root.findViewById(R.id.pn_skip_first_switch);
        if (skipSwitch != null) {
            skipSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                options.skipFirstPage = isChecked;
                updatePreviewBadgeText();
            });
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupPreviewDrag() {
        if (previewStage == null || previewBadge == null) {
            return;
        }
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
            if (scaleGestureDetector != null) {
                scaleGestureDetector.onTouchEvent(event);
            }
            int action = event.getActionMasked();
            int pointerCount = event.getPointerCount();

            if (pointerCount >= 2) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
                isDraggingBadge = false;
                if (!wasMultiTouch) {
                    wasMultiTouch = true;
                    lastPanRawX = event.getRawX();
                    lastPanRawY = event.getRawY();
                } else if (action == MotionEvent.ACTION_MOVE && previewZoom > 1.0f) {
                    float rx = event.getRawX();
                    float ry = event.getRawY();
                    panX += (rx - lastPanRawX);
                    panY += (ry - lastPanRawY);
                    clampAndApplyPan();
                    lastPanRawX = rx;
                    lastPanRawY = ry;
                }
                return true;
            }

            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    wasMultiTouch = false;
                    movedBeyondSlop = false;
                    downLocalX = event.getX();
                    downLocalY = event.getY();
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    lastPanRawX = downRawX;
                    lastPanRawY = downRawY;
                    isDraggingBadge = isTouchNearBadge(downLocalX, downLocalY);
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (wasMultiTouch) {
                        return true;
                    }
                    float distRaw = (float) Math.hypot(event.getRawX() - downRawX, event.getRawY() - downRawY);
                    if (distRaw > touchSlopPx) {
                        movedBeyondSlop = true;
                    }
                    if (isDraggingBadge && movedBeyondSlop) {
                        placeBadgeAtLocalPoint(event.getX(), event.getY());
                    } else if (!isDraggingBadge && previewZoom > 1.0f && movedBeyondSlop) {
                        float rx = event.getRawX();
                        float ry = event.getRawY();
                        panX += (rx - lastPanRawX);
                        panY += (ry - lastPanRawY);
                        clampAndApplyPan();
                        lastPanRawX = rx;
                        lastPanRawY = ry;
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

    private boolean isTouchNearBadge(float localX, float localY) {
        if (previewBadge == null) return false;
        float pad = 22f * getResources().getDisplayMetrics().density;
        float left = previewBadge.getX() - pad;
        float top = previewBadge.getY() - pad;
        float right = previewBadge.getX() + previewBadge.getWidth() + pad;
        float bottom = previewBadge.getY() + previewBadge.getHeight() + pad;
        return localX >= left && localX <= right && localY >= top && localY <= bottom;
    }

    private void placeBadgeAtLocalPoint(float localX, float localY) {
        int w = previewStage.getWidth();
        int h = previewStage.getHeight();
        if (w <= 0 || h <= 0) return;
        float clampedX = Math.max(0f, Math.min(w, localX));
        float clampedY = Math.max(0f, Math.min(h, localY));
        options.positionPreset = PositionPreset.CUSTOM;
        options.xRatio = Math.max(0f, Math.min(1f, clampedX / w));
        options.yRatio = Math.max(0f, Math.min(1f, clampedY / h));
        refreshSettingLabels();
        updatePreviewBadgePosition();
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

    private void showPositionBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_pn_picker, null);
        dialog.setContentView(sheet);

        ((TextView) sheet.findViewById(R.id.pn_sheet_title)).setText("Select Position");
        ((TextView) sheet.findViewById(R.id.pn_sheet_subtitle))
                .setText("Choose one of 8 presets or drag anywhere on the page");
        LinearLayout container = sheet.findViewById(R.id.pn_sheet_options_container);

        PositionPreset[] presets = new PositionPreset[]{
                PositionPreset.TOP_LEFT, PositionPreset.TOP_CENTER, PositionPreset.TOP_RIGHT,
                PositionPreset.MIDDLE_LEFT, PositionPreset.MIDDLE_RIGHT,
                PositionPreset.BOTTOM_LEFT, PositionPreset.BOTTOM_CENTER, PositionPreset.BOTTOM_RIGHT,
                PositionPreset.CUSTOM
        };

        for (PositionPreset preset : presets) {
            View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
            TextView title = row.findViewById(R.id.pn_option_title);
            TextView sub = row.findViewById(R.id.pn_option_sub);
            RadioButton radio = row.findViewById(R.id.pn_option_radio);

            title.setText(getPresetDisplayName(preset));
            if (preset == PositionPreset.CUSTOM) {
                sub.setVisibility(View.VISIBLE);
                sub.setText(String.format(Locale.US, "Drag badge on preview (%d%% left, %d%% top)",
                        Math.round(options.xRatio * 100f), Math.round(options.yRatio * 100f)));
            }
            boolean selected = options.positionPreset == preset;
            radio.setChecked(selected);
            row.setBackgroundResource(selected ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);

            row.setOnClickListener(v -> {
                options.positionPreset = preset;
                if (preset != PositionPreset.CUSTOM) {
                    options.xRatio = preset.defaultXRatio;
                    options.yRatio = preset.defaultYRatio;
                }
                refreshSettingLabels();
                updatePreviewBadgePosition();
                dialog.dismiss();
                if (preset == PositionPreset.CUSTOM) {
                    Toast.makeText(requireContext(), "Drag the badge on the page preview to place it", Toast.LENGTH_SHORT).show();
                }
            });
            container.addView(row);
        }
        dialog.show();
    }

    private void showFormatBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_pn_picker, null);
        dialog.setContentView(sheet);

        ((TextView) sheet.findViewById(R.id.pn_sheet_title)).setText("Number Format");
        ((TextView) sheet.findViewById(R.id.pn_sheet_subtitle)).setText("Choose how page numbers are displayed");
        LinearLayout container = sheet.findViewById(R.id.pn_sheet_options_container);

        int sampleTotal = Math.max(10, totalPdfPages);
        for (Format fmt : Format.values()) {
            View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
            TextView title = row.findViewById(R.id.pn_option_title);
            TextView sub = row.findViewById(R.id.pn_option_sub);
            RadioButton radio = row.findViewById(R.id.pn_option_radio);

            title.setText(PageNumberAdder.formatNumber(fmt, 1, sampleTotal));
            sub.setVisibility(View.VISIBLE);
            sub.setText("Example on page 2: " + PageNumberAdder.formatNumber(fmt, 2, sampleTotal));

            boolean selected = options.format == fmt;
            radio.setChecked(selected);
            row.setBackgroundResource(selected ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);

            row.setOnClickListener(v -> {
                options.format = fmt;
                refreshSettingLabels();
                updatePreviewBadgeText();
                dialog.dismiss();
            });
            container.addView(row);
        }
        dialog.show();
    }

    private void showTextSizeBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_pn_picker, null);
        dialog.setContentView(sheet);

        ((TextView) sheet.findViewById(R.id.pn_sheet_title)).setText("Text Size");
        ((TextView) sheet.findViewById(R.id.pn_sheet_subtitle)).setText("Select a preset size or enter a custom pt size");
        LinearLayout container = sheet.findViewById(R.id.pn_sheet_options_container);
        View customBox = sheet.findViewById(R.id.pn_sheet_custom_container);
        TextView customLabel = sheet.findViewById(R.id.pn_sheet_custom_label);
        EditText customInput = sheet.findViewById(R.id.pn_sheet_custom_input);
        View customApply = sheet.findViewById(R.id.pn_sheet_custom_apply);

        customLabel.setText("Custom Font Size (6 – 48 pt)");
        customInput.setHint("e.g. 14");
        customInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        float[] presetPts = new float[]{10f, 12f, 16f, -1f};
        String[] presetLabels = new String[]{"Small (10 pt)", "Medium (12 pt)", "Large (16 pt)", "Custom Size"};
        boolean isCustomCurrent = options.fontSizePt != 10f && options.fontSizePt != 12f && options.fontSizePt != 16f;

        List<RadioButton> radios = new ArrayList<>();
        List<View> rows = new ArrayList<>();

        for (int i = 0; i < presetPts.length; i++) {
            final float pt = presetPts[i];
            View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
            TextView title = row.findViewById(R.id.pn_option_title);
            RadioButton radio = row.findViewById(R.id.pn_option_radio);
            title.setText(presetLabels[i]);

            boolean selected = (pt > 0 && options.fontSizePt == pt) || (pt < 0 && isCustomCurrent);
            radio.setChecked(selected);
            row.setBackgroundResource(selected ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            radios.add(radio);
            rows.add(row);

            row.setOnClickListener(v -> {
                if (pt > 0) {
                    options.fontSizePt = pt;
                    refreshSettingLabels();
                    applyPreviewTextStyle();
                    dialog.dismiss();
                } else {
                    for (int j = 0; j < radios.size(); j++) {
                        boolean isThis = (j == radios.size() - 1);
                        radios.get(j).setChecked(isThis);
                        rows.get(j).setBackgroundResource(isThis ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
                    }
                    customBox.setVisibility(View.VISIBLE);
                    customInput.setText(String.valueOf(Math.round(options.fontSizePt)));
                    customInput.requestFocus();
                }
            });
            container.addView(row);
        }

        if (isCustomCurrent) {
            customBox.setVisibility(View.VISIBLE);
            customInput.setText(String.valueOf(Math.round(options.fontSizePt)));
        }

        customApply.setOnClickListener(v -> {
            String raw = customInput.getText() != null ? customInput.getText().toString().trim() : "";
            try {
                float parsed = Float.parseFloat(raw);
                if (parsed < 6f || parsed > 48f) {
                    Toast.makeText(requireContext(), "Enter a size between 6 and 48 pt", Toast.LENGTH_SHORT).show();
                    return;
                }
                options.fontSizePt = parsed;
                refreshSettingLabels();
                applyPreviewTextStyle();
                dialog.dismiss();
            } catch (NumberFormatException e) {
                Toast.makeText(requireContext(), "Enter a valid number", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    private void showTextColorBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_pn_picker, null);
        dialog.setContentView(sheet);

        ((TextView) sheet.findViewById(R.id.pn_sheet_title)).setText("Text Color");
        ((TextView) sheet.findViewById(R.id.pn_sheet_subtitle)).setText("Choose a preset color or enter a custom #RRGGBB hex");
        LinearLayout container = sheet.findViewById(R.id.pn_sheet_options_container);
        View customBox = sheet.findViewById(R.id.pn_sheet_custom_container);
        TextView customLabel = sheet.findViewById(R.id.pn_sheet_custom_label);
        View customSwatch = sheet.findViewById(R.id.pn_sheet_custom_swatch);
        EditText customInput = sheet.findViewById(R.id.pn_sheet_custom_input);
        View customApply = sheet.findViewById(R.id.pn_sheet_custom_apply);

        customLabel.setText("Custom Hex Color (#RRGGBB)");
        customInput.setHint("#2563EB");
        customInput.setInputType(InputType.TYPE_CLASS_TEXT);
        customSwatch.setVisibility(View.VISIBLE);
        customSwatch.setBackgroundTintList(ColorStateList.valueOf(options.colorInt));

        int[] presetColors = new int[]{
                Color.parseColor("#111827"),
                Color.parseColor("#4B5563"),
                Color.parseColor("#2563EB"),
                Color.parseColor("#DC2626"),
                Color.parseColor("#15803D"),
                Color.parseColor("#FFFFFF")
        };
        String[] presetNames = new String[]{
                "Ink Black", "Slate Gray", "Royal Blue", "Crimson Red", "Forest Green", "Pure White"
        };

        boolean matchedPreset = false;
        for (int c : presetColors) {
            if (c == options.colorInt) {
                matchedPreset = true;
                break;
            }
        }
        boolean isCustomCurrent = !matchedPreset;

        List<RadioButton> radios = new ArrayList<>();
        List<View> rows = new ArrayList<>();

        for (int i = 0; i < presetColors.length; i++) {
            final int colorVal = presetColors[i];
            View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
            View swatch = row.findViewById(R.id.pn_option_swatch);
            TextView title = row.findViewById(R.id.pn_option_title);
            RadioButton radio = row.findViewById(R.id.pn_option_radio);

            swatch.setVisibility(View.VISIBLE);
            swatch.setBackgroundTintList(ColorStateList.valueOf(colorVal));
            title.setText(presetNames[i]);

            boolean selected = options.colorInt == colorVal;
            radio.setChecked(selected);
            row.setBackgroundResource(selected ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            radios.add(radio);
            rows.add(row);

            row.setOnClickListener(v -> {
                options.colorInt = colorVal;
                refreshSettingLabels();
                applyPreviewTextStyle();
                dialog.dismiss();
            });
            container.addView(row);
        }

        // Custom Color Radio Row
        View customRow = LayoutInflater.from(requireContext()).inflate(R.layout.item_pn_picker_option, container, false);
        View customRowSwatch = customRow.findViewById(R.id.pn_option_swatch);
        TextView customRowTitle = customRow.findViewById(R.id.pn_option_title);
        RadioButton customRadio = customRow.findViewById(R.id.pn_option_radio);
        customRowSwatch.setVisibility(View.VISIBLE);
        customRowSwatch.setBackgroundTintList(ColorStateList.valueOf(options.colorInt));
        customRowTitle.setText("Custom Color");
        customRadio.setChecked(isCustomCurrent);
        customRow.setBackgroundResource(isCustomCurrent ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
        radios.add(customRadio);
        rows.add(customRow);

        customRow.setOnClickListener(v -> {
            for (int j = 0; j < radios.size(); j++) {
                boolean isThis = (j == radios.size() - 1);
                radios.get(j).setChecked(isThis);
                rows.get(j).setBackgroundResource(isThis ? R.drawable.history_badge_bg : R.drawable.history_sort_bg);
            }
            customBox.setVisibility(View.VISIBLE);
            customInput.setText(String.format(Locale.US, "#%06X", (0xFFFFFF & options.colorInt)));
            customInput.requestFocus();
        });
        container.addView(customRow);

        if (isCustomCurrent) {
            customBox.setVisibility(View.VISIBLE);
            customInput.setText(String.format(Locale.US, "#%06X", (0xFFFFFF & options.colorInt)));
        }

        customInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                try {
                    String hex = s.toString().trim();
                    if (!hex.startsWith("#")) hex = "#" + hex;
                    int parsed = Color.parseColor(hex);
                    customSwatch.setBackgroundTintList(ColorStateList.valueOf(parsed));
                } catch (Exception ignored) {
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        customApply.setOnClickListener(v -> {
            String hex = customInput.getText() != null ? customInput.getText().toString().trim() : "";
            if (!hex.startsWith("#")) hex = "#" + hex;
            try {
                options.colorInt = Color.parseColor(hex);
                refreshSettingLabels();
                applyPreviewTextStyle();
                dialog.dismiss();
            } catch (IllegalArgumentException e) {
                Toast.makeText(requireContext(), "Enter a valid hex color (e.g. #2563EB)", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    private final java.util.concurrent.atomic.AtomicInteger pickGeneration = new java.util.concurrent.atomic.AtomicInteger(0);

    private void onPdfSelected(Uri uri) {
        selectedPdfUri = uri;
        currentPreviewPageIndex = 0;
        if (fileNameTv != null) {
            fileNameTv.setText("Loading PDF...");
        }
        if (fileMetaTv != null) {
            fileMetaTv.setText("");
        }
        if (pickPdfBtn != null) {
            pickPdfBtn.setText("Change");
        }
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
                    updatePreviewBadgeText();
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
                    int safeIndex = Math.max(0, Math.min(pageIndex, renderer.getPageCount() - 1));
                    try (PdfRenderer.Page page = renderer.openPage(safeIndex)) {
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
                            if (previewPlaceholder != null) {
                                previewPlaceholder.setVisibility(View.GONE);
                            }
                            resizePreviewStage(pageW, pageH);
                            previewImage.setImageBitmap(bmp);
                            previewStage.post(this::updatePreviewBadgePosition);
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

        int stageW;
        int stageH;
        if (maxW / ratio <= maxH) {
            stageW = Math.round(maxW);
            stageH = Math.round(maxW / ratio);
        } else {
            stageH = Math.round(maxH);
            stageW = Math.round(maxH * ratio);
        }
        ViewGroup.LayoutParams lp = previewStage.getLayoutParams();
        lp.width = Math.max(120, stageW);
        lp.height = Math.max(120, stageH);
        previewStage.setLayoutParams(lp);
    }

    private void applyPreviewTextStyle() {
        if (previewBadge == null) return;
        previewBadge.setTextColor(options.colorInt);
        float previewSp = Math.max(8f, Math.min(20f, options.fontSizePt * 0.85f));
        previewBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, previewSp);
        previewStage.post(this::updatePreviewBadgePosition);
    }

    private void updatePreviewBadgeText() {
        if (previewBadge == null) return;
        if (options.skipFirstPage && currentPreviewPageIndex == 0) {
            previewBadge.setText("Skipped (Cover)");
        } else {
            int start = Math.max(1, options.startingNumber);
            int displayNum = start + (options.skipFirstPage ? (currentPreviewPageIndex - 1) : currentPreviewPageIndex);
            int numberedCount = options.skipFirstPage ? Math.max(1, totalPdfPages - 1) : totalPdfPages;
            int totalDisplay = start + numberedCount - 1;
            previewBadge.setText(PageNumberAdder.formatNumber(options.format, displayNum, totalDisplay));
        }
        previewStage.post(this::updatePreviewBadgePosition);
    }

    private void updatePreviewBadgePosition() {
        if (previewStage == null || previewBadge == null) return;
        int stageW = previewStage.getWidth();
        int stageH = previewStage.getHeight();
        if (stageW <= 0 || stageH <= 0) return;

        int badgeW = previewBadge.getWidth();
        int badgeH = previewBadge.getHeight();

        float xRatio = options.positionPreset == PositionPreset.CUSTOM
                ? options.xRatio
                : options.positionPreset.defaultXRatio;
        float yRatio = options.positionPreset == PositionPreset.CUSTOM
                ? options.yRatio
                : options.positionPreset.defaultYRatio;

        float x;
        if (options.positionPreset.align == PageNumberAdder.Align.LEFT) {
            x = xRatio * stageW;
        } else if (options.positionPreset.align == PageNumberAdder.Align.RIGHT) {
            x = xRatio * stageW - badgeW;
        } else {
            x = xRatio * stageW - (badgeW / 2f);
        }
        float y = yRatio * stageH - (badgeH / 2f);

        x = Math.max(0f, Math.min(Math.max(0f, stageW - badgeW), x));
        y = Math.max(0f, Math.min(Math.max(0f, stageH - badgeH), y));

        previewBadge.setX(x);
        previewBadge.setY(y);

        if (ratioBadgeTv != null) {
            int leftPct = Math.round(xRatio * 100f);
            int topPct = Math.round(yRatio * 100f);
            ratioBadgeTv.setText(String.format(Locale.US, "%d%% left • %d%% top", leftPct, topPct));
        }
    }

    private void refreshSettingLabels() {
        if (valPositionTv != null) {
            if (options.positionPreset == PositionPreset.CUSTOM) {
                valPositionTv.setText(String.format(Locale.US, "Custom (%d%%, %d%%)",
                        Math.round(options.xRatio * 100f), Math.round(options.yRatio * 100f)));
            } else {
                valPositionTv.setText(getPresetDisplayName(options.positionPreset));
            }
        }
        if (valFormatTv != null) {
            valFormatTv.setText(PageNumberAdder.formatNumber(options.format, 1, Math.max(10, totalPdfPages)));
        }
        if (valSizeTv != null) {
            int ptInt = Math.round(options.fontSizePt);
            if (options.fontSizePt == 10f) {
                valSizeTv.setText("Small (10 pt)");
            } else if (options.fontSizePt == 12f) {
                valSizeTv.setText("Medium (12 pt)");
            } else if (options.fontSizePt == 16f) {
                valSizeTv.setText("Large (16 pt)");
            } else {
                valSizeTv.setText("Custom (" + ptInt + " pt)");
            }
        }
        if (valColorDot != null) {
            valColorDot.setBackgroundTintList(ColorStateList.valueOf(options.colorInt));
        }
        if (valColorTv != null) {
            valColorTv.setText(getColorDisplayName(options.colorInt));
        }
    }

    private static String getPresetDisplayName(PositionPreset preset) {
        switch (preset) {
            case TOP_LEFT: return "Top Left";
            case TOP_CENTER: return "Top Center";
            case TOP_RIGHT: return "Top Right";
            case MIDDLE_LEFT: return "Middle Left";
            case MIDDLE_RIGHT: return "Middle Right";
            case BOTTOM_LEFT: return "Bottom Left";
            case BOTTOM_CENTER: return "Bottom Center";
            case BOTTOM_RIGHT: return "Bottom Right";
            case CUSTOM:
            default: return "Custom (Drag on Page)";
        }
    }

    private static String getColorDisplayName(int color) {
        if (color == Color.parseColor("#111827")) return "Ink Black";
        if (color == Color.parseColor("#4B5563")) return "Slate Gray";
        if (color == Color.parseColor("#2563EB")) return "Royal Blue";
        if (color == Color.parseColor("#DC2626")) return "Crimson Red";
        if (color == Color.parseColor("#15803D")) return "Forest Green";
        if (color == Color.parseColor("#FFFFFF")) return "Pure White";
        return String.format(Locale.US, "Custom (#%06X)", (0xFFFFFF & color));
    }

    @Override
    public void onDestroyView() {
        previewExecutor.shutdownNow();
        super.onDestroyView();
    }
}
