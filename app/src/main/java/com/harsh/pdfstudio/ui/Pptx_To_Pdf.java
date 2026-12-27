package com.harsh.pdfstudio.ui;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.fragments.Pptx_Pdf_Inp_Frag;
import com.harsh.pdfstudio.fragments.Pptx_Pdf_Out_Frag;
import com.harsh.pdfstudio.fragments.serverDown;
import com.harsh.pdfstudio.utils.OfficeApiConfig;
import com.harsh.pdfstudio.utils.OfficeConversionClient;

public class Pptx_To_Pdf extends FontBaseActivity {
    FrameLayout progressbar;
    private OfficeConversionClient.ConversionHandle activeConversion;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.rotate_pdf_main);

        progressbar = findViewById(R.id.frame_layout_progressBar);
        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
        if (opLoader != null) {
            opLoader.setLoaderType(com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.PPT_1);
            opLoader.setAccentColorRes(R.color.pptx_primary);
        }
        View cancelConvertBtn = findViewById(R.id.btn_cancel_convert);
        if (cancelConvertBtn != null) {
            cancelConvertBtn.setOnClickListener(v -> {
                if (activeConversion != null) {
                    activeConversion.cancel();
                    activeConversion = null;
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
    }

    private void attachInputListener(Pptx_Pdf_Inp_Frag fragment) {
        fragment.onPDFCLick((uri, name) -> {
            progressbar.setVisibility(View.VISIBLE);
            com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
            if (opLoader != null) opLoader.startAnimation();
            uploadPpt(uri, name);
        });
    }

    protected void uploadPpt(Uri uri, String pptName) {
        if (activeConversion != null) {
            activeConversion.cancel();
        }
        activeConversion = OfficeConversionClient.convert(
                this,
                uri,
                pptName,
                OfficeApiConfig.DocumentType.PPTX,
                new OfficeConversionClient.ConversionCallback() {
                    @Override
                    public void onSuccess(OfficeConversionClient.ConversionResult result) {
                        if (isFinishing() || isDestroyed()) return;
                        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
                        if (opLoader != null) opLoader.stopAnimation();
                        progressbar.setVisibility(View.GONE);
                        moveON(result);
                    }

                    @Override
                    public void onNetworkError(String message) {
                        if (isFinishing() || isDestroyed()) return;
                        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
                        if (opLoader != null) opLoader.stopAnimation();
                        progressbar.setVisibility(View.GONE);
                        Toast.makeText(Pptx_To_Pdf.this, message, Toast.LENGTH_LONG).show();
                        serverDown();
                    }

                    @Override
                    public void onConversionError(String message) {
                        if (isFinishing() || isDestroyed()) return;
                        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = findViewById(R.id.convertLoaderView);
                        if (opLoader != null) opLoader.stopAnimation();
                        progressbar.setVisibility(View.GONE);
                        Toast.makeText(Pptx_To_Pdf.this, message, Toast.LENGTH_LONG).show();
                        conversionFailed();
                    }
                }
        );
    }

    @Override
    protected void onDestroy() {
        if (activeConversion != null) {
            activeConversion.cancel();
            activeConversion = null;
        }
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
