package com.harsh.pdfstudio.fragments;

import static android.app.Activity.RESULT_OK;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.View;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.MoreToolsAdapter;
import com.harsh.pdfstudio.model.CardItem;
import com.harsh.pdfstudio.ui.CompressPDF;
import com.harsh.pdfstudio.ui.CreatePDF;
import com.harsh.pdfstudio.ui.DocxViewerActivity;
import com.harsh.pdfstudio.ui.Docx_to_Pdf;
import com.harsh.pdfstudio.ui.EditImage;
import com.harsh.pdfstudio.ui.EditPDF;
import com.harsh.pdfstudio.ui.ImgFromPDF;
import com.harsh.pdfstudio.ui.MergePdfActivity;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.ui.Pptx_To_Pdf;
import com.harsh.pdfstudio.ui.ReversePDF;
import com.harsh.pdfstudio.ui.LockPdfActivity;
import com.harsh.pdfstudio.ui.OcrActivity;
import com.harsh.pdfstudio.ui.PageNumbersActivity;
import com.harsh.pdfstudio.ui.RotatePDF;
import com.harsh.pdfstudio.ui.UnlockPdfActivity;
import com.harsh.pdfstudio.ui.WatermarkPdfActivity;
import com.harsh.pdfstudio.ui.SplitPDF;
import com.harsh.pdfstudio.utils.File_Picker;
import com.harsh.pdfstudio.utils.GridSpacingItemDecoration;
import com.harsh.pdfstudio.utils.PDF_Picker;

import java.util.ArrayList;

public class ToolsFragment extends Fragment {

    private ActivityResultLauncher<Intent> filePickerLauncher;

    public ToolsFragment(){
        super(R.layout.more_tools_page);

    }

    @Override
    public void onViewCreated(View view, Bundle bundle){

        super.onViewCreated(view, bundle);

        View toolbar = view.findViewById(R.id.toolbar_1);
        if (toolbar != null) {
            com.harsh.pdfstudio.utils.WindowInsetsHelper.applyEdgeToEdge(view, toolbar, 1.3f, null);
        }

        final ArrayList<CardItem> list=new ArrayList<>();

        CardItem card=new CardItem(R.drawable.icon_view_pdf,"View PDF","Open & read any PDF", PdfViewerActivity.class);
        card.setNeedIntent(true);
        card.setType("pdf");
        list.add(card);
        list.add( new CardItem(R.drawable.ic_image_to_pdf_tool,"Images to PDF","Convert images to PDF", CreatePDF.class));
        list.add( new CardItem(R.drawable.ic_merge_pdf_tool ,"Merge PDF","Combine multiple PDFs", MergePdfActivity.class));
        list.add( new CardItem(R.drawable.ic_compress_pdf_tool,"Compress PDF","Reduce PDF file size", CompressPDF.class).setHot(true));
        list.add( new CardItem(R.drawable.ic_edit_pdf_tool,"Edit PDF","Annotate, sign & crop", EditPDF.class).setHot(true));
        list.add( new CardItem(R.drawable.ic_ocr_tool, "OCR", "Extract text from PDF & images", OcrActivity.class).setHot(true));
        list.add( new CardItem(R.drawable.ic_page_numbers, "Page Numbers", "Add page numbers to PDF", PageNumbersActivity.class));
        list.add( new CardItem(R.drawable.ic_watermark_pdf_tool, "Watermark PDF", "Add text or image watermark", WatermarkPdfActivity.class));
        list.add( new CardItem(R.drawable.ic_lock_pdf, "Lock PDF", "Protect PDF with password", LockPdfActivity.class));
        list.add( new CardItem(R.drawable.ic_unlock_pdf, "Unlock PDF", "Remove password protection", UnlockPdfActivity.class));
        list.add( new CardItem(R.drawable.ic_rotate_pdf_tool,"Rotate PDF" ,"Rotate PDF pages", RotatePDF.class));
        list.add( new CardItem(R.drawable.ic_pdf_to_image_tool,"PDF to Images","Extract pages as images", ImgFromPDF.class));
        list.add( new CardItem(R.drawable.ic_split_pdf_tool,"Split PDF","Split PDF into multiple files", SplitPDF.class));
        list.add( new CardItem(R.drawable.ic_reverse_pdf_tool,"Reverse PDF","Reverse page order", ReversePDF.class));
        list.add( new CardItem(R.drawable.ppt_to_pdf_icon,"PPT to PDF","Convert PPTX to PDF", Pptx_To_Pdf.class).setHot(true));
        CardItem card1=new CardItem(R.drawable.icon_view_doc,"View Doc","Open & read Word docs", DocxViewerActivity.class);
        card1.setNeedIntent(true);
        card1.setType("doc");
        list.add(card1);
        list.add(new CardItem(R.drawable.doc_to_pdf_icon,"DOC to PDF","Convert DOCX to PDF", Docx_to_Pdf.class).setHot(true));
        list.add(new CardItem(R.drawable.icon_convert_image,"Convert Image's Type","Convert JPG, PNG & WebP", EditImage.class));

        android.widget.TextView toolsSubtitle = view.findViewById(R.id.toolsSubtitle);
        if (toolsSubtitle != null) {
            toolsSubtitle.setText(list.size() + " PDF & document utilities");
        }

        RecyclerView recyclerView=view.findViewById(R.id.recyclerView_tools);

        DisplayMetrics metrics = getResources().getDisplayMetrics();
        float screenWidthDp = metrics.widthPixels / metrics.density;
        int spanCount = screenWidthDp < 340f ? 2 : Math.max(3, (int) (screenWidthDp / 120f));
        int horizontalPadPx = Math.round(12f * metrics.density);
        int spacingPx = Math.round(10f * metrics.density);

        MoreToolsAdapter adapter=new MoreToolsAdapter(list);
        recyclerView.setClipToPadding(false);
        recyclerView.setPadding(horizontalPadPx, recyclerView.getPaddingTop(), horizontalPadPx, recyclerView.getPaddingBottom());
        recyclerView.setLayoutManager(new GridLayoutManager(requireContext(),spanCount));
        recyclerView.addItemDecoration(
                new GridSpacingItemDecoration(spanCount, spacingPx, false)
        );
        recyclerView.setAdapter(adapter);



        adapter.setOnClick_pdf_doc((item) -> {

            if (item.equals("pdf")){
                Intent intent=new PDF_Picker().pick_pdf();
                filePickerLauncher.launch(intent);
            }
            else{
                Intent intent = new File_Picker().doc_picker();
                filePickerLauncher.launch(intent);
            }



        });

        filePickerLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {

                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {

                                Uri uri = result.getData().getData();
                                if (uri == null) return;

                                com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(
                                        requireContext(),
                                        result.getData()
                                );

                                String mime = requireContext().getContentResolver().getType(uri);
                                boolean isPdf = "application/pdf".equals(mime)
                                        || (mime == null && uri.toString().toLowerCase().contains(".pdf"));

                                if (isPdf){

                                    Intent intent = new Intent(requireContext(), PdfViewerActivity.class);
                                    intent.putExtra("pdf_uri", uri);
                                    intent.putExtra("mode", "view");
                                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                    startActivity(intent);


                                }
                                else{
                                    Intent intent = new Intent(requireContext(), DocxViewerActivity.class);
                                    intent.putExtra("file_uri", uri);
                                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                    startActivity(intent);

                                }



                            }
                        }


                );

    }


}
