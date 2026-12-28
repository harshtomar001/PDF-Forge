package com.harsh.pdfstudio.fragments;


import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import com.harsh.pdfstudio.R;


public class Output_Frag_Rotate_pdf  extends BaseOutFragment_rev_rot_pdf {


    public Output_Frag_Rotate_pdf(){

        super(R.layout.rotate_pdf_out_frag);

    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        if (main_image != null) {
            main_image.setImageResource(R.drawable.ic_rotate_pdf_tool);
        }
        if (shield_mainText != null) {
            shield_mainText.setText("All PDF processing happens locally on your device.");
            shield_mainText.setTextColor(androidx.core.content.ContextCompat.getColor(
                    requireContext(), R.color.color_text_secondary));
        }
        if (shield_sub_text != null) {
            shield_sub_text.setVisibility(View.GONE);
        }

    }

}
