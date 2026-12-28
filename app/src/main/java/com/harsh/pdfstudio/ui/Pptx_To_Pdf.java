package com.harsh.pdfstudio.ui;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.fragments.Pptx_Pdf_Inp_Frag;
import com.harsh.pdfstudio.fragments.Pptx_Pdf_Out_Frag;
import com.harsh.pdfstudio.fragments.serverDown;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingManager;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.OfficeApiConfig;
import com.harsh.pdfstudio.utils.OfficeConversionClient;
import com.harsh.pdfstudio.utils.Page_Count;

import org.json.JSONObject;

import java.util.Collections;

public class Pptx_To_Pdf extends FontBaseActivity {
    FrameLayout progressbar;
    TextView progressBarText;
    private String activeJobId;
    private androidx.lifecycle.LiveData<ProcessingJobEntity> activeJobLiveData;
    private androidx.lifecycle.Observer<ProcessingJobEntity> activeJobObserver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.rotate_pdf_main);

        progressbar = findViewById(R.id.frame_layout_progressBar);
        progressBarText = findViewById(R.id.progressBar_textview);
        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
        if (opLoader != null) {
            opLoader.setLoaderType(com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.PPT_1);
            opLoader.setAccentColorRes(R.color.pptx_primary);
        }
        View cancelConvertBtn = findViewById(R.id.btn_cancel_convert);
        if (cancelConvertBtn != null) {
            cancelConvertBtn.setOnClickListener(v -> {
                String toCancel = activeJobId;
                activeJobId = null;
                detachActiveObserver();
                if (toCancel != null) {
                    PdfProcessingManager.getInstance(Pptx_To_Pdf.this).cancelJob(toCancel);
                }
                if (opLoader != null) opLoader.stopAnimation();
                if (progressbar != null) progressbar.setVisibility(View.GONE);
            });
        }

        Pptx_Pdf_Inp_Frag pptxPdfInpFrag = null;
        if (savedInstanceState == null) {
            pptxPdfInpFrag = new Pptx_Pdf_Inp_Frag();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container, pptxPdfInpFrag)
                    .commit();
        } else {
            androidx.fragment.app.Fragment existing =
                    getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
            if (existing instanceof Pptx_Pdf_Inp_Frag) {
                pptxPdfInpFrag = (Pptx_Pdf_Inp_Frag) existing;
            }
        }

        if (pptxPdfInpFrag != null) {
            attachInputListener(pptxPdfInpFrag);
        }

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentAttached(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                            @androidx.annotation.NonNull android.content.Context context
                    ) {
                        if (f instanceof Pptx_Pdf_Inp_Frag) {
                            attachInputListener((Pptx_Pdf_Inp_Frag) f);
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
            observePptxJob(notificationJobId);
        } else if (savedInstanceState != null) {
            String savedJobId = savedInstanceState.getString("active_job_id");
            if (savedJobId != null) {
                observePptxJob(savedJobId);
            }
        }
    }

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (activeJobId != null) {
            outState.putString("active_job_id", activeJobId);
        }
    }

    private void attachInputListener(Pptx_Pdf_Inp_Frag fragment) {
        fragment.onPDFCLick((uri, name) -> {
            progressbar.setVisibility(View.VISIBLE);
            if (progressBarText != null) progressBarText.setText("Uploading presentation to server...");
            com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
            if (opLoader != null) opLoader.startAnimation();
            uploadPpt(uri, name);
        });
    }

    protected void uploadPpt(Uri uri, String pptName) {
        String safeName = (pptName == null || pptName.trim().isEmpty())
                ? OfficeApiConfig.DocumentType.PPTX.defaultFileName
                : pptName.trim();
        JSONObject opts = new JSONObject();
        try {
            opts.put("docType", "PPTX");
            opts.put("fileName", safeName);
        } catch (Exception ignored) {
        }

        PdfProcessingManager.getInstance(this).enqueueHeavyJobWithStagingAsync(
                PdfProcessingContract.OP_PPTX_TO_PDF,
                Collections.singletonList(uri),
                Collections.singletonList(safeName),
                opts.toString(),
                new PdfProcessingManager.EnqueueCallback() {
                    @Override
                    public void onEnqueued(@androidx.annotation.NonNull String jobId) {
                        if (isFinishing() || isDestroyed()) return;
                        observePptxJob(jobId);
                    }

                    @Override
                    public void onError(@androidx.annotation.NonNull Throwable error) {
                        if (isFinishing() || isDestroyed()) return;
                        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
                        if (opLoader != null) opLoader.stopAnimation();
                        progressbar.setVisibility(View.GONE);
                        Toast.makeText(Pptx_To_Pdf.this,
                                error.getMessage() != null ? error.getMessage() : "Conversion failed",
                                Toast.LENGTH_LONG).show();
                        conversionFailed();
                    }
                }
        );
    }

    private void detachActiveObserver() {
        if (activeJobLiveData != null && activeJobObserver != null) {
            activeJobLiveData.removeObserver(activeJobObserver);
        }
        activeJobLiveData = null;
        activeJobObserver = null;
    }

    private void observePptxJob(String jobId) {
        detachActiveObserver();
        activeJobId = jobId;
        activeJobLiveData = ProcessingJobRepository.getInstance(this).observeById(jobId);
        activeJobObserver = job -> {
            if (job == null || !jobId.equals(activeJobId) || isFinishing() || isDestroyed()) return;
            String status = job.getStatus();
            if (ProcessingJobEntity.STATUS_QUEUED.equals(status)
                    || ProcessingJobEntity.STATUS_RUNNING.equals(status)) {
                progressbar.setVisibility(View.VISIBLE);
                com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
                if (opLoader != null) opLoader.startAnimation();
                if (progressBarText != null) {
                    int pct = job.getProgress();
                    boolean usingFallback = job.getPagesDone() > 0 && job.getTotalPages() == 0;
                    if (usingFallback && pct < 80) {
                        progressBarText.setText("Primary server unavailable. Switching to backup server...");
                    } else if (pct < 35) {
                        progressBarText.setText("Uploading presentation to server...");
                    } else if (pct < 80) {
                        progressBarText.setText("Converting to PDF...");
                    } else {
                        progressBarText.setText("Finalizing PDF...");
                    }
                }
                return;
            }

            activeJobId = null;
            detachActiveObserver();

            if (ProcessingJobEntity.STATUS_COMPLETED.equals(status) && job.getOutputReference() != null) {
                Uri outputUri = Uri.parse(job.getOutputReference());
                AppExecutors.diskIo().execute(() -> {
                    String name = GetFileName.getFileName(Pptx_To_Pdf.this, outputUri);
                    String size = Byte_MB.convertByte(File_Size.getFileSize(Pptx_To_Pdf.this, outputUri));
                    int pages = job.getTotalPages() > 0
                            ? job.getTotalPages()
                            : Page_Count.getPdfPageCount(Pptx_To_Pdf.this, outputUri);
                    OfficeConversionClient.ConversionResult result =
                            new OfficeConversionClient.ConversionResult(outputUri, name, size, pages + " Pages");
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
                        if (opLoader != null) opLoader.stopAnimation();
                        progressbar.setVisibility(View.GONE);
                        moveON(result);
                    });
                });
            } else {
                com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
                if (opLoader != null) opLoader.stopAnimation();
                progressbar.setVisibility(View.GONE);
                if (ProcessingJobEntity.STATUS_FAILED.equals(status)) {
                    String msg = job.getErrorMessage() != null ? job.getErrorMessage() : "Conversion failed";
                    Toast.makeText(Pptx_To_Pdf.this, msg, Toast.LENGTH_LONG).show();
                    if (PdfProcessingContract.ERR_NETWORK.equals(job.getErrorCode())) {
                        serverDown();
                    } else {
                        conversionFailed();
                    }
                }
            }
        };
        activeJobLiveData.observe(this, activeJobObserver);
    }

    @Override
    protected void onDestroy() {
        detachActiveObserver();
        super.onDestroy();
    }

    private void moveON(OfficeConversionClient.ConversionResult result) {
        Pptx_Pdf_Out_Frag pptxPdfOutFrag = new Pptx_Pdf_Out_Frag();
        Bundle bundle = new Bundle();
        bundle.putString("pdfName", result.pdfName);
        bundle.putString("pdfSize", result.pdfSize);
        bundle.putString("pdfPages", result.pdfPagesLabel);
        bundle.putParcelable("pdf_uri", result.pdfUri);
        pptxPdfOutFrag.setArguments(bundle);

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, pptxPdfOutFrag)
                .addToBackStack(null)
                .commit();
    }

    private void serverDown() {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, new serverDown())
                .addToBackStack(null)
                .commit();
    }

    private void conversionFailed() {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, new ConversionFailed())
                .addToBackStack(null)
                .commit();
    }
}
