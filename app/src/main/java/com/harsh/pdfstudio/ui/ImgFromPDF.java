package com.harsh.pdfstudio.ui;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import com.harsh.pdfstudio.fragments.InpFrag_ImgFromPDF;
import com.harsh.pdfstudio.fragments.OutFrag_ImgFromPDF;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.ExtractPDF;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingManager;
import com.harsh.pdfstudio.processing.engines.PdfEngineSupport;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import com.harsh.pdfstudio.utils.GetFileName;

import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class ImgFromPDF extends FontBaseActivity {

    TextView  countImgExtracted;
    InpFrag_ImgFromPDF inpFragImgFromPDF;
    ExecutorService service= Executors.newSingleThreadExecutor();
    Handler handler=new Handler(Looper.getMainLooper());

    ProgressBar progressBar ;

    LinearLayout loader_layout;


    @Override
    protected void onCreate(Bundle savedInstanceState){

        super.onCreate(savedInstanceState);

        setContentView(R.layout.rotate_pdf_main); // just using for  parent  layout // actual page handles in fragment


        loader_layout = findViewById(R.id.loader_layout);
        progressBar = loader_layout != null ? loader_layout.findViewById(R.id.exportProgress) : findViewById(R.id.exportProgress);
        countImgExtracted = loader_layout != null ? loader_layout.findViewById(R.id.extract_count_text) : findViewById(R.id.extract_count_text);
        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = loader_layout != null ? loader_layout.findViewById(R.id.operationLoaderView) : null;
        if (opLoader != null) {
            opLoader.setLoaderType(com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.IMG_1);
            opLoader.setAccentColorRes(R.color.blue_color);
        }
        if (loader_layout != null) {
            View cancelBtn = loader_layout.findViewById(R.id.btn_cancel_loader);
            if (cancelBtn != null) {
                cancelBtn.setOnClickListener(v -> {
                    String toCancel = activeExtractJobId;
                    activeExtractJobId = null;
                    detachActiveObserver();
                    if (toCancel != null) {
                        PdfProcessingManager.getInstance(ImgFromPDF.this).cancelJob(toCancel);
                    }
                    hideProgressBar();
                });
            }
        }


        if (savedInstanceState==null){
            inpFragImgFromPDF = new InpFrag_ImgFromPDF();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container,inpFragImgFromPDF).commit();
        } else {
            androidx.fragment.app.Fragment existing =
                    getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
            if (existing instanceof InpFrag_ImgFromPDF) {
                inpFragImgFromPDF = (InpFrag_ImgFromPDF) existing;
            }
        }

        if (inpFragImgFromPDF != null) {
            attachInputListener(inpFragImgFromPDF);
        }

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentAttached(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                            @androidx.annotation.NonNull android.content.Context context
                    ) {
                        if (f instanceof InpFrag_ImgFromPDF) {
                            attachInputListener((InpFrag_ImgFromPDF) f);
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
            observeExtractJob(notificationJobId);
        } else if (savedInstanceState != null) {
            String savedJobId = savedInstanceState.getString("active_job_id");
            if (savedJobId != null) {
                observeExtractJob(savedJobId);
            }
        }

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (activeExtractJobId != null) {
                    String toCancel = activeExtractJobId;
                    activeExtractJobId = null;
                    detachActiveObserver();
                    PdfProcessingManager.getInstance(ImgFromPDF.this).cancelJob(toCancel);
                    hideProgressBar();
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });
    }

    private String activeExtractJobId;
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
        if (activeExtractJobId != null) {
            outState.putString("active_job_id", activeExtractJobId);
        }
    }

    public void restartExtractionFlow() {
        getSupportFragmentManager().clearBackStack(null);
        inpFragImgFromPDF = new InpFrag_ImgFromPDF();
        attachInputListener(inpFragImgFromPDF);
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, inpFragImgFromPDF)
                .commit();
    }

    private void attachInputListener(InpFrag_ImgFromPDF fragment) {
        fragment.setOnClickExtractImage(
                (first, last, uri, format, quality) -> {

                    showProgressBar();
                    progressBar.setProgress(0);

                    String pdfName = GetFileName.getFileName(this, uri);
                    int totalPages = Math.max(1, last - first + 1);
                    countImgExtracted.setText("0 / " + totalPages + " pages processed");

                    JSONObject opts = new JSONObject();
                    try {
                        opts.put("firstPage", first);
                        opts.put("lastPage", last);
                        opts.put("format", format);
                        opts.put("quality", quality);
                        opts.put("threadCount", 2);
                        opts.put("pdfName", pdfName != null ? pdfName : "document.pdf");
                    } catch (Exception ignored) {
                    }

                    PdfProcessingManager.getInstance(this).enqueueHeavyJobWithStagingAsync(
                            PdfProcessingContract.OP_EXTRACT_IMAGES,
                            Collections.singletonList(uri),
                            Collections.singletonList(pdfName != null ? pdfName : "document.pdf"),
                            opts.toString(),
                            new PdfProcessingManager.EnqueueCallback() {
                                @Override
                                public void onEnqueued(@androidx.annotation.NonNull String jobId) {
                                    if (isFinishing() || isDestroyed()) return;
                                    observeExtractJob(jobId);
                                }

                                @Override
                                public void onError(@androidx.annotation.NonNull Throwable error) {
                                    if (isFinishing() || isDestroyed()) return;
                                    hideProgressBar();
                                    conversionFailed();
                                }
                            }
                    );
                });
    }

    private void observeExtractJob(String jobId) {
        detachActiveObserver();
        activeExtractJobId = jobId;
        activeJobLiveData = ProcessingJobRepository.getInstance(this).observeById(jobId);
        activeJobObserver = job -> {
            if (job == null || !jobId.equals(activeExtractJobId) || isFinishing() || isDestroyed()) {
                return;
            }
            String status = job.getStatus();
            if (ProcessingJobEntity.STATUS_QUEUED.equals(status)
                    || ProcessingJobEntity.STATUS_RUNNING.equals(status)) {
                showProgressBar();
                if (progressBar != null) {
                    progressBar.setProgress(job.getProgress());
                }
                if (countImgExtracted != null) {
                    if (job.getTotalPages() > 0) {
                        countImgExtracted.setText(job.getPagesDone() + " / " + job.getTotalPages() + " pages processed");
                    } else {
                        countImgExtracted.setText("Processing PDF...");
                    }
                }
                return;
            }

            activeExtractJobId = null;
            detachActiveObserver();
            hideProgressBar();

            if (ProcessingJobEntity.STATUS_COMPLETED.equals(status) && job.getOutputReference() != null) {
                ArrayList<Uri> finalList = new ArrayList<>();
                try {
                    JSONArray arr = new JSONArray(job.getOutputReference());
                    for (int i = 0; i < arr.length(); i++) {
                        finalList.add(Uri.parse(arr.getString(i)));
                    }
                } catch (Exception ignored) {
                }

                if (finalList.isEmpty()) {
                    conversionFailed();
                    return;
                }

                JSONObject opts = PdfEngineSupport.parseOptions(job.getOptionsJson());
                String format = opts.optString("format", "PNG");
                String pdfName = opts.optString("pdfName", "document.pdf");
                if ("Original Format".equals(format)) {
                    openOutputFragment(finalList, "JPG", pdfName);
                } else {
                    openOutputFragment(finalList, format, pdfName);
                }
            } else if (ProcessingJobEntity.STATUS_FAILED.equals(status)) {
                conversionFailed();
            }
        };
        activeJobLiveData.observe(this, activeJobObserver);
    }

    public void  showProgressBar(){
        if (loader_layout == null) return;
        loader_layout.setVisibility(View.VISIBLE);
        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = loader_layout != null ? loader_layout.findViewById(R.id.operationLoaderView) : null;
        if (opLoader != null) opLoader.startAnimation();
    }

    public void hideProgressBar(){
        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = loader_layout != null ? loader_layout.findViewById(R.id.operationLoaderView) : null;
        if (opLoader != null) opLoader.stopAnimation();
        if (loader_layout == null) return;
        loader_layout.setVisibility(View.GONE);
    }


    private void  openOutputFragment(ArrayList<Uri> list,String format, String fileName){
        if (isFinishing() || isDestroyed() || getSupportFragmentManager().isStateSaved()) {
            return;
        }

        OutFrag_ImgFromPDF outputFragment=new OutFrag_ImgFromPDF();

        ArrayList<String> list1=new ArrayList<>();

        for (Uri uri:list){

            list1.add(uri.toString());

        }


        Bundle bundle=new Bundle();

        bundle.putStringArrayList("list",list1);
        bundle.putString("format",format);
        bundle.putString("fileName",fileName);

        outputFragment.setArguments(bundle);

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container,outputFragment)
                .addToBackStack(null)
                .commit();

    }

    private void conversionFailed(){
        if (isFinishing() || isDestroyed() || getSupportFragmentManager().isStateSaved()) {
            return;
        }

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container,
                        new ConversionFailed("for_pdf_operation"))
                .addToBackStack(null)
                .commit();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        service.shutdownNow();
        super.onDestroy();
    }

}
