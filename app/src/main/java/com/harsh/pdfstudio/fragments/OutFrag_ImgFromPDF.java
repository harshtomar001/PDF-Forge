package com.harsh.pdfstudio.fragments;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.Ext_Img_Pdf_Adapter;
import com.harsh.pdfstudio.model.ImageItem;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.SaveFile;
import com.harsh.pdfstudio.utils.ShareFiles;
import com.harsh.pdfstudio.utils.WindowInsetsHelper;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OutFrag_ImgFromPDF extends Fragment {

    private View conversionMessCard;
    private View extractInformation;
    private View sectionLabel;
    private View noImgExtr;
    private ImageView downloadOrBack;

    private TextView downloadAll;
    private TextView nImgExt;
    private TextView conversionTvTitle;
    private TextView formatTextView;
    private TextView totalSizeValue;

    private RecyclerView recyclerView;

    private LinearLayout previousFrag;
    private View shareAll;
    private View deleteAll;
    private LinearLayout downloadBtn;
    private MaterialCheckBox cbSelectAllExtract;
    private boolean updatingSelectAllCheckbox = false;

    private final ArrayList<ImageItem> list = new ArrayList<>();
    private long fileSize = 0L;
    private Ext_Img_Pdf_Adapter adapter;
    private boolean returnHome = false;

    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());

    public OutFrag_ImgFromPDF() {
        super(R.layout.extract_img_out_frag);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        WindowInsetsHelper.applyEdgeToEdge(
                view,
                view.findViewById(R.id.title_extract_out_Img),
                2.0f,
                view.findViewById(R.id.download_all_card)
        );

        recyclerView = view.findViewById(R.id.recyclerView_ext_img);
        downloadAll = view.findViewById(R.id.download_all_ext_img_pdf);
        downloadBtn = view.findViewById(R.id.download_all_btn);
        downloadOrBack = view.findViewById(R.id.download_or_back);
        conversionMessCard = view.findViewById(R.id.conversion_mess_card);
        extractInformation = view.findViewById(R.id.description_extractImg);
        sectionLabel = view.findViewById(R.id.extracted_section_label);
        noImgExtr = view.findViewById(R.id.no_img_extracted);
        previousFrag = view.findViewById(R.id.back_to_inp_fragment);
        nImgExt = view.findViewById(R.id.pdf_name_extract_out_pdf);
        formatTextView = view.findViewById(R.id.format_textView);
        totalSizeValue = view.findViewById(R.id.total_size_value_ext);
        shareAll = view.findViewById(R.id.share_All_);
        deleteAll = view.findViewById(R.id.delete_all);
        cbSelectAllExtract = view.findViewById(R.id.cbSelectAllExtract);
        conversionTvTitle = view.findViewById(R.id.conversionTv_title);

        View backArrow = view.findViewById(R.id.back_arrow_edit_image);
        com.harsh.pdfstudio.utils.FragmentBackNavigationHelper.finishActivityOnBack(this, backArrow);

        returnHome = false;
        previousFrag.setVisibility(View.GONE);
        noImgExtr.setVisibility(View.GONE);

        if (!loadDataFromArguments(savedInstanceState)) {
            showNoImagesState();
            setupDownloadButton();
            setupExtractAnotherButton();
            return;
        }

        setupRecyclerView();
        setupDownloadButton();
        setupShareButton();
        setupDeleteAllButton();
        setupExtractAnotherButton();
        updateSummaryAndDownloadButton();
    }

    private boolean loadDataFromArguments(Bundle savedInstanceState) {
        Bundle bundle = getArguments();
        if (bundle == null && savedInstanceState == null) return false;

        ArrayList<String> imageUriList = (savedInstanceState != null
                && savedInstanceState.containsKey("remaining_ext_images"))
                ? savedInstanceState.getStringArrayList("remaining_ext_images")
                : (bundle != null ? bundle.getStringArrayList("list") : null);
        if (imageUriList == null || imageUriList.isEmpty()) return false;

        String fileName = savedInstanceState != null && savedInstanceState.containsKey("ext_file_name")
                ? savedInstanceState.getString("ext_file_name")
                : (bundle != null ? bundle.getString("fileName") : null);
        String format = savedInstanceState != null && savedInstanceState.containsKey("ext_format")
                ? savedInstanceState.getString("ext_format")
                : (bundle != null ? bundle.getString("format") : null);
        if (format == null || format.trim().isEmpty()) {
            format = "JPG";
        }
        formatTextView.setText(format.toUpperCase(Locale.ROOT));

        list.clear();
        fileSize = 0L;
        Context context = requireContext();

        for (String uriString : imageUriList) {
            if (uriString == null || uriString.trim().isEmpty()) continue;
            try {
                Uri imageUri = Uri.parse(uriString);
                long size = File_Size.getFileSize(context, imageUri);
                fileSize += size;
                list.add(new ImageItem(imageUri, size, format));
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        conversionTvTitle.setText(String.format(
                Locale.getDefault(),
                list.size() == 1 ? "%d image extracted" : "%d images extracted",
                list.size()
        ));
        if (fileName != null && !fileName.trim().isEmpty()) {
            nImgExt.setText("from " + fileName);
        }

        return !list.isEmpty();
    }

    private void setupRecyclerView() {
        adapter = new Ext_Img_Pdf_Adapter(list);
        recyclerView.setLayoutManager(new GridLayoutManager(requireContext(), 3));
        recyclerView.setHasFixedSize(true);
        recyclerView.setAdapter(adapter);
        adapter.setOnRemoveImgClick(this::checkTotalSize);
        adapter.setOnSelectionChangedListener((selectedCount, totalCount) -> {
            if (cbSelectAllExtract != null) {
                updatingSelectAllCheckbox = true;
                cbSelectAllExtract.setChecked(totalCount > 0 && selectedCount == totalCount);
                updatingSelectAllCheckbox = false;
            }
            updateSummaryAndDownloadButton();
        });
        if (cbSelectAllExtract != null) {
            cbSelectAllExtract.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (updatingSelectAllCheckbox || adapter == null) return;
                if (isChecked) {
                    adapter.selectAll();
                } else {
                    adapter.clearSelection();
                }
            });
        }
    }

    private void setupDownloadButton() {
        downloadBtn.setOnClickListener(v -> {
            if (list.isEmpty() && returnHome) {
                startActivity(com.harsh.pdfstudio.ui.MainActivity.createOpenHomeIntent(requireContext()));
                requireActivity().finish();
                return;
            }
            if (list.isEmpty()) return;

            downloadBtn.setEnabled(false);
            Context context = requireContext().getApplicationContext();
            ArrayList<ImageItem> imagesToDownload = (adapter != null && adapter.getSelectedCount() > 0)
                    ? new ArrayList<>(adapter.getSelectedItems())
                    : new ArrayList<>(list);

            executorService.execute(() -> {
                final int totalToDownload = imagesToDownload.size();
                handler.post(() -> com.harsh.pdfstudio.utils.DownloadLoaderOverlay.show(
                        this,
                        "Downloading 0 / " + totalToDownload + " Images..."
                ));
                int successCount = 0;
                int failedCount = 0;
                for (int idx = 0; idx < totalToDownload; idx++) {
                    ImageItem item = imagesToDownload.get(idx);
                    try {
                        boolean saved = SaveFile.saveImageFromUri(
                                context,
                                item.getUri(),
                                GetFileName.getFileName(context, item.getUri()),
                                item.getFormat(),
                                "PDF to Images"
                        );
                        if (saved) {
                            successCount++;
                        } else {
                            failedCount++;
                        }
                    } catch (Exception e) {
                        failedCount++;
                        e.printStackTrace();
                    }
                    final int doneCount = idx + 1;
                    handler.post(() -> com.harsh.pdfstudio.utils.DownloadLoaderOverlay.updateText(
                            this,
                            "Downloading " + doneCount + " / " + totalToDownload + " Images..."
                    ));
                }

                int finalSuccess = successCount;
                int finalFailed = failedCount;

                handler.post(() -> {
                    com.harsh.pdfstudio.utils.DownloadLoaderOverlay.hide(this);
                    if (!isAdded()) return;
                    downloadBtn.setEnabled(true);
                    if (finalFailed == 0) {
                        Toast.makeText(requireContext(), "Images saved to Pictures", Toast.LENGTH_LONG).show();
                    } else if (finalSuccess > 0) {
                        Toast.makeText(requireContext(), finalSuccess + " images saved, " + finalFailed + " failed", Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(requireContext(), "Failed to save images", Toast.LENGTH_LONG).show();
                    }
                });
            });
        });
    }

    private void setupShareButton() {
        shareAll.setOnClickListener(v -> {
            if (list.isEmpty()) return;
            java.util.List<ImageItem> targets = (adapter != null && adapter.getSelectedCount() > 0)
                    ? adapter.getSelectedItems()
                    : list;
            ArrayList<Uri> uriList = new ArrayList<>();
            for (ImageItem item : targets) {
                uriList.add(item.getUri());
            }
            try {
                Intent intent;
                if (uriList.size() == 1) {
                    intent = new Intent(Intent.ACTION_SEND);
                    intent.setType("image/*");
                    intent.putExtra(Intent.EXTRA_STREAM, uriList.get(0));
                } else {
                    intent = ShareFiles.shareImage();
                    intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uriList);
                }
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, "Share Images"));
            } catch (Exception e) {
                e.printStackTrace();
                Toast.makeText(requireContext(), "Unable to share images", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void setupDeleteAllButton() {
        deleteAll.setOnClickListener(v -> {
            if (list.isEmpty()) return;
            if (adapter != null && adapter.getSelectedCount() > 0) {
                java.util.List<ImageItem> selected = adapter.getSelectedItems();
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Delete Selected Images?")
                        .setMessage("Selected images (" + selected.size() + ") will be removed from this screen.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete", (dialog, which) -> deleteSelectedImages(selected))
                        .show();
            } else {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Delete All Images?")
                        .setMessage("All extracted images will be removed from this screen.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete", (dialog, which) -> clearAllImages())
                        .show();
            }
        });
    }

    private void deleteSelectedImages(java.util.List<ImageItem> selected) {
        long removedBytes = 0L;
        for (ImageItem item : selected) {
            if (list.remove(item)) {
                removedBytes += item.getSize();
            }
        }
        if (adapter != null) {
            adapter.clearSelection();
            adapter.notifyDataSetChanged();
        }
        checkTotalSize(removedBytes);
    }

    private void clearAllImages() {
        list.clear();
        fileSize = 0L;
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        showNoImagesState();
    }

    private void setupExtractAnotherButton() {
        previousFrag.setOnClickListener(v -> goBackToPreviousScreen());
    }

    private void checkTotalSize(long removedSize) {
        fileSize = Math.max(0L, fileSize - removedSize);
        if (list.isEmpty()) {
            showNoImagesState();
            return;
        }
        conversionTvTitle.setText(String.format(
                Locale.getDefault(),
                list.size() == 1 ? "%d image extracted" : "%d images extracted",
                list.size()
        ));
        updateSummaryAndDownloadButton();
    }

    private void updateSummaryAndDownloadButton() {
        String sizeText = Byte_MB.convertByte(fileSize);
        totalSizeValue.setText(sizeText);
        if (list.isEmpty()) {
            downloadAll.setText("Back to Home");
            downloadOrBack.setImageResource(R.drawable.ic_media_home);
        } else if (adapter != null && adapter.getSelectedCount() > 0) {
            java.util.List<ImageItem> selected = adapter.getSelectedItems();
            long selectedBytes = 0L;
            for (ImageItem item : selected) {
                selectedBytes += item.getSize();
            }
            downloadAll.setText(String.format(
                    Locale.getDefault(),
                    "Download %d · %s",
                    selected.size(),
                    Byte_MB.convertByte(selectedBytes)
            ));
            downloadOrBack.setImageResource(R.drawable.ic_media_download_tray);
        } else {
            downloadAll.setText(String.format(Locale.getDefault(), "Download all · %s", sizeText));
            downloadOrBack.setImageResource(R.drawable.ic_media_download_tray);
        }
    }

    private void showNoImagesState() {
        returnHome = true;
        conversionMessCard.setVisibility(View.VISIBLE);
        extractInformation.setVisibility(View.GONE);
        sectionLabel.setVisibility(View.GONE);
        if (cbSelectAllExtract != null) cbSelectAllExtract.setVisibility(View.GONE);
        recyclerView.setVisibility(View.GONE);
        noImgExtr.setVisibility(View.VISIBLE);
        previousFrag.setVisibility(View.VISIBLE);
        shareAll.setEnabled(false);
        deleteAll.setEnabled(false);
        shareAll.setAlpha(0.45f);
        deleteAll.setAlpha(0.45f);

        conversionTvTitle.setText("No images remaining");
        nImgExt.setText("All images were removed from this list.");
        downloadAll.setText("Back to Home");
        downloadOrBack.setImageResource(R.drawable.ic_media_home);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        ArrayList<String> remaining = new ArrayList<>(list.size());
        for (ImageItem item : list) {
            if (item != null && item.getUri() != null) {
                remaining.add(item.getUri().toString());
            }
        }
        outState.putStringArrayList("remaining_ext_images", remaining);
        Bundle args = getArguments();
        if (args != null) {
            outState.putString("ext_file_name", args.getString("fileName"));
            outState.putString("ext_format", args.getString("format"));
        }
    }

    private void goBackToPreviousScreen() {
        if (getActivity() instanceof com.harsh.pdfstudio.ui.ImgFromPDF) {
            ((com.harsh.pdfstudio.ui.ImgFromPDF) getActivity()).restartExtractionFlow();
            return;
        }
        requireActivity().getSupportFragmentManager().clearBackStack(null);
        requireActivity()
                .getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, new InpFrag_ImgFromPDF())
                .commit();
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        executorService.shutdownNow();
        super.onDestroy();
    }
}
