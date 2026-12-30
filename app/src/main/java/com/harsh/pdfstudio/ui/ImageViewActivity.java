package com.harsh.pdfstudio.ui;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.SaveFile;

public class ImageViewActivity extends FontBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.image_view_activity);

        View toolbar = findViewById(R.id.imageViewToolbar);
        if (toolbar != null) {
            final int baseTop = toolbar.getPaddingTop();
            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (v, insets) -> {
                Insets sys = insets.getInsets(WindowInsetsCompat.Type.statusBars());
                v.setPadding(v.getPaddingLeft(), baseTop + sys.top, v.getPaddingRight(), v.getPaddingBottom());
                return insets;
            });
        }

        ImageView imageView = findViewById(R.id.image_view_activity);
        ImageView backBtn = findViewById(R.id.ivBackImageView);
        ImageView moreBtn = findViewById(R.id.ivMoreImageView);
        TextView titleTv = findViewById(R.id.tvImageViewTitle);

        if (backBtn != null) {
            backBtn.setOnClickListener(v -> finish());
        }

        Uri uri = getIntent().getParcelableExtra("image_uri");
        if (uri == null) {
            Toast.makeText(this, "Unable to load image", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        String resolvedName = GetFileName.getFileName(this, uri);
        if (titleTv != null && resolvedName != null && !resolvedName.trim().isEmpty()) {
            titleTv.setText(resolvedName);
        }

        Glide.with(this).load(uri).into(imageView);

        if (moreBtn != null) {
            moreBtn.setOnClickListener(v -> {
                PopupMenu menu = new PopupMenu(
                        this,
                        v,
                        android.view.Gravity.END,
                        0,
                        R.style.PopupMenuStyle
                );
                menu.getMenu().add(0, 1, 0, "Download Image");
                menu.setOnMenuItemClickListener(item -> {
                    if (item.getItemId() == 1) {
                        downloadImage(uri, resolvedName);
                        return true;
                    }
                    return false;
                });
                menu.show();
            });
        }
    }

    private void downloadImage(Uri uri, String resolvedName) {
        final Context appCtx = getApplicationContext();
        String ext = "png";
        String name = (resolvedName != null && !resolvedName.trim().isEmpty())
                ? resolvedName.trim()
                : "image_" + System.currentTimeMillis() + ".png";
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) {
            ext = name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
            name = name.substring(0, dot);
        }
        final String baseName = name;
        final String format = ext;
        AppExecutors.diskIo().execute(() -> {
            boolean ok = SaveFile.saveImageFromUri(appCtx, uri, baseName, format, "Saved Image");
            runOnUiThread(() -> Toast.makeText(
                    ImageViewActivity.this,
                    ok ? "Image saved to Downloads" : "Failed to save image",
                    Toast.LENGTH_SHORT
            ).show());
        });
    }
}
