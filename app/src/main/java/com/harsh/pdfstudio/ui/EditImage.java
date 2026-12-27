package com.harsh.pdfstudio.ui;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.harsh.pdfstudio.fragments.InputFrag_Edit_Img;
import com.harsh.pdfstudio.fragments.OutputFrag_Edit_Img;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.ImageConversion;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;


public class EditImage extends FontBaseActivity {

    FrameLayout frame_progress;

    LinearLayout loader_layout;

    ProgressBar progressBar;

    TextView progressBartv , progressBarPageCount;

    ArrayList<Uri> imageUris;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private InputFrag_Edit_Img inputFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);
        setContentView(R.layout.edit_img_main);

        if (savedInstanceState == null) {
            inputFragment = new InputFrag_Edit_Img();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container, inputFragment)
                    .commit();
        } else {
            androidx.fragment.app.Fragment existing =
                    getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
            if (existing instanceof InputFrag_Edit_Img) {
                inputFragment = (InputFrag_Edit_Img) existing;
            }
        }

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentAttached(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                            @androidx.annotation.NonNull android.content.Context context
                    ) {
                        if (f instanceof InputFrag_Edit_Img) {
                            attachInputListener((InputFrag_Edit_Img) f);
                        }
                    }
                },
                false
        );

        frame_progress = findViewById(R.id.frame_layout_progressBar);
        progressBar = findViewById(R.id.exportProgress);
        loader_layout = findViewById(R.id.edit_img_loader_layout);
        progressBartv = findViewById(R.id.extract_progress_text);
        progressBarPageCount = findViewById(R.id.extract_count_text);

        if (inputFragment != null) {
            attachInputListener(inputFragment);
        }
    }

    private void attachInputListener(InputFrag_Edit_Img fragment) {
        fragment.setOnGenerateImageClick((imageList, outputType, imageQuality) -> {

            showLoader();
            int totalPages = imageList.size();
            progressBar.setProgress(0);
            progressBartv.setText("Converting images...");
            progressBarPageCount.setText(
                    String.format(getString(R.string._0_d_pages_processed), totalPages)
            );

            executor.execute(() -> {

                ImageConversion imageConversion = new ImageConversion();
                AtomicInteger processedPages = new AtomicInteger(0);

                imageConversion.setOnImageConverted(() -> {
                    int page = processedPages.incrementAndGet();
                    int progress = (page * 100) / Math.max(1, totalPages);

                    handler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        progressBar.setProgress(progress);
                        progressBarPageCount.setText(
                                String.format(getString(R.string.d_d_pages_processed), page, totalPages)
                        );
                    });
                });

                imageUris = imageConversion.imageConversion(
                        getApplicationContext(),
                        imageList,
                        outputType,
                        imageQuality
                );

                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    hideLoader();

                    if (imageUris == null || imageUris.isEmpty()) {
                        Toast.makeText(this, "Something went Wrong!", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    fragment.markClearOnNextResume();
                    openOutputFragment(imageUris, outputType);
                });
            });
        });
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        super.onDestroy();
    }


    private void openOutputFragment(ArrayList<Uri> imageUris, String format) {

        OutputFrag_Edit_Img fragment = new OutputFrag_Edit_Img();

        Bundle bundle = new Bundle();
        ArrayList<String> list = new ArrayList<>();

        for (Uri uri : imageUris) {
            list.add(uri.toString());
        }

        bundle.putStringArrayList("images", list);
        bundle.putString("format", format);

        fragment.setArguments(bundle);

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, fragment)
                .addToBackStack(null)
                .commit();
    }


    private void showLoader(){

        if (loader_layout != null){

            loader_layout.setVisibility(View.VISIBLE);
            loader_layout.setFocusable(true);
            loader_layout.setClickable(true);
            loader_layout.bringToFront();
            loader_layout.requestFocus();


        }


    }

    private void hideLoader(){

        if (loader_layout != null){

            loader_layout.setVisibility(View.GONE);

        }

    }


}