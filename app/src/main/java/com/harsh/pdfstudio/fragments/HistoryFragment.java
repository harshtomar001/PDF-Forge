package com.harsh.pdfstudio.fragments;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.HistoryAdapter;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class HistoryFragment extends Fragment {

    private static final String FILTER_ALL = "All";
    private static final String FILTER_MERGED = "Merged";
    private static final String FILTER_COMPRESSED = "Compressed";
    private static final String FILTER_IMAGES = "Images to PDF";
    private static final String FILTER_OCR = "OCR";
    private static final String FILTER_EDITED = "Edited";
    private static final String FILTER_SPLIT = "Split";
    private static final String FILTER_CONVERTED = "Converted";

    private static final int SORT_NEWEST = 0;
    private static final int SORT_LARGEST = 1;
    private static final int SORT_NAME_AZ = 2;

    private View noRecentFilesImg;
    private LinearLayout recentLayout;
    private TextView historyCountText;
    private TextView historyTotalFiles;
    private TextView historyStorageUsed;
    private TextView historySortLabel;
    private TextView historyEmptyTitle;
    private TextView historyEmptySubtitle;
    private View historySearchContainer;
    private EditText historySearchInput;
    private ImageButton btnClearHistorySearch;

    private final List<TextView> filterChips = new ArrayList<>();
    private String currentFilter = FILTER_ALL;
    private String currentSearchQuery = "";
    private int currentSortMode = SORT_NEWEST;

    private ArrayList<RecentFileItem> allHistoryItems = new ArrayList<>();
    private ArrayList<RecentFileItem> list;
    private HistoryAdapter adapter;

    private HistoryRepository historyRepository;

    public HistoryFragment() {
        super(R.layout.history_page);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle bundle) {
        super.onViewCreated(view, bundle);

        historyRepository =
                HistoryRepository.getInstance(requireContext());

        noRecentFilesImg =
                view.findViewById(R.id.no_recentFileImg);

        recentLayout =
                view.findViewById(R.id.history_layout);

        historyCountText =
                view.findViewById(R.id.historyCountText);
        historyTotalFiles =
                view.findViewById(R.id.historyTotalFiles);
        historyStorageUsed =
                view.findViewById(R.id.historyStorageUsed);
        historySortLabel =
                view.findViewById(R.id.historySortLabel);
        historyEmptyTitle =
                view.findViewById(R.id.historyEmptyTitle);
        historyEmptySubtitle =
                view.findViewById(R.id.historyEmptySubtitle);
        historySearchContainer =
                view.findViewById(R.id.historySearchContainer);
        historySearchInput =
                view.findViewById(R.id.historySearchInput);
        btnClearHistorySearch =
                view.findViewById(R.id.btnClearHistorySearch);

        RecyclerView recyclerView =
                view.findViewById(R.id.recycler_view_recent_files);

        list = new ArrayList<>();

        adapter = new HistoryAdapter(list, requireContext());

        recyclerView.setLayoutManager(
                new LinearLayoutManager(requireContext())
        );

        recyclerView.setAdapter(adapter);

        adapter.setOnRemoveFile(this::isListEmpty);

        View historyMenu = view.findViewById(R.id.historyMenu);

        if (historyMenu != null) {
            historyMenu.setOnClickListener(this::showHistoryMenu);
        }

        setupSearchControls(view);
        setupSortControls(view);
        setupFilterChips(view);

        MaterialToolbar toolbar =
                view.findViewById(R.id.toolbar_home_page);

        if (toolbar != null) {
            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (v, insets) -> {

                Insets systemBars =
                        insets.getInsets(WindowInsetsCompat.Type.statusBars());

                v.setPadding(
                        v.getPaddingLeft(),
                        (int) (systemBars.top),
                        v.getPaddingRight(),
                        v.getPaddingBottom()
                );

                return insets;
            });
        }

        updateEmptyState(list);

        refreshHistory();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshHistory();
    }

    private void refreshHistory() {

        if (historyRepository == null || adapter == null) {
            return;
        }

        historyRepository.getRecentFiles(
                new HistoryRepository.ResultCallback<ArrayList<RecentFileItem>>() {

                    @Override
                    public void onSuccess(ArrayList<RecentFileItem> updated) {

                        if (!isAdded() || getView() == null || adapter == null) {
                            return;
                        }

                        if (updated == null) {
                            updated = new ArrayList<>();
                        }

                        if (areHistoryListsEqual(allHistoryItems, updated)) {
                            return;
                        }

                        allHistoryItems = new ArrayList<>(updated);
                        updateSummaryStats(allHistoryItems);
                        applyFiltersAndSort();
                    }

                    @Override
                    public void onError(Exception exception) {

                        if (!isAdded() || getView() == null) {
                            return;
                        }

                        Toast.makeText(
                                requireContext(),
                                "Unable to load PDF history.",
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                }
        );
    }

    private static boolean areHistoryListsEqual(
            ArrayList<RecentFileItem> current,
            ArrayList<RecentFileItem> updated
    ) {

        if (current == updated) {
            return true;
        }

        if (current == null || updated == null ||
                current.size() != updated.size()) {
            return false;
        }

        for (int i = 0; i < current.size(); i++) {

            RecentFileItem a = current.get(i);
            RecentFileItem b = updated.get(i);

            if (a.getId() != b.getId()) {
                return false;
            }

            if (!HistoryAdapter.buildCacheKey(a)
                    .equals(HistoryAdapter.buildCacheKey(b))) {
                return false;
            }
        }

        return true;
    }

    private void showHistoryMenu(View anchor) {

        PopupMenu popupMenu =
                new PopupMenu(requireContext(), anchor, android.view.Gravity.END, 0, R.style.PopupMenuStyle);

        popupMenu.getMenu().add(0, 1, 0, "Refresh");
        popupMenu.getMenu().add(0, 2, 1, "Clear all history");

        popupMenu.setOnMenuItemClickListener(item -> {

            if (item.getItemId() == 1) {
                refreshHistory();
                return true;
            }

            if (item.getItemId() == 2) {

                if (list == null || list.isEmpty()) {
                    return true;
                }

                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Clear PDF history?")
                        .setMessage(
                                "This removes all entries from recent history without deleting your downloaded files."
                        )
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Clear all", (dialog, which) -> {

                            historyRepository.clearHistory(
                                    new HistoryRepository.ResultCallback<Integer>() {

                                        @Override
                                        public void onSuccess(Integer deletedCount) {

                                            if (!isAdded() ||
                                                    getView() == null ||
                                                    adapter == null) {
                                                return;
                                            }

                                            allHistoryItems.clear();
                                            list.clear();

                                            HistoryAdapter.clearCache();

                                            adapter.updateList(list);
                                            updateSummaryStats(allHistoryItems);
                                            updateEmptyState(list);

                                            Toast.makeText(
                                                    requireContext(),
                                                    "History cleared.",
                                                    Toast.LENGTH_SHORT
                                            ).show();
                                        }

                                        @Override
                                        public void onError(Exception exception) {

                                            if (!isAdded() ||
                                                    getView() == null) {
                                                return;
                                            }

                                            Toast.makeText(
                                                    requireContext(),
                                                    "Unable to clear history.",
                                                    Toast.LENGTH_SHORT
                                            ).show();
                                        }
                                    }
                            );
                        })
                        .show();

                return true;
            }

            return false;
        });

        popupMenu.show();
    }

    public void isListEmpty() {
        if (list == null || getView() == null) {
            return;
        }
        refreshHistory();
        updateEmptyState(list);
    }

    private void setupSearchControls(View root) {
        View btnSearch = root.findViewById(R.id.btnHistorySearch);
        if (btnSearch != null && historySearchContainer != null) {
            btnSearch.setOnClickListener(v -> {
                if (historySearchContainer.getVisibility() == View.VISIBLE) {
                    historySearchContainer.setVisibility(View.GONE);
                    if (historySearchInput != null) {
                        historySearchInput.setText("");
                        hideKeyboard(historySearchInput);
                    }
                } else {
                    historySearchContainer.setVisibility(View.VISIBLE);
                    if (historySearchInput != null) {
                        historySearchInput.requestFocus();
                        showKeyboard(historySearchInput);
                    }
                }
            });
        }

        if (btnClearHistorySearch != null && historySearchInput != null) {
            btnClearHistorySearch.setOnClickListener(v -> historySearchInput.setText(""));
        }

        if (historySearchInput != null) {
            historySearchInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    currentSearchQuery = s != null ? s.toString().trim() : "";
                    if (btnClearHistorySearch != null) {
                        btnClearHistorySearch.setVisibility(
                                currentSearchQuery.isEmpty() ? View.GONE : View.VISIBLE
                        );
                    }
                    applyFiltersAndSort();
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }
    }

    private void setupSortControls(View root) {
        View sortBtn = root.findViewById(R.id.historySortBtn);
        if (sortBtn == null) {
            return;
        }
        sortBtn.setOnClickListener(anchor -> {
            PopupMenu popup = new PopupMenu(
                    requireContext(),
                    anchor,
                    android.view.Gravity.END,
                    0,
                    R.style.PopupMenuStyle
            );
            popup.getMenu().add(0, SORT_NEWEST, 0, "Newest First");
            popup.getMenu().add(0, SORT_LARGEST, 1, "Largest Size");
            popup.getMenu().add(0, SORT_NAME_AZ, 2, "Name A–Z");
            popup.setOnMenuItemClickListener(item -> {
                currentSortMode = item.getItemId();
                if (historySortLabel != null) {
                    historySortLabel.setText(item.getTitle());
                }
                applyFiltersAndSort();
                return true;
            });
            popup.show();
        });
    }

    private void setupFilterChips(View root) {
        filterChips.clear();
        bindChip(root.findViewById(R.id.chipAll), FILTER_ALL);
        bindChip(root.findViewById(R.id.chipMerged), FILTER_MERGED);
        bindChip(root.findViewById(R.id.chipCompressed), FILTER_COMPRESSED);
        bindChip(root.findViewById(R.id.chipImagesToPdf), FILTER_IMAGES);
        bindChip(root.findViewById(R.id.chipOcr), FILTER_OCR);
        bindChip(root.findViewById(R.id.chipEdited), FILTER_EDITED);
        bindChip(root.findViewById(R.id.chipSplit), FILTER_SPLIT);
        bindChip(root.findViewById(R.id.chipConverted), FILTER_CONVERTED);
        refreshChipSelectionUi();
    }

    private void bindChip(TextView chip, String filterKey) {
        if (chip == null) {
            return;
        }
        chip.setTag(filterKey);
        filterChips.add(chip);
        chip.setOnClickListener(v -> {
            currentFilter = filterKey;
            refreshChipSelectionUi();
            applyFiltersAndSort();
        });
    }

    private void refreshChipSelectionUi() {
        if (!isAdded()) {
            return;
        }
        int selectedText = ContextCompat.getColor(requireContext(), R.color.color_on_primary_button);
        int unselectedText = ContextCompat.getColor(requireContext(), R.color.color_text_secondary);
        for (TextView chip : filterChips) {
            boolean selected = currentFilter.equals(chip.getTag());
            chip.setBackgroundResource(
                    selected ? R.drawable.history_chip_selected_bg : R.drawable.history_chip_unselected_bg
            );
            chip.setTextColor(selected ? selectedText : unselectedText);
        }
    }

    private void applyFiltersAndSort() {
        if (adapter == null) {
            return;
        }
        ArrayList<RecentFileItem> filtered = new ArrayList<>();
        String queryLower = currentSearchQuery.toLowerCase(Locale.US);

        for (RecentFileItem item : allHistoryItems) {
            String name = item.getPdfName() != null ? item.getPdfName() : "";
            String lowerName = name.toLowerCase(Locale.US);
            if (!queryLower.isEmpty() && !lowerName.contains(queryLower)) {
                continue;
            }
            String sourceLabel = com.harsh.pdfstudio.utils.HistorySourceStore.resolveSourceLabel(
                    requireContext(), item.getPdfUri(), item.getPdfName());
            if (!matchesFilter(lowerName, sourceLabel.toLowerCase(Locale.US), currentFilter)) {
                continue;
            }
            filtered.add(item);
        }

        if (currentSortMode == SORT_LARGEST) {
            Collections.sort(filtered, (a, b) -> Long.compare(parseSizeBytes(b.getPdfSize()), parseSizeBytes(a.getPdfSize())));
        } else if (currentSortMode == SORT_NAME_AZ) {
            Collections.sort(filtered, Comparator.comparing(
                    item -> item.getPdfName() != null ? item.getPdfName().toLowerCase(Locale.US) : ""
            ));
        }

        list = filtered;
        adapter.updateList(list);
        updateEmptyState(list);
    }

    private static boolean matchesFilter(String lowerName, String lowerSource, String filter) {
        if (FILTER_ALL.equals(filter)) {
            return true;
        }
        if (FILTER_MERGED.equals(filter)) {
            return lowerSource.contains("merge") || lowerName.contains("merge") || lowerName.contains("mrg_");
        }
        if (FILTER_COMPRESSED.equals(filter)) {
            return lowerSource.contains("compress") || lowerName.contains("compress") || lowerName.contains("cmp_");
        }
        if (FILTER_IMAGES.equals(filter)) {
            return lowerSource.contains("image") || lowerName.contains("img") || lowerName.contains("image")
                    || lowerName.contains("scan") || lowerName.contains("receipt");
        }
        if (FILTER_OCR.equals(filter)) {
            return lowerSource.contains("ocr") || lowerName.contains("ocr");
        }
        if (FILTER_EDITED.equals(filter)) {
            return lowerSource.contains("edit") || lowerSource.contains("watermark")
                    || lowerSource.contains("number") || lowerSource.contains("lock")
                    || lowerName.contains("edit") || lowerName.contains("sign")
                    || lowerName.contains("watermark");
        }
        if (FILTER_SPLIT.equals(filter)) {
            return lowerSource.contains("split") || lowerName.contains("split") || lowerName.contains("splt_");
        }
        if (FILTER_CONVERTED.equals(filter)) {
            return lowerSource.contains("rotate") || lowerSource.contains("reverse")
                    || lowerSource.contains("doc to pdf") || lowerSource.contains("ppt to pdf")
                    || lowerName.contains("rotate") || lowerName.contains("reverse")
                    || lowerName.contains("convert") || lowerName.contains("docx")
                    || lowerName.contains("pptx");
        }
        return true;
    }

    private void updateSummaryStats(List<RecentFileItem> items) {
        int count = items != null ? items.size() : 0;
        if (historyTotalFiles != null) {
            historyTotalFiles.setText(String.valueOf(count));
        }
        if (historyCountText != null) {
            historyCountText.setText(count == 0
                    ? "Your recent files & operations"
                    : (count == 1 ? "1 recent file" : count + " recent files"));
        }
        if (historyStorageUsed != null) {
            long totalBytes = 0L;
            if (items != null) {
                for (RecentFileItem item : items) {
                    totalBytes += parseSizeBytes(item.getPdfSize());
                }
            }
            double mb = totalBytes / (1024.0 * 1024.0);
            if (totalBytes == 0L) {
                historyStorageUsed.setText("0 MB");
            } else if (mb < 0.1) {
                historyStorageUsed.setText(String.format(Locale.US, "%.0f KB", totalBytes / 1024.0));
            } else {
                historyStorageUsed.setText(String.format(Locale.US, "%.1f MB", mb));
            }
        }
    }

    private static long parseSizeBytes(String sizeStr) {
        if (sizeStr == null || sizeStr.trim().isEmpty()) {
            return 0L;
        }
        String clean = sizeStr.trim().toUpperCase(Locale.US);
        try {
            String numeric = clean.replaceAll("[^0-9.]", "");
            if (numeric.isEmpty()) {
                return 0L;
            }
            double val = Double.parseDouble(numeric);
            if (clean.contains("GB")) {
                return (long) (val * 1024.0 * 1024.0 * 1024.0);
            }
            if (clean.contains("MB")) {
                return (long) (val * 1024.0 * 1024.0);
            }
            if (clean.contains("KB")) {
                return (long) (val * 1024.0);
            }
            return (long) val;
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private void showKeyboard(View target) {
        if (!isAdded()) return;
        InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void hideKeyboard(View target) {
        if (!isAdded()) return;
        InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(target.getWindowToken(), 0);
        }
    }

    private void updateEmptyState(ArrayList<RecentFileItem> files) {

        if (noRecentFilesImg == null || recentLayout == null ||
                files == null) {
            return;
        }

        if (files.isEmpty()) {

            noRecentFilesImg.setVisibility(View.VISIBLE);
            recentLayout.setVisibility(View.GONE);
            boolean hasActiveFilter = !allHistoryItems.isEmpty();
            if (historyEmptyTitle != null) {
                historyEmptyTitle.setText(hasActiveFilter ? "No Matching PDFs" : "No Recent Files");
            }
            if (historyEmptySubtitle != null) {
                historyEmptySubtitle.setText(hasActiveFilter
                        ? "Try clearing your search or selecting a different filter."
                        : "PDFs you create, edit, merge, or convert will appear here.");
            }

        } else {

            noRecentFilesImg.setVisibility(View.GONE);
            recentLayout.setVisibility(View.VISIBLE);
        }
    }

}