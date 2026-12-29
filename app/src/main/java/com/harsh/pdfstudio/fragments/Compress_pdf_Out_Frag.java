package com.harsh.pdfstudio.fragments;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.fragment.app.Fragment;
import com.google.android.material.button.MaterialButton;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GenerateName;
import com.harsh.pdfstudio.utils.GetFirstPage;
import com.harsh.pdfstudio.utils.Page_Count;
import com.harsh.pdfstudio.utils.SaveFile;
import com.harsh.pdfstudio.utils.ShareFiles;
import org.jspecify.annotations.NonNull;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


public class Compress_pdf_Out_Frag extends Fragment {

    ProgressBar progressBar;
    TextView progressBarTxtPercent;
    TextView mb_savedTxt;
    TextView originalPdfSize;
    TextView compressedPdfSize;
    TextView pdfName;
    TextView pdfPages;
    TextView pdfSize;
    LinearLayout downloadPdf;
    LinearLayout sharePDF;
    MaterialButton cmp_anotherPDF;
    Uri pdfUri = null;
    long originalSize = -1L;
    int quality;
    ExecutorService executorService= Executors.newSingleThreadExecutor();
    Handler handler=new Handler(Looper.getMainLooper());

    FrameLayout loading;

    TextView textloadingBar;

    TextView pdf_successText;

    ImageView successImage;
    FrameLayout progressDiv;
    View un_Cmp_Card;
    LinearLayout equivalentLayout;
    TextView Photos;
    View minStorageSavedCard;
    TextView VideoTime;
    View tipCard;
    ImageView pdfImage;
    LinearLayout pdfPreview;
    List<FileItem> list=new ArrayList<>();



    public Compress_pdf_Out_Frag() {
        super(R.layout.compress_pdf_out_frag);

    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle bundle) {

        super.onViewCreated(view, bundle);



        Bundle bun = getArguments();


        progressBar = view.findViewById(R.id.circularProgress);
        progressBarTxtPercent = view.findViewById(R.id.txtProgressPercent);
        mb_savedTxt = view.findViewById(R.id.txtSavedInfo);
        originalPdfSize = view.findViewById(R.id.original_size);
        compressedPdfSize = view.findViewById(R.id.compressed_size);
        pdfName = view.findViewById(R.id.pdf_name_cmp_out_pdf);
        pdfPages = view.findViewById(R.id.txtPdfPages);
        pdfSize=view.findViewById(R.id.txtPdfSize);
        downloadPdf = view.findViewById(R.id.download_compressed_pdf);
        sharePDF = view.findViewById(R.id.sharePDF_compressPDF);
        cmp_anotherPDF = view.findViewById(R.id.cmp_pdf_another);
        progressDiv=view.findViewById(R.id.progress_layout);
        successImage=view.findViewById(R.id.image_success);
        pdf_successText=view.findViewById(R.id.cmp_completed_textView);
        un_Cmp_Card=view.findViewById(R.id.cmp_uncmp_card);
        equivalentLayout=view.findViewById(R.id.equivalent_image_video_layout);
        //
        loading=view.findViewById(R.id.loading_overlay);
        textloadingBar=view.findViewById(R.id.text_LoadingBar);
        //
        Photos=view.findViewById(R.id.txtPhotos);
        VideoTime=view.findViewById(R.id.txtEquivalentVideo);
        minStorageSavedCard=view.findViewById(R.id.minStorage);
        tipCard=view.findViewById(R.id.tipCard);
        TextView tvTip=view.findViewById(R.id.tvTip);
        pdfImage=view.findViewById(R.id.pdf_image);
        pdfPreview=view.findViewById(R.id.pdf_preview_cmp_out_pdf);


        if (bun != null) {

            pdfUri = bun.getParcelable("uri");
            originalSize = parseLongOrDefault(bun.getString("original_size"), -1L);
            quality = parseIntOrDefault(bun.getString("compressionLevel"), 1);
            if (pdfUri != null) {
                updateUi();
            }

        }
        View backArrow = view.findViewById(R.id.back_arrow_cmp_pdf);
        com.harsh.pdfstudio.utils.FragmentBackNavigationHelper.finishActivityOnBack(this, backArrow);
        downloadPdf.setOnClickListener(v -> {
            if (list.isEmpty()) return;
            FileItem item = list.get(0);
            com.harsh.pdfstudio.utils.SavePdfDialogHelper.show(
                    requireContext(),
                    item.getName(),
                    androidx.core.content.ContextCompat.getColor(requireContext(), R.color.cmp_text_red),
                    finalFileName -> {
                        if (!isAdded()) return;
                        android.content.Context appCtx = requireContext().getApplicationContext();
                        downloadPdf.setEnabled(false);
                        com.harsh.pdfstudio.utils.DownloadLoaderOverlay.show(this, "Downloading File...");

                        executorService.execute(() -> {
                            SaveFile.savePDF(appCtx,
                                    item.getUri(),
                                    finalFileName,
                                    item.getPageCount(),
                                    Byte_MB.convertByte(item.getFileSize()),
                                    true,
                                    "Compress PDF");

                            handler.post(() -> {
                                com.harsh.pdfstudio.utils.DownloadLoaderOverlay.hide(this);
                                if (!isAdded()) return;
                                downloadPdf.setEnabled(true);
                            });
                        });
                    }
            );
        });


        sharePDF.setOnClickListener(v -> {
            if (pdfUri == null) return;
            try {
                Intent intent = ShareFiles.sharePDF();
                intent.putExtra(Intent.EXTRA_STREAM, pdfUri);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, "Share PDF"));
            } catch (Exception e) {
                android.widget.Toast.makeText(requireContext(), "No app available to share PDF", android.widget.Toast.LENGTH_SHORT).show();
            }
        });

        cmp_anotherPDF.setOnClickListener(v -> {

            requireActivity().getSupportFragmentManager().clearBackStack(null);

            requireActivity().getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container ,
                            new Compress_pdf_Inp_Frag())
                    .commit();

        });

//        SpannableStringBuilder tip = new SpannableStringBuilder();
//        tip.append("Tip: ", new StyleSpan(Typeface.BOLD), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
//        tip.append("For better compression, try reducing image quality or removing unused content.");
//        tvTip.setText(tip);

        pdfPreview.setOnClickListener( v -> {
            Intent intent=new Intent(requireContext(), PdfViewerActivity.class);
            intent.putExtra("pdf_uri",list.get(0).getUri());
            intent.putExtra("mode","preview");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            requireContext().startActivity(intent);

        });


    }


    private final String[] downloadMessages = {"Downloading PDF", "Downloading PDF.", "Downloading PDF..", "Downloading PDF..."};

    private int messageIndex = 0;

    private final Runnable downloadingRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isAdded() || getView() == null || textloadingBar == null) {
                return;
            }
            textloadingBar.setText(downloadMessages[messageIndex % downloadMessages.length]);
            messageIndex++;

            handler.postDelayed(this, 1000);
        }
    };


    private void updateUi() {

        long cmp_size = File_Size.getFileSize(requireContext(), pdfUri);
        long difference = originalSize - cmp_size;
        String diffSize = Byte_MB.convertByte(difference);
        String cmpSize = Byte_MB.convertByte(cmp_size);
        String name = GenerateName.generateUniqueName("compressed_");

        list.clear();
        list.add(new FileItem(name, pdfUri, cmp_size, 0));

        pdfName.setText(name);
        pdfPages.setText("...");
        pdfSize.setText(cmpSize);

        final java.util.concurrent.atomic.AtomicInteger metaGen = new java.util.concurrent.atomic.AtomicInteger(0);
        com.harsh.pdfstudio.utils.PdfMetadataLoader.loadAsync(
                requireContext(),
                pdfUri,
                metaGen,
                metadata -> {
                    if (!isAdded() || isRemoving() || getView() == null) return;
                    list.clear();
                    list.add(new FileItem(name, pdfUri, cmp_size, metadata.pageCount));
                    pdfPages.setText(metadata.pageCount + " Pages");
                    com.harsh.pdfstudio.utils.PdfOutputSettingsHelper.applyOnOutputReady(
                            this, pdfUri, name, metadata.pageCount, cmpSize, "Compress PDF"
                    );
                }
        );

        int percent = originalSize > 0
                ? Math.max(0, Math.round(((float) difference / originalSize) * 100))
                : 0;

        boolean noReduction=false;

        if (percent<=2){

            noReduction=true;
            successImage.setImageResource(R.drawable.already_optimized);
            mb_savedTxt.setText(R.string.this_document_is_already_highly_compressed_no_significant_size_reduction_was_possible);
            pdf_successText.setText(R.string.pdf_already_optimized);
            progressDiv.setVisibility(View.GONE);
            equivalentLayout.setVisibility(View.GONE);
            un_Cmp_Card.setVisibility(View.VISIBLE);
            if (quality!=2) {
//                tipCard.setVisibility(View.VISIBLE);
                pdf_successText.setText("Minimal Reduction Achieved!");
                mb_savedTxt.setText("This PDF is already optimized for high-quality output. Try a stronger compression level for smaller file sizes.");


            }

        }
        else if(percent<=5) {

            successImage.setImageResource(R.drawable.optimized);
            mb_savedTxt.setText(R.string.minor_size_reduction_achieved_this_document_was_already_partially_optimized);
            pdf_successText.setText(R.string.pdf_optimized);
            progressDiv.setVisibility(View.GONE);

            if (quality!=2) {
//                tipCard.setVisibility(View.VISIBLE);
                pdf_successText.setText("Limited Reduction Achieved!");
                mb_savedTxt.setText("Further size reduction may be possible with Maximum Compression.");


            }


        }
        else {
            mb_savedTxt.setText(String.format("You saved %s (%s%%)",diffSize,percent));


        }

        progressBar.setProgress(percent);
        progressBarTxtPercent.setText(percent+"%");
        originalPdfSize.setText(Byte_MB.convertByte(originalSize));
        compressedPdfSize.setText(cmpSize);

        pdfName.setText(name);
        pdfSize.setText(cmpSize);

        // calculating images and videos minute from the saved bytes


        int videoSpan=Byte_MB.totalVideoMinutes(difference);

        if (videoSpan>=1){
            int images=Byte_MB.totalImages(difference);
            Photos.setText(String.format("≈ %d Photos",images));
            VideoTime.setText(String.format("≈ %d Minutes of HD Video",videoSpan));

        }
        else if(!noReduction)  {
            minStorageSavedCard.setVisibility(View.VISIBLE);
            equivalentLayout.setVisibility(View.GONE);
            android.widget.TextView minTitle = minStorageSavedCard.findViewById(R.id.tvTitle);
            android.widget.TextView minSubtitle = minStorageSavedCard.findViewById(R.id.tvSubtitle);
            if (minTitle != null && minSubtitle != null) {
                if (percent >= 50) {
                    minTitle.setText("Significant Space Saved");
                    minSubtitle.setText(String.format("You reduced the file by %s (%d%%).", diffSize, percent));
                } else if (percent >= 15) {
                    minTitle.setText("Storage Saved");
                    minSubtitle.setText(String.format("Saved %s (%d%%) compared to the original PDF.", diffSize, percent));
                } else {
                    minTitle.setText("Storage Saved");
                    minSubtitle.setText("The original file was small, so the total storage saved is limited.");
                }
            }
        }

        // getting the first page of pdf for the preview

        android.content.Context appCtx = requireContext().getApplicationContext();
        executorService.execute(() -> {

            Bitmap bitmap = GetFirstPage.getFirstPageBitmap(appCtx, pdfUri);

            handler.post(() -> {
                if (!isAdded() || pdfImage == null) return;
                pdfImage.setImageBitmap(bitmap);
            });

        });

    }

    private long parseLongOrDefault(String value, long fallback) {
        if (value == null) return fallback;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private int parseIntOrDefault(String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        textloadingBar = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        executorService.shutdownNow();
        super.onDestroy();
    }
}