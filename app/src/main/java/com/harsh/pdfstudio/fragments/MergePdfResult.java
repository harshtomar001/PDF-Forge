package com.harsh.pdfstudio.fragments;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.harsh.pdfstudio.controllers.PdfLoaderController;
import com.harsh.pdfstudio.databinding.FragmentMergeResultBinding;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.MergePdfOptions;
import com.harsh.pdfstudio.model.MergePdfViewModel;
import com.harsh.pdfstudio.ui.MergePdfActivity;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.SaveFile;
import com.harsh.pdfstudio.utils.ShareFiles;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;



public class MergePdfResult  extends Fragment {

    private FragmentMergeResultBinding binding;

    MergePdfViewModel  viewModel;

    private enum FileStorageState{
        DOWNLOADED,
        CACHE_STORAGE
    }

    ExecutorService executorService = Executors.newSingleThreadExecutor();

    Handler handler = new Handler(Looper.getMainLooper());

    private FileStorageState  fileStorageState;

    private PdfLoaderController loaderController;



    private static final String ARG_JOB_ID = "arg_job_id";

    public static MergePdfResult newInstance() {
        return newInstance(null);
    }

    public static MergePdfResult newInstance(@Nullable String jobId) {
        MergePdfResult fragment = new MergePdfResult();
        if (jobId != null && !jobId.trim().isEmpty()) {
            Bundle args = new Bundle();
            args.putString(ARG_JOB_ID, jobId);
            fragment.setArguments(args);
        }
        return fragment;
    }


    @Override
    public void onAttach(@NonNull Context context) {

        super.onAttach(context);


    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {

        binding = FragmentMergeResultBinding
                .inflate(inflater,
                        container,
                        false
                );

        loaderController = new PdfLoaderController(binding.loaderRing);

        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(requireActivity())
                .get(MergePdfViewModel.class);


        if (binding.toolbar != null) {
            final int baseTop = binding.toolbar.getPaddingTop();
            final int baseBottom = binding.toolbar.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(binding.toolbar,
                    (v, insets) -> {
                        Insets systemBars =
                                insets.getInsets(WindowInsetsCompat.Type.statusBars());
                        v.setPadding(
                                systemBars.left,
                                baseTop + (int) (systemBars.top / 2f),
                                v.getPaddingRight(),
                                baseBottom
                        );
                        return insets;
                    });
        }

        setupClickListener();

        String argJobId = getArguments() != null ? getArguments().getString(ARG_JOB_ID) : null;
        if (argJobId != null && !argJobId.trim().isEmpty()) {
            com.harsh.pdfstudio.data.repository.ProcessingJobRepository.getInstance(requireContext())
                    .observeById(argJobId)
                    .observe(getViewLifecycleOwner(), job -> {
                        if (job != null
                                && com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity.STATUS_COMPLETED.equals(job.getStatus())
                                && job.getOutputReference() != null) {
                            Uri outUri = Uri.parse(job.getOutputReference());
                            if (job.getTotalPages() > 0) {
                                String name = com.vertlix.utils.file.GetFileName.getFileName(requireContext(), outUri);
                                long size = com.harsh.pdfstudio.utils.File_Size.getFileSize(requireContext(), outUri);
                                FileItem loaded = new FileItem(name, outUri, size, job.getTotalPages());
                                loadedFileItem = loaded;
                                fileStorageState = FileStorageState.CACHE_STORAGE;
                                setupMetaData(loaded);
                                com.harsh.pdfstudio.utils.PdfOutputSettingsHelper.applyOnOutputReady(
                                        this, outUri, name, job.getTotalPages(),
                                        com.harsh.pdfstudio.utils.Byte_MB.convertByte(size), "Merge PDF"
                                );
                            } else {
                                com.harsh.pdfstudio.utils.PdfMetadataLoader.loadAsync(
                                        requireContext(),
                                        outUri,
                                        new java.util.concurrent.atomic.AtomicInteger(0),
                                        metadata -> {
                                            if (!isAdded() || isRemoving() || getView() == null) return;
                                            FileItem loaded = new FileItem(
                                                    metadata.displayName,
                                                    outUri,
                                                    metadata.sizeBytes,
                                                    metadata.pageCount
                                            );
                                            loadedFileItem = loaded;
                                            fileStorageState = FileStorageState.CACHE_STORAGE;
                                            setupMetaData(loaded);
                                            com.harsh.pdfstudio.utils.PdfOutputSettingsHelper.applyOnOutputReady(
                                                    this, outUri, metadata.displayName, metadata.pageCount,
                                                    com.harsh.pdfstudio.utils.Byte_MB.convertByte(metadata.sizeBytes), "Merge PDF"
                                            );
                                        }
                                );
                            }
                        }
                    });
        } else if (viewModel != null) {

            viewModel.getMergeResult().observe(
                    getViewLifecycleOwner(),
                    fileItem -> {
                        if (fileItem != null) {
                            loadedFileItem = fileItem;
                            fileStorageState = FileStorageState.CACHE_STORAGE;
                            setupMetaData(fileItem);
                            com.harsh.pdfstudio.utils.PdfOutputSettingsHelper.applyOnOutputReady(
                                    this, fileItem.getUri(), fileItem.getName(), fileItem.getPageCount(),
                                    com.harsh.pdfstudio.utils.Byte_MB.convertByte(fileItem.getFileSize()), "Merge PDF"
                            );
                        }
                    });
        }
    }

    private FileItem loadedFileItem;

    @Nullable
    private FileItem currentResultItem() {
        if (loadedFileItem != null) return loadedFileItem;
        return viewModel != null ? viewModel.getMergeResult().getValue() : null;
    }

    private void setupClickListener(){

        if (binding != null) {

            requireActivity().getOnBackPressedDispatcher().addCallback(
                    getViewLifecycleOwner(),
                    new androidx.activity.OnBackPressedCallback(true) {
                        @Override
                        public void handleOnBackPressed() {
                            if (binding != null && binding.btnBack != null) {
                                binding.btnBack.performClick();
                            } else {
                                requireActivity().finish();
                            }
                        }
                    }
            );

            binding.btnBack.setOnClickListener(v -> {

                FileItem item = currentResultItem();

                try {
                    if (item == null || item.getUri() == null) return;

                    if ( viewModel != null ) viewModel.clearAllData();

                    if (fileStorageState != FileStorageState.DOWNLOADED){

                        try {
                            int deleted = requireContext()
                                    .getContentResolver()
                                    .delete(item.getUri(),
                                            null,
                                            null
                                    );

                        } catch (SecurityException e) {

                        } catch (Exception e) {

                        }

                    }


                }
                catch (Exception e) {

                    e.printStackTrace();
                }

                finally {

                    requireActivity().finish();

                }




            });

            binding.btnOpenPdf.setOnClickListener(v -> {

                FileItem currentOpen = currentResultItem();
                if (currentOpen != null){

                    Uri uri = currentOpen.getUri();

                    if (uri != null){

                        Intent intent = new Intent(requireContext(), PdfViewerActivity.class);
                        intent.putExtra("pdf_uri", uri);
                        intent.putExtra("mode", "preview");
                        intent.setData(uri);
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(intent);

                    }

                }

            });

            binding.btnMergeAnother.setOnClickListener(v ->{

                if (viewModel != null){

                    viewModel.clearAllData();

                    MergePdfActivity activity = (MergePdfActivity) requireActivity();

                    activity.startNewMerge();

                }

            });

            binding.btnShare.setOnClickListener(v -> {

                FileItem currentShare = currentResultItem();
                if (currentShare != null){

                    Uri pdfUri = currentShare.getUri();

                    Intent intent = ShareFiles.sharePDF();
                    intent.putExtra(Intent.EXTRA_STREAM, pdfUri);
                    ShareFiles.attachClipData(intent, pdfUri);
                    startActivity(Intent.createChooser(intent, "Share PDF"));

                }

            });

            binding.btnSave.setOnClickListener(v -> {

                FileItem item = currentResultItem();
                if (item != null) {
                    com.harsh.pdfstudio.utils.SavePdfDialogHelper.show(
                            requireContext(),
                            item.getName(),
                            androidx.core.content.ContextCompat.getColor(requireContext(), com.harsh.pdfstudio.R.color.rgb_red),
                            finalFileName -> {
                                if (!isAdded() || binding == null) return;
                                android.content.Context appCtx = requireContext().getApplicationContext();

                                showLoader();

                                executorService.execute(() -> {

                                    SaveFile.savePDF(appCtx,
                                            item.getUri(),
                                            finalFileName,
                                            item.getPageCount(),
                                            Byte_MB.convertByte(item.getFileSize()),
                                            true,
                                            "Merge PDF");

                                    handler.post(() -> {
                                        if (!isAdded() || binding == null) return;
                                        fileStorageState = FileStorageState.DOWNLOADED;
                                        hideLoader();
                                    });
                                });
                            }
                    );
                }

            });

        }


    }

    private void  showLoader(){

        if (binding != null){


            binding.loaderLayout.setFocusable(true);
            binding.loaderLayout.bringToFront();
            binding.loaderLayout.requestFocus();
            binding.loaderLayout.setClickable(true);
            binding.loaderLayout.setVisibility(View.VISIBLE);

            if(loaderController != null)

                loaderController.showLoader();

        }


    }

    private void hideLoader(){

        if (binding != null){

            binding.loaderLayout.setVisibility(View.GONE);

            if(loaderController != null) loaderController.hideLoader();

        }


    }

    private void setupMetaData(FileItem fileItem){

        if (binding != null && fileItem != null) {

            MergePdfOptions mergePdfOptions = viewModel.getMergePdfOptions().getValue();

            binding.tvPdfPages.setText(fileItem.getPageCount()+" Pages");
            binding.tvPdfName.setText(fileItem.getName());
            binding.tvPdfSize.setText(Byte_MB.convertByte(fileItem.getFileSize()));

            List<?> pdfs = viewModel.getPdfs().getValue();

            if (pdfs != null) {

                binding.tvFilesMerged.setText(pdfs.size() + "");

            }
            
            binding.tvTotalPages.setText(fileItem.getPageCount()+"");

            if (mergePdfOptions != null) {

                if (mergePdfOptions.getPageSizeMode() != null) {

                    Log.d("page mode", mergePdfOptions.getPageSizeMode().toString());

                    binding.tvPageSize.setText(mergePdfOptions.getPageSizeMode().toString());

                }

                if (mergePdfOptions.getMargin() != null) {

                    binding.tvMargins.setText(mergePdfOptions.getMargin().toString());

                }
            }

        }

    }


}
