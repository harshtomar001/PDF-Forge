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
    WebView loader;

    ArrayList<FileItem> list_Of_Multiple_Pdfs;

    boolean multiplePDfs=false;

    String original_pdf_name;



    @Override
    protected void onCreate(Bundle bundle){

        super.onCreate(bundle);

        setContentView(R.layout.parent_page);

        frameLayoutProgressBar=findViewById(R.id.frame_layout_progressBar);
        progressbarText=findViewById(R.id.loadingBar_textview);
        loader=findViewById(R.id.webViewLoadingBar);


        loader.getSettings().setJavaScriptEnabled(true);
        loader.setBackgroundColor(Color.TRANSPARENT);

        loader.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                loader.evaluateJavascript("setOperation('convert');", null);
            }
        });

        loader.loadUrl("file:///android_asset/pdf_loader.html");
        loader.setVerticalScrollBarEnabled(false);
        loader.setHorizontalScrollBarEnabled(false);

        loader.evaluateJavascript(
                "setOperation('convert'); startAnim();",
                null
        );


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

            executorService.execute(() -> executeSplitTask(
                    getApplicationContext(),
                    pdfUri,
                    fromPage,
                    toPage,
                    multiplePDfs,
                    (outputUri, multipleList, cancelled, failed) -> {
                        if (multiplePDfs && multipleList != null) {
                            list_Of_Multiple_Pdfs = multipleList;
                        }
                        handler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            loader.evaluateJavascript("completeAnim();", null);

                            handler.postDelayed(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                frameLayoutProgressBar.setVisibility(View.GONE);
                                if (cancelled) {
                                    return;
                                }
                                if (failed) {
                                    android.widget.Toast.makeText(this, "Failed to split PDF", android.widget.Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                moveOn(outputUri, fromPage, toPage);
                            }, 1600);
                        });
                    }
            ));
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
