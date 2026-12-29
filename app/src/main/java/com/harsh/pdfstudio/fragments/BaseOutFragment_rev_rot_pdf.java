package com.harsh.pdfstudio.fragments;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.fragment.app.Fragment;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.Page_Count;
import com.harsh.pdfstudio.utils.SaveFile;
import com.harsh.pdfstudio.utils.ShareFiles;

public class BaseOutFragment_rev_rot_pdf extends Fragment {


    TextView pdfName;
    TextView pdfSize;
    TextView pdfPages;
    LinearLayout downloadBtn;
    LinearLayout sharePDF;
    LinearLayout backToInpFrag;
    ImageView viewPDF;
    ImageView backArrow;
    Uri pdfUri;
    String name;
    String pages;
    String size;
    TextView titleName;
    TextView titleText;
    TextView pdf_rot_rev;
    TextView pdf_down;
    TextView rot_rev_another;

    FrameLayout toolbar;

    ImageView main_image;
    ImageView pdfIcon;
    ImageView another_task;
    ImageView share;
    ImageView viewPdfIcon;
    TextView shareTextView;
    ImageView shield_image;
    TextView shield_mainText;
    TextView shield_sub_text;

    LinearLayout shieldLayout;


    public BaseOutFragment_rev_rot_pdf(int layoutID){

        super(layoutID);

    }



    @Override
    public void onViewCreated(View view , Bundle savedInstanceBundle) {

        super.onViewCreated(view,savedInstanceBundle);

        toolbar=view.findViewById(R.id.rotatePDF_toolbar);
        main_image=view.findViewById(R.id.img);
        pdfIcon=view.findViewById(R.id.pdf_icon);
        another_task=view.findViewById(R.id.rotate_another);
        share=view.findViewById(R.id.share_img);
        viewPdfIcon=view.findViewById(R.id.viewPDF_rot_pdf);
        shareTextView=view.findViewById(R.id.share_textView);
        shield_image=view.findViewById(R.id.shield_image);
        shield_mainText=view.findViewById(R.id.shield_main_text);
        shield_sub_text=view.findViewById(R.id.shield_sub_text);
        shieldLayout=view.findViewById(R.id.bottom_section_);

        com.harsh.pdfstudio.utils.WindowInsetsHelper.applyEdgeToEdgeWithBottomPadding(
                view,
                toolbar,
                2.0f,
                view.findViewById(R.id.scrollView)
        );

        pdfName = view.findViewById(R.id.pdfName_rot_pdf);
        pdfSize = view.findViewById(R.id.pdfSize_rot_pdf);
        pdfPages = view.findViewById(R.id.pdfPages_rot_pdf);
        downloadBtn = view.findViewById(R.id.download_rotate_pdf);
        sharePDF = view.findViewById(R.id.sharePDF_rotatePDF);
        backToInpFrag = view.findViewById(R.id.redirecting_inp_frag);
        viewPDF = view.findViewById(R.id.viewPDF_rot_pdf);
        backArrow = view.findViewById(R.id.back_arrow_rotate_pdf_output);
        titleName=view.findViewById(R.id.output_title);
        titleText=view.findViewById(R.id.output_title_text);
        pdf_rot_rev=view.findViewById(R.id.pdf_rev_rot_success);
        rot_rev_another=view.findViewById(R.id.rot_rev_another);
        pdf_down=view.findViewById(R.id.ready_download);


        View.OnClickListener restartOrBack = v -> {
            if (getActivity() instanceof com.harsh.pdfstudio.ui.ReversePDF) {
                ((com.harsh.pdfstudio.ui.ReversePDF) getActivity()).startNewReverse();
            } else if (getActivity() instanceof com.harsh.pdfstudio.ui.RotatePDF) {
                ((com.harsh.pdfstudio.ui.RotatePDF) getActivity()).startNewRotate();
            } else {
                requireActivity().getSupportFragmentManager().popBackStack();
            }
        };

        backToInpFrag.setOnClickListener(restartOrBack);


        Bundle bundle = getArguments();

        if (bundle != null) {

            name = bundle.getString("pdfName");
            size = bundle.getString("pdfSize");
            pages = bundle.getString("pdfPages");
            pdfUri = bundle.getParcelable("pdf_uri");
            loadData(name, size, pages);
            if (pdfUri != null) {
                int parsedPages = 1;
                try {
                    if (pages != null) parsedPages = Math.max(1, Integer.parseInt(pages.replaceAll("[^0-9]", "")));
                } catch (Exception ignored) {
                }
                String toolSource = "Rotate PDF";
                if (this instanceof Docx_Pdf_Out_Frag) {
                    toolSource = "DOC to PDF";
                } else if (this instanceof Pptx_Pdf_Out_Frag) {
                    toolSource = "PPT to PDF";
                } else if (getActivity() instanceof com.harsh.pdfstudio.ui.ReversePDF) {
                    toolSource = "Reverse PDF";
                }
                com.harsh.pdfstudio.utils.PdfOutputSettingsHelper.applyOnOutputReady(
                        this, pdfUri, name, parsedPages, size, toolSource
                );
            }
        }



        viewPDF.setOnClickListener(v -> {

            if (pdfUri == null) {
                Toast.makeText(requireContext(),
                        "No output PDF available",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }
            Intent intent = new Intent(requireContext(), PdfViewerActivity.class);
            intent.putExtra("pdf_uri", pdfUri);
            intent.putExtra("mode", "preview");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        });

        downloadBtn.setOnClickListener(v -> {

            if (pdfUri == null) {
                Toast.makeText(requireContext(), "No output PDF available", Toast.LENGTH_SHORT).show();
                return;
            }
            Context context = v.getContext();

            com.harsh.pdfstudio.utils.SavePdfDialogHelper.show(
                    context,
                    name,
                    finalFileName -> {
                        final Context appCtx = context.getApplicationContext();
                        final Uri uriToSave = pdfUri;
                        final String sizeSnapshot = size;
                        com.harsh.pdfstudio.utils.DownloadLoaderOverlay.show(this, "Downloading File...");
                        com.harsh.pdfstudio.utils.AppExecutors.diskIo().execute(() -> {
                            int pageCount = Page_Count.getPdfPageCount(appCtx, uriToSave);
                            SaveFile.savePDF(appCtx, uriToSave, finalFileName, pageCount, sizeSnapshot);
                            if (getActivity() != null) {
                                getActivity().runOnUiThread(() -> com.harsh.pdfstudio.utils.DownloadLoaderOverlay.hide(this));
                            }
                        });
                    }
            );


        });

        com.harsh.pdfstudio.utils.FragmentBackNavigationHelper.finishActivityOnBack(this, backArrow);


        sharePDF.setOnClickListener(v -> {
            if (pdfUri == null) {
                Toast.makeText(requireContext(), "No output PDF available", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                Intent intent = ShareFiles.sharePDF();
                intent.putExtra(Intent.EXTRA_STREAM, pdfUri);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, "Share PDF"));
            } catch (Exception e) {
                Toast.makeText(requireContext(), "No app available to share PDF", Toast.LENGTH_SHORT).show();
            }
        });


}


public void loadData(String name,String size,String pages){

    pdfName.setText(name);
    pdfPages.setText(pages);
    pdfSize.setText(size);

}










}
