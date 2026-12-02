package com.harsh.pdfstudio.fragments;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.FileItem;

import java.util.ArrayList;


public class InputFrag_Rotate_pdf extends BaseInpFragment_rev_rot_pdf {

    private static final String STATE_ROTATION_DEGREES = "state_rotation_degrees";
    private static final int[] COMMON_ANGLES = {0, 90, 180, 270, 360};
    private static final String[] ANGLE_DESCRIPTIONS = {
            "Original",
            "Clockwise",
            "Upside down",
            "Counter-clockwise",
            "Full turn"
    };

    private onRotatePDF listener;
    private PopupWindow anglePopup;

    public void setOnRotatePDF(onRotatePDF listener){
        this.listener=listener;

    }

    public InputFrag_Rotate_pdf(){
        super(R.layout.rotate_pdf_page);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        if (savedInstanceState != null) {
            selectedRotationDegrees = savedInstanceState.getInt(STATE_ROTATION_DEGREES, 0);
        }

        // on using device's back button to finish the activity
        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(), new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        requireActivity().finish();
                    }
                }
        );

        _0_degree.setVisibility(View.GONE);
        _90_degree.setVisibility(View.GONE);
        btnRotateAngle.setVisibility(View.VISIBLE);
        btnRotateAngle.setOnClickListener(v -> showRotationAnglePopup());

        rotatePDF.setOnClickListener(v -> {
            if (list.size()==0) {
                Toast.makeText(requireContext(),"Select PDF" ,Toast.LENGTH_SHORT).show();
                return;
            }
            if (listener != null) {
                listener.rotate(list, selectedRotationDegrees);
            }
        });

        applyRotationAngle(selectedRotationDegrees);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_ROTATION_DEGREES, selectedRotationDegrees);
    }

    @Override
    public void onDestroyView() {
        if (anglePopup != null && anglePopup.isShowing()) {
            anglePopup.dismiss();
        }
        anglePopup = null;
        super.onDestroyView();
    }

    /** Shows an anchored popup window listing common PDF rotation angles. */
    private void showRotationAnglePopup() {
        if (anglePopup != null && anglePopup.isShowing()) {
            anglePopup.dismiss();
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        View popupView = inflater.inflate(R.layout.popup_rotate_angles, null);
        LinearLayout container = popupView.findViewById(R.id.rotate_angles_container);

        for (int i = 0; i < COMMON_ANGLES.length; i++) {
            final int angle = COMMON_ANGLES[i];
            View row = inflater.inflate(R.layout.popup_rotate_angle_item, container, false);
            TextView label = row.findViewById(R.id.angle_label);
            TextView subtitle = row.findViewById(R.id.angle_subtitle);
            ImageView check = row.findViewById(R.id.angle_check);

            label.setText(angle + "°");
            subtitle.setText(ANGLE_DESCRIPTIONS[i]);

            boolean selected = (angle == selectedRotationDegrees);
            check.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
            if (selected) {
                row.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.rot_rev_cta_muted_bg));
                label.setTextColor(ContextCompat.getColor(requireContext(), R.color.rot_rev_purple_text));
            }

            row.setOnClickListener(v -> {
                applyRotationAngle(angle);
                if (anglePopup != null) {
                    anglePopup.dismiss();
                }
            });
            container.addView(row);
        }

        anglePopup = new PopupWindow(
                popupView,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true
        );
        anglePopup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        anglePopup.setOutsideTouchable(true);
        anglePopup.setElevation(12f);

        int marginPx = (int) (4 * requireContext().getResources().getDisplayMetrics().density);
        anglePopup.showAsDropDown(btnRotateAngle, 0, marginPx, Gravity.END);
    }

    private void applyRotationAngle(int degrees) {
        selectedRotationDegrees = degrees;
        btnRotateAngle.setText(getString(R.string.rotate_angle_btn_value, degrees));
        previewText.setText(getString(R.string.preview_after_rotation_90, degrees));
        info_text.setText(getString(R.string.rotate_tip_copy_dynamic, degrees));
        if (adapter != null) {
            adapter.rotation((float) degrees);
        }
    }

    public interface onRotatePDF{
         void rotate(ArrayList<FileItem> list, int rotationDegrees);
    }
}