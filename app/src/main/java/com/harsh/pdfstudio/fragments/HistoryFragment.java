package com.harsh.pdfstudio.fragments;

import static android.content.Context.MODE_PRIVATE;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.HistoryAdapter;
import com.harsh.pdfstudio.model.RecentFileItem;
import java.lang.reflect.Type;
import java.util.ArrayList;

public class HistoryFragment extends Fragment {

    View noRecentFilesImg;
    LinearLayout recentLayout;
    ArrayList<RecentFileItem> list;
    private HistoryAdapter adapter;


    public HistoryFragment(){
        super(R.layout.history_page);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle bundle) {

        super.onViewCreated(view, bundle);



        noRecentFilesImg =
                view.findViewById(R.id.no_recentFileImg);

        recentLayout =
                view.findViewById(R.id.history_layout);

        RecyclerView recyclerView =
                view.findViewById(R.id.recycler_view_recent_files);

        // IMPORTANT: no new local variable
        list = getRecentFiles(requireContext());

        adapter = new HistoryAdapter(list, requireContext());

        recyclerView.setLayoutManager(
                new LinearLayoutManager(requireContext())
        );

        recyclerView.setAdapter(adapter);

        adapter.setOnRemoveFile(() -> {
            isListEmpty();
        });

        View historyMenu = view.findViewById(R.id.historyMenu);
        if (historyMenu != null) {
            historyMenu.setOnClickListener(this::showHistoryMenu);
        }

        MaterialToolbar toolbar = view.findViewById(R.id.toolbar_home_page);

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


    }

    private ArrayList<RecentFileItem> getRecentFiles(Context context) {

        SharedPreferences prefs =
                context.getSharedPreferences(
                        "files",
                        MODE_PRIVATE
                );

        Gson gson = new Gson();

        String json =
                prefs.getString("recent_files", null);

        Type type =
                new TypeToken<ArrayList<RecentFileItem>>() {}.getType();

        if (json != null && !json.isEmpty()) {

            ArrayList<RecentFileItem> files =
                    gson.fromJson(json, type);

            if (files == null) {
                files = new ArrayList<>();
            }

            updateEmptyState(files);

            return files;
        }

        ArrayList<RecentFileItem> emptyList =
                new ArrayList<>();

        updateEmptyState(emptyList);

        return emptyList;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshHistory();
    }

    private void refreshHistory() {
        if (getContext() == null || adapter == null) return;
        ArrayList<RecentFileItem> updated = getRecentFiles(requireContext());
        if (areHistoryListsEqual(list, updated)) {
            return;
        }
        list = updated;
        adapter.updateList(list);
    }

    private static boolean areHistoryListsEqual(ArrayList<RecentFileItem> current, ArrayList<RecentFileItem> updated) {
        if (current == updated) return true;
        if (current == null || updated == null || current.size() != updated.size()) return false;
        for (int i = 0; i < current.size(); i++) {
            RecentFileItem a = current.get(i);
            RecentFileItem b = updated.get(i);
            if (!HistoryAdapter.buildCacheKey(a).equals(HistoryAdapter.buildCacheKey(b))) {
                return false;
            }
        }
        return true;
    }

    private void showHistoryMenu(View anchor) {
        PopupMenu popupMenu = new PopupMenu(requireContext(), anchor);
        popupMenu.getMenu().add(0, 1, 0, "Refresh");
        popupMenu.getMenu().add(0, 2, 1, "Clear all history");
        popupMenu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                refreshHistory();
                return true;
            } else if (item.getItemId() == 2) {
                if (list == null || list.isEmpty()) return true;
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Clear PDF history?")
                        .setMessage("This removes all entries from recent history without deleting your downloaded files.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Clear all", (dialog, which) -> {
                            requireContext().getSharedPreferences("files", MODE_PRIVATE)
                                    .edit()
                                    .remove("recent_files")
                                    .apply();
                            if (list != null) list.clear();
                            HistoryAdapter.clearCache();
                            if (adapter != null) adapter.notifyDataSetChanged();
                            isListEmpty();
                        })
                        .show();
                return true;
            }
            return false;
        });
        popupMenu.show();
    }

    public void isListEmpty() {

        if (list == null) {
            return;
        }

        updateEmptyState(list);
    }

    private void updateEmptyState(ArrayList<RecentFileItem> files) {

        if (files.isEmpty()) {

            noRecentFilesImg.setVisibility(View.VISIBLE);
            recentLayout.setVisibility(View.GONE);

        } else {

            noRecentFilesImg.setVisibility(View.GONE);
            recentLayout.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (adapter != null) {
            adapter.shutdown();
        }
    }

}
