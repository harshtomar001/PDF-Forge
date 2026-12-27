package com.harsh.pdfstudio.ui;

import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.PdfSecurityHelper;
import com.harsh.pdfstudio.fragments.LockPdfInputFragment;
import com.harsh.pdfstudio.fragments.PdfSecurityOutputFragment;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LockPdfActivity extends FontBaseActivity {

    private FrameLayout progressOverlay;
    private com.harsh.pdfstudio.custom_view.PdfOperationLoaderView secLoaderView;
    private TextView progressTitle;
    private TextView progressStage;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pdf_security);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        progressOverlay = findViewById(R.id.sec_progress_overlay);
        secLoaderView = findViewById(R.id.sec_loader_view);
        if (secLoaderView != null) {
            secLoaderView.setLoaderType(com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.LCK_1);
        }
        progressTitle = findViewById(R.id.sec_progress_title);
        progressStage = findViewById(R.id.sec_progress_stage);

        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.sec_fragment_container, new LockPdfInputFragment())
                    .commit();
        }
    }

    public void lockPdf(
            Uri pdfUri,
            String password,
            boolean allowPrinting,
            boolean allowCopying
    ) {
        if (pdfUri == null) {
            Toast.makeText(this, "Please select a PDF first.", Toast.LENGTH_SHORT).show();
            return;
        }
        showLoader("Locking PDF...", "Preparing document...");

        executor.execute(() -> {
            try {
                Uri outputUri = PdfSecurityHelper.lockPdf(
                        this,
                        pdfUri,
                        password,
                        password,
                        allowPrinting,
                        allowCopying,
                        stage -> mainHandler.post(() -> {
                            if (!isFinishing() && !isDestroyed() && progressStage != null) {
                                progressStage.setText(stage);
                            }
                        })
                );

                String rawName = GetFileName.getFileName(this, pdfUri);
                String baseName = rawName != null ? rawName.replaceFirst("(?i)\\.pdf$", "") : "document";
                String outName = baseName + "_locked.pdf";
                long bytes = File_Size.getFileSize(this, outputUri);
                String outSize = Byte_MB.convertByte(bytes);
                int pageCount = Page_Count.getPdfPageCount(this, pdfUri);

                mainHandler.post(() -> {
                    hideLoader();
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    PdfSecurityOutputFragment outFrag = PdfSecurityOutputFragment.newInstance(
                            outputUri, outName, outSize, Math.max(1, pageCount), true
                    );
                    getSupportFragmentManager()
                            .beginTransaction()
                            .replace(R.id.sec_fragment_container, outFrag)
                            .addToBackStack("lock_output")
                            .commit();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    hideLoader();
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(
                                this,
                                e.getMessage() != null ? e.getMessage() : "Unable to lock PDF",
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
            }
        });
    }

    private void showLoader(String title, String stage) {
        if (progressOverlay == null) return;
        progressTitle.setText(title);
        progressStage.setText(stage);
        progressOverlay.setVisibility(View.VISIBLE);
        if (secLoaderView != null) {
            secLoaderView.startAnimation();
        }
    }

    private void hideLoader() {
        if (secLoaderView != null) {
            secLoaderView.stopAnimation();
        }
        if (progressOverlay != null) {
            progressOverlay.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
