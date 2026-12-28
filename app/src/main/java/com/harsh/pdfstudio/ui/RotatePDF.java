package com.harsh.pdfstudio.ui;


import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import com.harsh.pdfstudio.fragments.InputFrag_Rotate_pdf;
import com.harsh.pdfstudio.fragments.Output_Frag_Rotate_pdf;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.RotatingPDF;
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
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


public class RotatePDF extends FontBaseActivity {

    private FrameLayout frameProgress;
    private LinearLayout loaderLayout;
    private ProgressBar exportProgressBar;
    private TextView progressTitleTv;
    private TextView progressCountTv;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private final Handler handler =
            new Handler(Looper.getMainLooper());

    private InputFrag_Rotate_pdf inputFragment;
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
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        setContentView(R.layout.rotate_pdf_main);

        frameProgress = findViewById(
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
                    String toCancel = activeRotateJobId;
                    activeRotateJobId = null;
                    if (toCancel != null) {
                        PdfProcessingManager.getInstance(RotatePDF.this).cancelJob(toCancel);
                    }
                    stopLoading();
                });
            }
        }


        if (savedInstanceState == null) {
            inputFragment = new InputFrag_Rotate_pdf();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(
                            R.id.Fragment_container,
                            inputFragment
                    )
                    .commit();
        } else {
            androidx.fragment.app.Fragment existing =
                    getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
            if (existing instanceof InputFrag_Rotate_pdf) {
                inputFragment = (InputFrag_Rotate_pdf) existing;
            }
        }

        if (inputFragment != null) {
            attachRotateListener(inputFragment);
        }

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentAttached(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                            @androidx.annotation.NonNull android.content.Context context
                    ) {
                        if (f instanceof InputFrag_Rotate_pdf) {
                            attachRotateListener((InputFrag_Rotate_pdf) f);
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
            observeRotateJob(notificationJobId);
        } else if (savedInstanceState != null) {
            String savedJobId = savedInstanceState.getString("active_job_id");
            if (savedJobId != null) {
                observeRotateJob(savedJobId);
            }
        }

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (activeRotateJobId != null) {
                    String toCancel = activeRotateJobId;
                    activeRotateJobId = null;
                    PdfProcessingManager.getInstance(RotatePDF.this).cancelJob(toCancel);
                    stopLoading();
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    private String activeRotateJobId;

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (activeRotateJobId != null) {
            outState.putString("active_job_id", activeRotateJobId);
        }
    }

    private void attachRotateListener(InputFrag_Rotate_pdf fragment) {
        fragment.setOnRotatePDF((list, rotationDegrees) -> {

            if (list == null || list.isEmpty()) {
                return;
            }

            FileItem inputItem = list.get(0);
            startLoading(inputItem.getPageCount());

            JSONObject opts = new JSONObject();
            try {
                opts.put("rotationDegrees", rotationDegrees);
                opts.put("outputFileName", com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("rotated_"));
            } catch (Exception ignored) {
            }

            PdfProcessingManager.getInstance(this).enqueueHeavyJobWithStagingAsync(
                    PdfProcessingContract.OP_ROTATE,
                    Collections.singletonList(inputItem.getUri()),
                    Collections.singletonList(inputItem.getName()),
                    opts.toString(),
                    new PdfProcessingManager.EnqueueCallback() {
                        @Override
                        public void onEnqueued(@androidx.annotation.NonNull String jobId) {
                            if (isFinishing() || isDestroyed()) return;
                            observeRotateJob(jobId);
                        }

                        @Override
                        public void onError(@androidx.annotation.NonNull Throwable error) {
                            showConversionError(error.getMessage());
                        }
                    }
            );
        });
    }

    private void observeRotateJob(String jobId) {
        detachActiveObserver();
        activeRotateJobId = jobId;
        activeJobLiveData = ProcessingJobRepository.getInstance(this).observeById(jobId);
        activeJobObserver = job -> {
            if (job == null || !jobId.equals(activeRotateJobId) || isFinishing() || isDestroyed()) return;
            String status = job.getStatus();
            if (ProcessingJobEntity.STATUS_QUEUED.equals(status)
                    || ProcessingJobEntity.STATUS_RUNNING.equals(status)) {
                if ((loaderLayout != null && loaderLayout.getVisibility() != View.VISIBLE)
                        && (frameProgress == null || frameProgress.getVisibility() != View.VISIBLE)) {
                    startLoading(job.getTotalPages());
                }
                if (exportProgressBar != null) {
                    exportProgressBar.setProgress(job.getProgress());
                }
                if (progressCountTv != null && job.getTotalPages() > 0) {
                    progressCountTv.setText(
                            job.getPagesDone() == 0
                                    ? String.format(getString(R.string._0_d_pages_processed), job.getTotalPages())
                                    : String.format(getString(R.string.d_d_pages_processed), job.getPagesDone(), job.getTotalPages())
                    );
                }
                return;
            }

            activeRotateJobId = null;
            detachActiveObserver();
            if (ProcessingJobEntity.STATUS_COMPLETED.equals(status) && job.getOutputReference() != null) {
                Uri outputUri = Uri.parse(job.getOutputReference());
                AppExecutors.diskIo().execute(() -> {
                    String pdfName = GetFileName.getFileName(RotatePDF.this, outputUri);
                    long pdfSize = File_Size.getFileSize(RotatePDF.this, outputUri);
                    int pdfPages = job.getTotalPages() > 0
                            ? job.getTotalPages()
                            : Page_Count.getPdfPageCount(RotatePDF.this, outputUri);
                    FileItem outputItem = new FileItem(pdfName, outputUri, pdfSize, pdfPages);
                    handler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        stopLoading();
                        sendData(outputItem);
                    });
                });
            } else if (ProcessingJobEntity.STATUS_CANCELLED.equals(status)) {
                stopLoading();
                conversionFailed();
            } else if (ProcessingJobEntity.STATUS_FAILED.equals(status)) {
                showConversionError(job.getErrorMessage());
            }
        };
        activeJobLiveData.observe(this, activeJobObserver);
    }


    private void startLoading(int initialTotalPages) {
        if (loaderLayout != null) {
            if (exportProgressBar != null) {
                exportProgressBar.setProgress(0);
            }
            if (progressTitleTv != null) {
                progressTitleTv.setText("Rotating PDF...");
            }
            if (progressCountTv != null) {
                progressCountTv.setText(
                        initialTotalPages > 0
                                ? String.format(getString(R.string._0_d_pages_processed), initialTotalPages)
                                : "Processing PDF..."
                );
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

        frameProgress.bringToFront();

        frameProgress.setVisibility(
                View.VISIBLE
        );
    }


    private void stopLoading() {
        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.operationLoaderView);
        if (opLoader != null) opLoader.stopAnimation();
        if (loaderLayout != null) {
            loaderLayout.setVisibility(View.GONE);
        }
        if (frameProgress != null) {
            frameProgress.setVisibility(
                    View.GONE
            );
        }
    }


    private void showConversionError(
            String message
    ) {

        handler.post(() -> {
            if (isFinishing() || isDestroyed()) return;

            stopLoading();

            conversionFailed();

            Toast.makeText(
                    RotatePDF.this,
                    message == null
                            ? "Cannot rotate PDF"
                            : message,
                    Toast.LENGTH_SHORT
            ).show();

        });
    }


    public void startNewRotate() {
        if (isFinishing() || isDestroyed()) return;
        getSupportFragmentManager().popBackStack(
                null,
                androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE
        );
        inputFragment = new InputFrag_Rotate_pdf();
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, inputFragment)
                .commit();
    }

    private void sendData(FileItem pdfItem) {

        Output_Frag_Rotate_pdf outputFragment =
                new Output_Frag_Rotate_pdf();


        Bundle bundle = new Bundle();

        bundle.putParcelable(
                "pdf_uri",
                pdfItem.getUri()
        );

        bundle.putString(
                "pdfName",
                pdfItem.getName()
        );

        bundle.putString(
                "pdfPages",
                pdfItem.getPageCount() + " Pages"
        );

        bundle.putString(
                "pdfSize",
                Byte_MB.convertByte(
                        pdfItem.getFileSize()
                )
        );


        outputFragment.setArguments(bundle);


        getSupportFragmentManager()
                .beginTransaction()
                .replace(
                        R.id.Fragment_container,
                        outputFragment
                )
                .addToBackStack(null)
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
                .addToBackStack(null)
                .commit();
    }


    @Override
    protected void onDestroy() {

        super.onDestroy();

        executor.shutdownNow();
    }
}