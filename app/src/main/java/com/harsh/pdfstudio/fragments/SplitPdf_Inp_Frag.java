package com.harsh.pdfstudio.fragments;

import static android.app.Activity.RESULT_OK;
import android.content.Intent;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.slider.RangeSlider;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.Split_PDF_Adap_1;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.FloatingRangeInputHelper;
import com.harsh.pdfstudio.utils.PDF_Picker;
import com.harsh.pdfstudio.utils.PdfRendererLock;
import com.vertlix.utils.pdf.Page_Count;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;


public class SplitPdf_Inp_Frag extends Fragment {

    ImageView backArrow;
    ActivityResultLauncher<Intent> pdfLauncher;

    ArrayList<Integer> pdfPages=new ArrayList<>();
    ArrayList<Integer> previewPages=new ArrayList<>();
    private ParcelFileDescriptor activePfd;
    private PdfRenderer activePdfRenderer;

    ///

    LinearLayout extractPagesRanges;
    LinearLayout individualPagesCard;
    ImageView extractPagesRangesIcon;
    TextView extractPagesRangesText;
    ImageView individualPagesIcon;
    TextView individualPagesCardText;

    ///
    MaterialCardView pdf_preview;
    TextView pdfName;
    TextView pdfMetaData;
    View remove_pdf;
    LinearLayout uploadPdf;
    ///

    TextView selectSplitMethod;
    LinearLayout splitCard;
    TextView pagePreview;
    MaterialButton splitPDFBtn;
    ///

    TextView selectMorePage;
    LinearLayout pageRangeLayout;
    LinearLayout quickLayout;
    EditText fromPageEditBox;
    EditText toPageEditBox;
    FloatingRangeInputHelper floatingRangeHelper;
    boolean isSyncingRangeSlider = false;
    View no_pdf_selected;
    RangeSlider rangeSlider;
    TextView rangeText;
    TextView pageCountTxt;

    Split_PDF_Adap_1 adapter;

    RecyclerView pdf_page_preview_recyclerView;

    List<FileItem> list=new ArrayList<>();

    private onSplitPDF listener;

    int[] btnSelected_for_SplitPDF=new int[]{0};



    public void onSplitPDFClick(onSplitPDF listener){
        this.listener=listener;
    }


    public  SplitPdf_Inp_Frag(){

        super(R.layout.split_pdf_inp_frag);

    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedBundle){

        super.onViewCreated(view,savedBundle);


        backArrow=view.findViewById(R.id.back_arrow_split_pdf);
        com.harsh.pdfstudio.utils.WindowInsetsHelper.applyEdgeToEdgeWithBottomPadding(
                view,
                view.findViewById(R.id.split_toolbar),
                1.5f,
                view.findViewById(R.id.split_scroll_view)
        );
        ///
        extractPagesRanges=view.findViewById(R.id.extractRangeCard);
        individualPagesCard=view.findViewById(R.id.individualPagesCard);
        extractPagesRangesIcon=view.findViewById(R.id.extractRange_icon);
        extractPagesRangesText=view.findViewById(R.id.extract_range_text);
        individualPagesCardText=view.findViewById(R.id.individualPagesCardText);
        individualPagesIcon=view.findViewById(R.id.individualPagesCardIcon);
        ///

        pdf_preview=view.findViewById(R.id.pdf_preview_card_split_pdf);
        remove_pdf=view.findViewById(R.id.remove_pdf_split_pdf);
        pdfName=view.findViewById(R.id.pdfName_split_pdf);
        pdfMetaData=view.findViewById(R.id.pdfMetadata_split_pdf);
        uploadPdf=view.findViewById(R.id.uploadPdfLayout);
        //

        selectMorePage=view.findViewById(R.id.selectMorePage);
        pageRangeLayout=view.findViewById(R.id.pageRangeLayout);
        quickLayout=view.findViewById(R.id.quickLayout);


        //

        selectSplitMethod=view.findViewById(R.id.choose_split_method_text);
        splitCard=view.findViewById(R.id.split_card);
        pagePreview=view.findViewById(R.id.pagePreview);
        splitPDFBtn=view.findViewById(R.id.splitPdfBtn);
        no_pdf_selected=view.findViewById(R.id.no_pdf_selected_split_pdf);
        pageCountTxt=view.findViewById(R.id.pageCountTxt);







        backArrow.setOnClickListener(v ->
                requireActivity().getOnBackPressedDispatcher().onBackPressed());

        pdf_preview.setOnClickListener(v -> {
            if (list.isEmpty()) return;
            Uri uri = list.get(0).getUri();
            Intent intent = new Intent(requireContext(), PdfViewerActivity.class);
            intent.putExtra("pdf_uri", uri);
            intent.putExtra("mode", "view");
            intent.setData(uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);

        });

        remove_pdf.setOnClickListener(v -> {
            list.clear();
            updateUi();
        });

        uploadPdf.setOnClickListener(v -> {
            Intent intent=PDF_Picker.pick_pdf();
            pdfLauncher.launch(intent);

        });

        View splitChoosePdfBtn = view.findViewById(R.id.split_choose_pdf_btn);
        if (splitChoosePdfBtn != null) {
            splitChoosePdfBtn.setOnClickListener(v -> {
                Intent intent = PDF_Picker.pick_pdf();
                pdfLauncher.launch(intent);
            });
        }

        extractPagesRanges.setOnClickListener(v -> {

            btnSelected_for_SplitPDF[0]=0;
            changeVisibility(true);

        });

        individualPagesCard.setOnClickListener(v -> {

            btnSelected_for_SplitPDF[0]=1;
            changeVisibility(false);

        });




         // for the edit text inputs
        fromPageEditBox=view.findViewById(R.id.fromPageEt);
        toPageEditBox=view.findViewById(R.id.toPageEt);
        ConstraintLayout root=view.findViewById(R.id.parent_layout_split_pdf);

        floatingRangeHelper = FloatingRangeInputHelper.attach(
                root,
                view.findViewById(R.id.floatingEditBoxFrameLayout),
                view.findViewById(R.id.floatingEditTextBox),
                view.findViewById(R.id.floating_split_range_label),
                view.findViewById(R.id.floating_split_range_done),
                fromPageEditBox,
                toPageEditBox,
                () -> list.isEmpty() ? 0 : list.get(0).getPageCount(),
                this::onRangeTextUpdated
        );


        // rangeSlider
        rangeSlider=view.findViewById(R.id.rangeSlider);
        rangeText=view.findViewById(R.id.rangeTxt);

        // to make the popup range in the integer
        rangeSlider.setLabelFormatter(value -> String.valueOf(Math.round(value)));

        rangeSlider.addOnChangeListener((slider,value,fromUser) -> {
            if (isSyncingRangeSlider) return;
            List<Float> values = slider.getValues();
            if (values.size() < 2 || list.isEmpty()) {
                return;
            }

            int startPage = Math.round(values.get(0));
            int endPage = Math.round(values.get(1));

            isSyncingRangeSlider = true;
            try {
                rangeText.setText(startPage + " – "+endPage+ " of "+list.get(0).getPageCount());
                fromPageEditBox.setText(String.valueOf(startPage));
                toPageEditBox.setText(String.valueOf(endPage));
            } finally {
                isSyncingRangeSlider = false;
            }
        });


        // pdf page preview recyclerView setup

        pdf_page_preview_recyclerView=view.findViewById(R.id.pages_preview_recyclerView);

        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false);

        pdf_page_preview_recyclerView.setLayoutManager(layoutManager);


        //

        splitPDFBtn.setOnClickListener(v -> {
            if (list.isEmpty() || listener == null) {
                Toast.makeText(requireContext(), "Please select a PDF first", Toast.LENGTH_SHORT).show();
                return;
            }

            if (btnSelected_for_SplitPDF[0] == 0) {
                String fromText = fromPageEditBox.getText() != null ? fromPageEditBox.getText().toString().trim() : "";
                String toText = toPageEditBox.getText() != null ? toPageEditBox.getText().toString().trim() : "";
                if (fromText.isEmpty() || toText.isEmpty()) {
                    Toast.makeText(requireContext(), "Enter valid page numbers", Toast.LENGTH_SHORT).show();
                    return;
                }
                int fromPage;
                int toPage;
                try {
                    fromPage = Integer.parseInt(fromText);
                    toPage = Integer.parseInt(toText);
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Enter valid page numbers", Toast.LENGTH_SHORT).show();
                    return;
                }

                int totalPages = list.get(0).getPageCount();
                if (fromPage < 1 || toPage < 1 || fromPage > totalPages || toPage > totalPages || fromPage > toPage) {
                    Toast.makeText(requireContext(), "Invalid page range", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (fromPage == 1 && toPage == totalPages) {
                    Toast.makeText(requireContext(), "Selected range includes all pages.", Toast.LENGTH_LONG).show();
                    return;
                }

                listener.onSplitPDFClick(list.get(0).getUri(), fromPage, toPage, list.get(0).getName());

            } else if (btnSelected_for_SplitPDF[0] == 1) {
                listener.onSplitPDFClick(list.get(0).getUri(), Integer.MIN_VALUE, Integer.MIN_VALUE, list.get(0).getName());
            }
        });


        pickPDF();
        hideMainUi(true);

    }


    private  void updateUi(){

        if (!list.isEmpty()){

            pdfName.setText(list.get(0).getName());
            String pdf_size= Byte_MB.convertByte(list.get(0).getFileSize());
            String pdfPages= list.get(0).getPageCount()+" Pages";
            pdfMetaData.setText(String.format("%s  •  %s",pdf_size,pdfPages));
            isSyncingRangeSlider = true;
            try {
                fromPageEditBox.setText("1");
                toPageEditBox.setText(String.valueOf(list.get(0).getPageCount()));
            } finally {
                isSyncingRangeSlider = false;
            }
            hideMainUi(false);

            pageCountTxt.setText(String.format(getString(R.string.total_d_pages_will_be_extracted),getTotalPagesFromEditBox()));

             // settings up the value in the rangeSlider

            rangeSlider.setValueFrom(1f);
            rangeSlider.setValueTo( (float) list.get(0).getPageCount() );
            rangeSlider.setValues(1f, (float) list.get(0).getPageCount());

            previewPages.clear();
            for (int i = 1; i <= list.get(0).getPageCount(); i++) previewPages.add(i);

            closeRendererResources();
            final int previewReqId = previewGeneration.incrementAndGet();
            final android.content.Context appCtx = requireContext().getApplicationContext();
            final Uri targetUri = list.get(0).getUri();

            com.harsh.pdfstudio.utils.AppExecutors.diskIo().execute(() -> {
                if (previewGeneration.get() != previewReqId) return;
                ParcelFileDescriptor openedPfd = null;
                PdfRenderer openedRenderer = null;
                try {
                    openedPfd = appCtx.getContentResolver().openFileDescriptor(targetUri, "r");
                    if (openedPfd == null) {
                        throw new IOException("Unable to open PDF descriptor");
                    }
                    openedRenderer = new PdfRenderer(openedPfd);
                    if (previewGeneration.get() != previewReqId) {
                        PdfRendererLock.closeSafely(openedRenderer, openedPfd);
                        return;
                    }
                    final ParcelFileDescriptor finalPfd = openedPfd;
                    final PdfRenderer finalRenderer = openedRenderer;
                    openedPfd = null;
                    openedRenderer = null;

                    mainHandler.post(() -> {
                        if (!isAdded() || isRemoving() || getView() == null
                                || previewGeneration.get() != previewReqId) {
                            PdfRendererLock.closeSafely(finalRenderer, finalPfd);
                            return;
                        }
                        closeRendererResources();
                        activePfd = finalPfd;
                        activePdfRenderer = finalRenderer;
                        adapter = new Split_PDF_Adap_1(previewPages, activePdfRenderer);
                        pdf_page_preview_recyclerView.setAdapter(adapter);
                    });
                } catch (IOException | RuntimeException e) {
                    PdfRendererLock.closeSafely(openedRenderer, openedPfd);
                    mainHandler.post(() -> {
                        if (!isAdded() || isRemoving() || getView() == null
                                || previewGeneration.get() != previewReqId) {
                            return;
                        }
                        if (activePdfRenderer != null || activePfd != null) {
                            closeRendererResources();
                        }
                        Toast.makeText(requireContext(), "Can't Fetch the PDF Pages", Toast.LENGTH_SHORT).show();
                    });
                }
            });




        }
        else {

            hideMainUi(true);

        }


    }
    private void changeVisibility(boolean extractRangeSelected){

        hide_unhideElements(!extractRangeSelected);
        if (!extractRangeSelected && floatingRangeHelper != null) {
            floatingRangeHelper.dismiss();
        }

        updateCard(
                extractPagesRanges,
                extractPagesRangesText,
                extractPagesRangesIcon,
                extractRangeSelected
        );

        updateCard(
                individualPagesCard,
                individualPagesCardText,
                individualPagesIcon,
                !extractRangeSelected
        );
    }
    private void hide_unhideElements(boolean hide){
            selectMorePage.setVisibility( hide ? View.GONE : View.VISIBLE);
            pageRangeLayout.setVisibility(hide ? View.GONE : View.VISIBLE);
            quickLayout.setVisibility(hide ? View.GONE : View.VISIBLE);

    }
    private void updateCard(View card, TextView text, ImageView icon, boolean selected){

        card.setBackgroundResource(
                selected
                        ? R.drawable.bg_selected_split_card
                        : R.drawable.bg_unselected_split_card
        );

        text.setTextColor(
                ContextCompat.getColor(
                        requireContext(),
                        selected
                                ? R.color.pink_split_pdf
                                : R.color.color_text_primary
                )
        );

        icon.setColorFilter(
                ContextCompat.getColor(
                        requireContext(),
                        selected
                                ? R.color.pink_split_pdf
                                : R.color.split_pdf_gray
                )
        );
    };
    private void pickPDF(){
        pdfLauncher=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),

                result -> {
                    if (result.getResultCode()==RESULT_OK ){

                        Intent data=result.getData();
                        if (data==null) return;
                        com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(requireContext(), data);

                        if (data.getData()!=null){
                            Uri uri = data.getData();
                            com.harsh.pdfstudio.utils.PdfMetadataLoader.loadAsync(
                                    requireContext(),
                                    uri,
                                    pickGeneration,
                                    metadata -> {
                                        if (!isAdded() || isRemoving() || getView() == null) return;
                                        if (metadata.pageCount <= 1) {
                                            Toast.makeText(requireContext(), "This PDF has only 1 page. Please select a PDF with at least 2 pages.", Toast.LENGTH_LONG).show();
                                            return;
                                        }
                                        list.clear();
                                        list.add(new FileItem(
                                                metadata.displayName,
                                                uri,
                                                metadata.sizeBytes,
                                                metadata.pageCount
                                        ));
                                        updateUi();
                                    }
                            );
                        }
                    }
                }
        );
    }
    private void onRangeTextUpdated() {
        if (list.isEmpty()) return;
        int totalPdfPages = list.get(0).getPageCount();
        pageCountTxt.setText(String.format(
                getString(R.string.total_d_pages_will_be_extracted),
                getTotalPagesFromEditBox()
        ));
        if (isSyncingRangeSlider || totalPdfPages <= 1) return;
        Integer fromPage = tryParseInt(fromPageEditBox.getText() != null ? fromPageEditBox.getText().toString() : "");
        Integer toPage = tryParseInt(toPageEditBox.getText() != null ? toPageEditBox.getText().toString() : "");
        if (fromPage != null && toPage != null && fromPage >= 1 && toPage <= totalPdfPages && fromPage <= toPage) {
            isSyncingRangeSlider = true;
            try {
                rangeSlider.setValues((float) fromPage, (float) toPage);
                rangeText.setText(fromPage + " – " + toPage + " of " + totalPdfPages);
            } finally {
                isSyncingRangeSlider = false;
            }
        }
    }

    private Integer tryParseInt(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        try {
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void hideMainUi(boolean hide){

        int visibility = hide ? View.GONE : View.VISIBLE;

        selectSplitMethod.setVisibility(visibility);
        splitPDFBtn.setVisibility(visibility);
        splitCard.setVisibility(visibility);
        pagePreview.setVisibility(visibility);
        pdf_page_preview_recyclerView.setVisibility(visibility);
        quickLayout.setVisibility(visibility);
        selectMorePage.setVisibility(visibility);
        pageRangeLayout.setVisibility(visibility);
        pdf_preview.setVisibility(visibility);


        no_pdf_selected.setVisibility(hide?View.VISIBLE:View.GONE);


    }
    private int getTotalPagesFromEditBox() {
        String sStr = fromPageEditBox.getText() != null ? fromPageEditBox.getText().toString().trim() : "";
        String eStr = toPageEditBox.getText() != null ? toPageEditBox.getText().toString().trim() : "";
        if (sStr.isEmpty() || eStr.isEmpty()) return 0;
        try {
            int startingPage = Integer.parseInt(sStr);
            int endingPage = Integer.parseInt(eStr);
            return Math.max(0, endingPage - startingPage + 1);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void closeRendererResources() {
        if (pdf_page_preview_recyclerView != null) {
            pdf_page_preview_recyclerView.setAdapter(null);
        }
        if (adapter != null) {
            adapter.shutdown();
            adapter = null;
        }
        PdfRenderer rendererToClose = activePdfRenderer;
        ParcelFileDescriptor pfdToClose = activePfd;
        activePdfRenderer = null;
        activePfd = null;
        PdfRendererLock.closeSafely(rendererToClose, pfdToClose);
    }

    private final java.util.concurrent.atomic.AtomicInteger pickGeneration = new java.util.concurrent.atomic.AtomicInteger(0);
    private final java.util.concurrent.atomic.AtomicInteger previewGeneration = new java.util.concurrent.atomic.AtomicInteger(0);
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override
    public void onDestroyView() {
        pickGeneration.incrementAndGet();
        previewGeneration.incrementAndGet();
        mainHandler.removeCallbacksAndMessages(null);
        closeRendererResources();
        if (floatingRangeHelper != null) {
            floatingRangeHelper.detach();
            floatingRangeHelper = null;
        }
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        closeRendererResources();
        super.onDestroy();
    }



    public interface  onSplitPDF{
        void onSplitPDFClick(Uri pdfUri , int fromPage , int toPage,String original_pdf_name);
    }

}