package com.harsh.pdfstudio.ui;

import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import com.harsh.pdfstudio.fragments.InputFrag_Rev_pdf;
import com.harsh.pdfstudio.fragments.OutputFrag_Rev_pdf;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.ReversingPDF;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ReversePDF extends FontBaseActivity {

    private static final String TAG = "ReversePDF";

    private InputFrag_Rev_pdf inputFragRevPdf;

    private FrameLayout progressBar;
    private LinearLayout loaderLayout;
    private ProgressBar exportProgressBar;
    private TextView progressTitleTv;
    private TextView progressCountTv;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private boolean isProcessing = false;


    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        setContentView(R.layout.rotate_pdf_main);

        initializeViews();

        initializeInputFragment();

        setupReverseListener();

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentAttached(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                            @androidx.annotation.NonNull android.content.Context context
                    ) {
                        if (f instanceof InputFrag_Rev_pdf) {
                            inputFragRevPdf = (InputFrag_Rev_pdf) f;
                            setupReverseListener();
                        }
                    }
                },
                false
        );
    }


    private void initializeViews() {

        progressBar =
                findViewById(
                        R.id.frame_layout_progressBar
                );
        loaderLayout = findViewById(R.id.loader_layout);
        exportProgressBar = findViewById(R.id.exportProgress);
        progressTitleTv = findViewById(R.id.extract_progress_text);
        progressCountTv = findViewById(R.id.extract_count_text);
    }


    private void initializeInputFragment() {

        if (savedInstanceStateIsEmpty()) {

            inputFragRevPdf =
                    new InputFrag_Rev_pdf();

            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(
                            R.id.Fragment_container,
                            inputFragRevPdf
                    )
                    .commit();

        } else {

            inputFragRevPdf =
                    (InputFrag_Rev_pdf)
                            getSupportFragmentManager()
                                    .findFragmentById(
                                            R.id.Fragment_container
                                    );
        }
    }


    private boolean savedInstanceStateIsEmpty() {

        return getSupportFragmentManager()
                .findFragmentById(
                        R.id.Fragment_container
                ) == null;
    }


    private void setupReverseListener() {

        if (inputFragRevPdf == null) {
            return;
        }


        inputFragRevPdf.setOnReverse(uri -> {

            if (uri == null) {

                Toast.makeText(
                        this,
                        "Invalid PDF",
                        Toast.LENGTH_SHORT
                ).show();

                return;
            }


            if (isProcessing) {

                Log.d(
                        TAG,
                        "Reverse operation already running"
                );

                return;
            }


            reversePdf(uri);

        });
    }


    private void reversePdf(Uri inputUri) {

        isProcessing = true;

        showProgress();


        executor.execute(() -> {

            try {

                Log.d(
                        TAG,
                        "Starting PDF reversal"
                );


                // --------------------------------------------
                // Heavy PDF operation
                // --------------------------------------------

                Uri outputUri =
                        ReversingPDF.reversePDF(
                                this,
                                inputUri,
                                new ReversingPDF.ProgressCallback() {
                                    private long lastUiPostMs = 0L;

                                    @Override
                                    public void onPageProcessed(int pagesDone, int totalPages) {
                                        long now = android.os.SystemClock.uptimeMillis();
                                        if (pagesDone != 0 && pagesDone != totalPages && now - lastUiPostMs < 60L) {
                                            return;
                                        }
                                        lastUiPostMs = now;
                                        int progress = (pagesDone * 100) / Math.max(1, totalPages);
                                        runOnUiThread(() -> {
                                            if (isFinishing() || isDestroyed()) return;
                                            if (exportProgressBar != null) {
                                                exportProgressBar.setProgress(progress);
                                            }
                                            if (progressCountTv != null) {
                                                progressCountTv.setText(
                                                        pagesDone == 0
                                                                ? String.format(getString(R.string._0_d_pages_processed), totalPages)
                                                                : String.format(getString(R.string.d_d_pages_processed), pagesDone, totalPages)
                                                );
                                            }
                                        });
                                    }

                                    @Override
                                    public void onSaving() {
                                        runOnUiThread(() -> {
                                            if (isFinishing() || isDestroyed()) return;
                                            if (progressTitleTv != null) {
                                                progressTitleTv.setText("Saving reversed PDF...");
                                            }
                                        });
                                    }
                                }
                        );


                // --------------------------------------------
                // Operation failed
                // --------------------------------------------

                if (outputUri == null) {

                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;

                        isProcessing = false;

                        hideProgress();

                        conversionFailed();

                        Toast.makeText(
                                this,
                                "Failed to reverse PDF",
                                Toast.LENGTH_SHORT
                        ).show();

                    });

                    return;
                }


                com.harsh.pdfstudio.utils.SafeLog.d(
                        TAG,
                        "Output URI ready: " + com.harsh.pdfstudio.utils.SafeLog.redactUri(outputUri)
                );


                // --------------------------------------------
                // Read output information
                // --------------------------------------------

                String pdfName =
                        GetFileName.getFileName(
                                this,
                                outputUri
                        );


                long pdfSize =
                        File_Size.getFileSize(
                                this,
                                outputUri
                        );


                int pdfPages =
                        Page_Count.getPdfPageCount(
                                this,
                                outputUri
                        );


                // --------------------------------------------
                // Create FileItem
                // --------------------------------------------

                FileItem pdfItem =
                        new FileItem(
                                pdfName,
                                outputUri,
                                pdfSize,
                                pdfPages
                        );


                // --------------------------------------------
                // Send result to UI
                // --------------------------------------------

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;

                    isProcessing = false;

                    hideProgress();

                    sendData(pdfItem);

                });


            } catch (Exception | OutOfMemoryError e) {

                Log.e(
                        TAG,
                        "PDF reversal failed",
                        e
                );


                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;

                    isProcessing = false;

                    hideProgress();

                    conversionFailed();

                    String message =
                            e.getMessage();

                    if (
                            message == null
                                    || message.isEmpty()
                    ) {

                        message =
                                "Something went wrong";

                    }


                    Toast.makeText(
                            this,
                            message,
                            Toast.LENGTH_LONG
                    ).show();

                });

            }

        });
    }



    private void showProgress() {
        if (loaderLayout != null) {
            if (exportProgressBar != null) {
                exportProgressBar.setProgress(0);
            }
            if (progressTitleTv != null) {
                progressTitleTv.setText("Reversing PDF...");
            }
            if (progressCountTv != null) {
                progressCountTv.setText("");
            }
            loaderLayout.setVisibility(View.VISIBLE);
            loaderLayout.setFocusable(true);
            loaderLayout.setClickable(true);
            loaderLayout.bringToFront();
            loaderLayout.requestFocus();
            return;
        }

        progressBar.bringToFront();

        progressBar.setElevation(
                300f
        );

        progressBar.setVisibility(
                View.VISIBLE
        );
    }


    private void hideProgress() {
        if (loaderLayout != null) {
            loaderLayout.setVisibility(View.GONE);
        }
        if (progressBar != null) {
            progressBar.setVisibility(
                    View.GONE
            );
        }
    }



    private void sendData(FileItem pdfItem) {

        if (pdfItem == null) {

            conversionFailed();

            return;
        }


        OutputFrag_Rev_pdf outputFragment = new OutputFrag_Rev_pdf();


        Bundle bundle = new Bundle();


        // PDF URI

        bundle.putParcelable(
                "pdf_uri",
                pdfItem.getUri()
        );


        // PDF name

        bundle.putString(
                "pdfName",
                pdfItem.getName()
        );


        // PDF pages

        bundle.putString(
                "pdfPages",
                pdfItem.getPageCount()
                        + " Pages"
        );


        // PDF size

        bundle.putString(
                "pdfSize",
                Byte_MB.convertByte(
                        pdfItem.getFileSize()
                )
        );


        outputFragment.setArguments(
                bundle
        );


        getSupportFragmentManager()
                .beginTransaction()
                .replace(
                        R.id.Fragment_container,
                        outputFragment
                )
                .addToBackStack(
                        "reverse_output"
                )
                .commit();

    }



    private void conversionFailed() {

        getSupportFragmentManager()
                .beginTransaction()
                .replace(
                        R.id.Fragment_container,
                        new ConversionFailed(
                                "for_pdf_operation"
                        )
                )
                .addToBackStack(
                        "reverse_error"
                )
                .commit();
    }



    @Override
    protected void onDestroy() {

        // Stop background work when Activity is destroyed.

        executor.shutdownNow();

        super.onDestroy();
    }
}