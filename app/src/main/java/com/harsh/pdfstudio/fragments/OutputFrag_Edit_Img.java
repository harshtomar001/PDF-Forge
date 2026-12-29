package com.harsh.pdfstudio.fragments;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.Inp_ImageAdapter;
import com.harsh.pdfstudio.ui.MainActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileExtension;
import com.harsh.pdfstudio.utils.SaveFile;
import com.harsh.pdfstudio.utils.ShareFiles;
import com.harsh.pdfstudio.utils.WindowInsetsHelper;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OutputFrag_Edit_Img extends Fragment {

    private View downloadAll;
    private ImageView downloadAllIcon;
    private TextView downloadAllLabel;
    private View deleteAll;
    private View shareAll;
    private TextView outStatCount;
    private TextView outStatSize;
    private TextView formatText;
    private TextView nImages;
    private RecyclerView recyclerView;
    private View emptyImage;
    private View backToPrev;
    private View backToHome;
    private FrameLayout progressBar;

    private final ArrayList<Uri> list = new ArrayList<>();
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Inp_ImageAdapter adapter;
    private MaterialCheckBox cbSelectAllConvert;
    private boolean updatingSelectAllCheckbox = false;

    public OutputFrag_Edit_Img() {
        super(R.layout.edit_img_out_frag);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        WindowInsetsHelper.applyEdgeToEdge(
                view,
                view.findViewById(R.id.title_out),
                2.0f,
                view.findViewById(R.id.bottoms_buttons)
        );

        downloadAll = view.findViewById(R.id.download_ALL);
        downloadAllIcon = view.findViewById(R.id.download_all_icon);
        downloadAllLabel = view.findViewById(R.id.download_size);
        deleteAll = view.findViewById(R.id.delete_all);
        shareAll = view.findViewById(R.id.share_All);
        outStatCount = view.findViewById(R.id.out_stat_count);
        outStatSize = view.findViewById(R.id.out_stat_size);
        formatText = view.findViewById(R.id.format);
        nImages = view.findViewById(R.id.n_images_converted);
        recyclerView = view.findViewById(R.id.outputRecyclerView);
        emptyImage = view.findViewById(R.id.no_img_converted);
        backToHome = view.findViewById(R.id.back_to_home);
        backToPrev = view.findViewById(R.id.back_to_prev);
        progressBar = view.findViewById(R.id.frameLayout);
        cbSelectAllConvert = view.findViewById(R.id.cbSelectAllConvert);

        View backArrow = view.findViewById(R.id.back_arrow_edit_image);
        com.harsh.pdfstudio.utils.FragmentBackNavigationHelper.finishActivityOnBack(this, backArrow);

        Bundle bundle = getArguments();
        if (bundle != null) {
            ArrayList<String> imageList = (savedInstanceState != null
                    && savedInstanceState.containsKey("remaining_images"))
                    ? savedInstanceState.getStringArrayList("remaining_images")
                    : bundle.getStringArrayList("images");
            String format = bundle.getString("format", "JPEG");
            formatText.setText(format.toUpperCase(Locale.ROOT));

            list.clear();
            if (imageList != null) {
                for (String s : imageList) {
                    if (s != null) list.add(Uri.parse(s));
                }
            }

            adapter = new Inp_ImageAdapter(list, false, false);
            adapter.setOnRemove(size -> refreshStats());
            adapter.setOnSelectionChangedListener((selectedCount, totalCount) -> {
                if (cbSelectAllConvert != null) {
                    updatingSelectAllCheckbox = true;
                    cbSelectAllConvert.setChecked(totalCount > 0 && selectedCount == totalCount);
                    updatingSelectAllCheckbox = false;
                }
                updateSelectionActionLabels();
            });
            if (cbSelectAllConvert != null) {
                cbSelectAllConvert.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (updatingSelectAllCheckbox || adapter == null) return;
                    if (isChecked) {
                        adapter.selectAll();
                    } else {
                        adapter.clearSelection();
                    }
                });
            }
            recyclerView.setLayoutManager(new GridLayoutManager(requireContext(), 3));
            recyclerView.setAdapter(adapter);
        }

        refreshStats();

        deleteAll.setOnClickListener(v -> {
            if (list.isEmpty()) return;
            if (adapter != null && adapter.getSelectedCount() > 0) {
                java.util.List<Uri> selected = adapter.getSelectedUris();
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Delete Selected Images?")
                        .setMessage("Selected images (" + selected.size() + ") will be removed from this list.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete", (dialog, which) -> {
                            list.removeAll(selected);
                            adapter.clearSelection();
                            adapter.notifyDataSetChanged();
                            refreshStats();
                        })
                        .show();
            } else {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Delete All Images?")
                        .setMessage("All converted images will be removed from this list.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete", (dialog, which) -> {
                            list.clear();
                            if (adapter != null) adapter.notifyDataSetChanged();
                            refreshStats();
                        })
                        .show();
            }
        });

        backToHome.setOnClickListener(v -> {
            startActivity(MainActivity.createOpenHomeIntent(requireContext()));
            requireActivity().finish();
        });

        backToPrev.setOnClickListener(v ->
                requireActivity().getSupportFragmentManager().popBackStack());

        shareAll.setOnClickListener(v -> {
            if (list.isEmpty()) return;
            ArrayList<Uri> targets = (adapter != null && adapter.getSelectedCount() > 0)
                    ? new ArrayList<>(adapter.getSelectedUris())
                    : new ArrayList<>(list);
            try {
                Intent intent;
                if (targets.size() == 1) {
                    intent = new Intent(Intent.ACTION_SEND);
                    intent.setType("image/*");
                    intent.putExtra(Intent.EXTRA_STREAM, targets.get(0));
                } else {
                    intent = ShareFiles.shareImage();
                    intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, targets);
                }
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, "Share Images"));
            } catch (Exception e) {
                Toast.makeText(requireContext(), "No app available to share images", Toast.LENGTH_SHORT).show();
            }
        });

        downloadAll.setOnClickListener(v -> {
            if (list.isEmpty()) return;
            downloadAll.setEnabled(false);
            Context appCtx = requireContext().getApplicationContext();
            ArrayList<Uri> snapshot = (adapter != null && adapter.getSelectedCount() > 0)
                    ? new ArrayList<>(adapter.getSelectedUris())
                    : new ArrayList<>(list);

            progressBar.setVisibility(View.VISIBLE);
            progressBar.bringToFront();

            executorService.execute(() -> {
                int savedCount = 0;
                int failedCount = 0;
                for (int i = 0; i < snapshot.size(); i++) {
                    Uri uri = snapshot.get(i);
                    String extension = GetFileExtension.getFileExtension(appCtx, uri);
                    String filename = "Img_" + System.currentTimeMillis() + "_" + i + extension;
                    if (SaveFile.saveImageFromUri(appCtx, uri, filename, extension, "Convert Image")) {
                        savedCount++;
                    } else {
                        failedCount++;
                    }
                }

                int finalSaved = savedCount;
                int finalFailed = failedCount;
                handler.post(() -> {
                    if (!isAdded()) return;
                    progressBar.setVisibility(View.GONE);
                    downloadAll.setEnabled(!list.isEmpty());
                    if (finalFailed == 0) {
                        Toast.makeText(appCtx, "Saved to Pictures", Toast.LENGTH_SHORT).show();
                    } else if (finalSaved > 0) {
                        Toast.makeText(appCtx, finalSaved + " saved, " + finalFailed + " failed", Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(appCtx, "Failed to save images", Toast.LENGTH_LONG).show();
                    }
                });
            });
        });
    }

    private void refreshStats() {
        int count = list.size();
        long totalBytes = 0L;
        for (Uri uri : list) {
            totalBytes += File_Size.getFileSize(requireContext(), uri);
        }

        boolean isEmpty = list.isEmpty();
        emptyImage.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        if (cbSelectAllConvert != null) {
            cbSelectAllConvert.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        }
        downloadAll.setEnabled(!isEmpty);
        shareAll.setEnabled(!isEmpty);
        deleteAll.setEnabled(!isEmpty);
        shareAll.setAlpha(isEmpty ? 0.45f : 1f);
        deleteAll.setAlpha(isEmpty ? 0.45f : 1f);
        updateSelectionActionLabels();

        int ctaTint = ContextCompat.getColor(
                requireContext(),
                isEmpty ? R.color.media_tool_cta_disabled_text : R.color.white
        );
        downloadAllLabel.setTextColor(ctaTint);
        ImageViewCompat.setImageTintList(
                downloadAllIcon,
                android.content.res.ColorStateList.valueOf(ctaTint)
        );

        nImages.setText(String.format(
                Locale.getDefault(),
                count == 1 ? "%d image converted" : "%d images converted",
                count
        ));
        outStatCount.setText(String.valueOf(count));
        outStatSize.setText(Byte_MB.convertByte(totalBytes));
    }

    private void updateSelectionActionLabels() {
        if (downloadAllLabel == null) return;
        if (adapter != null && adapter.getSelectedCount() > 0) {
            downloadAllLabel.setText(String.format(
                    Locale.getDefault(),
                    "Download (%d)",
                    adapter.getSelectedCount()
            ));
        } else {
            downloadAllLabel.setText("Download all");
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        ArrayList<String> remaining = new ArrayList<>(list.size());
        for (Uri uri : list) {
            if (uri != null) remaining.add(uri.toString());
        }
        outState.putStringArrayList("remaining_images", remaining);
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
