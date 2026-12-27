package com.harsh.pdfstudio.ui;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.fragments.CreatePDF_Inp_Frag;
import com.harsh.pdfstudio.fragments.CreatePdfErrorFragment;
import com.harsh.pdfstudio.fragments.CreatePdfSuccessFragment;
import com.harsh.pdfstudio.model.CreatePdfViewModel;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.PdfNavigationListener;
import com.harsh.pdfstudio.utils.Image_picker;
import java.util.ArrayList;
import java.util.List;


public class CreatePDF extends FontBaseActivity implements PdfNavigationListener {

    private CreatePdfViewModel viewModel;
    private CreatePDF_Inp_Frag createPDF_inp_frag;
    private CreatePdfSuccessFragment createPdfSuccessFragment;
    private CreatePdfErrorFragment createPdfErrorFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.parent_page);

        // Scoped to this Activity — same instance every Fragment will fetch
        viewModel = new ViewModelProvider(this).get(CreatePdfViewModel.class);
        if (savedInstanceState != null) {
            ArrayList<String> savedUris = savedInstanceState.getStringArrayList("selected_image_uris");
            if (savedUris != null && !savedUris.isEmpty()) {
                List<Uri> restored = new ArrayList<>();
                for (String s : savedUris) {
                    if (s != null && !s.trim().isEmpty()) {
                        restored.add(Uri.parse(s));
                    }
                }
                viewModel.restoreImagesIfEmpty(restored);
            }
        }
        String notificationJobId = getIntent() != null
                ? getIntent().getStringExtra(com.harsh.pdfstudio.processing.PdfProcessingContract.EXTRA_RESULT_JOB_ID)
                : null;
        if (notificationJobId != null && !notificationJobId.trim().isEmpty()) {
            getIntent().removeExtra(com.harsh.pdfstudio.processing.PdfProcessingContract.EXTRA_RESULT_JOB_ID);
            viewModel.openJobById(this, notificationJobId);
        }

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (getSupportFragmentManager().getBackStackEntryCount() == 0
                        && Boolean.TRUE.equals(viewModel.getIsLoading().getValue())) {
                    viewModel.cancelCurrentJob(CreatePDF.this);
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });

        if (savedInstanceState == null) {
            createPDF_inp_frag = new CreatePDF_Inp_Frag();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container, createPDF_inp_frag)
                    .commit();
        } else {
            Fragment existing = getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
            if (existing instanceof CreatePDF_Inp_Frag) {
                createPDF_inp_frag = (CreatePDF_Inp_Frag) existing;
            }
        }

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentAttached(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull Fragment f,
                            @androidx.annotation.NonNull android.content.Context context
                    ) {
                        if (f instanceof CreatePDF_Inp_Frag) {
                            createPDF_inp_frag = (CreatePDF_Inp_Frag) f;
                            setupCreatePdfFragment(createPDF_inp_frag);
                        }
                    }
                },
                false
        );

        if (createPDF_inp_frag != null) {
            setupCreatePdfFragment(createPDF_inp_frag);
        }
        observeViewModel();
    }

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (viewModel != null) {
            List<Uri> current = viewModel.getImageList().getValue();
            if (current != null && !current.isEmpty()) {
                ArrayList<String> uriStrings = new ArrayList<>();
                for (Uri u : current) {
                    if (u != null) {
                        uriStrings.add(u.toString());
                    }
                }
                outState.putStringArrayList("selected_image_uris", uriStrings);
            }
        }
    }

    private void observeViewModel() {

        // Fires once per successful generation, navigates to success screen
        viewModel.getPdfResultEvent().observe(this, event -> {
            if (event == null) return;

            FileItem result = event.getContentIfNotHandled(); // one-shot wrapper

            if (result == null) return;

            createPdfSuccessFragment = CreatePdfSuccessFragment.newInstance();

            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container, createPdfSuccessFragment)
                    .commit();

            viewModel.generatePdfPreview(this, result.getUri());

        });

        // Fires once per failed generation
        viewModel.getErrorEvent().observe(this, event -> {
            if (event == null) return;

            String message = event.getContentIfNotHandled();
            if (message == null) return;

            createPdfErrorFragment = CreatePdfErrorFragment.newInstance(message);

            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container, createPdfErrorFragment)
                    .commit();

        });




    }

    @Override
    public void onCreateAnotherPdfClicked() {

        viewModel.clearAll();

        createPDF_inp_frag = new CreatePDF_Inp_Frag();
        setupCreatePdfFragment(createPDF_inp_frag);
        alterFragment(createPDF_inp_frag);

    }

    @Override
    public void onTryAgainPdfClicked() {
        if (createPDF_inp_frag == null) {
            createPDF_inp_frag = new CreatePDF_Inp_Frag();
            setupCreatePdfFragment(createPDF_inp_frag);
        }
        alterFragment(createPDF_inp_frag);

        viewModel.generatePdf(this);


    }




    private ActivityResultLauncher<Intent> pickImagesLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() != RESULT_OK || result.getData() == null) return;

                        Intent data = result.getData();
                        com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(this, data);
                        List<Uri> picked = new ArrayList<>();

                        if (data.getClipData() != null) {
                            ClipData clipData = data.getClipData();
                            for (int i = 0; i < clipData.getItemCount(); i++) {
                                picked.add(clipData.getItemAt(i).getUri());
                            }
                        } else if (data.getData() != null) {
                            picked.add(data.getData());
                        }

                        // Single source of truth updated directly — no manual sync needed
                        viewModel.addImages(picked);
                    }
            );

    private void alterFragment(Fragment fragment) {

        if (fragment == null) return;

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, fragment)
                .commit();
    }

    private void setupCreatePdfFragment(CreatePDF_Inp_Frag fragment) {

        if (fragment == null) return; // fixed: was checking createPDF_inp_frag, not the param

        fragment.setOnClickHandler(new CreatePDF_Inp_Frag.UserClicks() {

            @Override
            public void onUploadClick() {
                Intent intent = Image_picker.openImageFiles();
                pickImagesLauncher.launch(intent);
            }

            @Override
            public void onItemImageClick(Uri imageUri) {
                Intent intent = new Intent(CreatePDF.this, ImageViewActivity.class);
                intent.putExtra("image_uri", imageUri);
                startActivity(intent);
            }

            @Override
            public void onBackClick() {
                if (viewModel != null && Boolean.TRUE.equals(viewModel.getIsLoading().getValue())) {
                    viewModel.cancelCurrentJob(CreatePDF.this);
                }
                finish();
            }


        });
    }




}