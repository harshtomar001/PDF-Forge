package com.harsh.pdfstudio.ui;

import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.harsh.pdfstudio.fragments.SplitPdf_Inp_Frag;
import com.harsh.pdfstudio.fragments.SplitPdf_Out_Frag;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.Spliting_PDF;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingManager;
import com.harsh.pdfstudio.processing.engines.PdfEngineSupport;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.SharingViewModel_sp_pdf;

import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SplitPDF extends FontBaseActivity {


    ExecutorService executorService= Executors.newSingleThreadExecutor();
    Handler handler=new Handler(Looper.getMainLooper());
    FrameLayout frameLayoutProgressBar;
    TextView progressbarText;
    com.harsh.pdfstudio.custom_view.PdfOperationLoaderView operationLoaderView;

    ArrayList<FileItem> list_Of_Multiple_Pdfs;

    boolean multiplePDfs=false;

    String original_pdf_name;
    String partialOomWarning;



    @Override
    protected void onCreate(Bundle bundle){

        super.onCreate(bundle);

        setContentView(R.layout.parent_page);

        frameLayoutProgressBar=findViewById(R.id.frame_layout_progressBar);
        progressbarText=findViewById(R.id.loadingBar_textview);
        operationLoaderView=findViewById(R.id.operationLoaderView);
        if (operationLoaderView != null) {
            operationLoaderView.setLoaderType(
                    com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.SPL_2
            );
            operationLoaderView.setAccentColorRes(R.color.pink_split_pdf);
        }
        if (progressbarText != null) {
            progressbarText.setText("Splitting PDF...");
        }
        View cancelLoaderBtn = findViewById(R.id.btn_cancel_loader);
        if (cancelLoaderBtn != null) {
            cancelLoaderBtn.setOnClickListener(v -> {
                String toCancel = activeSplitJobId;
                activeSplitJobId = null;
                if (toCancel != null) {
                    PdfProcessingManager.getInstance(SplitPDF.this).cancelJob(toCancel);
                }
                if (operationLoaderView != null) operationLoaderView.stopAnimation();
                if (frameLayoutProgressBar != null) frameLayoutProgressBar.setVisibility(View.GONE);
            });
        }


        SplitPdf_Inp_Frag splitPdfInpFrag = null;
        if (bundle == null) {
            splitPdfInpFrag = new SplitPdf_Inp_Frag();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container, splitPdfInpFrag)
                    .commit();
        } else {
            androidx.fragment.app.Fragment existing =
                    getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
            if (existing instanceof SplitPdf_Inp_Frag) {
                splitPdfInpFrag = (SplitPdf_Inp_Frag) existing;
            }
        }

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentAttached(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                            @androidx.annotation.NonNull android.content.Context context
                    ) {
                        if (f instanceof SplitPdf_Inp_Frag) {
                            attachSplitInputListener((SplitPdf_Inp_Frag) f);
                        }
                    }
                },
                false
        );

        if (splitPdfInpFrag != null) {
            attachSplitInputListener(splitPdfInpFrag);
        }

        String notificationJobId = getIntent() != null
                ? getIntent().getStringExtra(PdfProcessingContract.EXTRA_RESULT_JOB_ID)
                : null;
        if (notificationJobId != null && !notificationJobId.trim().isEmpty()) {
            getIntent().removeExtra(PdfProcessingContract.EXTRA_RESULT_JOB_ID);
            observeSplitJob(notificationJobId);
        } else if (bundle != null) {
            String savedJobId = bundle.getString("active_job_id");
            if (savedJobId != null) {
                observeSplitJob(savedJobId);
            }
        }

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (activeSplitJobId != null) {
                    String toCancel = activeSplitJobId;
                    activeSplitJobId = null;
                    PdfProcessingManager.getInstance(SplitPDF.this).cancelJob(toCancel);
                    if (frameLayoutProgressBar != null) {
                        frameLayoutProgressBar.setVisibility(View.GONE);
                    }
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    private String activeSplitJobId;

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (activeSplitJobId != null) {
            outState.putString("active_job_id", activeSplitJobId);
        }
    }

    public interface SplitTaskCallback {
        void onResult(Uri outputUri, ArrayList<FileItem> multiplePdfs, boolean cancelled, boolean failed);
    }

    public static void executeSplitTask(
            android.content.Context appContext,
            Uri pdfUri,
            int fromPage,
            int toPage,
            boolean multiplePdfs,
            SplitTaskCallback callback) {
        Uri outputUri = null;
        ArrayList<FileItem> multipleList = null;
        boolean cancelled = false;
        boolean failed = false;
        try {
            if (multiplePdfs) {
                multipleList = Spliting_PDF.getIndividualPDFs(appContext, pdfUri);
                failed = (multipleList == null || multipleList.isEmpty());
            } else {
                outputUri = Spliting_PDF.getSplitPDF(appContext, pdfUri, fromPage, toPage);
                failed = (outputUri == null);
            }
        } catch (RuntimeException | OutOfMemoryError e) {
            if (e.getCause() instanceof java.io.InterruptedIOException
                    || Thread.currentThread().isInterrupted()) {
                Thread.currentThread().interrupt();
                cancelled = true;
            } else {
                failed = true;
            }
        }
        if (callback != null) {
            callback.onResult(outputUri, multipleList, cancelled, failed);
        }
    }

    private void attachSplitInputListener(SplitPdf_Inp_Frag splitPdfInpFrag) {
        splitPdfInpFrag.onSplitPDFClick((pdfUri, fromPage, toPage, original_PDF_Name) -> {
            multiplePDfs = (fromPage == Integer.MIN_VALUE && toPage == Integer.MIN_VALUE);
            original_pdf_name = original_PDF_Name;
            frameLayoutProgressBar.setVisibility(View.VISIBLE);
            if (operationLoaderView != null) operationLoaderView.startAnimation();

            JSONObject opts = new JSONObject();
            try {
                opts.put("splitIndividual", multiplePDfs);
                opts.put("fromPage", fromPage);
                opts.put("toPage", toPage);
                opts.put("originalPdfName", original_PDF_Name != null ? original_PDF_Name : "document.pdf");
            } catch (Exception ignored) {
            }

            PdfProcessingManager.getInstance(this).enqueueHeavyJobWithStagingAsync(
                    PdfProcessingContract.OP_SPLIT,
                    Collections.singletonList(pdfUri),
                    Collections.singletonList(original_PDF_Name != null ? original_PDF_Name : "document.pdf"),
                    opts.toString(),
                    new PdfProcessingManager.EnqueueCallback() {
                        @Override
                        public void onEnqueued(@androidx.annotation.NonNull String jobId) {
                            if (isFinishing() || isDestroyed()) return;
                            observeSplitJob(jobId);
                        }

                        @Override
                        public void onError(@androidx.annotation.NonNull Throwable error) {
                            if (isFinishing() || isDestroyed()) return;
                            frameLayoutProgressBar.setVisibility(View.GONE);
                            android.widget.Toast.makeText(SplitPDF.this, "Failed to split PDF", android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }
            );
        });
    }

    private void observeSplitJob(String jobId) {
        activeSplitJobId = jobId;
        ProcessingJobRepository.getInstance(this).observeById(jobId).observe(this, job -> {
            if (job == null || isFinishing() || isDestroyed()) return;
            String status = job.getStatus();
            if (ProcessingJobEntity.STATUS_QUEUED.equals(status)
                    || ProcessingJobEntity.STATUS_RUNNING.equals(status)) {
                frameLayoutProgressBar.setVisibility(View.VISIBLE);
                if (operationLoaderView != null) operationLoaderView.startAnimation();
                if (progressbarText != null) {
                    JSONObject runningOpts = PdfEngineSupport.parseOptions(job.getOptionsJson());
                    boolean isMultiRunning = runningOpts.optBoolean("splitIndividual", false);
                    if (isMultiRunning && job.getTotalPages() > 0) {
                        progressbarText.setText(
                                job.getPagesDone() + " / " + job.getTotalPages() + " PDFs created"
                        );
                    } else {
                        progressbarText.setText("Processing PDF...");
                    }
                }
                return;
            }

            if (jobId.equals(activeSplitJobId)) {
                activeSplitJobId = null;
            }
            JSONObject opts = PdfEngineSupport.parseOptions(job.getOptionsJson());
            boolean isMulti = opts.optBoolean("splitIndividual", false);
            int fromPage = opts.optInt("fromPage", 1);
            int toPage = opts.optInt("toPage", 1);
            String origName = opts.optString("originalPdfName", original_pdf_name);
            multiplePDfs = isMulti;
            original_pdf_name = origName;

            if (ProcessingJobEntity.STATUS_COMPLETED.equals(status) && job.getOutputReference() != null) {
                partialOomWarning = null;
                if (isMulti) {
                    AppExecutors.diskIo().execute(() -> {
                        ArrayList<FileItem> items = new ArrayList<>();
                        String oomNotice = null;
                        try {
                            String rawRef = job.getOutputReference().trim();
                            JSONArray arr;
                            if (rawRef.startsWith("{")) {
                                JSONObject obj = new JSONObject(rawRef);
                                arr = obj.optJSONArray("uris");
                                if (obj.optBoolean("partialOom", false)) {
                                    oomNotice = obj.optString("warningMessage",
                                            "Due to low memory (OOM), the rest of the PDFs were not created.");
                                }
                            } else {
                                arr = new JSONArray(rawRef);
                            }
                            if (arr != null) {
                                for (int i = 0; i < arr.length(); i++) {
                                    Uri u = Uri.parse(arr.getString(i));
                                    String name = GetFileName.getFileName(SplitPDF.this, u);
                                    long size = File_Size.getFileSize(SplitPDF.this, u);
                                    int pages = Page_Count.getPdfPageCount(SplitPDF.this, u);
                                    items.add(new FileItem(name, u, size, pages));
                                }
                            }
                        } catch (Exception ignored) {
                        }
                        final String finalOomNotice = oomNotice;
                        handler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            list_Of_Multiple_Pdfs = items;
                            partialOomWarning = finalOomNotice;
                            if (operationLoaderView != null) operationLoaderView.stopAnimation();
                            frameLayoutProgressBar.setVisibility(View.GONE);
                            if (items.isEmpty()) {
                                android.widget.Toast.makeText(this, "Failed to split PDF", android.widget.Toast.LENGTH_SHORT).show();
                                return;
                            }
                            moveOn(null, fromPage, toPage);
                        });
                    });
                } else {
                    Uri outUri = Uri.parse(job.getOutputReference());
                    if (operationLoaderView != null) operationLoaderView.stopAnimation();
                    frameLayoutProgressBar.setVisibility(View.GONE);
                    moveOn(outUri, fromPage, toPage);
                }
            } else {
                if (operationLoaderView != null) operationLoaderView.stopAnimation();
                frameLayoutProgressBar.setVisibility(View.GONE);
                if (ProcessingJobEntity.STATUS_FAILED.equals(status)) {
                    android.widget.Toast.makeText(this, "Failed to split PDF", android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        executorService.shutdownNow();
        super.onDestroy();
    }



    private void moveOn(Uri outputUri , int fromPage,int toPage){

        SplitPdf_Out_Frag splitPdfOutFrag=new SplitPdf_Out_Frag();

        Bundle bundle=new Bundle();


        if (multiplePDfs){

            SharingViewModel_sp_pdf viewModel= new ViewModelProvider(this).get(SharingViewModel_sp_pdf.class);

            viewModel.setFileList(list_Of_Multiple_Pdfs);
            bundle.putBoolean("multiple_Pdfs",true);
            if (partialOomWarning != null && !partialOomWarning.trim().isEmpty()) {
                bundle.putString("partial_oom_warning", partialOomWarning);
            }


        }
        else {

            bundle.putBoolean("multiple_Pdfs",false);
            bundle.putParcelable("Singleton_pdfUri",outputUri);
//            Log.d("nnnsfd",outputUri+"");
            bundle.putString("fromPage",fromPage+"");
            bundle.putString("toPage",toPage+"");
            bundle.putString("originalPdfName",original_pdf_name);



        }

        splitPdfOutFrag.setArguments(bundle);

        getSupportFragmentManager().beginTransaction()
                .replace(R.id.Fragment_container,splitPdfOutFrag)
                .addToBackStack(null)
                .commit();


    }

}
