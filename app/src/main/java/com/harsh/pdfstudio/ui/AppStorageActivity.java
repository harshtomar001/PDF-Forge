package com.harsh.pdfstudio.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.storage.AppStorageManager;
import com.harsh.pdfstudio.databinding.FragmentAppStorageBinding;
import com.harsh.pdfstudio.storage.ClearStorageDialogHelper;
import com.harsh.pdfstudio.storage.StorageDonutView;

import java.util.ArrayList;
import java.util.List;


public class AppStorageActivity extends FontBaseActivity {

    private FragmentAppStorageBinding binding;
    private AppStorageManager storageManager;

    /** Convenience launcher, mirroring the old Fragment's newInstance() factory. */
    public static Intent newIntent(Context context) {

        return new Intent(context, AppStorageActivity.class);

    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = FragmentAppStorageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        com.harsh.pdfstudio.utils.WindowInsetsHelper.applyEdgeToEdge(
                binding.rootAppStorage,
                binding.toolbarAppStorage,
                binding.bottomActionArea
        );
        int storageBlue = androidx.core.content.ContextCompat.getColor(this, R.color.storage_blue_500);
        binding.tvTotalStorage.setTextColor(storageBlue);
        binding.tvPdfPercentage.setTextColor(storageBlue);
        androidx.core.widget.ImageViewCompat.setImageTintList(
                binding.ivStorageIcon,
                android.content.res.ColorStateList.valueOf(storageBlue)
        );
        binding.btnClearAppStorage.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                        androidx.core.content.ContextCompat.getColor(this, R.color.media_tool_blue)
                )
        );

        storageManager = new AppStorageManager(this);

        binding.toolbarAppStorage.setNavigationOnClickListener(v ->
                getOnBackPressedDispatcher().onBackPressed());

        binding.toolbarAppStorage.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.actionOverflow) {
                android.view.View anchor = binding.toolbarAppStorage.findViewById(R.id.actionOverflow);
                android.widget.PopupMenu popup = new android.widget.PopupMenu(
                        this,
                        anchor != null ? anchor : binding.toolbarAppStorage,
                        android.view.Gravity.END,
                        0,
                        R.style.PopupMenuStyle
                );
                popup.getMenu().add(0, 1, 0, "Refresh storage");
                popup.getMenu().add(0, 2, 1, binding.btnClearAppStorage.getText());
                popup.setOnMenuItemClickListener(m -> {
                    if (m.getItemId() == 1) {
                        refreshStorageUsage(false);
                        return true;
                    } else if (m.getItemId() == 2) {
                        showClearStorageDialog();
                        return true;
                    }
                    return false;
                });
                popup.show();
                return true;
            }
            return false;
        });

        binding.btnClearAppStorage.setOnClickListener(v -> showClearStorageDialog());

        refreshStorageUsage(true);
    }


    @Override
    protected void onResume() {
        super.onResume();
        if (binding != null && storageManager != null) {
            refreshStorageUsage(false);
        }
    }

    private void refreshStorageUsage(boolean runCleanupFirst) {

        com.harsh.pdfstudio.managers.SettingsManager settingsManager =
                new com.harsh.pdfstudio.managers.SettingsManager(this);
        updateAutoCleanupBanner(settingsManager);
        if (runCleanupFirst && settingsManager.isAutomaticCleanupEnabled()) {
            storageManager.runAutomaticCleanup(
                    settingsManager.getCleanupDurationMillis(),
                    deletedCount -> {
                        if (isFinishing() || isDestroyed() || binding == null) return;
                        storageManager.calculateBreakdown(breakdown -> {
                            if (isFinishing() || isDestroyed() || binding == null) return;
                            bindBreakdown(breakdown);
                        });
                    }
            );
        } else {
            storageManager.calculateBreakdown(breakdown -> {
                if (isFinishing() || isDestroyed() || binding == null) return;
                bindBreakdown(breakdown);
            });
        }
    }

    private void bindBreakdown(AppStorageManager.StorageBreakdown breakdown) {
        Context ctx = this;

        String totalLabel = storageManager.formatBytes(breakdown.getTotalBytes());
        String pdfLabel = storageManager.formatBytes(breakdown.pdfBytes);
        String cacheLabel = storageManager.formatBytes(breakdown.cacheBytes);
        String otherLabel = storageManager.formatBytes(breakdown.otherBytes);

        float pdfPct = breakdown.percentageOf(breakdown.pdfBytes);
        float cachePct = breakdown.percentageOf(breakdown.cacheBytes);
        float otherPct = breakdown.percentageOf(breakdown.otherBytes);

        // Storage used card
        binding.tvStorageAmount.setText(totalLabel);

        // Breakdown rows
        binding.tvPdfStorage.setText(pdfLabel);
        binding.tvPdfPercentage.setText(storageManager.formatPercentage(pdfPct));

        binding.tvCacheStorage.setText(cacheLabel);
        binding.tvCachePercentage.setText(storageManager.formatPercentage(cachePct));

        binding.tvOtherStorage.setText(otherLabel);
        binding.tvOtherPercentage.setText(storageManager.formatPercentage(otherPct));

        binding.tvTotalStorage.setText(totalLabel);

        // Donut chart segments
        List<StorageDonutView.Segment> segments = new ArrayList<>();
        segments.add(new StorageDonutView.Segment(
                pdfPct, ContextCompat.getColor(ctx, R.color.blue_checkBox)));
        segments.add(new StorageDonutView.Segment(
                cachePct, ContextCompat.getColor(ctx, R.color.storage_green_500)));
        segments.add(new StorageDonutView.Segment(
                otherPct, ContextCompat.getColor(ctx, R.color.storage_orange_500)));

        binding.progressStorage.setSegments(segments);
    }

    private void updateAutoCleanupBanner(com.harsh.pdfstudio.managers.SettingsManager settings) {
        if (binding == null) return;
        if (settings.isAutomaticCleanupEnabled()) {
            String durationLabel;
            switch (settings.getCleanupDuration()) {
                case MIN_30:
                    durationLabel = getString(R.string.cleanup_30_minutes);
                    break;
                case HOUR_1:
                    durationLabel = getString(R.string.cleanup_1_hour);
                    break;
                case HOUR_6:
                    durationLabel = getString(R.string.cleanup_6_hours);
                    break;
                case HOUR_24:
                    durationLabel = getString(R.string.cleanup_24_hours);
                    break;
                case HOUR_2:
                default:
                    durationLabel = getString(R.string.cleanup_2_hours);
                    break;
            }
            binding.chipAutoCleanupStatus.setText(R.string.storage_auto_cleanup_status_active);
            binding.tvAutoCleanupDescription.setText(
                    "Unsaved generated files older than " + durationLabel + " are automatically removed."
            );
        } else {
            binding.chipAutoCleanupStatus.setText("Paused");
            binding.tvAutoCleanupDescription.setText(
                    "Automatic cleanup is turned off in Settings."
            );
        }
    }

    private void showClearStorageDialog() {
        if (storageManager == null) return;

        storageManager.calculateBreakdown(breakdown -> {
            if (isFinishing() || isDestroyed() || binding == null) return;

            ClearStorageDialogHelper.show(
                    this,
                    storageManager,
                    breakdown,
                    (clearGeneratedPdfs, clearCache, clearOther) -> {

                        storageManager.clearSelectedStorage(
                                clearGeneratedPdfs,
                                clearCache,
                                clearOther,
                                success -> {
                                    if (isFinishing() || isDestroyed() || binding == null) return;

                                    if (success) {
                                        refreshStorageUsage(false);
                                    } else {
                                        Toast.makeText(
                                                this,
                                                "Failed to clear some storage",
                                                Toast.LENGTH_SHORT
                                        ).show();
                                    }
                                }
                        );
                    }
            );
        });
    }



    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (storageManager != null) {
            storageManager.shutdown();
        }
        binding = null;
    }
}
