package com.harsh.pdfstudio.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.utils.Byte_MB;

import java.io.File;
import java.util.Arrays;

/**
 * Displays external resources downloaded on demand after installation
 * (fonts in {@code filesDir/fonts/} and PaddleOCR models in {@code filesDir/ocr_models/paddleocr/}),
 * excluding pre-bundled APK libraries and assets.
 */
public class DownloadedResourcesActivity extends FontBaseActivity {

    private TextView tvTotalSize;
    private TextView tvItemCount;
    private TextView tvEmpty;
    private LinearLayout itemsContainer;
    private MaterialButton btnDeleteAll;

    public static Intent newIntent(Context context) {
        return new Intent(context, DownloadedResourcesActivity.class);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_downloaded_resources);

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

        btnDeleteAll.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("Delete All Downloaded Resources?")
                .setMessage("This will remove all downloaded fonts and PaddleOCR models. You can re-download them anytime.")
                .setPositiveButton("Delete All", (d, w) -> {
                    File filesDir = getFilesDir();
                    deleteRecursively(new File(filesDir, "fonts"));
                    deleteRecursively(new File(filesDir, "ocr_models"));
                    com.harsh.pdfstudio.managers.FontManager.clearMemoryCache();
                    Toast.makeText(this, "All downloaded resources removed", Toast.LENGTH_SHORT).show();
                    refreshList();
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show());

        refreshList();
    }

    private void refreshList() {
        itemsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        File filesDir = getFilesDir();
        long totalBytes = 0L;
        int count = 0;

        // 1. Downloaded Fonts (filesDir/fonts/<family>/...)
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
                    addRow(inflater, R.drawable.ocr_ic_txt, title, subtitle, entry);
                }
            }
        }

        // 2. Downloaded OCR Models (filesDir/ocr_models/<engine>/...)
        File ocrModelsRoot = new File(filesDir, "ocr_models");
        if (ocrModelsRoot.exists() && ocrModelsRoot.isDirectory()) {
            File[] engineDirs = ocrModelsRoot.listFiles();
            if (engineDirs != null) {
                Arrays.sort(engineDirs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File engineDir : engineDirs) {
                    if (engineDir.isFile()) {
                        if (engineDir.getName().endsWith(".tmp") || engineDir.length() <= 0L) continue;
                        long size = engineDir.length();
                        totalBytes += size;
                        count++;
                        addRow(inflater, R.drawable.ocr_ic_pages,
                                friendlyPaddleName(engineDir.getName()),
                                "OCR Model • " + Byte_MB.convertByte(size),
                                engineDir);
                        continue;
                    }
                    File[] models = engineDir.listFiles();
                    if (models == null) continue;
                    Arrays.sort(models, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                    for (File modelFile : models) {
                        if (!modelFile.isFile() || modelFile.getName().endsWith(".tmp") || modelFile.length() <= 0L) {
                            continue;
                        }
                        long size = modelFile.length();
                        totalBytes += size;
                        count++;
                        String title = friendlyPaddleName(modelFile.getName());
                        String subtitle = engineDir.getName().toUpperCase(java.util.Locale.ROOT)
                                + " • " + Byte_MB.convertByte(size);
                        addRow(inflater, R.drawable.ocr_ic_pages, title, subtitle, modelFile);
                    }
                }
            }
        }

        tvTotalSize.setText(Byte_MB.convertByte(totalBytes));
        tvItemCount.setText(count == 1 ? "1 external resource" : count + " external resources");
        tvEmpty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        btnDeleteAll.setEnabled(count > 0);
        btnDeleteAll.setAlpha(count > 0 ? 1f : 0.45f);
    }

    private void addRow(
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

    private static String friendlyPaddleName(String name) {
        if ("ch_PP-OCRv4_det_infer.onnx".equals(name)) return "PaddleOCR Text Detector (PP-OCRv4)";
        if ("en_PP-OCRv3_rec_infer.onnx".equals(name)) return "PaddleOCR English Recognizer";
        if ("ch_PP-OCRv4_rec_infer.onnx".equals(name)) return "PaddleOCR Multilingual Recognizer";
        if ("en_dict.txt".equals(name)) return "PaddleOCR English Dictionary";
        if ("ppocr_keys_v1.txt".equals(name)) return "PaddleOCR Multilingual Dictionary";
        return "PaddleOCR: " + name;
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
