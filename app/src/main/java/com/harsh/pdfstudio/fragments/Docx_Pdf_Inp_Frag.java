package com.harsh.pdfstudio.fragments;

import static android.app.Activity.RESULT_OK;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.utils.File_Picker;
import org.jspecify.annotations.NonNull;

public class Docx_Pdf_Inp_Frag  extends Pptx_Pdf_Inp_Frag{

    private ActivityResultLauncher<Intent> docLauncher;



    @Override
    public void onViewCreated(@NonNull View view, Bundle savedBundle){

        super.onViewCreated(view,savedBundle);



        title.setText(R.string.docx_to_pdf);
        if (toolbarFeatureIcon != null) {
            toolbarFeatureIcon.setImageResource(R.drawable.ic_docx_badge);
        }
        if (heroTitle != null) {
            heroTitle.setText(R.string.convert_docx_to_pdf_title);
        }
        if (heroSubtitle != null) {
            heroSubtitle.setText(R.string.convert_docx_to_pdf_subtitle);
        }
        upl_file_title.setText(R.string.tap_to_upload_docx_file);
        if (supportedFormatText != null) {
            supportedFormatText.setText(R.string.supported_format_docx);
        }
        noPPT_selected.setImageResource(R.drawable.ic_docx_to_pdf_hero);
        convertToPDF.setBackgroundResource(R.drawable.bg_docx_cta_pill);
        ppt_doc_Icon.setImageResource(R.drawable.ic_docx_badge);
        if (previewStage != null) {
            previewStage.setBackgroundResource(R.drawable.bg_preview_stage_docx);
        }
        if (previewStageAccent != null) {
            previewStageAccent.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.docx_primary));
        }
        if (changeFileTitle != null) {
            changeFileTitle.setText(R.string.change_docx_file);
        }
        if (changeFileSubtitle != null) {
            changeFileSubtitle.setText(R.string.change_docx_subtitle);
        }

        docPicker();

    }

    @Override
    protected void launchFilePicker() {
        Intent intent = File_Picker.doc_picker();
        docLauncher.launch(intent);
    }


    private  void docPicker(){
        docLauncher=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),

                result -> {
                    if (result.getResultCode()==RESULT_OK ){

                        Intent data=result.getData();
                        if (data==null) return;
                        com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(requireContext(), data);

                        if (data.getData()!=null){
                            handlePickedFile(data.getData(), true);
                        }

                    }

                }

        );
    }


}
