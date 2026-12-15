package com.harsh.pdfstudio.fragments;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.HistoryAdapter;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;

import java.util.ArrayList;

public class HistoryFragment extends Fragment {

    private View noRecentFilesImg;
    private LinearLayout recentLayout;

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

        MaterialToolbar toolbar =
                view.findViewById(R.id.toolbar_home_page);

        if (toolbar != null) {
            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (v, insets) -> {

                Insets systemBars =
                        insets.getInsets(WindowInsetsCompat.Type.statusBars());

                v.setPadding(
                        v.getPaddingLeft(),
                        (int) (systemBars.top / 2f),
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

                        if (areHistoryListsEqual(list, updated)) {
                            return;
                        }

                        list = updated;

                        adapter.updateList(list);

                        updateEmptyState(list);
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
                new PopupMenu(requireContext(), anchor);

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

                                            list.clear();

                                            HistoryAdapter.clearCache();

                                            adapter.updateList(list);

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

        updateEmptyState(list);
    }

    private void updateEmptyState(ArrayList<RecentFileItem> files) {

        if (noRecentFilesImg == null || recentLayout == null ||
                files == null) {
            return;
        }

        if (files.isEmpty()) {

            noRecentFilesImg.setVisibility(View.VISIBLE);
            recentLayout.setVisibility(View.GONE);

        } else {

            noRecentFilesImg.setVisibility(View.GONE);
            recentLayout.setVisibility(View.VISIBLE);
        }
    }

}