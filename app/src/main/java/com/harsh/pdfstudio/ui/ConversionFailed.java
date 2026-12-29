package com.harsh.pdfstudio.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.utils.WindowInsetsHelper;

public class ConversionFailed extends Fragment {

    String for_="conversion";
    MaterialButton returnHome;
    MaterialButton back_to_prev_Frag;
    ImageView errorImage;
    TextView errorTitle;
    TextView errorMessage;

    public ConversionFailed() {
        super(R.layout.conversion_failed);
    }

    public ConversionFailed(String document_name) {
        super(R.layout.conversion_failed);
        Bundle args = new Bundle();
        args.putString("for_mode", document_name);
        setArguments(args);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceBundle) {

        super.onViewCreated(view, savedInstanceBundle);

        View toolbar = view.findViewById(R.id.conversionFailedToolbar);
        WindowInsetsHelper.applyEdgeToEdge(view, toolbar, 2.0f, null);

        View backBtn = view.findViewById(R.id.btnBackConversionFailed);
        if (backBtn != null) {
            backBtn.setOnClickListener(v ->
                    requireActivity().getSupportFragmentManager().popBackStack()
            );
        }

        returnHome = view.findViewById(R.id.returnHomeBtn);
        back_to_prev_Frag = view.findViewById(R.id.chooseAnotherFileBtn);
        errorImage = view.findViewById(R.id.errorImage);
        errorTitle = view.findViewById(R.id.errorTitle);
        errorMessage = view.findViewById(R.id.errorMessage);

        Bundle args = getArguments();
        if (args != null && args.containsKey("for_mode")) {
            String mode = args.getString("for_mode");
            if (mode != null) for_ = mode;
        }

        if ("for_pdf_operation".equals(for_)) {
            errorTitle.setVisibility(View.GONE);
            errorMessage.setVisibility(View.GONE);
            errorImage.setImageResource(R.drawable.invalid_operation_pdf);
        }

        returnHome.setOnClickListener(v -> {
            requireActivity().startActivity(MainActivity.createOpenHomeIntent(requireActivity()));
            requireActivity().finish();
        });


        back_to_prev_Frag.setOnClickListener(v -> {

            requireActivity().getSupportFragmentManager().popBackStack();

        });

    }


}
