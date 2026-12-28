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
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingManager;
import com.harsh.pdfstudio.utils.AppExecutors;

import org.json.JSONObject;

import java.util.Collections;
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

        String notificationJobId = getIntent() != null
                ? getIntent().getStringExtra(PdfProcessingContract.EXTRA_RESULT_JOB_ID)
                : null;
        if (notificationJobId != null && !notificationJobId.trim().isEmpty()) {
            getIntent().removeExtra(PdfProcessingContract.EXTRA_RESULT_JOB_ID);
            observeReverseJob(notificationJobId);
        } else if (savedInstanceState != null) {
            String savedJobId = savedInstanceState.getString("active_job_id");
            if (savedJobId != null) {
                observeReverseJob(savedJobId);
            }
        }

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (activeReverseJobId != null) {
                    String toCancel = activeReverseJobId;
                    activeReverseJobId = null;
                    isProcessing = false;
                    PdfProcessingManager.getInstance(ReversePDF.this).cancelJob(toCancel);
                    hideProgress();
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    private String activeReverseJobId;
    private androidx.lifecycle.LiveData<ProcessingJobEntity> activeJobLiveData;
    private androidx.lifecycle.Observer<ProcessingJobEntity> activeJobObserver;

    private void detachActiveObserver() {
        if (activeJobLiveData != null && activeJobObserver != null) {
            activeJobLiveData.removeObserver(activeJobObserver);
        }
        activeJobLiveData = null;
        activeJobObserver = null;
    }

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (activeReverseJobId != null) {
            outState.putString("active_job_id", activeReverseJobId);
        }
    }


    private void initializeViews() {

        progressBar =
                findViewById(
                        R.id.frame_layout_progressBar
                );
        loaderLayout = findViewById(R.id.loader_layout);
        exportProgressBar = loaderLayout != null ? loaderLayout.findViewById(R.id.exportProgress) : findViewById(R.id.exportProgress);
        progressTitleTv = loaderLayout != null ? loaderLayout.findViewById(R.id.extract_progress_text) : findViewById(R.id.extract_progress_text);
        progressCountTv = loaderLayout != null ? loaderLayout.findViewById(R.id.extract_count_text) : findViewById(R.id.extract_count_text);
        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.operationLoaderView);
        if (opLoader != null) {
            opLoader.setLoaderType(com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.ROT_1);
        }
        if (loaderLayout != null) {
            View cancelBtn = loaderLayout.findViewById(R.id.btn_cancel_loader);
            if (cancelBtn != null) {
                cancelBtn.setOnClickListener(v -> {
                    String toCancel = activeReverseJobId;
                    activeReverseJobId = null;
                    if (toCancel != null) {
                        PdfProcessingManager.getInstance(ReversePDF.this).cancelJob(toCancel);
                    }
                    hideProgress();
                });
            }
        }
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


    public void startNewReverse() {
        if (isFinishing() || isDestroyed()) return;
        getSupportFragmentManager().popBackStack(
                null,
                androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE
        );
        inputFragRevPdf = new InputFrag_Rev_pdf();
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, inputFragRevPdf)
                .commit();
        setupReverseListener();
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

        String displayName = GetFileName.getFileName(this, inputUri);
        JSONObject opts = new JSONObject();
        try {
            opts.put("outputFileName", "reversed_" + System.currentTimeMillis() + ".pdf");
        } catch (Exception ignored) {
        }

        PdfProcessingManager.getInstance(this).enqueueHeavyJobWithStagingAsync(
                PdfProcessingContract.OP_REVERSE,
                Collections.singletonList(inputUri),
                Collections.singletonList(displayName != null ? displayName : "document.pdf"),
                opts.toString(),
                new PdfProcessingManager.EnqueueCallback() {
                    @Override
                    public void onEnqueued(@androidx.annotation.NonNull String jobId) {
                        if (isFinishing() || isDestroyed()) return;
                        observeReverseJob(jobId);
                    }

                    @Override
                    public void onError(@androidx.annotation.NonNull Throwable error) {
                        isProcessing = false;
                        hideProgress();
                        conversionFailed();
                        Toast.makeText(ReversePDF.this, "Failed to reverse PDF", Toast.LENGTH_SHORT).show();
                    }
                }
        );
    }

    private void observeReverseJob(String jobId) {
        detachActiveObserver();
        activeReverseJobId = jobId;
        activeJobLiveData = ProcessingJobRepository.getInstance(this).observeById(jobId);
        activeJobObserver = job -> {
            if (job == null || !jobId.equals(activeReverseJobId) || isFinishing() || isDestroyed()) return;
            String status = job.getStatus();
            if (ProcessingJobEntity.STATUS_QUEUED.equals(status)
                    || ProcessingJobEntity.STATUS_RUNNING.equals(status)) {
                isProcessing = true;
                if (progressBar == null || progressBar.getVisibility() != View.VISIBLE) {
                    showProgress();
                }
                if (exportProgressBar != null) {
                    exportProgressBar.setProgress(job.getProgress());
                }
                if (progressCountTv != null) {
                    if (job.getTotalPages() > 0) {
                        progressCountTv.setText(
                                job.getPagesDone() == 0
                                        ? String.format(getString(R.string._0_d_pages_processed), job.getTotalPages())
                                        : String.format(getString(R.string.d_d_pages_processed), job.getPagesDone(), job.getTotalPages())
                        );
                    } else {
                        progressCountTv.setText("Processing PDF...");
                    }
                }
                return;
            }

            isProcessing = false;
            activeReverseJobId = null;
            detachActiveObserver();
            if (ProcessingJobEntity.STATUS_COMPLETED.equals(status) && job.getOutputReference() != null) {
                Uri outputUri = Uri.parse(job.getOutputReference());
                AppExecutors.diskIo().execute(() -> {
                    String pdfName = GetFileName.getFileName(ReversePDF.this, outputUri);
                    long pdfSize = File_Size.getFileSize(ReversePDF.this, outputUri);
                    int pdfPages = job.getTotalPages() > 0
                            ? job.getTotalPages()
                            : Page_Count.getPdfPageCount(ReversePDF.this, outputUri);
                    FileItem pdfItem = new FileItem(pdfName, outputUri, pdfSize, pdfPages);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        hideProgress();
                        sendData(pdfItem);
                    });
                });
            } else {
                hideProgress();
                conversionFailed();
                if (ProcessingJobEntity.STATUS_FAILED.equals(status)) {
                    Toast.makeText(
                            this,
                            job.getErrorMessage() != null ? job.getErrorMessage() : "Failed to reverse PDF",
                            Toast.LENGTH_SHORT
                    ).show();
                }
            }
        };
        activeJobLiveData.observe(this, activeJobObserver);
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
                progressCountTv.setText("Processing PDF...");
            }
            loaderLayout.setVisibility(View.VISIBLE);
            loaderLayout.setFocusable(true);
            loaderLayout.setClickable(true);
            loaderLayout.bringToFront();
            loaderLayout.requestFocus();
            com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.operationLoaderView);
            if (opLoader != null) opLoader.startAnimation();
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
        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.operationLoaderView);
        if (opLoader != null) opLoader.stopAnimation();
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