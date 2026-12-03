package com.harsh.pdfstudio.ui;

import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import com.harsh.pdfstudio.fragments.Docx_Pdf_Inp_Frag;
import com.harsh.pdfstudio.fragments.Docx_Pdf_Out_Frag;
import com.harsh.pdfstudio.fragments.Pptx_Pdf_Out_Frag;
import com.harsh.pdfstudio.fragments.serverDown;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.utils.ApiClient;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSink;

public class Docx_to_Pdf extends FontBaseActivity {

    FrameLayout progressbar;
    private Call activeCall;

    @Override
    protected void onCreate(Bundle savedInstanceBundle){

        super.onCreate(savedInstanceBundle);

        setContentView(R.layout.rotate_pdf_main);

        progressbar=findViewById(R.id.frame_layout_progressBar);

        Docx_Pdf_Inp_Frag docxPdfInpFrag = null;
        if (savedInstanceBundle == null) {
            docxPdfInpFrag = new Docx_Pdf_Inp_Frag();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container, docxPdfInpFrag)
                    .commit();
        } else {
            androidx.fragment.app.Fragment existing =
                    getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
            if (existing instanceof Docx_Pdf_Inp_Frag) {
                docxPdfInpFrag = (Docx_Pdf_Inp_Frag) existing;
            }
        }

        if (docxPdfInpFrag != null) {
            attachInputListener(docxPdfInpFrag);
        }

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentAttached(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                            @androidx.annotation.NonNull android.content.Context context
                    ) {
                        if (f instanceof Docx_Pdf_Inp_Frag) {
                            attachInputListener((Docx_Pdf_Inp_Frag) f);
                        }
                    }
                },
                false
        );

    }

    private void attachInputListener(Docx_Pdf_Inp_Frag fragment) {
        fragment.onPDFCLick((uri, name) -> {
            progressbar.setVisibility(View.VISIBLE);
            uploadDoc(uri, name);
        });
    }

    private  void uploadDoc(Uri uri, String docName) {

        RequestBody fileBody = new RequestBody() {

            @Override
            public MediaType contentType() {
                return MediaType.parse("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            }

            @Override
            public void writeTo(BufferedSink sink) throws IOException {
                try (InputStream inputStream = getContentResolver().openInputStream(uri)) {
                    if (inputStream == null) {
                        throw new IOException("Unable to open selected document");
                    }
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = inputStream.read(buffer)) != -1) {
                        sink.write(buffer, 0, read);
                    }
                }
            }
        };

        String safeDocName = (docName == null || docName.trim().isEmpty()) ? "document.docx" : docName.trim();
        MultipartBody requestBody = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", safeDocName, fileBody)
                .build();

        Request request = new Request.Builder()
                .url("http://10.154.164.228:5291/PdfStudio/pptx-to-pdf")
                .post(requestBody)
                .build();

        if (activeCall != null) {
            activeCall.cancel();
        }
        activeCall = ApiClient.client.newCall(request);
        activeCall.enqueue(new Callback() {

            @Override
            public void onFailure(Call call, IOException e) {
                if (call.isCanceled()) return;
                e.printStackTrace();

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    progressbar.setVisibility(View.GONE);
                    Toast.makeText(Docx_to_Pdf.this, e.getMessage() != null ? e.getMessage() : "Connection failed", Toast.LENGTH_LONG).show();
                    serverDown();
                });
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try (Response resp = response) {
                    if (!resp.isSuccessful() || resp.body() == null) {
                        int code = resp.code();
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            progressbar.setVisibility(View.GONE);
                            Toast.makeText(Docx_to_Pdf.this, "Server error: " + code, Toast.LENGTH_LONG).show();
                            conversionFailed();
                        });
                        return;
                    }

                    int dot = safeDocName.lastIndexOf('.');
                    String pdfName = (dot > 0) ? safeDocName.substring(0, dot) : safeDocName;
                    File pdfFile = new File(getExternalFilesDir(null), pdfName + ".pdf");

                    try (InputStream inputStream = resp.body().byteStream();
                         FileOutputStream outputStream = new FileOutputStream(pdfFile)) {
                        byte[] buffer = new byte[8192];
                        int read;
                        while ((read = inputStream.read(buffer)) != -1) {
                            outputStream.write(buffer, 0, read);
                        }
                    }

                    Uri pdfUri = FileProvider.getUriForFile(
                            Docx_to_Pdf.this,
                            getPackageName() + ".provider",
                            pdfFile
                    );

                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        progressbar.setVisibility(View.GONE);
                        moveON(pdfUri);
                    });
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (activeCall != null) {
            activeCall.cancel();
            activeCall = null;
        }
        super.onDestroy();
    }


    private void moveON(Uri pdfUri){

       Pptx_Pdf_Out_Frag docxPdfOutFrag=new Docx_Pdf_Out_Frag(); // parent ref => child obj

        Bundle bundle=new Bundle();
        bundle.putString("pdfName", GetFileName.getFileName(this,pdfUri));
        bundle.putString("pdfSize", Byte_MB.convertByte(File_Size.getFileSize(this,pdfUri)));
        bundle.putString("pdfPages", Page_Count.getPdfPageCount(this,pdfUri)+" Pages");
        bundle.putParcelable("pdf_uri",pdfUri);
        docxPdfOutFrag.setArguments(bundle);

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container,docxPdfOutFrag)
                .addToBackStack(null)
                .commit();

    }

    private void serverDown(){

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container,new serverDown())
                .addToBackStack(null)
                .commit();

    }


    private void conversionFailed(){

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container,new ConversionFailed())
                .addToBackStack(null)
                .commit();
    }

}