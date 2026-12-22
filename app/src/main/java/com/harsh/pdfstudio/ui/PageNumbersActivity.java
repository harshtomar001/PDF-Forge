package com.harsh.pdfstudio.ui;

import android.animation.Animator;
import android.animation.AnimatorInflater;
import android.animation.AnimatorSet;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.PageNumberAdder;
import com.harsh.pdfstudio.fragments.PageNumbersInputFragment;
import com.harsh.pdfstudio.fragments.PageNumbersOutputFragment;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PageNumbersActivity extends FontBaseActivity {

    private FrameLayout progressOverlay;
    private TextView progressTitle;
    private TextView progressCount;
    private View stack1;
    private View stack2;
    private View stack3;
    private AnimatorSet stackAnimSet;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_page_numbers);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        progressOverlay = findViewById(R.id.pn_progress_overlay);
        progressTitle = findViewById(R.id.pn_progress_title);
        progressCount = findViewById(R.id.pn_progress_count);
        stack1 = findViewById(R.id.pn_stack_1);
        stack2 = findViewById(R.id.pn_stack_2);
        stack3 = findViewById(R.id.pn_stack_3);

        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.pn_fragment_container, new PageNumbersInputFragment())
                    .commit();
        }
    }

    public void applyPageNumbers(Uri pdfUri, PageNumberAdder.Options options) {
        if (pdfUri == null) {
            Toast.makeText(this, "Please select a PDF first.", Toast.LENGTH_SHORT).show();
            return;
        }
        showLoader("Adding Page Numbers...", "Preparing document...");

        executor.execute(() -> {
            try {
                Uri outputUri = PageNumberAdder.addPageNumbers(
                        this,
                        pdfUri,
                        options,
                        new PageNumberAdder.ProgressCallback() {
                            @Override
                            public void onPageProcessed(int pagesDone, int totalPages) {
                                mainHandler.post(() -> {
                                    if (!isFinishing() && !isDestroyed()) {
                                        progressCount.setText(pagesDone + " / " + totalPages + " pages");
                                    }
                                });
                            }

                            @Override
                            public void onSaving() {
                                mainHandler.post(() -> {
                                    if (!isFinishing() && !isDestroyed()) {
                                        progressTitle.setText("Saving PDF...");
                                    }
                                });
                            }
                        }
                );

                String rawName = GetFileName.getFileName(this, pdfUri);
                String baseName = rawName != null ? rawName.replaceFirst("(?i)\\.pdf$", "") : "document";
                String outName = baseName + "_numbered.pdf";
                long bytes = File_Size.getFileSize(this, outputUri);
                String outSize = Byte_MB.convertByte(bytes);
                int pageCount = Page_Count.getPdfPageCount(this, outputUri);

                mainHandler.post(() -> {
                    hideLoader();
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    PageNumbersOutputFragment outFrag = PageNumbersOutputFragment.newInstance(
                            outputUri, outName, outSize, pageCount
                    );
                    getSupportFragmentManager()
                            .beginTransaction()
                            .replace(R.id.pn_fragment_container, outFrag)
                            .addToBackStack("pn_output")
                            .commit();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    hideLoader();
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(
                                this,
                                "Failed to add page numbers: " + (e.getMessage() != null ? e.getMessage() : "Unknown error"),
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
            }
        });
    }

    private void showLoader(String title, String subtitle) {
        if (progressOverlay == null) {
            return;
        }
        progressTitle.setText(title);
        progressCount.setText(subtitle);
        progressOverlay.setVisibility(View.VISIBLE);
        startStackAnimation();
    }

    private void hideLoader() {
        stopStackAnimation();
        if (progressOverlay != null) {
            progressOverlay.setVisibility(View.GONE);
        }
    }

    private void startStackAnimation() {
        stopStackAnimation();
        if (stack1 == null || stack2 == null || stack3 == null) {
            return;
        }
        Animator a1 = AnimatorInflater.loadAnimator(this, R.animator.loader_page_stack_bounce);
        a1.setTarget(stack1);
        Animator a2 = AnimatorInflater.loadAnimator(this, R.animator.loader_page_stack_bounce);
        a2.setTarget(stack2);
        a2.setStartDelay(140);
        Animator a3 = AnimatorInflater.loadAnimator(this, R.animator.loader_page_stack_bounce);
        a3.setTarget(stack3);
        a3.setStartDelay(280);

        stackAnimSet = new AnimatorSet();
        stackAnimSet.playTogether(a1, a2, a3);
        stackAnimSet.start();
    }

    private void stopStackAnimation() {
        if (stackAnimSet != null) {
            stackAnimSet.cancel();
            stackAnimSet = null;
        }
    }

    @Override
    protected void onDestroy() {
        stopStackAnimation();
        executor.shutdownNow();
        super.onDestroy();
    }
}
