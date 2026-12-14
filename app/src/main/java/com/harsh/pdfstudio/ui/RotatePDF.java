package com.harsh.pdfstudio.ui;


import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import com.harsh.pdfstudio.fragments.InputFrag_Rotate_pdf;
import com.harsh.pdfstudio.fragments.Output_Frag_Rotate_pdf;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.RotatingPDF;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


public class RotatePDF extends FontBaseActivity {

    private FrameLayout frameProgress;
    private LinearLayout loaderLayout;
    private ProgressBar exportProgressBar;
    private TextView progressTitleTv;
    private TextView progressCountTv;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private final Handler handler =
            new Handler(Looper.getMainLooper());

    private InputFrag_Rotate_pdf inputFragment;


    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        setContentView(R.layout.rotate_pdf_main);

        frameProgress = findViewById(
                R.id.frame_layout_progressBar
        );
        loaderLayout = findViewById(R.id.loader_layout);
        exportProgressBar = findViewById(R.id.exportProgress);
        progressTitleTv = findViewById(R.id.extract_progress_text);
        progressCountTv = findViewById(R.id.extract_count_text);


        if (savedInstanceState == null) {
            inputFragment = new InputFrag_Rotate_pdf();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(
                            R.id.Fragment_container,
                            inputFragment
                    )
                    .commit();
        } else {
            androidx.fragment.app.Fragment existing =
                    getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
            if (existing instanceof InputFrag_Rotate_pdf) {
                inputFragment = (InputFrag_Rotate_pdf) existing;
            }
        }

        if (inputFragment != null) {
            attachRotateListener(inputFragment);
        }

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentAttached(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                            @androidx.annotation.NonNull android.content.Context context
                    ) {
                        if (f instanceof InputFrag_Rotate_pdf) {
                            attachRotateListener((InputFrag_Rotate_pdf) f);
                        }
                    }
                },
                false
        );
    }

    private void attachRotateListener(InputFrag_Rotate_pdf fragment) {
        fragment.setOnRotatePDF((list, rotationDegrees) -> {

            if (list == null || list.isEmpty()) {
                return;
            }

            FileItem inputItem = list.get(0);

            startLoading(inputItem.getPageCount());

            executor.execute(() -> {

                try {

                    Uri outputUri =
                            RotatingPDF.rotatePDF(
                                    RotatePDF.this,
                                    inputItem.getUri(),
                                    rotationDegrees,
                                    new RotatingPDF.ProgressCallback() {
                                        private long lastUiPostMs = 0L;

                                        @Override
                                        public void onPageProcessed(int pagesDone, int totalPages) {
                                            long now = android.os.SystemClock.uptimeMillis();
                                            if (pagesDone != 0 && pagesDone != totalPages && now - lastUiPostMs < 60L) {
                                                return;
                                            }
                                            lastUiPostMs = now;
                                            int progress = (pagesDone * 100) / Math.max(1, totalPages);
                                            handler.post(() -> {
                                                if (isFinishing() || isDestroyed()) return;
                                                if (exportProgressBar != null) {
                                                    exportProgressBar.setProgress(progress);
                                                }
                                                if (progressCountTv != null) {
                                                    progressCountTv.setText(
                                                            pagesDone == 0
                                                                    ? String.format(getString(R.string._0_d_pages_processed), totalPages)
                                                                    : String.format(getString(R.string.d_d_pages_processed), pagesDone, totalPages)
                                                    );
                                                }
                                            });
                                        }

                                        @Override
                                        public void onSaving() {
                                            handler.post(() -> {
                                                if (isFinishing() || isDestroyed()) return;
                                                if (progressTitleTv != null) {
                                                    progressTitleTv.setText("Saving rotated PDF...");
                                                }
                                            });
                                        }
                                    }
                            );


                    if (outputUri == null) {

                        showConversionError(
                                "Cannot rotate PDF"
                        );

                        return;
                    }


                    String pdfName =
                            GetFileName.getFileName(
                                    RotatePDF.this,
                                    outputUri
                            );

                    long pdfSize =
                            File_Size.getFileSize(
                                    RotatePDF.this,
                                    outputUri
                            );

                    int pdfPages =
                            Page_Count.getPdfPageCount(
                                    RotatePDF.this,
                                    outputUri
                            );


                    FileItem outputItem =
                            new FileItem(
                                    pdfName,
                                    outputUri,
                                    pdfSize,
                                    pdfPages
                            );


                    handler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        stopLoading();

                        sendData(outputItem);

                    });


                } catch (Exception | OutOfMemoryError e) {

                    Log.e(
                            "ROTATE_PDF",
                            "PDF rotation failed",
                            e
                    );

                    showConversionError(
                            e.getMessage()
                    );
                }

            });

        });

    }


    private void startLoading(int initialTotalPages) {
        if (loaderLayout != null) {
            if (exportProgressBar != null) {
                exportProgressBar.setProgress(0);
            }
            if (progressTitleTv != null) {
                progressTitleTv.setText("Rotating PDF...");
            }
            if (progressCountTv != null) {
                progressCountTv.setText(
                        initialTotalPages > 0
                                ? String.format(getString(R.string._0_d_pages_processed), initialTotalPages)
                                : ""
                );
            }
            loaderLayout.setVisibility(View.VISIBLE);
            loaderLayout.setFocusable(true);
            loaderLayout.setClickable(true);
            loaderLayout.bringToFront();
            loaderLayout.requestFocus();
            return;
        }

        frameProgress.bringToFront();

        frameProgress.setVisibility(
                View.VISIBLE
        );
    }


    private void stopLoading() {
        if (loaderLayout != null) {
            loaderLayout.setVisibility(View.GONE);
        }
        if (frameProgress != null) {
            frameProgress.setVisibility(
                    View.GONE
            );
        }
    }


    private void showConversionError(
            String message
    ) {

        handler.post(() -> {
            if (isFinishing() || isDestroyed()) return;

            stopLoading();

            conversionFailed();

            Toast.makeText(
                    RotatePDF.this,
                    message == null
                            ? "Cannot rotate PDF"
                            : message,
                    Toast.LENGTH_SHORT
            ).show();

        });
    }


    private void sendData(FileItem pdfItem) {

        Output_Frag_Rotate_pdf outputFragment =
                new Output_Frag_Rotate_pdf();


        Bundle bundle = new Bundle();

        bundle.putParcelable(
                "pdf_uri",
                pdfItem.getUri()
        );

        bundle.putString(
                "pdfName",
                pdfItem.getName()
        );

        bundle.putString(
                "pdfPages",
                pdfItem.getPageCount() + " Pages"
        );

        bundle.putString(
                "pdfSize",
                Byte_MB.convertByte(
                        pdfItem.getFileSize()
                )
        );


        outputFragment.setArguments(bundle);


        getSupportFragmentManager()
                .beginTransaction()
                .replace(
                        R.id.Fragment_container,
                        outputFragment
                )
                .addToBackStack(null)
                .commit();
    }


    private void conversionFailed() {

        getSupportFragmentManager()
                .beginTransaction()
                .replace(
                        R.id.Fragment_container,
                        new ConversionFailed(
                                "for_pdf_operation"
                        )
                )
                .addToBackStack(null)
                .commit();
    }


    @Override
    protected void onDestroy() {

        super.onDestroy();

        executor.shutdownNow();
    }
}