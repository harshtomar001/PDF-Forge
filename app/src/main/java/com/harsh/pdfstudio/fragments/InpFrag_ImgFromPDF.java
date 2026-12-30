package com.harsh.pdfstudio.fragments;

import static android.app.Activity.RESULT_OK;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.ExtractPdfPagesAdapter;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.FloatingRangeInputHelper;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.PDF_Picker;
import com.harsh.pdfstudio.utils.Page_Count;
import com.harsh.pdfstudio.utils.WindowInsetsHelper;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class InpFrag_ImgFromPDF extends Fragment {

    private static final String[] QUALITY_VALUES = {"Original Quality", "High", "Medium", "Low"};
    private static final String[] QUALITY_LABELS = {"Original", "High (100%)", "Medium (85%)", "Low (70%)"};
    private static final String[] FORMAT_VALUES = {"Original Format", "JPG", "PNG", "WEBP"};
    private static final String[] FORMAT_LABELS = {"Original", "JPG", "PNG", "WEBP"};

    private final ArrayList<FileItem> list = new ArrayList<>();
    private ActivityResultLauncher<Intent> pdfLauncher;

    private View noPdfSelected;
    private View loadedContainer;
    private LinearLayout uploadPdf;
    private LinearLayout btnHeroChoosePdf;
    private View btnChangePdf;
    private LinearLayout pdfPreview;
    private ImageView pdfPreviewImage;
    private TextView pdfName;
    private TextView pdfSizes;
    private TextView pdfPages;
    private TextView pdfPagesPreviewHint;
    private RecyclerView pdfPagesRecyclerView;
    private View removePdf;

    private TextView allPagesTab;
    private TextView customRangeTab;
    private LinearLayout customRangeLayout;
    private EditText firstPages;
    private EditText lastPages;

    private View rowQuality;
    private View rowFormat;
    private TextView qualityValueView;
    private TextView formatValueView;

    private View extractButton;
    private ImageView extractCtaIcon;
    private TextView extractCtaLabel;

    private int pages = 0;
    private boolean isCustomRange = false;
    private int selectedQualityIdx = 0;
    private int selectedFormatIdx = 0;
    private FloatingRangeInputHelper floatingRangeHelper;
    private int previewRequestSeq = 0;
    private Uri renderedPagesUri;
    private ExtractPdfPagesAdapter pagesAdapter;
    private final ExecutorService previewExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExtractImages listener;

    public InpFrag_ImgFromPDF() {
        super(R.layout.extract_img_inp_frag);
    }

    public void setOnClickExtractImage(ExtractImages listener) {
        this.listener = listener;
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        WindowInsetsHelper.applyEdgeToEdge(
                view,
                view.findViewById(R.id.title_extractImg),
                2.0f,
                view.findViewById(R.id.extract_bottom_bar)
        );

        noPdfSelected = view.findViewById(R.id.no_pdf_selected);
        loadedContainer = view.findViewById(R.id.loaded_extract_container);
        uploadPdf = view.findViewById(R.id.upload_pdf);
        btnHeroChoosePdf = view.findViewById(R.id.btn_hero_choose_pdf);
        btnChangePdf = view.findViewById(R.id.btn_change_pdf);
        pdfPreview = view.findViewById(R.id.pdf_preview_ex_img);
        pdfPreviewImage = view.findViewById(R.id.pdf_image);
        pdfName = view.findViewById(R.id.pdfName_ex_img);
        pdfSizes = view.findViewById(R.id.pdf_sizes_ex_img);
        pdfPages = view.findViewById(R.id.pdf_pages_ex_img);
        pdfPagesPreviewHint = view.findViewById(R.id.pdf_pages_preview_hint);
        pdfPagesRecyclerView = view.findViewById(R.id.extract_pdf_pages_recycler);
        int spanCount = 3;
        GridLayoutManager layoutManager = new GridLayoutManager(requireContext(), spanCount);
        pdfPagesRecyclerView.setLayoutManager(layoutManager);
        removePdf = view.findViewById(R.id.croee_ex_img);

        allPagesTab = view.findViewById(R.id.all_pages);
        customRangeTab = view.findViewById(R.id.custom_range);
        customRangeLayout = view.findViewById(R.id.from_to_layout);
        firstPages = view.findViewById(R.id.firstPages);
        lastPages = view.findViewById(R.id.totalPages);

        rowQuality = view.findViewById(R.id.row_extract_quality);
        rowFormat = view.findViewById(R.id.row_extract_format);
        qualityValueView = view.findViewById(R.id.tv_extract_quality_value);
        formatValueView = view.findViewById(R.id.tv_extract_format_value);

        extractButton = view.findViewById(R.id.extractImg_cardView);
        extractCtaIcon = view.findViewById(R.id.extract_cta_icon);
        extractCtaLabel = view.findViewById(R.id.extract_cta_label);

        View backArrow = view.findViewById(R.id.back_arrow_edit_image);
        backArrow.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());

        View.OnClickListener pickClick = v -> pdfLauncher.launch(PDF_Picker.pick_pdf());
        uploadPdf.setOnClickListener(pickClick);
        btnHeroChoosePdf.setOnClickListener(pickClick);
        btnChangePdf.setOnClickListener(pickClick);

        removePdf.setOnClickListener(v -> {
            if (floatingRangeHelper != null) {
                floatingRangeHelper.dismiss();
            }
            list.clear();
            pages = 0;
            previewRequestSeq++;
            renderState(false);
        });

        pdfPreview.setOnClickListener(v -> openFullPdfViewer());

        allPagesTab.setOnClickListener(v -> setPageRangeMode(false));
        customRangeTab.setOnClickListener(v -> setPageRangeMode(true));

        rowQuality.setOnClickListener(v -> showOptionPickerDialog(
                "Image quality",
                QUALITY_LABELS,
                selectedQualityIdx,
                idx -> {
                    selectedQualityIdx = idx;
                    syncOptionLabels();
                }
        ));

        rowFormat.setOnClickListener(v -> showOptionPickerDialog(
                "Image format",
                FORMAT_LABELS,
                selectedFormatIdx,
                idx -> {
                    selectedFormatIdx = idx;
                    syncOptionLabels();
                }
        ));

        extractButton.setOnClickListener(v -> {
            if (list.isEmpty()) {
                Toast.makeText(requireContext(), "Choose a PDF first", Toast.LENGTH_SHORT).show();
                return;
            }
            int first = 1;
            int last = pages;
            if (isCustomRange) {
                first = parsePageOrDefault(firstPages.getText().toString(), -1);
                last = parsePageOrDefault(lastPages.getText().toString(), -1);
                if (first < 1 || last < 1 || first > pages || last > pages || first > last) {
                    Toast.makeText(requireContext(), "Invalid page range", Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            if (listener != null) {
                listener.extractImages(
                        first,
                        last,
                        list.get(0).getUri(),
                        FORMAT_VALUES[selectedFormatIdx],
                        QUALITY_VALUES[selectedQualityIdx]
                );
            }
        });

        registerPdfPicker();
        floatingRangeHelper = FloatingRangeInputHelper.attach(
                view,
                view.findViewById(R.id.floatingFrameLayout),
                view.findViewById(R.id.floatingEdit),
                view.findViewById(R.id.floating_range_label),
                view.findViewById(R.id.floating_range_done),
                firstPages,
                lastPages,
                () -> pages,
                null
        );
        if (savedInstanceState != null) {
            selectedQualityIdx = savedInstanceState.getInt("extract_quality_idx", 0);
            selectedFormatIdx = savedInstanceState.getInt("extract_format_idx", 0);
            isCustomRange = savedInstanceState.getBoolean("extract_custom_range", false);
            String savedUri = savedInstanceState.getString("extract_pdf_uri");
            if (savedUri != null && list.isEmpty()) {
                loadPdfFromUriAsync(Uri.parse(savedUri), false);
            }
        }
        syncOptionLabels();
        renderState(!list.isEmpty());
        if (savedInstanceState != null && isCustomRange && !list.isEmpty()) {
            String savedFrom = savedInstanceState.getString("extract_first_page");
            String savedTo = savedInstanceState.getString("extract_last_page");
            if (savedFrom != null) firstPages.setText(savedFrom);
            if (savedTo != null) lastPages.setText(savedTo);
        }
    }

    private void registerPdfPicker() {
        pdfLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                    com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(requireContext(), result.getData());
                    Uri uri = result.getData().getData();
                    if (uri == null) return;
                    loadPdfFromUriAsync(uri, true);
                }
        );
    }

    private final java.util.concurrent.atomic.AtomicInteger pickGeneration = new java.util.concurrent.atomic.AtomicInteger(0);

    private void loadPdfFromUriAsync(Uri uri, boolean resetRange) {
        com.harsh.pdfstudio.utils.PdfMetadataLoader.loadAsync(
                requireContext(),
                uri,
                pickGeneration,
                metadata -> {
                    if (!isAdded() || isRemoving() || getView() == null) return;
                    if (metadata.pageCount <= 0) {
                        Toast.makeText(requireContext(), "Unable to read selected PDF", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    list.clear();
                    list.add(new FileItem(
                            metadata.displayName,
                            uri,
                            metadata.sizeBytes,
                            metadata.pageCount
                    ));
                    pages = metadata.pageCount;
                    if (resetRange) {
                        isCustomRange = false;
                    }
                    renderState(true);
                }
        );
    }

    private void renderState(boolean hasPdf) {
        if (hasPdf && !list.isEmpty()) {
            FileItem item = list.get(0);
            noPdfSelected.setVisibility(View.GONE);
            loadedContainer.setVisibility(View.VISIBLE);

            pdfName.setText(item.getName());
            pdfSizes.setText(Byte_MB.convertByte(item.getFileSize()));
            pdfPages.setText(String.format(
                    Locale.getDefault(),
                    pages == 1 ? "%d page" : "%d pages",
                    pages
            ));

            firstPages.setText("1");
            lastPages.setText(String.valueOf(pages));
            setPageRangeMode(isCustomRange);
            loadPdfPreviewThumbnail(item.getUri());
            bindAllPagesRecycler(item.getUri());

            extractButton.setEnabled(true);
            extractCtaIcon.setVisibility(View.VISIBLE);
            extractCtaLabel.setText("Extract images");
            extractCtaLabel.setTextColor(ContextCompat.getColor(requireContext(), R.color.white));
        } else {
            noPdfSelected.setVisibility(View.VISIBLE);
            loadedContainer.setVisibility(View.GONE);
            releasePagesAdapter();
            pdfPreviewImage.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            pdfPreviewImage.setImageResource(R.drawable.ic_media_pdf_badge);

            extractButton.setEnabled(false);
            extractCtaIcon.setVisibility(View.GONE);
            extractCtaLabel.setText("Choose a PDF to start");
            extractCtaLabel.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.media_tool_cta_disabled_text)
            );
        }
    }

    /**
     * Renders the first page of {@code pdfUri} into a bounded thumbnail bitmap off the main thread.
     */
    private void loadPdfPreviewThumbnail(Uri pdfUri) {
        pdfPreviewImage.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        pdfPreviewImage.setImageResource(R.drawable.ic_media_pdf_badge);
        if (pdfUri == null || getContext() == null) return;

        final int requestSeq = ++previewRequestSeq;
        final Context appCtx = requireContext().getApplicationContext();

        previewExecutor.execute(() -> {
            Bitmap thumbnail = renderFirstPageThumbnail(appCtx, pdfUri);
            mainHandler.post(() -> {
                if (!isAdded() || requestSeq != previewRequestSeq) {
                    if (thumbnail != null && !thumbnail.isRecycled()) {
                        thumbnail.recycle();
                    }
                    return;
                }
                if (thumbnail != null) {
                    pdfPreviewImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    pdfPreviewImage.setImageBitmap(thumbnail);
                }
            });
        });
    }

    private static Bitmap renderFirstPageThumbnail(Context context, Uri pdfUri) {
        ParcelFileDescriptor pfd = null;
        PdfRenderer renderer = null;
        PdfRenderer.Page page = null;
        try {
            pfd = context.getContentResolver().openFileDescriptor(pdfUri, "r");
            if (pfd == null) return null;
            renderer = new PdfRenderer(pfd);
            if (renderer.getPageCount() <= 0) return null;
            page = renderer.openPage(0);

            int pageW = Math.max(1, page.getWidth());
            int pageH = Math.max(1, page.getHeight());
            int targetW = Math.min(320, Math.max(160, pageW));
            int targetH = Math.max(1, Math.round(targetW * ((float) pageH / pageW)));

            Bitmap bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
            new Canvas(bitmap).drawColor(Color.WHITE);
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return bitmap;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        } finally {
            try { if (page != null) page.close(); } catch (Exception ignored) {}
            try { if (renderer != null) renderer.close(); } catch (Exception ignored) {}
            try { if (pfd != null) pfd.close(); } catch (Exception ignored) {}
        }
    }

    private void openFullPdfViewer() {
        if (list.isEmpty()) return;
        Intent intent = new Intent(requireContext(), PdfViewerActivity.class);
        intent.putExtra("pdf_uri", list.get(0).getUri());
        intent.putExtra("mode", "view");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(intent);
    }

    private final java.util.concurrent.atomic.AtomicInteger allPagesGeneration = new java.util.concurrent.atomic.AtomicInteger(0);

    private void bindAllPagesRecycler(Uri pdfUri) {
        if (pdfUri == null || getContext() == null) {
            releasePagesAdapter();
            return;
        }
        if (pagesAdapter != null && pdfUri.equals(renderedPagesUri)) {
            return;
        }
        releasePagesAdapter();

        final int reqId = allPagesGeneration.incrementAndGet();
        final Context appCtx = requireContext().getApplicationContext();

        previewExecutor.execute(() -> {
            if (allPagesGeneration.get() != reqId) return;
            ParcelFileDescriptor pfd = null;
            PdfRenderer renderer = null;
            try {
                pfd = appCtx.getContentResolver().openFileDescriptor(pdfUri, "r");
                if (pfd == null) return;
                renderer = new PdfRenderer(pfd);
                int total = renderer.getPageCount();
                if (total <= 0 || allPagesGeneration.get() != reqId) {
                    renderer.close();
                    pfd.close();
                    return;
                }
                final ParcelFileDescriptor finalPfd = pfd;
                final PdfRenderer finalRenderer = renderer;
                pfd = null;
                renderer = null;

                mainHandler.post(() -> {
                    if (!isAdded() || isRemoving() || getView() == null
                            || allPagesGeneration.get() != reqId) {
                        try { finalRenderer.close(); } catch (Exception ignored) {}
                        try { finalPfd.close(); } catch (Exception ignored) {}
                        return;
                    }
                    renderedPagesUri = pdfUri;
                    pdfPagesPreviewHint.setText(String.format(
                            Locale.getDefault(),
                            total == 1 ? "%d page" : "All %d pages",
                            total
                    ));
                    android.view.ViewGroup.LayoutParams lp = pdfPagesRecyclerView.getLayoutParams();
                    if (lp != null) {
                        lp.height = total <= 3
                                ? android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                                : Math.round(312 * getResources().getDisplayMetrics().density);
                        pdfPagesRecyclerView.setLayoutParams(lp);
                    }
                    pagesAdapter = new ExtractPdfPagesAdapter(finalPfd, finalRenderer, pageIndex -> openFullPdfViewer());
                    pdfPagesRecyclerView.setAdapter(pagesAdapter);
                    pdfPagesRecyclerView.scrollToPosition(0);
                });
            } catch (Exception e) {
                if (renderer != null) {
                    try { renderer.close(); } catch (Exception ignored) {}
                }
                if (pfd != null) {
                    try { pfd.close(); } catch (Exception ignored) {}
                }
            }
        });
    }

    private void releasePagesAdapter() {
        allPagesGeneration.incrementAndGet();
        renderedPagesUri = null;
        if (pdfPagesRecyclerView != null) {
            pdfPagesRecyclerView.setAdapter(null);
        }
        if (pagesAdapter != null) {
            pagesAdapter.release();
            pagesAdapter = null;
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("extract_quality_idx", selectedQualityIdx);
        outState.putInt("extract_format_idx", selectedFormatIdx);
        outState.putBoolean("extract_custom_range", isCustomRange);
        if (!list.isEmpty() && list.get(0).getUri() != null) {
            outState.putString("extract_pdf_uri", list.get(0).getUri().toString());
        }
        if (firstPages != null) {
            outState.putString("extract_first_page", firstPages.getText().toString());
        }
        if (lastPages != null) {
            outState.putString("extract_last_page", lastPages.getText().toString());
        }
    }

    @Override
    public void onDestroyView() {
        previewRequestSeq++;
        mainHandler.removeCallbacksAndMessages(null);
        if (floatingRangeHelper != null) {
            floatingRangeHelper.detach();
            floatingRangeHelper = null;
        }
        releasePagesAdapter();
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        previewExecutor.shutdownNow();
        super.onDestroy();
    }

    private void setPageRangeMode(boolean custom) {
        isCustomRange = custom;
        applySegmentStyle(allPagesTab, !custom);
        applySegmentStyle(customRangeTab, custom);
        customRangeLayout.setVisibility(custom ? View.VISIBLE : View.GONE);
        if (!custom && floatingRangeHelper != null) {
            floatingRangeHelper.dismiss();
        }
    }

    private void applySegmentStyle(TextView tab, boolean active) {
        if (active) {
            tab.setBackgroundResource(R.drawable.bg_media_segment_active);
            tab.setTextColor(ContextCompat.getColor(requireContext(), R.color.white));
        } else {
            tab.setBackground(null);
            tab.setTextColor(ContextCompat.getColor(requireContext(), R.color.media_tool_text_secondary));
        }
    }

    private void syncOptionLabels() {
        qualityValueView.setText(selectedQualityIdx == 0 ? "Original" : QUALITY_VALUES[selectedQualityIdx]);
        formatValueView.setText(selectedFormatIdx == 0 ? "Original" : FORMAT_VALUES[selectedFormatIdx]);
    }

    private static final String[] QUALITY_DESCRIPTIONS = {
            "Keep embedded image resolution and encoding",
            "Maximum clarity with minimal compression",
            "Balanced image clarity and file size",
            "Smaller file size for quick sharing"
    };
    private static final String[] FORMAT_DESCRIPTIONS = {
            "Preserve each image's original format",
            "Standard compressed format for photos",
            "Lossless format with transparency support",
            "Modern compact format for web and mobile"
    };

    private void showOptionPickerDialog(
            String title,
            String[] items,
            int checkedIndex,
            OnOptionSelected callback
    ) {
        boolean isQuality = "Image quality".equalsIgnoreCase(title);
        String subtitle = isQuality
                ? "Choose the resolution and compression for extracted images"
                : "Select the output format for extracted images";
        String[] descriptions = isQuality ? QUALITY_DESCRIPTIONS : FORMAT_DESCRIPTIONS;

        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_image_option_picker, null);
        TextView tvTitle = sheetView.findViewById(R.id.tvSheetTitle);
        TextView tvSubtitle = sheetView.findViewById(R.id.tvSheetSubtitle);
        LinearLayout container = sheetView.findViewById(R.id.optionsContainer);

        tvTitle.setText(title);
        tvSubtitle.setText(subtitle);

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            View row = getLayoutInflater().inflate(R.layout.item_image_option_row, container, false);
            android.widget.RadioButton radio = row.findViewById(R.id.radioOption);
            TextView tvOptTitle = row.findViewById(R.id.tvOptionTitle);
            TextView tvOptDesc = row.findViewById(R.id.tvOptionDesc);

            boolean selected = (i == checkedIndex);
            row.setSelected(selected);
            radio.setChecked(selected);
            tvOptTitle.setText(items[i]);
            tvOptDesc.setText(i < descriptions.length ? descriptions[i] : "");

            row.setOnClickListener(v -> {
                callback.onSelected(index);
                dialog.dismiss();
            });
            container.addView(row);
        }

        dialog.setContentView(sheetView);
        dialog.show();
    }

    private int parsePageOrDefault(String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private interface OnOptionSelected {
        void onSelected(int index);
    }

    public interface ExtractImages {
        void extractImages(int first, int last, Uri uri, String format, String quality);
    }
}
