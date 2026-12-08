package com.harsh.pdfstudio.fragments;

import static android.app.Activity.RESULT_OK;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.fragment.app.Fragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Picker;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;
import com.harsh.pdfstudio.utils.internetAvailable;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

public class Pptx_Pdf_Inp_Frag extends Fragment {

    protected   ActivityResultLauncher<Intent> pptLauncher;
    MaterialCardView ppt_preview_card;
    LinearLayout title_bg;
    TextView title;
    ImageView back_arrow;
    LinearLayout shieldLayout;
    ImageView shieldImage;
    TextView pptName;
    TextView pptSize;
    TextView pptSlides;
    ImageView ready_to_cnvrt;
    ImageView noPPT_selected;
    View pptRemoved;
    LinearLayout convertToPDF;

    private  onConvertPdf listener;

    ConstraintLayout no_internetLayout;
    ImageView remove_noInternet;
    MaterialButton retryButton;

    ProgressBar progressBar;
    TextView progressBarText;
    View uploadFileLayout;
    ImageView iconImage;
    TextView upl_file_title;
    TextView upl_file_text;
    TextView convrtTopdf_text;
    ImageView pdfIcon;
    ImageView ppt_doc_Icon;

    protected ArrayList<FileItem> list=new ArrayList<>(); // protected is used so that we can use same reference in child classes

    View loadingBar;
    TextView loadingBarText;
    View emptyHeroGroup;
    View driveSection;
    View openFromDriveBtn;
    ImageView toolbarFeatureIcon;
    ImageView homeBtn;
    TextView heroTitle;
    TextView heroSubtitle;
    TextView supportedFormatText;
    View loadedPreviewCard;
    View loadedDetailsCard;
    View loadedTrustStrip;
    View previewStage;
    View previewStageAccent;
    TextView previewCounterText;
    TextView previewDocTitle;
    TextView previewDocSnippet;
    TextView officeFormatValue;
    TextView officeCountLabel;
    TextView officeCountValue;
    View loadedChangeFileBtn;
    TextView changeFileTitle;
    TextView changeFileSubtitle;
    protected String loadedHeadline = "";
    protected String loadedSnippet = "";
    private final ExecutorService metadataExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger pickGeneration = new AtomicInteger(0);

    //
    public void onPDFCLick(onConvertPdf listener){
        this.listener=listener;
    }





    public Pptx_Pdf_Inp_Frag(){
        super(R.layout.pptx_pdf_inp_frag);
    }





    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState){
        super.onViewCreated(view,savedInstanceState);

        //
        uploadFileLayout=view.findViewById(R.id.upload_Layout);
        iconImage=view.findViewById(R.id.ppt_image);
        upl_file_title=view.findViewById(R.id.upl_ppt_title);
        upl_file_text=view.findViewById(R.id.upl_ppt_text);
        convrtTopdf_text=view.findViewById(R.id.convrt_to_pdf_text);
        pdfIcon=view.findViewById(R.id.pdf_icon_doc_ppt_pdf);
        ppt_doc_Icon=view.findViewById(R.id.pptPreview);
        loadingBar=view.findViewById(R.id.loading_bar);
        loadingBarText=view.findViewById(R.id.text_LoadingBar);


        //
        title_bg=view.findViewById(R.id.titleLayout);
        title=view.findViewById(R.id.textView_crt_pdf);
        title.setText(R.string.pptx_to_pdf);
        back_arrow=view.findViewById(R.id.back_arrow);
        toolbarFeatureIcon=view.findViewById(R.id.toolbar_feature_icon);
        homeBtn=view.findViewById(R.id.home_btn);
        emptyHeroGroup=view.findViewById(R.id.empty_hero_group);
        driveSection=view.findViewById(R.id.drive_section);
        openFromDriveBtn=view.findViewById(R.id.open_from_drive_btn);
        heroTitle=view.findViewById(R.id.hero_title);
        heroSubtitle=view.findViewById(R.id.hero_subtitle);
        supportedFormatText=view.findViewById(R.id.supported_format_text);
        loadedPreviewCard=view.findViewById(R.id.loaded_preview_card);
        loadedDetailsCard=view.findViewById(R.id.loaded_details_card);
        loadedTrustStrip=view.findViewById(R.id.loaded_trust_strip);
        previewStage=view.findViewById(R.id.preview_stage);
        previewStageAccent=view.findViewById(R.id.preview_stage_accent);
        previewCounterText=view.findViewById(R.id.preview_counter_text);
        previewDocTitle=view.findViewById(R.id.preview_doc_title);
        previewDocSnippet=view.findViewById(R.id.preview_doc_snippet);
        officeFormatValue=view.findViewById(R.id.office_format_value);
        officeCountLabel=view.findViewById(R.id.office_count_label);
        officeCountValue=view.findViewById(R.id.office_count_value);
        loadedChangeFileBtn=view.findViewById(R.id.loaded_change_file_btn);
        changeFileTitle=view.findViewById(R.id.change_file_btn_title);
        changeFileSubtitle=view.findViewById(R.id.change_file_btn_subtitle);
        if (ppt_doc_Icon != null) {
            ppt_doc_Icon.setImageResource(R.drawable.ic_pptx_badge);
        }

        // for shield  elements
        shieldLayout=view.findViewById(R.id.bottom_section);
        shieldImage=view.findViewById(R.id.shield_imageView);

        //

        //
        ppt_preview_card=view.findViewById(R.id.card_layout);
        pptName=view.findViewById(R.id.pptName);
        pptSize=view.findViewById(R.id.pptSize);
        pptSlides=view.findViewById(R.id.pptSlides);
        ready_to_cnvrt=view.findViewById(R.id.ready_to_convrt);
        noPPT_selected=view.findViewById(R.id.no_ppt_selected);
        pptRemoved=view.findViewById(R.id.remove_ppt);
        convertToPDF=view.findViewById(R.id.convert_to_pdf);
        com.harsh.pdfstudio.utils.WindowInsetsHelper.applyEdgeToEdge(view, title_bg, 1.0f, convertToPDF);
        no_internetLayout=view.findViewById(R.id.noInternetLayout);
        remove_noInternet=view.findViewById(R.id.removeImage);
        retryButton=view.findViewById(R.id.retryButton);
        progressBar=view.findViewById(R.id.checkingProgress);
        progressBarText=view.findViewById(R.id.checkingText);





        back_arrow.setOnClickListener( v ->{
            requireActivity().finish();

        });

        if (homeBtn != null) {
            homeBtn.setOnClickListener(v -> {
                startActivity(com.harsh.pdfstudio.ui.MainActivity.createOpenHomeIntent(requireContext()));
                requireActivity().finish();
            });
        }

        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(), new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        requireActivity().finish();
                    }
                }
        );




        uploadFileLayout.setOnClickListener(v -> launchFilePicker());
        if (openFromDriveBtn != null) {
            openFromDriveBtn.setOnClickListener(v -> launchFilePicker());
        }
        if (loadedChangeFileBtn != null) {
            loadedChangeFileBtn.setOnClickListener(v -> launchFilePicker());
        }

        pptRemoved.setOnClickListener(v -> {
            pickGeneration.incrementAndGet();
            list.clear();
            loadedHeadline = "";
            loadedSnippet = "";
            if (loadingBar != null) {
                loadingBar.setVisibility(View.GONE);
            }
            updateUI(this instanceof Docx_Pdf_Inp_Frag ? "doc" : "ppt");
        });


        remove_noInternet.setOnClickListener(v -> {
            mainHandler.removeCallbacksAndMessages(null);
            retryButton.setVisibility(View.VISIBLE);
            progressBar.setVisibility(View.GONE);
            progressBarText.setVisibility(View.GONE);
            no_internetLayout.setVisibility(View.GONE);
        });

        retryButton.setOnClickListener(v -> {

            progressBar.setVisibility(View.VISIBLE);
            progressBarText.setVisibility(View.VISIBLE);
            retryButton.setVisibility(View.GONE);

            mainHandler.removeCallbacksAndMessages(null);
            mainHandler.postDelayed(() -> {
                if (!isAdded() || isRemoving() || getView() == null) return;
                boolean result = internetAvailable.hasActiveInternet(requireContext());

                retryButton.setVisibility(View.VISIBLE);
                progressBar.setVisibility(View.GONE);
                progressBarText.setVisibility(View.GONE);

                if (result) {
                    no_internetLayout.setVisibility(View.GONE);
                    if (!list.isEmpty() && listener != null) {
                        FileItem item = list.get(0);
                        list.clear();
                        listener.convertToPdf(item.getUri(), item.getName());
                    }
                }
            }, 1500);

        });


        convertToPDF.setOnClickListener(v -> {


            if (list.size()==0){
                Toast.makeText(requireContext(),"Please select a file",Toast.LENGTH_SHORT).show();
                return;
            }
            if (!internetAvailable.hasActiveInternet(requireContext())){
                no_internetLayout.setVisibility(View.VISIBLE);
                return;
            }
            if (listener == null) {
                Toast.makeText(requireContext(), "Unable to start conversion right now", Toast.LENGTH_SHORT).show();
                return;
            }
            FileItem item = list.get(0);
            list.clear();
            listener.convertToPdf(item.getUri(), item.getName());
        });





        pptPicker();




    }

    protected void launchFilePicker() {
        Intent intent = File_Picker.ppt_picker();
        pptLauncher.launch(intent);
    }

    protected void updateUI(String type){
        boolean isDoc = "doc".equals(type);
        if (convertToPDF != null) {
            convertToPDF.setAlpha(list.isEmpty() ? 0.5f : 1f);
        }
        if (list.size()==0){

            ppt_preview_card.setVisibility(View.GONE);
            ready_to_cnvrt.setVisibility(View.GONE);
            noPPT_selected.setVisibility(View.VISIBLE);
            if (emptyHeroGroup != null) emptyHeroGroup.setVisibility(View.VISIBLE);
            if (driveSection != null) driveSection.setVisibility(View.VISIBLE);
            if (uploadFileLayout != null) uploadFileLayout.setVisibility(View.VISIBLE);
            if (supportedFormatText != null) supportedFormatText.setVisibility(View.VISIBLE);
            if (loadedPreviewCard != null) loadedPreviewCard.setVisibility(View.GONE);
            if (loadedDetailsCard != null) loadedDetailsCard.setVisibility(View.GONE);
            if (loadedChangeFileBtn != null) loadedChangeFileBtn.setVisibility(View.GONE);
            if (shieldLayout != null) shieldLayout.setVisibility(View.VISIBLE);
            if (loadedTrustStrip != null) loadedTrustStrip.setVisibility(View.GONE);

        }else{
            ppt_preview_card.setVisibility(View.VISIBLE);
            ready_to_cnvrt.setVisibility(View.GONE);
            noPPT_selected.setVisibility(View.GONE);
            if (emptyHeroGroup != null) emptyHeroGroup.setVisibility(View.GONE);
            if (driveSection != null) driveSection.setVisibility(View.GONE);
            if (uploadFileLayout != null) uploadFileLayout.setVisibility(View.GONE);
            if (supportedFormatText != null) supportedFormatText.setVisibility(View.GONE);
            if (loadedPreviewCard != null) loadedPreviewCard.setVisibility(View.VISIBLE);
            if (loadedDetailsCard != null) loadedDetailsCard.setVisibility(View.VISIBLE);
            if (loadedChangeFileBtn != null) loadedChangeFileBtn.setVisibility(View.VISIBLE);
            if (shieldLayout != null) shieldLayout.setVisibility(View.GONE);
            if (loadedTrustStrip != null) loadedTrustStrip.setVisibility(View.VISIBLE);

            FileItem item = list.get(0);
            String name=item.getName().length()>26?item.getName().substring(0,25)+"...":item.getName();
            String ppt_size= Byte_MB.convertByte(item.getFileSize());
            int count = item.getPageCount();
            String unitSingular = isDoc ? "Page" : "Slide";
            String unitPlural = isDoc ? "Pages" : "Slides";
            String countLabel = count + " " + (count == 1 ? unitSingular : unitPlural);
            pptName.setText(name);
            pptSize.setText(ppt_size);
            pptSlides.setText(countLabel);

            if (previewCounterText != null) {
                previewCounterText.setText(isDoc ? R.string.preview_first_page : R.string.preview_first_slide);
            }
            if (previewDocTitle != null) {
                previewDocTitle.setText(loadedHeadline != null && !loadedHeadline.isEmpty() ? loadedHeadline : item.getName());
            }
            if (previewDocSnippet != null) {
                String fallbackSub = (isDoc ? "Word Document" : "PowerPoint Presentation")
                        + (count > 0 ? " • " + countLabel : "");
                previewDocSnippet.setText(loadedSnippet != null && !loadedSnippet.isEmpty() ? loadedSnippet : fallbackSub);
            }
            if (officeFormatValue != null) {
                officeFormatValue.setText(isDoc ? R.string.office_format_docx_pdf : R.string.office_format_pptx_pdf);
            }
            if (officeCountLabel != null) {
                officeCountLabel.setText(isDoc ? R.string.office_pages_label : R.string.office_slides_label);
            }
            if (officeCountValue != null) {
                officeCountValue.setText(count > 0 ? "All " + countLabel.toLowerCase() : "Full document");
            }
            if (changeFileTitle != null) {
                changeFileTitle.setText(isDoc ? R.string.change_docx_file : R.string.change_pptx_file);
            }
            if (changeFileSubtitle != null) {
                changeFileSubtitle.setText(isDoc ? R.string.change_docx_subtitle : R.string.change_pptx_subtitle);
            }
        }

    }

    private  void pptPicker(){
        pptLauncher=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),

                result -> {
                    if (result.getResultCode()==RESULT_OK ){

                        Intent data=result.getData();
                        if (data==null) return;
                        com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(requireContext(), data);

                        if (data.getData()!=null){
                            handlePickedFile(data.getData(), false);
                        }
                    }
                }
        );
    }

    protected void handlePickedFile(Uri uri, boolean isDocx) {
        if (uri == null || !isAdded()) return;
        final int requestId = pickGeneration.incrementAndGet();
        final Context appContext = requireContext().getApplicationContext();
        loadingBar.setVisibility(View.VISIBLE);
        if (loadingBarText != null) {
            loadingBarText.setText(R.string.fetching_metadata);
        }

        try {
            metadataExecutor.execute(() -> {
                String name = "Selected file";
                long size = 0L;
                int count = 0;
                com.harsh.pdfstudio.utils.OfficePreviewExtractor.PreviewInfo info =
                        new com.harsh.pdfstudio.utils.OfficePreviewExtractor.PreviewInfo(name, "");
                try {
                    String resolvedName = GetFileName.getFileName(appContext, uri);
                    if (resolvedName != null && !resolvedName.trim().isEmpty()) {
                        name = resolvedName;
                    }
                } catch (RuntimeException ignored) {
                }
                try {
                    size = File_Size.getFileSize(appContext, uri);
                } catch (RuntimeException ignored) {
                }
                try {
                    count = isDocx
                            ? Page_Count.getDocxPageCount(appContext, uri)
                            : Page_Count.getPptxSlideCount(appContext, uri);
                } catch (RuntimeException ignored) {
                }
                try {
                    info = com.harsh.pdfstudio.utils.OfficePreviewExtractor.extract(appContext, uri, name, isDocx);
                } catch (RuntimeException ignored) {
                }

                final String finalName = name;
                final long finalSize = size;
                final int finalCount = count;
                final com.harsh.pdfstudio.utils.OfficePreviewExtractor.PreviewInfo finalInfo = info;

                mainHandler.post(() -> {
                    if (!isAdded() || isRemoving() || getView() == null || requestId != pickGeneration.get()) {
                        return;
                    }
                    list.clear();
                    loadingBar.setVisibility(View.GONE);
                    loadedHeadline = finalInfo.headline;
                    loadedSnippet = finalInfo.snippet;

                    list.add(new FileItem(finalName, uri, finalSize, finalCount));
                    updateUI(isDocx ? "doc" : "ppt");
                });
            });
        } catch (RejectedExecutionException ex) {
            if (loadingBar != null) {
                loadingBar.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (listener == null && context instanceof onConvertPdf) {
            listener = (onConvertPdf) context;
        }
    }

    @Override
    public void onDestroyView() {
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroyView();
    }

    @Override
    public void onDetach() {
        listener = null;
        super.onDetach();
    }

    @Override
    public void onDestroy() {
        metadataExecutor.shutdownNow();
        listener = null;
        super.onDestroy();
    }

    public interface  onConvertPdf{
        void convertToPdf(Uri pptUri,String ppt_name);
    }
}