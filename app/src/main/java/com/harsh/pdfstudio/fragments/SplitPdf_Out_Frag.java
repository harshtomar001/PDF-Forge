package com.harsh.pdfstudio.fragments;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Toolbar;

import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.Split_PDF_Adap_2;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.SharingViewModel_sp_pdf;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.SaveFile;
import com.vertlix.utils.file.ShareFiles;
import com.vertlix.utils.pdf.Page_Count;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


public class SplitPdf_Out_Frag extends Fragment {

    public SplitPdf_Out_Frag(){
        super(R.layout.split_pdf_out_frag);
    }

    RecyclerView recyclerView;
    Split_PDF_Adap_2 adapter;
    TextView generatedFiles;
    TextView selectAllText;
    CheckBox selectAllBtn;
    LinearLayout mul_pdfs_btns_layout;
    MaterialButton download_all_mul_pdfs;
    MaterialButton share_all_mul_pdfs;
    MaterialButton downloadPDF;
    MaterialButton sharePDF;
    MaterialCardView singleton_pdf_card;
    ConstraintLayout  mul_pdf_card;
    TextView totalGeneratedFiles;
    TextView singleton_pdfName;
    TextView singleton_parentPDFName;
    TextView singleton_pages_range;
    TextView singleton_total_pages;
    TextView singleton_pdfSize;
    ArrayList<FileItem> list_of_multiple_pdfs;  //
    HashSet<Uri> finalUri=new HashSet<>();
    boolean areMultiplePDfs;
    Uri singleton_Pdf_Uri;
    String pdfName;
    int pdfPage;
    String pdfSize;
    ExecutorService executorService= Executors.newSingleThreadExecutor();
    Handler handler=new Handler(Looper.getMainLooper());

    Toolbar toolbar;
    ImageView backArrow;
    MaterialButton backHomeBtn;



    @Override
    public void onViewCreated(@NonNull View view, Bundle savedBundle){
        super.onViewCreated(view, savedBundle);


            totalGeneratedFiles = view.findViewById(R.id.generatedChip);

            toolbar  = view.findViewById(R.id.splitToolbar);
            backArrow = view.findViewById(R.id.back_arrow_split_pdf);

            // for single split pdfs

            downloadPDF = view.findViewById(R.id.downloadPdfBtn);
            sharePDF = view.findViewById(R.id.sharePdfBtn);
            singleton_pdf_card = view.findViewById(R.id.generatedPdfCard);
            singleton_pdfName = view.findViewById(R.id.generatedPdfName);
            singleton_pages_range = view.findViewById(R.id.pagesValue);
            singleton_total_pages = view.findViewById(R.id.totalPagesValue);
            singleton_parentPDFName = view.findViewById(R.id.sourcePdfName);
            singleton_pdfSize = view.findViewById(R.id.fileSizeValue);


            // for multiple split pdfs
            mul_pdf_card = view.findViewById(R.id.multiplesSplitPdfCard);
            recyclerView = view.findViewById(R.id.recyclerViewSplitPDF);
            generatedFiles = view.findViewById(R.id.totalGeneratedFiles);
            selectAllText = view.findViewById(R.id.selectAll_Text);
            selectAllBtn = view.findViewById(R.id.selectAll_checkBox);
            mul_pdfs_btns_layout = view.findViewById(R.id.layout_btns_mul_split_pdfs);
            download_all_mul_pdfs = view.findViewById(R.id.downloadPdfBtn_mul_split);
            share_all_mul_pdfs = view.findViewById(R.id.sharePdfBtn_mul_split);
            backHomeBtn = view.findViewById(R.id.backHomeBtn);


        Bundle bundle=getArguments();

        if (bundle!=null){

            areMultiplePDfs=bundle.getBoolean("multiple_Pdfs");

            list_of_multiple_pdfs=new ArrayList<>();

            adapter=new Split_PDF_Adap_2(list_of_multiple_pdfs);



            if (areMultiplePDfs){

                recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));

                loadData_recyclerView();

                SharingViewModel_sp_pdf viewModel = new ViewModelProvider(requireActivity()).get(SharingViewModel_sp_pdf.class);

                viewModel.getFileList().observe(getViewLifecycleOwner(), files -> {
                    if (files == null) return;
                    list_of_multiple_pdfs = files;
                    finalUri.clear();
                    fillUriset();
                    adapter.updateList(files);
                    updateMultipleSummary();
                    if (!files.isEmpty() && files.get(0) != null && files.get(0).getUri() != null) {
                        FileItem first = files.get(0);
                        com.harsh.pdfstudio.utils.PdfOutputSettingsHelper.applyOnOutputReady(
                                this,
                                first.getUri(),
                                first.getName(),
                                first.getPageCount(),
                                Byte_MB.convertByte(first.getFileSize()),
                                "Split PDF"
                        );
                    }
                });

                View.OnClickListener toggleAllClick = v -> {
                    boolean selectAll = v == selectAllBtn ? selectAllBtn.isChecked() : !selectAllBtn.isChecked();
                    selectAllBtn.setChecked(selectAll);
                    finalUri.clear();
                    if (selectAll) {
                        fillUriset();
                        adapter.fill_Uri_To_Set(list_of_multiple_pdfs);
                    } else {
                        adapter.unselectAll();
                    }
                    updateMultiSelectionButtons();
                };
                selectAllBtn.setOnClickListener(toggleAllClick);
                selectAllText.setOnClickListener(toggleAllClick);
                String partialOomWarning = bundle.getString("partial_oom_warning");
                if (partialOomWarning != null && !partialOomWarning.trim().isEmpty()) {
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Partial Split Completed")
                            .setMessage(partialOomWarning)
                            .setPositiveButton("OK", null)
                            .show();
                }
            }

            else {

                singleton_Pdf_Uri = bundle.getParcelable("Singleton_pdfUri");

                int from_page = parseIntOrDefault(bundle.getString("fromPage"), 1);
                int to_page = parseIntOrDefault(bundle.getString("toPage"), 1);

                String original_pdf_name = bundle.getString("originalPdfName");
                totalGeneratedFiles.setText("1 file generated");

                load_data_singleton_pdf(singleton_Pdf_Uri, from_page, to_page, original_pdf_name);
            }

        }

        if (backHomeBtn != null) {
            backHomeBtn.setOnClickListener(v -> {
                startActivity(com.harsh.pdfstudio.ui.MainActivity.createOpenHomeIntent(requireContext()));
                requireActivity().finish();
            });
        }

        singleton_pdf_card.setOnClickListener(v -> {
            if (singleton_Pdf_Uri == null) return;
            Intent intent = new Intent(requireContext(), PdfViewerActivity.class);
            intent.putExtra("pdf_uri", singleton_Pdf_Uri);
            intent.putExtra("mode", "preview");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        });

        backArrow=view.findViewById(R.id.back_arrow_split_pdf);
        com.harsh.pdfstudio.utils.WindowInsetsHelper.applyEdgeToEdgeWithBottomPadding(
                view,
                view.findViewById(R.id.split_pdf_out_toolbar),
                1.5f,
                view.findViewById(R.id.split_out_scroll_view)
        );

        com.harsh.pdfstudio.utils.FragmentBackNavigationHelper.finishActivityOnBack(this, backArrow);

        // download and share btn for singleton pdf

        downloadPDF.setOnClickListener(v -> {
            if (singleton_Pdf_Uri == null) return;
            com.harsh.pdfstudio.utils.SavePdfDialogHelper.show(
                    requireContext(),
                    pdfName,
                    androidx.core.content.ContextCompat.getColor(requireContext(), R.color.pink_split_pdf),
                    finalFileName -> {
                        if (!isAdded()) return;
                        android.content.Context appCtx = requireContext().getApplicationContext();
                        com.harsh.pdfstudio.utils.DownloadLoaderOverlay.show(this, "Downloading File...");
                        executorService.execute(() -> {
                            if (singleton_Pdf_Uri != null) {
                                SaveFile.savePDF(appCtx, singleton_Pdf_Uri, finalFileName, pdfPage, pdfSize, true, "Split PDF");
                            }
                            handler.post(() -> com.harsh.pdfstudio.utils.DownloadLoaderOverlay.hide(this));
                        });
                    }
            );
        });

        sharePDF.setOnClickListener(v -> {
            if (singleton_Pdf_Uri == null) {
                Toast.makeText(requireContext(), "No split PDF available", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                Intent intent = ShareFiles.sharePDF();
                intent.putExtra(Intent.EXTRA_STREAM, singleton_Pdf_Uri);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, "Share PDF"));
            } catch (Exception e) {
                Toast.makeText(requireContext(), "No app available to share PDF", Toast.LENGTH_SHORT).show();
            }
        });

        // for multiple pdfs

        download_all_mul_pdfs.setOnClickListener(v -> {
            if (finalUri.isEmpty()) {
                Toast.makeText(requireContext(), "Select at least one PDF", Toast.LENGTH_SHORT).show();
                return;
            }
            Context appCtx = requireContext().getApplicationContext();
            ArrayList<FileItem> selectedSnapshot = new ArrayList<>();
            for (FileItem item : list_of_multiple_pdfs) {
                if (finalUri.contains(item.getUri())) {
                    selectedSnapshot.add(item);
                }
            }
            if (selectedSnapshot.isEmpty()) {
                Toast.makeText(requireContext(), "Select at least one PDF", Toast.LENGTH_SHORT).show();
                return;
            }

            final int totalToDownload = selectedSnapshot.size();
            com.harsh.pdfstudio.utils.DownloadLoaderOverlay.show(
                    this,
                    "Downloading 0 / " + totalToDownload + " PDFs..."
            );

            executorService.execute(() -> {
                for (int idx = 0; idx < totalToDownload; idx++) {
                    FileItem item = selectedSnapshot.get(idx);
                    SaveFile.savePDF(
                            appCtx,
                            item.getUri(),
                            item.getName(),
                            item.getPageCount(),
                            Byte_MB.convertByte(item.getFileSize()),
                            false,
                            "Split PDF"
                    );
                    final int doneCount = idx + 1;
                    handler.post(() -> com.harsh.pdfstudio.utils.DownloadLoaderOverlay.updateText(
                            this,
                            "Downloading " + doneCount + " / " + totalToDownload + " PDFs..."
                    ));
                }

                handler.post(() -> {
                    com.harsh.pdfstudio.utils.DownloadLoaderOverlay.hide(this);
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(), "PDFs saved to Downloads", Toast.LENGTH_LONG).show();
                });
            });
        });

        share_all_mul_pdfs.setOnClickListener(v -> {
            if (finalUri.isEmpty()) {
                Toast.makeText(requireContext(), "Select at least one PDF", Toast.LENGTH_SHORT).show();
                return;
            }
            ArrayList<Uri> uris = new ArrayList<>(finalUri);
            try {
                Intent intent = com.harsh.pdfstudio.utils.ShareFiles.shareMultiplesPDFs();
                intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, "Share PDFs"));
            } catch (Exception e) {
                Toast.makeText(requireContext(), "No app available to share PDFs", Toast.LENGTH_SHORT).show();
            }
        });

        load_ui_for_multiple_pdfs_for_single_pdfs(areMultiplePDfs);


    }

    private void load_ui_for_multiple_pdfs_for_single_pdfs(boolean areMultiplePDfs){


        mul_pdf_card.setVisibility( areMultiplePDfs ? View.VISIBLE : View.GONE);
        mul_pdfs_btns_layout.setVisibility( areMultiplePDfs ? View.VISIBLE : View.GONE);

        singleton_pdf_card.setVisibility( areMultiplePDfs ? View.GONE : View.VISIBLE);
        downloadPDF.setVisibility( areMultiplePDfs ? View.GONE : View.VISIBLE );
        sharePDF.setVisibility( areMultiplePDfs ? View.GONE : View.VISIBLE);


    }

    private  void loadData_recyclerView(){


        recyclerView.post(() -> {

            View firstItem = recyclerView.getChildAt(0);

            if (firstItem != null) {

                int itemHeight = firstItem.getHeight()+80;
                int itemCount = adapter.getItemCount();

                int totalHeight = itemHeight * itemCount;

                ViewGroup.LayoutParams params = recyclerView.getLayoutParams();

                params.height = Math.min(totalHeight, dpToPx(400));


                recyclerView.setLayoutParams(params);
            }
        }); // dynamic height of the recyclerView


        adapter.onItemClicked(new Split_PDF_Adap_2.itemClicked() {
            @Override
            public void pdfPreviewClick(Uri uri) {
                Intent intent = new Intent(requireContext(), PdfViewerActivity.class);
                intent.putExtra("pdf_uri", uri);
                intent.putExtra("mode", "preview");
                intent.setData(uri);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(intent);
            }

            @Override
            public void checkBoxClick(Uri uri,boolean isChecked) {

                if (isChecked) finalUri.add(uri);

                else finalUri.remove(uri);

                updateMultiSelectionButtons();
            }

            @Override
            public void moreOptionClick(Uri uri,int position,View view) {



                PopupMenu popupMenu=new PopupMenu(requireContext(),view, Gravity.END,0,R.style.PopupMenuStyle);
                popupMenu.getMenuInflater().inflate(R.menu.split_menu,popupMenu.getMenu());

                Menu menu = popupMenu.getMenu();
                for (int i = 0; i < menu.size(); i++) {
                    MenuItem menuItem = menu.getItem(i);

                    SpannableString spanString = new SpannableString(menuItem.getTitle());
                    spanString.setSpan(
                            new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.split_pdf_popup_text)),
                            0,
                            spanString.length(),
                            0
                    );

                    spanString.setSpan(
                            new AbsoluteSizeSpan(15, true), // 15sp
                            0,
                            spanString.length(),
                            0
                    );

                    menuItem.setTitle(spanString);
                }

                popupMenu.setOnMenuItemClickListener(item -> {

                    int id=item.getItemId();

                    if (id == R.id.downloadPDF) {
                        android.content.Context appCtx = requireContext().getApplicationContext();
                        com.harsh.pdfstudio.utils.DownloadLoaderOverlay.show(SplitPdf_Out_Frag.this, "Downloading File...");
                        executorService.execute(() -> {
                            SaveFile.savePDF(
                                    appCtx,
                                    uri,
                                    com.vertlix.utils.file.GetFileName.getFileName(appCtx, uri),
                                    Page_Count.getPdfPageCount(appCtx, uri),
                                    Byte_MB.convertByte(com.vertlix.utils.file.File_Size.getFileSize(appCtx, uri)),
                                    false,
                                    "Split PDF"
                            );
                            handler.post(() -> {
                                com.harsh.pdfstudio.utils.DownloadLoaderOverlay.hide(SplitPdf_Out_Frag.this);
                                if (!isAdded()) return;
                                Toast.makeText(requireContext(), "File saved to Downloads", Toast.LENGTH_SHORT).show();
                            });
                        });
                        return true;
                    }
                    else if (id==R.id.sharePDF) {

                        Intent intent=ShareFiles.sharePDF();
                        intent.putExtra(Intent.EXTRA_STREAM,uri);
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(intent, "Share PDF"));
                        return true;


                    }
                    else if (id==R.id.deletePDF) {

                        adapter.remove_singleton_item(position);
                        finalUri.remove(uri);
                        selectAllBtn.setChecked(!list_of_multiple_pdfs.isEmpty() && finalUri.size() == list_of_multiple_pdfs.size());
                        updateMultipleSummary();
                        return  true;

                    }

                    return false;


                });


                popupMenu.show();

            }
        });

        recyclerView.setAdapter(adapter);

    }

    private final java.util.concurrent.atomic.AtomicInteger singletonLoadGeneration = new java.util.concurrent.atomic.AtomicInteger(0);

    private void load_data_singleton_pdf(Uri pdfUri, int from_page, int to_page, String original_PDF_Name) {
        singleton_pages_range.setText(String.format("%d – %d", from_page, to_page));
        singleton_parentPDFName.setText("Split from: " + original_PDF_Name);
        singleton_total_pages.setText("...");

        com.harsh.pdfstudio.utils.PdfMetadataLoader.loadAsync(
                requireContext(),
                pdfUri,
                singletonLoadGeneration,
                metadata -> {
                    if (!isAdded() || isRemoving() || getView() == null) return;
                    pdfPage = metadata.pageCount;
                    pdfSize = Byte_MB.convertByte(metadata.sizeBytes);
                    pdfName = metadata.displayName;
                    singleton_total_pages.setText(pdfPage + " Pages");
                    singleton_pdfSize.setText(pdfSize);
                    singleton_pdfName.setText(pdfName);
                    com.harsh.pdfstudio.utils.PdfOutputSettingsHelper.applyOnOutputReady(
                            this, singleton_Pdf_Uri, pdfName, pdfPage, pdfSize, "Split PDF"
                    );
                }
        );
    }

    private int dpToPx(int dp) {

        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics());
    }

    private int parseIntOrDefault(String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void updateMultipleSummary() {
        int count = list_of_multiple_pdfs != null ? list_of_multiple_pdfs.size() : 0;
        long totalBytes = 0L;
        if (list_of_multiple_pdfs != null) {
            for (FileItem item : list_of_multiple_pdfs) {
                totalBytes += item.getFileSize();
            }
        }
        String label = count == 1 ? "1 file generated" : count + " files generated";
        totalGeneratedFiles.setText(label);
        generatedFiles.setText(String.format("%d Generated PDF%s (%s)",
                count,
                count == 1 ? "" : "s",
                Byte_MB.convertByte(totalBytes)));
        selectAllBtn.setChecked(count > 0 && finalUri.size() == count);
        updateMultiSelectionButtons();
    }

    private void updateMultiSelectionButtons() {
        if (download_all_mul_pdfs == null || share_all_mul_pdfs == null) return;
        int totalCount = list_of_multiple_pdfs != null ? list_of_multiple_pdfs.size() : 0;
        int selectedCount = finalUri.size();
        long selectedBytes = 0L;
        if (list_of_multiple_pdfs != null) {
            for (FileItem item : list_of_multiple_pdfs) {
                if (finalUri.contains(item.getUri())) {
                    selectedBytes += item.getFileSize();
                }
            }
        }
        if (selectAllBtn != null) {
            selectAllBtn.setChecked(totalCount > 0 && selectedCount == totalCount);
        }
        if (totalCount > 0 && selectedCount == totalCount) {
            download_all_mul_pdfs.setText(String.format("Download All (%s)", Byte_MB.convertByte(selectedBytes)));
            share_all_mul_pdfs.setText("Share All");
        } else if (selectedCount > 0) {
            download_all_mul_pdfs.setText(String.format(java.util.Locale.US,
                    "Download Selected (%d • %s)", selectedCount, Byte_MB.convertByte(selectedBytes)));
            share_all_mul_pdfs.setText(String.format(java.util.Locale.US, "Share Selected (%d)", selectedCount));
        } else {
            download_all_mul_pdfs.setText("Download Selected (0)");
            share_all_mul_pdfs.setText("Share Selected (0)");
        }
    }

    private  void fillUriset(){

        for (FileItem item:list_of_multiple_pdfs){
            finalUri.add(item.getUri());
        }
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        executorService.shutdownNow();
        super.onDestroy();
    }

}