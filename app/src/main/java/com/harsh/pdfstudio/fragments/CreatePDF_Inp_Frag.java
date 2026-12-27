package com.harsh.pdfstudio.fragments;

import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.controllers.PdfLoaderController;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.ImgAdapter;
import com.harsh.pdfstudio.creation.GeneratePDF;
import com.harsh.pdfstudio.databinding.CreatePdfPageBinding;
import com.harsh.pdfstudio.model.CreatePdfViewModel;
import java.util.ArrayList;
import java.util.List;


public class CreatePDF_Inp_Frag extends Fragment {

    private CreatePdfPageBinding binding;
    private CreatePdfViewModel viewModel;
    private ImgAdapter imageAdapter;
    private UserClicks clicksListener;
    private PdfLoaderController loaderController;

    public void setOnClickHandler(UserClicks userClicks) {
        this.clicksListener = userClicks;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {

        binding = CreatePdfPageBinding.inflate(inflater, container, false);
        return binding.getRoot();

    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Shared with Activity and every other Fragment
        viewModel = new ViewModelProvider(requireActivity())
                .get(CreatePdfViewModel.class);


        com.harsh.pdfstudio.utils.WindowInsetsHelper.applyEdgeToEdge(
                binding.getRoot(),
                binding.createPdfToolbar.getRoot(),
                1.0f,
                binding.generatePdf
        );



        // Native operation loader (CRT_1)
        binding.operationLoaderView.setLoaderType(
                com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.CRT_1
        );
        binding.btnCancelLoader.setOnClickListener(v -> {
            if (viewModel != null) {
                viewModel.cancelCurrentJob(requireContext());
            }
        });

        initializeImageRecyclerView();
        initializeClickListeners();
        observeViewModel();

    }

    private void initializeImageRecyclerView() {

        binding.recyclerviewForPdf.setLayoutManager(new GridLayoutManager(requireContext(), 3));

        imageAdapter = new ImgAdapter(new ImgAdapter.onClickListeners() {
            @Override
            public void onRemove(Uri uri) {

                viewModel.removeImage(uri);

            }

            @Override
            public void onClick(Uri uri) {

                clicksListener.onItemImageClick(uri);

            }
        });


        binding.recyclerviewForPdf.setAdapter(imageAdapter);

        ItemTouchHelper.SimpleCallback dragCallback = new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT,
                0
        ) {
            @Override
            public boolean onMove(
                    @NonNull RecyclerView recyclerView,
                    @NonNull RecyclerView.ViewHolder viewHolder,
                    @NonNull RecyclerView.ViewHolder target
            ) {
                int from = viewHolder.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) {
                    return false;
                }
                viewModel.moveImage(from, to);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }

            @Override
            public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
                super.onSelectedChanged(viewHolder, actionState);
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    viewHolder.itemView.setScaleX(1.04f);
                    viewHolder.itemView.setScaleY(1.04f);
                    viewHolder.itemView.setRotation(-2f);
                }
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                viewHolder.itemView.setScaleX(1f);
                viewHolder.itemView.setScaleY(1f);
                viewHolder.itemView.setRotation(0f);
                imageAdapter.notifyDataSetChanged();
            }
        };
        new ItemTouchHelper(dragCallback).attachToRecyclerView(binding.recyclerviewForPdf);
    }

    private void observeViewModel() {

        viewModel.getImageList().observe(getViewLifecycleOwner(), list -> {

            imageAdapter.submitList(new ArrayList<>(list), () -> imageAdapter.notifyDataSetChanged());

            updateUi(list);

        });

        viewModel.getPageSize().observe(getViewLifecycleOwner(), size -> {
            if (binding == null) return;
            binding.tvPageSizeValue.setText(labelForPageSize(size));
        });

        viewModel.getPageMargin().observe(getViewLifecycleOwner(), margin -> {
            if (binding == null) return;
            binding.tvPageMarginValue.setText(labelForMargin(margin));
        });

        viewModel.getIsLoading().observe(getViewLifecycleOwner(), loading -> {

            if(loading){

                binding.loaderLayout.bringToFront();
                binding.loaderLayout.setVisibility(View.VISIBLE);
                binding.loaderLayout.setFocusable(true);
                binding.loaderLayout.setClickable(true);
                binding.loaderPageCount.setVisibility(View.VISIBLE);
                binding.operationLoaderView.startAnimation();

            }
            else {

                binding.operationLoaderView.stopAnimation();
                binding.loaderPageCount.setVisibility(View.GONE);
                binding.loaderLayout.setVisibility(View.GONE);
                binding.loaderLayout.setFocusable(false);
                binding.loaderLayout.setClickable(false);

            }

        });

        viewModel.getProgressText().observe(getViewLifecycleOwner(), text -> {
            if (binding == null) return;
            if (text == null || text.isEmpty()) {
                binding.loaderPageCount.setVisibility(View.GONE);
            } else {
                binding.loaderPageCount.setText(text);
                if (Boolean.TRUE.equals(viewModel.getIsLoading().getValue())) {
                    binding.loaderPageCount.setVisibility(View.VISIBLE);
                }
            }
        });

    }

    private void initializeClickListeners() {

        binding.uploadBtn.uploadLayout.setOnClickListener(v -> clicksListener.onUploadClick());

        binding.emptyAddImagesBtn.setOnClickListener(v -> clicksListener.onUploadClick());

        binding.createPdfToolbar.backArrow.setOnClickListener(v -> clicksListener.onBackClick());

        binding.generatePdf.setOnClickListener(v -> {

            List<Uri> images = viewModel.getImageList().getValue();

            if (images == null || images.isEmpty()) {
                Toast.makeText(requireContext(), "Select Images", Toast.LENGTH_SHORT).show();
                return;
            }
            showQualityPickerBottomSheet();
        });

        binding.clearAll.setOnClickListener(v -> viewModel.clearAll());

        binding.rowPageSize.setOnClickListener(v -> showPageSizeDialog());

        binding.rowPageMargin.setOnClickListener(v -> showMarginDialog());
    }

    private void showQualityPickerBottomSheet() {
        com.google.android.material.bottomsheet.BottomSheetDialog sheet =
                new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext());
        View content = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_create_pdf_quality, null, false);
        sheet.setContentView(content);

        com.google.android.material.card.MaterialCardView cardHigh = content.findViewById(R.id.card_quality_high);
        com.google.android.material.card.MaterialCardView cardBalanced = content.findViewById(R.id.card_quality_balanced);
        com.google.android.material.card.MaterialCardView cardCompact = content.findViewById(R.id.card_quality_compact);
        com.google.android.material.card.MaterialCardView cardOriginal = content.findViewById(R.id.card_quality_original);

        View checkHigh = content.findViewById(R.id.check_quality_high);
        View checkBalanced = content.findViewById(R.id.check_quality_balanced);
        View checkCompact = content.findViewById(R.id.check_quality_compact);
        View checkOriginal = content.findViewById(R.id.check_quality_original);

        final GeneratePDF.QualityOption[] selected = new GeneratePDF.QualityOption[]{
                viewModel.getQualityOption().getValue() != null
                        ? viewModel.getQualityOption().getValue()
                        : GeneratePDF.QualityOption.BALANCED
        };

        Runnable renderSelection = () -> {
            int activeStroke = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.rgb_red);
            int inactiveStroke = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.color_border);
            int activeBg = android.graphics.Color.argb(20, 239, 68, 68);
            int inactiveBg = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.color_surface);
            int strokeActivePx = Math.round(2f * getResources().getDisplayMetrics().density);
            int strokeInactivePx = Math.round(1f * getResources().getDisplayMetrics().density);

            com.google.android.material.card.MaterialCardView[] cards = {cardHigh, cardBalanced, cardCompact, cardOriginal};
            View[] checks = {checkHigh, checkBalanced, checkCompact, checkOriginal};
            GeneratePDF.QualityOption[] opts = {
                    GeneratePDF.QualityOption.HIGH,
                    GeneratePDF.QualityOption.BALANCED,
                    GeneratePDF.QualityOption.COMPACT,
                    GeneratePDF.QualityOption.ORIGINAL
            };

            for (int i = 0; i < cards.length; i++) {
                boolean isSelected = selected[0] == opts[i];
                cards[i].setStrokeColor(isSelected ? activeStroke : inactiveStroke);
                cards[i].setStrokeWidth(isSelected ? strokeActivePx : strokeInactivePx);
                cards[i].setCardBackgroundColor(isSelected ? activeBg : inactiveBg);
                checks[i].setVisibility(isSelected ? View.VISIBLE : View.INVISIBLE);
            }
        };

        renderSelection.run();

        cardHigh.setOnClickListener(v -> { selected[0] = GeneratePDF.QualityOption.HIGH; renderSelection.run(); });
        cardBalanced.setOnClickListener(v -> { selected[0] = GeneratePDF.QualityOption.BALANCED; renderSelection.run(); });
        cardCompact.setOnClickListener(v -> { selected[0] = GeneratePDF.QualityOption.COMPACT; renderSelection.run(); });
        cardOriginal.setOnClickListener(v -> { selected[0] = GeneratePDF.QualityOption.ORIGINAL; renderSelection.run(); });

        content.findViewById(R.id.btn_confirm_generate_pdf).setOnClickListener(v -> {
            viewModel.setQualityOption(selected[0]);
            sheet.dismiss();
            viewModel.generatePdf(requireContext().getApplicationContext());
        });

        sheet.show();
    }

    private void showPageSizeDialog() {
        final GeneratePDF.PageSizeOption[] options = GeneratePDF.PageSizeOption.values();
        final String[] labels = new String[]{
                getString(R.string.create_page_size_original),
                getString(R.string.create_page_size_a4),
                getString(R.string.create_page_size_letter),
                getString(R.string.create_page_size_fit_smallest_width),
                getString(R.string.create_page_size_fit_smallest_height),
                getString(R.string.create_page_size_fit_both)
        };
        GeneratePDF.PageSizeOption current = viewModel.getPageSize().getValue();
        int checked = current != null ? current.ordinal() : 0;
        showModernOptionSheet(
                getString(R.string.create_page_size),
                "Choose how image pages are sized in the PDF",
                labels,
                checked,
                which -> viewModel.setPageSize(options[which])
        );
    }

    private void showMarginDialog() {
        final GeneratePDF.PageMarginOption[] options = GeneratePDF.PageMarginOption.values();
        final String[] labels = new String[]{
                getString(R.string.create_margin_none),
                getString(R.string.create_margin_small),
                getString(R.string.create_margin_large)
        };
        GeneratePDF.PageMarginOption current = viewModel.getPageMargin().getValue();
        int checked = current != null ? current.ordinal() : 0;
        showModernOptionSheet(
                getString(R.string.create_margin),
                "Choose page padding around each image",
                labels,
                checked,
                which -> viewModel.setPageMargin(options[which])
        );
    }

    private void showModernOptionSheet(
            String title,
            String subtitle,
            String[] labels,
            int selectedIndex,
            java.util.function.IntConsumer onSelected
    ) {
        com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext());
        View sheetView = LayoutInflater.from(requireContext())
                .inflate(R.layout.ocr_option_picker_sheet, null, false);
        dialog.setContentView(sheetView);

        android.widget.TextView titleTv = sheetView.findViewById(R.id.ocr_sheet_option_title);
        android.widget.TextView subtitleTv = sheetView.findViewById(R.id.ocr_sheet_option_subtitle);
        android.widget.LinearLayout listContainer = sheetView.findViewById(R.id.ocr_sheet_option_list);
        titleTv.setText(title);
        subtitleTv.setText(subtitle);

        int accentColor = com.google.android.material.color.MaterialColors.getColor(
                requireContext(), androidx.appcompat.R.attr.colorPrimary,
                androidx.core.content.ContextCompat.getColor(requireContext(), R.color.color_primary));
        int borderColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.color_border);
        int activeStrokePx = Math.round(2f * getResources().getDisplayMetrics().density);
        int inactiveStrokePx = Math.round(1f * getResources().getDisplayMetrics().density);

        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            View itemView = LayoutInflater.from(requireContext())
                    .inflate(R.layout.ocr_option_picker_item, listContainer, false);
            com.google.android.material.card.MaterialCardView card =
                    itemView.findViewById(R.id.ocr_option_item_card);
            android.widget.TextView labelTv = itemView.findViewById(R.id.ocr_option_item_label);
            android.widget.ImageView checkIv = itemView.findViewById(R.id.ocr_option_item_check);

            labelTv.setText(labels[i]);
            boolean isSelected = (i == selectedIndex);
            card.setStrokeColor(isSelected ? accentColor : borderColor);
            card.setStrokeWidth(isSelected ? activeStrokePx : inactiveStrokePx);
            checkIv.setVisibility(isSelected ? View.VISIBLE : View.GONE);
            if (isSelected) {
                checkIv.setImageTintList(android.content.res.ColorStateList.valueOf(accentColor));
            }
            card.setOnClickListener(v -> {
                onSelected.accept(index);
                dialog.dismiss();
            });
            listContainer.addView(itemView);
        }
        dialog.show();
    }

    private String labelForPageSize(GeneratePDF.PageSizeOption size) {
        if (size == GeneratePDF.PageSizeOption.A4) return getString(R.string.create_page_size_a4);
        if (size == GeneratePDF.PageSizeOption.LETTER) return getString(R.string.create_page_size_letter);
        if (size == GeneratePDF.PageSizeOption.FIT_SMALLEST_WIDTH) return getString(R.string.create_page_size_fit_smallest_width);
        if (size == GeneratePDF.PageSizeOption.FIT_SMALLEST_HEIGHT) return getString(R.string.create_page_size_fit_smallest_height);
        if (size == GeneratePDF.PageSizeOption.FIT_BOTH) return getString(R.string.create_page_size_fit_both);
        return getString(R.string.create_page_size_original);
    }

    private String labelForMargin(GeneratePDF.PageMarginOption margin) {
        if (margin == GeneratePDF.PageMarginOption.SMALL) return getString(R.string.create_margin_small);
        if (margin == GeneratePDF.PageMarginOption.LARGE) return getString(R.string.create_margin_large);
        return getString(R.string.create_margin_none);
    }

    private void updateUi(List<Uri> imageList) {

        int count = imageList != null ? imageList.size() : 0;
        boolean hasImages = count > 0;

        binding.recyclerviewForPdf.setVisibility(hasImages ? View.VISIBLE : View.GONE);
        binding.uploadBtn.getRoot().setVisibility(hasImages ? View.VISIBLE : View.GONE);
        binding.emptyImage.setVisibility(hasImages ? View.GONE : View.VISIBLE);
        binding.generatePdf.setEnabled(hasImages);
        binding.generatePdf.setVisibility(View.VISIBLE);
        binding.generatePdfCtaIcon.setVisibility(hasImages ? View.VISIBLE : View.GONE);
        binding.generatePdfCtaLabel.setTextColor(
                androidx.core.content.ContextCompat.getColor(
                        requireContext(),
                        hasImages ? R.color.white : R.color.create_cta_disabled_text
                )
        );
        binding.generatePdfCtaLabel.setText(
                hasImages
                        ? getString(R.string.create_pdf) + " · " + count + (count == 1 ? " page" : " pages")
                        : getString(R.string.create_pdf)
        );
        binding.selectedMeta.setVisibility(hasImages ? View.VISIBLE : View.GONE);
        binding.createOptionsCard.setVisibility(hasImages ? View.VISIBLE : View.GONE);
        binding.createPdfToolbar.toolbarImageCountBadge.setVisibility(hasImages ? View.VISIBLE : View.GONE);
        binding.createPdfToolbar.toolbarImageCountBadge.setText(
                count == 1 ? "1 image" : count + " images"
        );
    }

    @Override
    public void onDestroyView() {
        if (binding != null) {
            binding.operationLoaderView.stopAnimation();
        }
        super.onDestroyView();
        binding = null;
    }

    public interface UserClicks {
        void onUploadClick();
        void onItemImageClick(Uri imageUri);
        void onBackClick();
    }

}
