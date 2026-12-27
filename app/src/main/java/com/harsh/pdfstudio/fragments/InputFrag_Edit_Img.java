package com.harsh.pdfstudio.fragments;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.slider.Slider;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.Inp_ImageAdapter;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.Image_picker;
import com.harsh.pdfstudio.utils.WindowInsetsHelper;

import java.util.ArrayList;
import java.util.Locale;

public class InputFrag_Edit_Img extends Fragment {

    private final ArrayList<Uri> imageList = new ArrayList<>();
    private Inp_ImageAdapter adapter;

    private String outputImageType = "jpeg";
    private int imageQuality = 90;

    private View emptyScroll;
    private View loadedContainer;
    private View selectImagesCard;
    private LinearLayout selectImagesButton;

    private TextView selectedCountTv;
    private TextView totalSelectedSizeTv;
    private TextView clearAllText;
    private RecyclerView recyclerView;

    private TextView emptyFmtJpg;
    private TextView emptyFmtPng;
    private TextView emptyFmtWebp;
    private TextView emptyQualityChip;
    private Slider emptyQualitySlider;

    private TextView loadedFmtJpg;
    private TextView loadedFmtPng;
    private TextView loadedFmtWebp;
    private TextView loadedQualityLabel;
    private Slider loadedQualitySlider;

    private View convertBtn;
    private ImageView convertCtaIcon;
    private TextView convertCtaLabel;

    private boolean syncingSliders = false;
    private boolean returnFromOutputFrag = false;
    private generateImg listener;

    public InputFrag_Edit_Img() {
        super(R.layout.edit_img_inp_frag);
    }

    public void setOnGenerateImageClick(generateImg listener) {
        this.listener = listener;
    }

    public void markClearOnNextResume() {
        this.returnFromOutputFrag = true;
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        WindowInsetsHelper.applyEdgeToEdge(
                view,
                view.findViewById(R.id.header),
                2.0f,
                view.findViewById(R.id.convert_bottom_bar)
        );

        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        requireActivity().finish();
                    }
                }
        );

        emptyScroll = view.findViewById(R.id.empty_image_edit_img);
        loadedContainer = view.findViewById(R.id.loaded_convert_container);
        selectImagesCard = view.findViewById(R.id.card_view_SelectImage);
        selectImagesButton = view.findViewById(R.id.select_images_button);

        selectedCountTv = view.findViewById(R.id.info_textView);
        totalSelectedSizeTv = view.findViewById(R.id.total_selected_size_tv);
        clearAllText = view.findViewById(R.id.clear_all_text);
        recyclerView = view.findViewById(R.id.recyclerView);

        emptyFmtJpg = view.findViewById(R.id.empty_fmt_jpg);
        emptyFmtPng = view.findViewById(R.id.empty_fmt_png);
        emptyFmtWebp = view.findViewById(R.id.empty_fmt_webp);
        emptyQualityChip = view.findViewById(R.id.empty_quality_chip);
        emptyQualitySlider = view.findViewById(R.id.empty_quality_slider);

        loadedFmtJpg = view.findViewById(R.id.loaded_fmt_jpg);
        loadedFmtPng = view.findViewById(R.id.loaded_fmt_png);
        loadedFmtWebp = view.findViewById(R.id.loaded_fmt_webp);
        loadedQualityLabel = view.findViewById(R.id.loaded_quality_label);
        loadedQualitySlider = view.findViewById(R.id.loaded_quality_slider);

        convertBtn = view.findViewById(R.id.gen);
        convertCtaIcon = view.findViewById(R.id.convert_cta_icon);
        convertCtaLabel = view.findViewById(R.id.convert_cta_label);

        View backArrow = view.findViewById(R.id.back_arrow_edit_image);
        backArrow.setOnClickListener(v -> requireActivity().finish());

        recyclerView.setLayoutManager(new GridLayoutManager(requireContext(), 3));
        adapter = new Inp_ImageAdapter(imageList, true, true);
        adapter.setOnRemove(removedSize -> updateUI());
        adapter.setOnAddMoreClick(this::openImagePicker);
        recyclerView.setAdapter(adapter);

        View.OnClickListener pickListener = v -> openImagePicker();
        selectImagesCard.setOnClickListener(pickListener);
        selectImagesButton.setOnClickListener(pickListener);

        clearAllText.setOnClickListener(v -> {
            imageList.clear();
            adapter.notifyDataSetChanged();
            updateUI();
        });

        bindFormatGroup(emptyFmtJpg, emptyFmtPng, emptyFmtWebp);
        bindFormatGroup(loadedFmtJpg, loadedFmtPng, loadedFmtWebp);
        bindQualitySlider(emptyQualitySlider);
        bindQualitySlider(loadedQualitySlider);

        convertBtn.setOnClickListener(v -> {
            if (imageList.isEmpty() || listener == null) return;
            listener.generateImage(new ArrayList<>(imageList), outputImageType, imageQuality);
        });

        if (savedInstanceState != null) {
            outputImageType = savedInstanceState.getString("output_type", "jpeg");
            imageQuality = savedInstanceState.getInt("image_quality", 90);
            returnFromOutputFrag = savedInstanceState.getBoolean("return_from_output", false);
            ArrayList<String> savedUris = savedInstanceState.getStringArrayList("image_uris");
            if (savedUris != null && imageList.isEmpty()) {
                for (String s : savedUris) {
                    if (s != null) imageList.add(Uri.parse(s));
                }
                adapter.notifyDataSetChanged();
            }
        }

        syncFormatAndQualityUi();
        updateUI();
    }

    private void bindFormatGroup(TextView jpg, TextView png, TextView webp) {
        jpg.setOnClickListener(v -> {
            outputImageType = "jpeg";
            syncFormatAndQualityUi();
        });
        png.setOnClickListener(v -> {
            outputImageType = "png";
            syncFormatAndQualityUi();
        });
        webp.setOnClickListener(v -> {
            outputImageType = "webp";
            syncFormatAndQualityUi();
        });
    }

    private void bindQualitySlider(Slider slider) {
        slider.addOnChangeListener((s, value, fromUser) -> {
            if (!fromUser || syncingSliders) return;
            imageQuality = Math.round(value);
            syncFormatAndQualityUi();
        });
    }

    private void syncFormatAndQualityUi() {
        applyFormatSegment(emptyFmtJpg, "jpeg".equals(outputImageType));
        applyFormatSegment(emptyFmtPng, "png".equals(outputImageType));
        applyFormatSegment(emptyFmtWebp, "webp".equals(outputImageType));

        applyFormatSegment(loadedFmtJpg, "jpeg".equals(outputImageType));
        applyFormatSegment(loadedFmtPng, "png".equals(outputImageType));
        applyFormatSegment(loadedFmtWebp, "webp".equals(outputImageType));

        boolean isPng = "png".equals(outputImageType);
        String qualityStr = isPng ? "Lossless" : formatQualityLabel(imageQuality);
        emptyQualityChip.setText(qualityStr);
        loadedQualityLabel.setText(qualityStr);

        emptyQualitySlider.setEnabled(!isPng);
        loadedQualitySlider.setEnabled(!isPng);

        syncingSliders = true;
        emptyQualitySlider.setValue((float) imageQuality);
        loadedQualitySlider.setValue((float) imageQuality);
        syncingSliders = false;
    }

    private void applyFormatSegment(TextView tab, boolean active) {
        if (active) {
            tab.setBackgroundResource(R.drawable.bg_media_segment_active);
            tab.setTextColor(ContextCompat.getColor(requireContext(), R.color.white));
        } else {
            tab.setBackground(null);
            tab.setTextColor(ContextCompat.getColor(requireContext(), R.color.media_tool_text_secondary));
        }
    }

    private String formatQualityLabel(int q) {
        String tier;
        if (q < 50) {
            tier = "Low";
        } else if (q < 80) {
            tier = "Medium";
        } else if (q < 95) {
            tier = "High";
        } else {
            tier = "Maximum";
        }
        return String.format(Locale.getDefault(), "%s · %d%%", tier, q);
    }

    private void openImagePicker() {
        Intent intent = new Image_picker().openImageFiles();
        pickImagesLauncher.launch(intent);
    }

    private final ActivityResultLauncher<Intent> pickImagesLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
                            return;
                        }
                        Intent data = result.getData();
                        com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(requireContext(), data);
                        if (data.getClipData() != null) {
                            ClipData clipData = data.getClipData();
                            for (int i = 0; i < clipData.getItemCount(); i++) {
                                Uri uri = clipData.getItemAt(i).getUri();
                                if (uri != null) imageList.add(uri);
                            }
                        } else if (data.getData() != null) {
                            imageList.add(data.getData());
                        }
                        adapter.notifyDataSetChanged();
                        updateUI();
                    }
            );

    private void updateUI() {
        boolean hasImages = !imageList.isEmpty();
        if (hasImages) {
            emptyScroll.setVisibility(View.GONE);
            loadedContainer.setVisibility(View.VISIBLE);

            int count = imageList.size();
            selectedCountTv.setText(String.format(Locale.getDefault(), "%d selected", count));

            long totalBytes = 0L;
            for (Uri uri : imageList) {
                totalBytes += File_Size.getFileSize(requireContext(), uri);
            }
            totalSelectedSizeTv.setText(String.format(
                    Locale.getDefault(),
                    "%s total",
                    Byte_MB.convertByte(totalBytes)
            ));

            convertBtn.setEnabled(true);
            int white = ContextCompat.getColor(requireContext(), R.color.white);
            convertCtaIcon.setColorFilter(white);
            convertCtaLabel.setTextColor(white);
            convertCtaLabel.setText(String.format(
                    Locale.getDefault(),
                    count == 1 ? "Convert %d image" : "Convert %d images",
                    count
            ));
        } else {
            emptyScroll.setVisibility(View.VISIBLE);
            loadedContainer.setVisibility(View.GONE);

            convertBtn.setEnabled(false);
            int muted = ContextCompat.getColor(requireContext(), R.color.media_tool_cta_disabled_text);
            convertCtaIcon.setColorFilter(muted);
            convertCtaLabel.setTextColor(muted);
            convertCtaLabel.setText("Select images to start");
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!returnFromOutputFrag) {
            return;
        }
        imageList.clear();
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateUI();
        returnFromOutputFrag = false;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        ArrayList<String> savedUris = new ArrayList<>(imageList.size());
        for (Uri uri : imageList) {
            if (uri != null) savedUris.add(uri.toString());
        }
        outState.putStringArrayList("image_uris", savedUris);
        outState.putString("output_type", outputImageType);
        outState.putInt("image_quality", imageQuality);
        outState.putBoolean("return_from_output", returnFromOutputFrag);
    }

    public interface generateImg {
        void generateImage(ArrayList<Uri> imageList, String outputFormat, int quality);
    }
}
