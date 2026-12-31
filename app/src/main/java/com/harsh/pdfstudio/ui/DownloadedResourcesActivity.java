package com.harsh.pdfstudio.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.ocr.CompanionDistributionConfig;
import com.harsh.pdfstudio.ocr.CompanionHandshakeClient;
import com.harsh.pdfstudio.ocr.CompanionPaddleOcrProvider;
import com.harsh.pdfstudio.ocr.OcrEngineProvider;
import com.harsh.pdfstudio.ocr.OcrEngineProviders;
import com.harsh.pdfstudio.ocr.PaddleOcrBundleState;
import com.harsh.pdfstudio.ocr.PaddleOcrModelRepository;
import com.harsh.pdfstudio.ocr.PlayFeaturePaddleOcrInstaller;
import com.harsh.pdfstudio.ocr.PlayFeaturePaddleOcrProvider;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;
import com.harsh.pdfstudio.utils.Byte_MB;

import java.io.File;
import java.util.Arrays;

/**
 * Displays external resources downloaded on demand after installation:
 * - Downloaded fonts in {@code filesDir/fonts/}
 * - Unified PaddleOCR module card (Play Feature ONNX Runtime + downloaded OCR models)
 */
public class DownloadedResourcesActivity extends FontBaseActivity {

    private TextView tvTotalSize;
    private TextView tvItemCount;
    private TextView tvEmpty;
    private LinearLayout itemsContainer;
    private MaterialButton btnDeleteAll;
    private PaddleOcrModelRepository modelRepository;
    @Nullable
    private PlayFeaturePaddleOcrInstaller featureInstaller;
    @Nullable
    private PlayFeaturePaddleOcrProvider playBundleProvider;
    private volatile boolean bundleDownloading = false;
    private volatile int bundleProgressPct = 0;
    private volatile boolean bundleRemoving = false;

    public static Intent newIntent(Context context) {
        return new Intent(context, DownloadedResourcesActivity.class);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_downloaded_resources);

        modelRepository = new PaddleOcrModelRepository(this);
        featureInstaller = new PlayFeaturePaddleOcrInstaller(this);
        OcrEngineProvider provider = OcrEngineProviders.getDefault();
        playBundleProvider = provider instanceof PlayFeaturePaddleOcrProvider
                ? (PlayFeaturePaddleOcrProvider) provider
                : new PlayFeaturePaddleOcrProvider();

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        View toolbar = findViewById(R.id.res_toolbar);
        View bottomBar = findViewById(R.id.res_bottom_bar);
        final int baseBottomPad = bottomBar != null ? bottomBar.getPaddingBottom() : 0;
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (toolbar != null) {
                toolbar.setPadding(toolbar.getPaddingLeft(), sys.top / 2, toolbar.getPaddingRight(), toolbar.getPaddingBottom());
            }
            if (bottomBar != null) {
                bottomBar.setPadding(bottomBar.getPaddingLeft(), bottomBar.getPaddingTop(),
                        bottomBar.getPaddingRight(), baseBottomPad + sys.bottom);
            }
            return insets;
        });

        findViewById(R.id.res_btn_back).setOnClickListener(v -> finish());
        tvTotalSize = findViewById(R.id.res_tv_total_size);
        tvItemCount = findViewById(R.id.res_tv_item_count);
        tvEmpty = findViewById(R.id.res_tv_empty);
        itemsContainer = findViewById(R.id.res_items_container);
        btnDeleteAll = findViewById(R.id.res_btn_delete_all);

        btnDeleteAll.setOnClickListener(v -> {
            if (bundleDownloading || bundleRemoving || PaddleOcrModelRepository.isAnyDownloadInProgress()) {
                Toast.makeText(this, "Wait for active PaddleOCR operation before deleting", Toast.LENGTH_SHORT).show();
                return;
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Delete All Downloaded Resources?")
                    .setMessage("This will remove all downloaded fonts and the PaddleOCR Bundle (models, dictionaries, and Play Feature runtime).")
                    .setPositiveButton("Delete All", (d, w) -> {
                        File filesDir = getFilesDir();
                        deleteRecursively(new File(filesDir, "fonts"));
                        com.harsh.pdfstudio.managers.FontManager.clearMemoryCache();
                        if (CompanionDistributionConfig.getRoute() == CompanionDistributionConfig.DistributionRoute.PLAY_STORE
                                && playBundleProvider != null) {
                            bundleRemoving = true;
                            refreshList();
                            playBundleProvider.removePaddleOcrBundle(this, new PlayFeaturePaddleOcrProvider.RemovalListener() {
                                @Override
                                public void onResult(@NonNull PaddleOcrBundleState state) {
                                    bundleRemoving = false;
                                    if (isFinishing() || isDestroyed()) return;
                                    Toast.makeText(DownloadedResourcesActivity.this,
                                            state == PaddleOcrBundleState.REMOVAL_PENDING
                                                    ? "Downloaded resources removed; Play Feature removal pending"
                                                    : "Downloaded resources removed",
                                            Toast.LENGTH_LONG).show();
                                    refreshList();
                                }

                                @Override
                                public void onFailed(@NonNull String error) {
                                    bundleRemoving = false;
                                    if (isFinishing() || isDestroyed()) return;
                                    Toast.makeText(DownloadedResourcesActivity.this, error, Toast.LENGTH_LONG).show();
                                    refreshList();
                                }
                            });
                        } else {
                            modelRepository.deleteAllResources();
                            Toast.makeText(this, "Downloaded resources removed", Toast.LENGTH_SHORT).show();
                            refreshList();
                        }
                    })
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show();
        });

        refreshList();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshList();
    }

    private void refreshList() {
        itemsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        File filesDir = getFilesDir();
        long totalBytes = 0L;
        int count = 0;

        // 1. Unified PaddleOCR Bundle Card (Play Feature Runtime + All 5 OCR Resources)
        long modelBytes = modelRepository.getTotalDownloadedBytes();
        boolean featureInstalled = featureInstaller != null && featureInstaller.isFeatureInstalled();
        long featureBytes = featureInstaller != null ? featureInstaller.getInstalledFeatureSizeBytes(this) : 0L;
        long paddleTotalBytes = modelBytes + featureBytes;
        PaddleOcrBundleState bundleState = playBundleProvider != null
                ? playBundleProvider.getBundleState(this)
                : PaddleOcrBundleState.NOT_INSTALLED;
        if (bundleRemoving) {
            bundleState = PaddleOcrBundleState.REMOVING;
        } else if (bundleDownloading) {
            bundleState = PaddleOcrBundleState.DOWNLOADING_RESOURCES;
        }

        boolean showBundleRow = CompanionDistributionConfig.getRoute() == CompanionDistributionConfig.DistributionRoute.PLAY_STORE
                && (bundleState != PaddleOcrBundleState.NOT_INSTALLED || modelBytes > 0L || featureInstalled);
        if (showBundleRow) {
            totalBytes += paddleTotalBytes;
            count++;
            addUnifiedPaddleModuleRow(inflater, bundleState, paddleTotalBytes, featureInstalled, modelBytes);
        }

        // 2. Downloaded Fonts (filesDir/fonts/<family>/...)
        File fontsDir = new File(filesDir, "fonts");
        if (fontsDir.exists() && fontsDir.isDirectory()) {
            File[] entries = fontsDir.listFiles();
            if (entries != null) {
                Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File entry : entries) {
                    long size = computeSize(entry);
                    if (size <= 0L) continue;
                    totalBytes += size;
                    count++;
                    String title = "Font: " + entry.getName().replace('_', ' ');
                    String subtitle = "Downloaded font • " + Byte_MB.convertByte(size);
                    addFileRow(inflater, R.drawable.ocr_ic_txt, title, subtitle, entry);
                }
            }
        }

        // 3. Installed PaddleOCR Companion App (Website route)
        if (CompanionDistributionConfig.getRoute() == CompanionDistributionConfig.DistributionRoute.WEBSITE
                && CompanionHandshakeClient.isCompanionInstalled(this)) {
            count++;
            View row = inflater.inflate(R.layout.item_downloaded_resource, itemsContainer, false);
            ImageView iv = row.findViewById(R.id.res_item_icon);
            TextView tvTitle = row.findViewById(R.id.res_item_title);
            TextView tvSub = row.findViewById(R.id.res_item_subtitle);
            TextView tvAction = row.findViewById(R.id.res_item_action);
            View btnDelete = row.findViewById(R.id.res_item_delete);
            LinearProgressIndicator progress = row.findViewById(R.id.res_item_progress);
            iv.setImageResource(R.drawable.ocr_ic_crown);
            tvTitle.setText("PaddleOCR Bundle");
            if (bundleRemoving) {
                tvSub.setText("Deleting downloaded PaddleOCR models...");
                tvAction.setVisibility(View.VISIBLE);
                tvAction.setText("Removing");
                tvAction.setBackgroundResource(R.drawable.ocr_badge_pro);
                tvAction.setTextColor(ContextCompat.getColor(this, R.color.ocr_gold));
                progress.setVisibility(View.VISIBLE);
                progress.setIndeterminate(true);
                btnDelete.setVisibility(View.GONE);
            } else {
                tvSub.setText("Companion app installed • Tap delete to remove downloaded OCR models");
                progress.setVisibility(View.GONE);
                btnDelete.setVisibility(View.VISIBLE);
            }
            btnDelete.setOnClickListener(v -> {
                if (bundleRemoving) return;
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Delete PaddleOCR Models?")
                        .setMessage("This will delete only the downloaded OCR model and dictionary files stored in PaddleOCR Companion. The Companion app and ONNX Runtime will remain installed so you can re-download models anytime.")
                        .setPositiveButton("Delete", (d, w) -> {
                            bundleRemoving = true;
                            refreshList();
                            com.harsh.pdfstudio.ocr.OcrEngineProvider provider =
                                    com.harsh.pdfstudio.ocr.OcrEngineProviders.getDefault();
                            CompanionPaddleOcrProvider companionProvider =
                                    provider instanceof CompanionPaddleOcrProvider
                                            ? (CompanionPaddleOcrProvider) provider
                                            : new CompanionPaddleOcrProvider();
                            companionProvider.deleteCompanionModels(this,
                                    new CompanionPaddleOcrProvider.ModelDeletionListener() {
                                        @Override
                                        public void onDeleted() {
                                            bundleRemoving = false;
                                            if (isFinishing() || isDestroyed()) return;
                                            Toast.makeText(
                                                    DownloadedResourcesActivity.this,
                                                    "PaddleOCR models deleted. Companion app remains installed.",
                                                    Toast.LENGTH_LONG).show();
                                            refreshList();
                                        }

                                        @Override
                                        public void onFailed(@NonNull String error) {
                                            bundleRemoving = false;
                                            if (isFinishing() || isDestroyed()) return;
                                            Toast.makeText(
                                                    DownloadedResourcesActivity.this,
                                                    error,
                                                    Toast.LENGTH_LONG).show();
                                            refreshList();
                                        }
                                    });
                        })
                        .setNegativeButton(R.string.dialog_cancel, null)
                        .show();
            });
            itemsContainer.addView(row);
        }

        tvTotalSize.setText(Byte_MB.convertByte(totalBytes));
        tvItemCount.setText(count == 1 ? "1 downloaded module" : count + " downloaded modules");
        tvEmpty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        boolean canDeleteAll = (totalBytes > 0L || featureInstalled || modelBytes > 0L)
                && bundleState != PaddleOcrBundleState.REMOVAL_PENDING
                && !bundleDownloading
                && !bundleRemoving
                && !PaddleOcrModelRepository.isAnyDownloadInProgress();
        btnDeleteAll.setEnabled(canDeleteAll);
        btnDeleteAll.setAlpha(canDeleteAll ? 1f : 0.45f);
    }

    private void addUnifiedPaddleModuleRow(
            LayoutInflater inflater,
            @NonNull PaddleOcrBundleState bundleState,
            long combinedBytes,
            boolean featureInstalled,
            long modelBytes) {
        View row = inflater.inflate(R.layout.item_downloaded_resource, itemsContainer, false);
        ImageView iv = row.findViewById(R.id.res_item_icon);
        TextView tvTitle = row.findViewById(R.id.res_item_title);
        TextView tvSub = row.findViewById(R.id.res_item_subtitle);
        TextView tvAction = row.findViewById(R.id.res_item_action);
        View btnDelete = row.findViewById(R.id.res_item_delete);
        LinearProgressIndicator progress = row.findViewById(R.id.res_item_progress);

        iv.setImageResource(R.drawable.ocr_ic_crown);
        tvTitle.setText("PaddleOCR Bundle");

        String baseDesc = "Advanced offline OCR engine and its required runtime resources.";
        String sizeText = combinedBytes > 0L ? Byte_MB.convertByte(combinedBytes) : "Pending";

        switch (bundleState) {
            case INSTALLING:
            case DOWNLOADING_RESOURCES:
                tvSub.setText("Downloading PaddleOCR Bundle (" + bundleProgressPct + "%)...");
                tvAction.setVisibility(View.VISIBLE);
                tvAction.setText("Cancel");
                tvAction.setBackgroundResource(R.drawable.ocr_badge_pro);
                tvAction.setTextColor(ContextCompat.getColor(this, R.color.ocr_gold));
                progress.setVisibility(View.VISIBLE);
                progress.setIndeterminate(bundleState == PaddleOcrBundleState.INSTALLING && bundleProgressPct == 0);
                progress.setProgress(bundleProgressPct);
                btnDelete.setVisibility(View.GONE);
                break;
            case REMOVING:
                tvSub.setText("Removing PaddleOCR Bundle...");
                tvAction.setVisibility(View.VISIBLE);
                tvAction.setText("Removing");
                tvAction.setBackgroundResource(R.drawable.ocr_badge_pro);
                tvAction.setTextColor(ContextCompat.getColor(this, R.color.ocr_gold));
                progress.setVisibility(View.VISIBLE);
                progress.setIndeterminate(true);
                btnDelete.setVisibility(View.GONE);
                break;
            case REMOVAL_PENDING:
                tvSub.setText("Models deleted • Play Feature removal pending"
                        + (combinedBytes > 0L ? " (" + sizeText + " Play-managed split)" : ""));
                tvAction.setVisibility(View.VISIBLE);
                tvAction.setText("Pending");
                tvAction.setBackgroundResource(R.drawable.ocr_badge_pro);
                tvAction.setTextColor(ContextCompat.getColor(this, R.color.ocr_gold));
                progress.setVisibility(View.GONE);
                btnDelete.setVisibility(View.GONE);
                break;
            case READY:
                tvSub.setText(baseDesc + "\nInstalled • " + sizeText);
                tvAction.setVisibility(View.VISIBLE);
                tvAction.setText("Ready");
                tvAction.setBackgroundResource(R.drawable.quality_90_bg);
                tvAction.setTextColor(ContextCompat.getColor(this, R.color.color_success));
                progress.setVisibility(View.GONE);
                btnDelete.setVisibility(View.VISIBLE);
                break;
            case ERROR:
                tvSub.setText(baseDesc + "\nSetup error • " + sizeText);
                tvAction.setVisibility(View.VISIBLE);
                tvAction.setText("Retry");
                tvAction.setBackgroundResource(R.drawable.ocr_badge_pro);
                tvAction.setTextColor(ContextCompat.getColor(this, R.color.ocr_gold));
                progress.setVisibility(View.GONE);
                btnDelete.setVisibility(featureInstalled || modelBytes > 0L ? View.VISIBLE : View.GONE);
                break;
            case NOT_INSTALLED:
            default:
                tvSub.setText(baseDesc + "\nIncomplete • " + sizeText);
                tvAction.setVisibility(View.VISIBLE);
                tvAction.setText("Download");
                tvAction.setBackgroundResource(R.drawable.ocr_badge_pro);
                tvAction.setTextColor(ContextCompat.getColor(this, R.color.ocr_gold));
                progress.setVisibility(View.GONE);
                btnDelete.setVisibility(featureInstalled || modelBytes > 0L ? View.VISIBLE : View.GONE);
                break;
        }

        btnDelete.setOnClickListener(v -> {
            if (bundleDownloading || bundleRemoving || PaddleOcrModelRepository.isAnyDownloadInProgress()) {
                Toast.makeText(this, "Wait for active PaddleOCR operation first", Toast.LENGTH_SHORT).show();
                return;
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Delete PaddleOCR Bundle?")
                    .setMessage("This will stop any active PaddleOCR tasks, delete all downloaded OCR models and dictionaries, and request Google Play to uninstall the PaddleOCR Play Feature runtime.")
                    .setPositiveButton("Delete", (d, w) -> {
                        if (playBundleProvider == null) return;
                        bundleRemoving = true;
                        refreshList();
                        playBundleProvider.removePaddleOcrBundle(this, new PlayFeaturePaddleOcrProvider.RemovalListener() {
                            @Override
                            public void onResult(@NonNull PaddleOcrBundleState state) {
                                bundleRemoving = false;
                                if (isFinishing() || isDestroyed()) return;
                                Toast.makeText(DownloadedResourcesActivity.this,
                                        state == PaddleOcrBundleState.REMOVAL_PENDING
                                                ? "Models deleted; Play Feature removal pending"
                                                : "PaddleOCR Bundle removed",
                                        Toast.LENGTH_LONG).show();
                                refreshList();
                            }

                            @Override
                            public void onFailed(@NonNull String error) {
                                bundleRemoving = false;
                                if (isFinishing() || isDestroyed()) return;
                                Toast.makeText(DownloadedResourcesActivity.this, error, Toast.LENGTH_LONG).show();
                                refreshList();
                            }
                        });
                    })
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show();
        });

        tvAction.setOnClickListener(v -> {
            if (bundleState == PaddleOcrBundleState.READY
                    || bundleState == PaddleOcrBundleState.REMOVING) {
                return;
            }
            if (bundleState == PaddleOcrBundleState.REMOVAL_PENDING) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Play Feature Removal Pending")
                        .setMessage("All downloaded PaddleOCR models and dictionaries have been deleted.\n\n"
                                + "Google Play handles uninstalling the dynamic feature APK ("
                                + sizeText
                                + ") asynchronously in the background. For locally sideloaded debug builds, Google Play cannot remove the split APK automatically.")
                        .setPositiveButton("Retry Uninstall", (d, w) -> {
                            if (playBundleProvider == null) return;
                            bundleRemoving = true;
                            refreshList();
                            playBundleProvider.removePaddleOcrBundle(this, new PlayFeaturePaddleOcrProvider.RemovalListener() {
                                @Override
                                public void onResult(@NonNull PaddleOcrBundleState state) {
                                    bundleRemoving = false;
                                    if (isFinishing() || isDestroyed()) return;
                                    Toast.makeText(DownloadedResourcesActivity.this,
                                            state == PaddleOcrBundleState.REMOVAL_PENDING
                                                    ? "Uninstall request sent; awaiting Google Play cleanup"
                                                    : "PaddleOCR Bundle removed",
                                            Toast.LENGTH_LONG).show();
                                    refreshList();
                                }

                                @Override
                                public void onFailed(@NonNull String error) {
                                    bundleRemoving = false;
                                    if (isFinishing() || isDestroyed()) return;
                                    Toast.makeText(DownloadedResourcesActivity.this, error, Toast.LENGTH_LONG).show();
                                    refreshList();
                                }
                            });
                        })
                        .setNegativeButton(R.string.dialog_cancel, null)
                        .show();
                return;
            }
            if (bundleDownloading) {
                if (playBundleProvider != null) {
                    playBundleProvider.cancelPreparation();
                } else {
                    PaddleOcrModelRepository.cancelAllDownloads();
                }
                bundleDownloading = false;
                refreshList();
                return;
            }
            if (playBundleProvider == null) return;
            bundleDownloading = true;
            bundleProgressPct = 0;
            refreshList();

            playBundleProvider.preparePaddleOcr(this, "English", new OcrEngineProvider.PreparationListener() {
                @Override
                public void onProgress(int percent) {
                    bundleProgressPct = percent;
                    if (isFinishing() || isDestroyed()) return;
                    progress.setIndeterminate(false);
                    progress.setProgress(percent);
                    tvSub.setText("Downloading PaddleOCR Bundle (" + percent + "%)...");
                }

                @Override
                public void onReady() {
                    bundleDownloading = false;
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(DownloadedResourcesActivity.this,
                            "PaddleOCR Bundle ready", Toast.LENGTH_SHORT).show();
                    refreshList();
                }

                @Override
                public void onFailed(@NonNull String error) {
                    bundleDownloading = false;
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(DownloadedResourcesActivity.this, error, Toast.LENGTH_LONG).show();
                    refreshList();
                }
            });
        });

        itemsContainer.addView(row);
    }

    private void addFileRow(
            LayoutInflater inflater,
            @DrawableRes int iconRes,
            String title,
            String subtitle,
            File target) {
        View row = inflater.inflate(R.layout.item_downloaded_resource, itemsContainer, false);
        ImageView iv = row.findViewById(R.id.res_item_icon);
        TextView tvTitle = row.findViewById(R.id.res_item_title);
        TextView tvSub = row.findViewById(R.id.res_item_subtitle);
        View btnDelete = row.findViewById(R.id.res_item_delete);

        iv.setImageResource(iconRes);
        tvTitle.setText(title);
        tvSub.setText(subtitle);
        btnDelete.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("Delete Resource?")
                .setMessage("Remove \"" + title + "\" from device storage?")
                .setPositiveButton("Delete", (d, w) -> {
                    deleteRecursively(target);
                    com.harsh.pdfstudio.managers.FontManager.clearMemoryCache();
                    Toast.makeText(this, "Removed " + title, Toast.LENGTH_SHORT).show();
                    refreshList();
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show());

        itemsContainer.addView(row);
    }

    private static long computeSize(File file) {
        if (file == null || !file.exists()) return 0L;
        if (file.isFile()) return file.length();
        long sum = 0L;
        File[] children = file.listFiles();
        if (children != null) {
            for (File c : children) {
                sum += computeSize(c);
            }
        }
        return sum;
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File c : children) {
                    deleteRecursively(c);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
