package com.harsh.pdfstudio.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.HistoryAdapter;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;

import java.util.ArrayList;

public class History extends FontBaseActivity {

    private View noRecentFilesImg;
    private LinearLayout recentLayout;

    private ArrayList<RecentFileItem> list;
    private HistoryAdapter adapter;

    private HistoryRepository historyRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.history_page);

        historyRepository =
                HistoryRepository.getInstance(getApplicationContext());

        MaterialToolbar toolbar1 =
                findViewById(R.id.toolbar_home_page);

        toolbar1.setNavigationIcon(R.drawable.ic_arrow_back);
        toolbar1.setNavigationIconTint(
                androidx.core.content.ContextCompat.getColor(
                        this,
                        R.color.history_toolbar_icon
                )
        );

        toolbar1.setNavigationOnClickListener(v -> finish());

        noRecentFilesImg =
                findViewById(R.id.no_recentFileImg);

        recentLayout =
                findViewById(R.id.history_layout);

        RecyclerView recyclerView =
                findViewById(R.id.recycler_view_recent_files);

        list = new ArrayList<>();

        adapter = new HistoryAdapter(list, this);

        recyclerView.setLayoutManager(
                new LinearLayoutManager(this)
        );

        recyclerView.setAdapter(adapter);

        adapter.setOnRemoveFile(this::isListEmpty);

        View historyMenu = findViewById(R.id.historyMenu);

        if (historyMenu != null) {
            historyMenu.setOnClickListener(this::showHistoryMenu);
        }

        updateEmptyState(list);

        refreshHistory();
    }

    @Override
    protected void onResume() {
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

                        if (isFinishing() || isDestroyed() || adapter == null) {
                            return;
                        }

                        if (updated == null) {
                            updated = new ArrayList<>();
                        }

                        list = updated;

                        adapter.updateList(list);

                        updateEmptyState(list);
                    }

                    @Override
                    public void onError(Exception exception) {

                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        Toast.makeText(
                                History.this,
                                "Unable to load PDF history.",
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                }
        );
    }

    private void showHistoryMenu(View anchor) {

        PopupMenu popupMenu =
                new PopupMenu(this, anchor, android.view.Gravity.END, 0, R.style.PopupMenuStyle);

        popupMenu.getMenu().add(0, 1, 0, "Clear all history");

        popupMenu.setOnMenuItemClickListener(item -> {

            if (item.getItemId() == 1) {

                if (list == null || list.isEmpty()) {
                    return true;
                }

                historyRepository.clearHistory(
                        new HistoryRepository.ResultCallback<Integer>() {

                            @Override
                            public void onSuccess(Integer deletedCount) {

                                if (isFinishing() || isDestroyed() ||
                                        adapter == null) {
                                    return;
                                }

                                list.clear();

                                HistoryAdapter.clearCache();

                                adapter.updateList(list);

                                updateEmptyState(list);

                                Toast.makeText(
                                        History.this,
                                        "History cleared.",
                                        Toast.LENGTH_SHORT
                                ).show();
                            }

                            @Override
                            public void onError(Exception exception) {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                Toast.makeText(
                                        History.this,
                                        "Unable to clear history.",
                                        Toast.LENGTH_SHORT
                                ).show();
                            }
                        }
                );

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

    @Override
    protected void onDestroy() {

        if (adapter != null) {
            adapter.shutdown();
            adapter = null;
        }

        noRecentFilesImg = null;
        recentLayout = null;
        list = null;

        super.onDestroy();
    }
}