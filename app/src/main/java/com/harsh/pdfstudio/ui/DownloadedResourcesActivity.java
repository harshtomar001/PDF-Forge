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

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.utils.Byte_MB;

import java.io.File;
import java.util.Arrays;

/**
 * Shows external resources downloaded by PDF Forge (fonts),
 * their total storage size, and lets the user delete individual items or all resources.
 */
public class DownloadedResourcesActivity extends AppCompatActivity {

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

        tvTotalSize = findViewById(R.id.res_tv_total_size);
        tvItemCount = findViewById(R.id.res_tv_item_count);
        tvEmpty = findViewById(R.id.res_tv_empty);
        itemsContainer = findViewById(R.id.res_items_container);
        btnDeleteAll = findViewById(R.id.res_btn_delete_all);

        View btnBack = findViewById(R.id.res_btn_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        btnDeleteAll.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("Delete All Resources?")
                .setMessage("This will remove all downloaded fonts from this device.")
                .setPositiveButton("Delete All", (d, w) -> {
                    deleteRecursively(new File(getFilesDir(), "fonts"));
                    Toast.makeText(this, "All downloaded resources deleted", Toast.LENGTH_SHORT).show();
                    refreshList();
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show());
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

        // Downloaded Fonts (filesDir/fonts/<family>/...)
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

        tvTotalSize.setText(Byte_MB.convertByte(totalBytes));
        tvItemCount.setText(count == 1 ? "1 downloaded font" : count + " downloaded fonts");
        tvEmpty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        boolean canDeleteAll = totalBytes > 0L;
        btnDeleteAll.setEnabled(canDeleteAll);
        btnDeleteAll.setAlpha(canDeleteAll ? 1f : 0.45f);
    }

    private void addFileRow(
            LayoutInflater inflater,
            int iconRes,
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
                    Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show();
                    refreshList();
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show());

        itemsContainer.addView(row);
    }

    private static long computeSize(File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        long sum = 0L;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) {
                sum += computeSize(c);
            }
        }
        return sum;
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) {
                    deleteRecursively(c);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
