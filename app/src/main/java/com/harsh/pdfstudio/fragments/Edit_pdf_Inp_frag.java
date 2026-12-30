package com.harsh.pdfstudio.fragments;

import static android.app.Activity.RESULT_OK;
import static android.os.Looper.getMainLooper;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.text.SpannableString;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.EditPDF_adap;
import com.harsh.pdfstudio.creation.PdfEditorExporter;
import com.harsh.pdfstudio.model.EditPdfViewModel;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.model.SharingPages_VM_edt_pdf;
import com.harsh.pdfstudio.model.Sharing_data_adap_edt_pdf;
import com.harsh.pdfstudio.model.Store_pdf_VM_edt_pdf_inp_frag;
import com.harsh.pdfstudio.operations.EditOperation;
import com.harsh.pdfstudio.operations.PageOperation;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.Drag_n_Drop;
import com.harsh.pdfstudio.utils.Image_picker;
import com.harsh.pdfstudio.utils.PdfRendererLock;
import com.harsh.pdfstudio.utils.SaveFile;
import com.vertlix.utils.file.File_Size;
import com.vertlix.utils.file.GetFileName;
import com.vertlix.utils.pdf.PDF_Picker;
import com.vertlix.utils.pdf.Page_Count;
import org.jspecify.annotations.NonNull;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Stack;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


public class Edit_pdf_Inp_frag extends Fragment {

    public Edit_pdf_Inp_frag(){
        super(R.layout.edit_pdf_inp_frag);
    }

    boolean returnFromEdit_Pdf_Edit_Page=false;

    ActivityResultLauncher<Intent> pdfLauncher;

    ActivityResultLauncher<Intent> pickImagesLauncher;

    ConstraintLayout no_pdf_layout;

    View pdf_preview_layout;

    LinearLayout  btns_related_recyclerview;

    LinearLayout tipLayout;

    MaterialButton saveChangesBtn;

    RecyclerView recyclerView;

    EditPDF_adap adapter;

    MaterialButton uploadPDFBtn;

    TextView pdfName ,clearSelectedPages;

    TextView pdfMetaData;

    FileItem[] pdfList=new FileItem[1];

    LinearLayout pdfTools;

    LinearLayout totalPageSelected;

    MaterialCardView parentCard;

    MaterialButton addImages;

    TextView total_pages_text;

    TextView page_no_text,showPreviewBtn;

    LinearLayout editTextTool;

    LinearLayout replacePageTool,deletePages,moreOption,renameLayout;

    LinearLayout extractPageTool;

    LinearLayout watermarkTool;

    ExecutorService executor = Executors.newSingleThreadExecutor();

    Handler handler = new Handler(getMainLooper());
    private volatile boolean isDestroyed = false;

    TreeSet<Integer> selectedPagesForUi =new TreeSet<>();

    PdfRenderer pdfRenderer;

    EditPdfViewModel pdfOperationsModel;

    Store_pdf_VM_edt_pdf_inp_frag storePdf_edit_pdf;

    EditPDF_adap  storedAdapter;

    Set<Integer> modifiedPagesSet=new HashSet<>();

    HashMap<Integer, List<EditOperation>> modifiedPagesOperations;

    Stack<EditOperation> modifiedPagesStack;

    Sharing_data_adap_edt_pdf shareData_adap;

    List<PageItem> pdfPages=new ArrayList<>();

    SharingPages_VM_edt_pdf sharingData_viewModel;

    private android.widget.ImageView undoBtn, redoBtn;

    private View exportLoaderOverlay;
    private TextView exportLoaderStatus;
    private com.harsh.pdfstudio.custom_view.PdfOperationLoaderView exportLoaderView;

    private final Stack<List<PageItem>> undoPagesStack = new Stack<>();

    private final Stack<List<PageItem>> redoPagesStack = new Stack<>();

    private boolean isExporting = false;

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedBundle){

        super.onViewCreated(view, savedBundle);

        initializePage(view);

        showPreviewBtn.setText(R.string.preview);
        showPreviewBtn.setPadding(55,10,55,10);
        showPreviewBtn.setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.edit_pdf_preview_btn_text));

        showPreviewBtn(false);

        sharingData_viewModel =new ViewModelProvider(requireActivity())
                .get(SharingPages_VM_edt_pdf.class);


        uploadPDFBtn.setOnClickListener(v ->{

            Intent intent=PDF_Picker.pick_pdf();
            pdfLauncher.launch(intent);

        });


        editTextTool.setOnClickListener(v -> {
            List<PageItem> selected = sharingData_viewModel.getSelectedPageItems().getValue();
            if (selected == null || selected.isEmpty()) {
                Toast.makeText(requireContext(), "Select at least one page to edit", Toast.LENGTH_SHORT).show();
                return;
            }
            openEditPageFragment(null);
        });

        View backArrowToolbar = view.findViewById(R.id.backArrow_edit_pdf_inp_frag);
        if (backArrowToolbar != null) {
            backArrowToolbar.setOnClickListener(v -> requireActivity().finish());
        }

        android.widget.CheckBox selectAllCb = view.findViewById(R.id.selectAllCheckBox);
        View selectAllRow = view.findViewById(R.id.selectAllRow);
        if (selectAllCb != null) {
            View.OnClickListener toggleAll = v -> {
                if (adapter == null || adapter.getItemCount() == 0) return;
                boolean selectAllNow = v == selectAllCb
                        ? selectAllCb.isChecked()
                        : !selectAllCb.isChecked();
                if (v != selectAllCb) {
                    selectAllCb.setChecked(selectAllNow);
                }
                if (selectAllNow) {
                    selectAllPagesForEditing();
                } else {
                    clearAllSelectedPages();
                }
            };
            selectAllCb.setOnClickListener(toggleAll);
            if (selectAllRow != null) {
                selectAllRow.setOnClickListener(toggleAll);
            }
        }

        clearSelectedPages.setOnClickListener(v -> clearAllSelectedPages());

        deletePages.setOnClickListener(v -> deleteCurrentlySelectedPages());

        if (undoBtn != null) {
            undoBtn.setOnClickListener(v -> undoLastPageListChange());
        }

        if (redoBtn != null) {
            redoBtn.setOnClickListener(v -> redoLastPageListChange());
        }

        if (renameLayout != null) {
            renameLayout.setOnClickListener(v -> showRenamePdfDialog());
        }

        watermarkTool.setOnClickListener(v -> {
            List<PageItem> selected = sharingData_viewModel != null
                    ? sharingData_viewModel.getSelectedPageItems().getValue()
                    : null;
            if (selected == null || selected.isEmpty()) {
                Toast.makeText(requireContext(), "Select a page first", Toast.LENGTH_SHORT).show();
                return;
            }
            openEditPageFragment("watermark");
        });

        moreOption.setOnClickListener(this::showBottomOptionsMenu);

        saveChangesBtn.setOnClickListener(v -> exportAndSavePages(false, false));

        extractPageTool.setOnClickListener(v -> exportAndSavePages(true, false));

        showPreviewBtn.setOnClickListener(v -> exportAndSavePages(false, true));

        shareData_adap=new ViewModelProvider(requireActivity()).get(Sharing_data_adap_edt_pdf.class);

        pdfOperationsModel = new ViewModelProvider(requireActivity()).get(EditPdfViewModel.class);


         //  to store the selected pdf file
        storePdf_edit_pdf=new ViewModelProvider(requireActivity()).get(Store_pdf_VM_edt_pdf_inp_frag.class);

        storedAdapter=storePdf_edit_pdf.adapter;
        pdfRenderer = storePdf_edit_pdf.getActivePdfRenderer();


        if(storePdf_edit_pdf.hasPdfLoaded && storedAdapter != null){
             adapter = storedAdapter;
             if (storePdf_edit_pdf.currentPdf != null) {
                 pdfList[0] = storePdf_edit_pdf.currentPdf;
                 pdfName.setText(storePdf_edit_pdf.currentPdf.getName());
                 int pageCount = storedAdapter.getItemCount();
                 pdfMetaData.setText(String.format("%d Pages • %s", pageCount,
                         Byte_MB.convertByte(storePdf_edit_pdf.currentPdf.getFileSize())));
             }
             storedAdapter.setPageOperationsMap(
                     sharingData_viewModel != null
                             ? sharingData_viewModel.getModifiedPageOperationsMap()
                             : null
             );
             recyclerView.setLayoutManager(new GridLayoutManager(requireContext(), 3));
             recyclerView.setAdapter(storedAdapter);
             setItemTouchHelper();
             loadUi(true);
             syncSelectionUiFromViewModel(view);
         }

        else loadUi(false);

        if(returnFromEdit_Pdf_Edit_Page){

             boolean hasWork=pdfOperationsModel.isAnyJobDone();

             if(hasWork) handleModifiedPage();
             returnFromEdit_Pdf_Edit_Page = false;

         }


        handle_uploads();


        addImages.setOnClickListener(v -> {
            Intent intent= Image_picker.openImageFiles();
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
            pickImagesLauncher.launch(intent);


        });




    }

    private void initializePage(View view){

        no_pdf_layout = view.findViewById(R.id.initial_no_pdf_sel_upl_pdf);
        pdf_preview_layout = view.findViewById(R.id.preview_box);
        tipLayout=view.findViewById(R.id.tip_layout);
        btns_related_recyclerview=view.findViewById(R.id.btns__);
        saveChangesBtn=view.findViewById(R.id.saveChangesBtn);
        recyclerView=view.findViewById(R.id.recyclerView_edit_pdf);
        uploadPDFBtn=view.findViewById(R.id.uploadPdfBtn);
        pdfName=view.findViewById(R.id.pdf_file_name_edit_pdf);
        pdfMetaData=view.findViewById(R.id.metadata_edit_pdf);
        pdfTools=view.findViewById(R.id.toolsRow);
        addImages=view.findViewById(R.id.addImageBtn);
        totalPageSelected=view.findViewById(R.id.total_page_layout);
        parentCard=view.findViewById(R.id.parent_of_save_pdf_tools_layout);
        total_pages_text=view.findViewById(R.id.total_pages_text);
        page_no_text=view.findViewById(R.id.page_no_textView);
        editTextTool=view.findViewById(R.id.edit_text);
//        replacePageTool=view.findViewById(R.id.replace_page);
        extractPageTool=view.findViewById(R.id.extract_pages);
        watermarkTool=view.findViewById(R.id.waterMark);
        clearSelectedPages=view.findViewById(R.id.clearSelectedPages);
        deletePages=view.findViewById(R.id.delete_pages);
        moreOption=view.findViewById(R.id.moreOption);
        renameLayout=view.findViewById(R.id.rename_layout);
        undoBtn=view.findViewById(R.id.undo_btn);
        redoBtn=view.findViewById(R.id.redo_btn);
        updateUndoRedoUi();
        exportLoaderOverlay=view.findViewById(R.id.export_loader_overlay);
        exportLoaderStatus=view.findViewById(R.id.export_loader_status);
        exportLoaderView=view.findViewById(R.id.export_loader_view);
        if (exportLoaderView != null) {
            exportLoaderView.setLoaderType(
                    com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.EDT_1
            );
        }
        showPreviewBtn=view.findViewById(R.id.preview_or_save_edit_pdf);

    }

    private void loadUi(boolean isPdf_uploaded){

        no_pdf_layout.setVisibility(isPdf_uploaded ? View.GONE : View.VISIBLE);

        pdf_preview_layout.setVisibility(isPdf_uploaded ? View.VISIBLE : View.GONE);

        tipLayout.setVisibility(isPdf_uploaded ? View.VISIBLE : View.GONE);

        btns_related_recyclerview.setVisibility(isPdf_uploaded ? View.VISIBLE : View.GONE);

        saveChangesBtn.setVisibility(isPdf_uploaded ? View.VISIBLE : View.GONE);

        recyclerView.setVisibility(isPdf_uploaded ? View.VISIBLE : View.GONE);

        parentCard.setVisibility(isPdf_uploaded ? View.VISIBLE : View.GONE);

        if (!isPdf_uploaded) {
            if (addImages != null) addImages.setVisibility(View.GONE);
            if (pdfTools != null) pdfTools.setVisibility(View.GONE);
            if (totalPageSelected != null) totalPageSelected.setVisibility(View.GONE);
        }

        showPreviewBtn(isPdf_uploaded);




    }

    private void handle_uploads() {

        pdfLauncher=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),

                result -> {

                    if (result.getResultCode()!=RESULT_OK) return;

                    Intent data=result.getData();

                    if (result.getData()!=null){
                        final android.content.Context appContext = requireContext().getApplicationContext();
                        com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(appContext, data);
                        final Uri uri = data.getData();

                        if (!isDestroyed && !executor.isShutdown()) {
                            try {
                                executor.execute(() -> {
                                    String fileName = GetFileName.getFileName(appContext, uri);
                                    int pageCount = Page_Count.getPdfPageCount(appContext, uri);
                                    long fileSize = File_Size.getFileSize(appContext, uri);
                                    final FileItem loadedItem = new FileItem(fileName, uri, fileSize, pageCount);

                                    handler.post(() -> {
                                        if (isDestroyed || !isAdded() || getView() == null) {
                                            return;
                                        }
                                        pdfList[0] = loadedItem;
                                        loadData();
                                        modifyUiForPageSelected(false, false);
                                    });
                                });
                            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                            }
                        }

                    }

                    else{
                        Toast.makeText(requireContext(),"Something Wrong",Toast.LENGTH_SHORT).show();
                    }




                });

        pickImagesLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {

                                if (result.getResultCode() != Activity.RESULT_OK) return;
                                Intent data = result.getData();
                                if (data == null) return;
                                com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(requireContext(), data);

                                // Multiple or single images selected
                                List<Uri> pickedUris = new ArrayList<>();
                                if (data.getClipData() != null) {
                                    ClipData clipData = data.getClipData();
                                    for (int i = 0; i < clipData.getItemCount(); i++) {
                                        Uri uri = clipData.getItemAt(i).getUri();
                                        if (uri != null) {
                                            pickedUris.add(uri);
                                        }
                                    }
                                } else if (data.getData() != null) {
                                    pickedUris.add(data.getData());
                                }
                                addImagesToPageList(pickedUris);

                            }
                        }
                );
    }

    private void loadData(){

        FileItem item=pdfList[0];

        pdfName.setText(item.getName());
        pdfMetaData.setText(String.format("%d Pages • %s",item.getPageCount(),
                Byte_MB.convertByte(item.getFileSize())));

        loadUi(true);
        settingUpAdapter();

    }

    private final java.util.concurrent.atomic.AtomicInteger rendererInitGeneration = new java.util.concurrent.atomic.AtomicInteger(0);

    private void settingUpAdapter(){

        Uri uri=pdfList[0].getUri();

        if (recyclerView != null) {
            recyclerView.setAdapter(null);
        }
        if (adapter != null) {
            adapter.shutdown();
            adapter = null;
        }
        if (storePdf_edit_pdf != null) {
            storePdf_edit_pdf.releaseOwnedPdfResources();
            storePdf_edit_pdf.hasPdfLoaded = false;
        }
        pdfRenderer = null;

        final int reqId = rendererInitGeneration.incrementAndGet();
        final android.content.Context appCtx = requireContext().getApplicationContext();
        final int pages = pdfList[0].getPageCount();
        final FileItem currentPdfItem = pdfList[0];

        if (isDestroyed || executor.isShutdown()) {
            return;
        }

        executor.execute(() -> {
            if (isDestroyed || rendererInitGeneration.get() != reqId) {
                return;
            }
            ParcelFileDescriptor openedPfd = null;
            PdfRenderer openedRenderer = null;
            try {
                openedPfd = appCtx.getContentResolver().openFileDescriptor(uri, "r");
                if (openedPfd == null) {
                    throw new IOException("Unable to open PDF file descriptor");
                }
                openedRenderer = new PdfRenderer(openedPfd);
                if (isDestroyed || rendererInitGeneration.get() != reqId) {
                    PdfRendererLock.closeSafely(openedRenderer, openedPfd);
                    return;
                }
                final ArrayList<PageItem> newPages = new ArrayList<>(Math.max(0, pages));
                for (int i = 0; i < pages; i++) {
                    newPages.add(new PageItem(i));
                }
                final ParcelFileDescriptor finalPfd = openedPfd;
                final PdfRenderer finalRenderer = openedRenderer;
                openedPfd = null;
                openedRenderer = null;

                handler.post(() -> {
                    if (isDestroyed || !isAdded() || getView() == null
                            || rendererInitGeneration.get() != reqId) {
                        PdfRendererLock.closeSafely(finalRenderer, finalPfd);
                        return;
                    }
                    boolean ownershipTransferred = false;
                    try {
                        pdfPages.clear();
                        pdfPages.addAll(newPages);
                        shareData_adap.setFileList(pdfPages);

                        adapter = new EditPDF_adap(finalRenderer);
                        setItemTouchHelper();

                        storePdf_edit_pdf.setPdfResources(finalRenderer, finalPfd);
                        ownershipTransferred = true;
                        pdfRenderer = finalRenderer;

                        storePdf_edit_pdf.adapter = adapter;
                        storePdf_edit_pdf.currentPdf = currentPdfItem;
                        storePdf_edit_pdf.hasPdfLoaded = true;
                        storePdf_edit_pdf.pdfSize = pages;

                        adapter.setFileList(pdfPages);
                        bindEditAdapterCallbacks();
                    } catch (Exception e) {
                        if (ownershipTransferred && storePdf_edit_pdf != null) {
                            storePdf_edit_pdf.releaseOwnedPdfResources();
                            storePdf_edit_pdf.hasPdfLoaded = false;
                        } else {
                            PdfRendererLock.closeSafely(finalRenderer, finalPfd);
                        }
                        pdfRenderer = null;
                        Toast.makeText(requireContext(), "Unable to open PDF pages", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                PdfRendererLock.closeSafely(openedRenderer, openedPfd);
                handler.post(() -> {
                    if (!isDestroyed && isAdded() && getView() != null
                            && rendererInitGeneration.get() == reqId) {
                        Toast.makeText(requireContext(), "Unable to open PDF pages", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void bindEditAdapterCallbacks() {


            adapter.onPDFPage(new EditPDF_adap.onPDFPageClicks() {
                                  @Override
                                  public void moreOptionClick(View anchorView, PageItem item, int position) {

                                      PopupMenu popupMenu=new PopupMenu(requireContext(),anchorView, Gravity.END,0,R.style.PopupMenuStyle);

                                      popupMenu.getMenu().add(0,1,0,"Edit Page");
                                      popupMenu.getMenu().add(0,2,1,"Crop Page");
                                      popupMenu.getMenu().add(0,3,2,"Rotate Page");
                                      popupMenu.getMenu().add(0,4,3,"Delete Page");

                                      Menu menu = popupMenu.getMenu();
                                      for (int i = 0; i < menu.size(); i++) {
                                          MenuItem menuItem = menu.getItem(i);

                                          SpannableString spanString = new SpannableString(menuItem.getTitle());
                                          spanString.setSpan(
                                                  new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.edit_pdf_popup_text)),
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

                                      popupMenu.setOnMenuItemClickListener(menuItem -> {
                                          int id = menuItem.getItemId();
                                          if (id == 4) {
                                              deleteSinglePage(item);
                                              return true;
                                          }
                                          clearAllSelectedPages();
                                          item.setIsSelected(true);
                                          selectedPagesForUi.add(item.getPdfPageIndex() + 1);
                                          sharingData_viewModel.addSelectedPageItem(item);
                                          if (id == 1) {
                                              openEditPageFragment(null);
                                          } else if (id == 2) {
                                              openEditPageFragment("crop");
                                          } else if (id == 3) {
                                              openEditPageFragment("rotate");
                                          }
                                          return true;
                                      });

                                      popupMenu.show();


                                  }

                                  @Override
                                  public void pageClick(int operation, int pageNum,PageItem item) {

                                      if(operation==1){
                                          selectedPagesForUi.add(pageNum);
                                          sharingData_viewModel.addSelectedPageItem(item);



                                      }

                                      if(operation==-1){
                                          selectedPagesForUi.remove(Integer.valueOf(pageNum));
                                          sharingData_viewModel.removeSelectedPageItem(item);

                                      }


                                      StringJoiner joiner = new StringJoiner(", ");

                                      for (Integer num : selectedPagesForUi) {
                                          joiner.add(String.valueOf(num));
                                      }

                                      String pages = joiner.toString();

                                      page_no_text.setText(pages);

                                      total_pages_text.setText(selectedPagesForUi.size()+" Pages Selected");

                                      modifyUiForPageSelected(selectedPagesForUi.size()>0,selectedPagesForUi.size()>1);

                                  }

                                  @Override
                                  public void onDoubleTapPage(){}
                              }
            );

            recyclerView.setLayoutManager(new GridLayoutManager(requireContext(),3));

            recyclerView.setAdapter(adapter);



            if (shareData_adap != null) {
                shareData_adap.getFileList().removeObservers(getViewLifecycleOwner());
                shareData_adap.getFileList().observe(getViewLifecycleOwner(), list -> {
                    if (adapter != null) {
                        adapter.setFileList(list);
                    }
                });
            }
    }

    private void modifyUiForPageSelected(boolean hasSelection, boolean hasMultipleSelection){

        addImages.setVisibility( hasSelection ? View.GONE : View.VISIBLE );
        totalPageSelected.setVisibility( hasSelection ? View.VISIBLE : View.GONE );
        pdfTools.setVisibility( hasSelection ? View.VISIBLE : View.GONE);

        parentCard.setCardBackgroundColor(
                hasSelection
                        ? ContextCompat.getColor(requireContext(), R.color.color_surface_variant)
                        : ContextCompat.getColor(requireContext(), R.color.color_surface)
        );

        extractPageTool.setVisibility( hasMultipleSelection ? View.VISIBLE : View.GONE);
        watermarkTool.setVisibility( hasMultipleSelection ? View.GONE : View.VISIBLE );


    }

    private void setItemTouchHelper(){

        Drag_n_Drop drag_n_drop=new Drag_n_Drop(adapter);

        ItemTouchHelper touchHelper = new ItemTouchHelper(drag_n_drop.callback);
        touchHelper.attachToRecyclerView(recyclerView);

    }

    private void showPreviewBtn(boolean show){
        showPreviewBtn.setVisibility(show ? View.VISIBLE:View.GONE);
    }

    private void handleModifiedPage(){

        modifiedPagesStack=pdfOperationsModel.getStackOfModifiedPage();

        for(EditOperation op:modifiedPagesStack){

            modifiedPagesSet.add(op.getPageNumber());

        }

        modifiedPagesOperations=pdfOperationsModel.getPdfOperationsList();

        storedAdapter.informAdapterAboutModifiedPages(modifiedPagesStack,modifiedPagesOperations);
        storedAdapter.notifyDataSetChanged();

    }

    private void syncSelectionUiFromViewModel(View rootView) {
        selectedPagesForUi.clear();
        List<PageItem> selected = sharingData_viewModel != null
                ? sharingData_viewModel.getSelectedPageItems().getValue()
                : null;
        if (selected != null) {
            for (PageItem item : selected) {
                if (item != null) {
                    selectedPagesForUi.add(item.getPdfPageIndex() + 1);
                }
            }
        }
        StringJoiner joiner = new StringJoiner(", ");
        for (Integer num : selectedPagesForUi) {
            joiner.add(String.valueOf(num));
        }
        page_no_text.setText(joiner.toString());
        total_pages_text.setText(selectedPagesForUi.size() + " Pages Selected");
        modifyUiForPageSelected(!selectedPagesForUi.isEmpty(), selectedPagesForUi.size() > 1);
        if (rootView != null && adapter != null) {
            android.widget.CheckBox cb = rootView.findViewById(R.id.selectAllCheckBox);
            if (cb != null) {
                cb.setChecked(!selectedPagesForUi.isEmpty() && selectedPagesForUi.size() == adapter.getItemCount());
            }
        }
    }

    private void openEditPageFragment(String initialAction) {
        Edit_Pdf_Edit_Page editPdfEditPageFrag = new Edit_Pdf_Edit_Page();
        if (initialAction != null) {
            Bundle args = new Bundle();
            args.putString("initial_action", initialAction);
            editPdfEditPageFrag.setArguments(args);
        }
        returnFromEdit_Pdf_Edit_Page = true;
        requireActivity()
                .getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.Fragment_container, editPdfEditPageFrag)
                .addToBackStack(null)
                .commit();
    }

    private void selectAllPagesForEditing() {
        if (adapter == null) return;
        selectedPagesForUi.clear();
        sharingData_viewModel.clearSelectedPageItems();
        adapter.selectAllPages();
        StringJoiner joiner = new StringJoiner(", ");
        for (PageItem item : adapter.getList()) {
            int p = item.getPdfPageIndex() + 1;
            selectedPagesForUi.add(p);
            sharingData_viewModel.addSelectedPageItem(item);
            joiner.add(String.valueOf(p));
        }
        page_no_text.setText(joiner.toString());
        total_pages_text.setText(selectedPagesForUi.size() + " Pages Selected");
        modifyUiForPageSelected(!selectedPagesForUi.isEmpty(), selectedPagesForUi.size() > 1);
    }

    private void clearAllSelectedPages() {
        modifyUiForPageSelected(false, false);
        selectedPagesForUi.clear();
        if (adapter != null) {
            adapter.removeSelectedPages();
        }
        sharingData_viewModel.clearSelectedPageItems();
        if (getView() != null) {
            android.widget.CheckBox cb = getView().findViewById(R.id.selectAllCheckBox);
            if (cb != null) cb.setChecked(false);
        }
    }

    private void deleteCurrentlySelectedPages() {
        List<PageItem> selected = sharingData_viewModel.getSelectedPageItems().getValue();
        if (selected == null || selected.isEmpty()) {
            Toast.makeText(requireContext(), "No pages selected", Toast.LENGTH_SHORT).show();
            return;
        }
        undoPagesStack.push(new ArrayList<>(pdfPages));
        redoPagesStack.clear();

        java.util.HashSet<Long> idsToRemove = new java.util.HashSet<>();
        for (PageItem item : selected) {
            idsToRemove.add(item.getId());
        }
        pdfPages.removeIf(item -> idsToRemove.contains(item.getId()));
        syncPagesAfterMutation();
    }

    private void deleteSinglePage(PageItem target) {
        if (target == null) return;
        undoPagesStack.push(new ArrayList<>(pdfPages));
        redoPagesStack.clear();

        pdfPages.removeIf(item -> item.getId() == target.getId());
        syncPagesAfterMutation();
    }

    /**
     * Appends one or more image URIs as a single undoable page-list operation.
     * Empty or null inputs do not record undo history or clear redo history.
     */
    void addImagesToPageList(List<Uri> imageUris) {
        if (imageUris == null || imageUris.isEmpty()) {
            return;
        }
        List<Uri> validUris = new ArrayList<>();
        for (Uri uri : imageUris) {
            if (uri != null) {
                validUris.add(uri);
            }
        }
        if (validUris.isEmpty()) {
            return;
        }

        undoPagesStack.push(new ArrayList<>(pdfPages));
        redoPagesStack.clear();

        for (Uri uri : validUris) {
            pdfPages.add(new PageItem(uri, pdfPages.size()));
        }
        syncPagesAfterMutation();
    }

    private void undoLastPageListChange() {
        if (undoPagesStack.isEmpty()) {
            return;
        }
        redoPagesStack.push(new ArrayList<>(pdfPages));
        pdfPages.clear();
        pdfPages.addAll(undoPagesStack.pop());
        syncPagesAfterMutation();
    }

    private void redoLastPageListChange() {
        if (redoPagesStack.isEmpty()) {
            return;
        }
        undoPagesStack.push(new ArrayList<>(pdfPages));
        pdfPages.clear();
        pdfPages.addAll(redoPagesStack.pop());
        syncPagesAfterMutation();
    }

    private void syncPagesAfterMutation() {
        EditPDF_adap activeAdapter = adapter != null ? adapter : storedAdapter;
        if (activeAdapter != null) {
            activeAdapter.setFileList(new ArrayList<>(pdfPages));
        }
        if (shareData_adap != null) {
            shareData_adap.setFileList(new ArrayList<>(pdfPages));
        }
        boolean hasPages = !pdfPages.isEmpty();
        if (storePdf_edit_pdf != null) {
            storePdf_edit_pdf.hasPdfLoaded = hasPages;
        }
        clearAllSelectedPages();
        loadUi(hasPages);
        if (hasPages) {
            modifyUiForPageSelected(false, false);
        }
        updateUndoRedoUi();
        reconcileInputSignatureReferences();
    }

    private void reconcileInputSignatureReferences() {
        if (sharingData_viewModel == null || getContext() == null) {
            return;
        }
        java.util.Set<Long> reachablePageIds = new java.util.HashSet<>();
        for (PageItem item : pdfPages) {
            if (item != null) reachablePageIds.add(item.getId());
        }
        for (List<PageItem> snapshot : undoPagesStack) {
            if (snapshot == null) continue;
            for (PageItem item : snapshot) {
                if (item != null) reachablePageIds.add(item.getId());
            }
        }
        for (List<PageItem> snapshot : redoPagesStack) {
            if (snapshot == null) continue;
            for (PageItem item : snapshot) {
                if (item != null) reachablePageIds.add(item.getId());
            }
        }
        List<PageOperation> reachableOps = new ArrayList<>();
        Map<Long, List<PageOperation>> opsMap = sharingData_viewModel.getModifiedPageOperationsMap();
        if (opsMap != null) {
            for (Map.Entry<Long, List<PageOperation>> entry : opsMap.entrySet()) {
                if (reachablePageIds.contains(entry.getKey()) && entry.getValue() != null) {
                    reachableOps.addAll(entry.getValue());
                }
            }
        }
        sharingData_viewModel
                .getSignatureTracker(getContext().getApplicationContext())
                .reconcileOperationReferences(reachableOps);
    }

    private void updateUndoRedoUi() {
        if (!isAdded()) return;
        android.content.res.ColorStateList whiteTint =
                ContextCompat.getColorStateList(requireContext(), R.color.color_on_primary);
        if (undoBtn != null) {
            undoBtn.setImageTintList(whiteTint);
            undoBtn.setAlpha(undoPagesStack.isEmpty() ? 0.45f : 1.0f);
        }
        if (redoBtn != null) {
            redoBtn.setImageTintList(whiteTint);
            redoBtn.setAlpha(redoPagesStack.isEmpty() ? 0.45f : 1.0f);
        }
    }

    private void exportAndSavePages(boolean selectedOnly, boolean previewOnly) {
        if (isExporting) {
            return;
        }

        EditPDF_adap activeAdapter = adapter != null ? adapter : storedAdapter;
        PdfRenderer vmRenderer = storePdf_edit_pdf != null ? storePdf_edit_pdf.getActivePdfRenderer() : null;
        PdfRenderer localRenderer = (pdfRenderer != null && !PdfRendererLock.isClosed(pdfRenderer)) ? pdfRenderer : null;
        PdfRenderer activeRenderer = vmRenderer != null ? vmRenderer : localRenderer;

        List<PageItem> orderedAll = activeAdapter != null && activeAdapter.getList() != null
                ? activeAdapter.getList()
                : pdfPages;

        if (orderedAll == null || orderedAll.isEmpty()) {
            Toast.makeText(requireContext(), "No pages available to export", Toast.LENGTH_SHORT).show();
            return;
        }

        final List<PageItem> pagesToExport;
        if (selectedOnly) {
            List<PageItem> selected = sharingData_viewModel != null
                    ? sharingData_viewModel.getSelectedPageItems().getValue()
                    : null;
            if (selected == null || selected.isEmpty()) {
                Toast.makeText(requireContext(), "Select at least one page to extract", Toast.LENGTH_SHORT).show();
                return;
            }
            Set<Long> selectedIds = new HashSet<>();
            for (PageItem item : selected) {
                if (item != null) {
                    selectedIds.add(item.getId());
                }
            }
            pagesToExport = new ArrayList<>();
            for (PageItem item : orderedAll) {
                if (item != null && selectedIds.contains(item.getId())) {
                    pagesToExport.add(item);
                }
            }
            if (pagesToExport.isEmpty()) {
                Toast.makeText(requireContext(), "Select at least one page to extract", Toast.LENGTH_SHORT).show();
                return;
            }
        } else {
            pagesToExport = new ArrayList<>(orderedAll);
        }

        Map<Long, List<PageOperation>> opsSnapshot = new HashMap<>();
        if (sharingData_viewModel != null && sharingData_viewModel.getModifiedPageOperationsMap() != null) {
            for (Map.Entry<Long, List<PageOperation>> entry : sharingData_viewModel.getModifiedPageOperationsMap().entrySet()) {
                if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                    opsSnapshot.put(entry.getKey(), new ArrayList<>(entry.getValue()));
                }
            }
        }

        String rawName = (pdfList[0] != null && pdfList[0].getName() != null)
                ? pdfList[0].getName()
                : "edited_document";
        String baseName = rawName.replaceFirst("(?i)\\.pdf$", "").replaceAll("[\\\\/:*?\"<>|]", "_");
        if (baseName.isEmpty()) {
            baseName = "edited_document";
        }
        String fileName = previewOnly
                ? com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("preview_" + baseName + "_")
                : com.harsh.pdfstudio.utils.GenerateName.generateUniqueName(baseName + (selectedOnly ? "_extracted_" : "_edited_"));

        final android.content.Context appContext = requireContext().getApplicationContext();
        final File outDir = new File(appContext.getCacheDir(), previewOnly ? "editor_preview" : "editor_exports");
        final File outFile = new File(outDir, fileName);

        if (isDestroyed || executor.isShutdown()) {
            return;
        }

        final com.harsh.pdfstudio.utils.SignatureTempFileTracker.ExportLease exportLease =
                sharingData_viewModel != null
                        ? sharingData_viewModel.getSignatureTracker(appContext).acquireExportLease(opsSnapshot)
                        : null;
        if (sharingData_viewModel != null && exportLease == null) {
            Toast.makeText(requireContext(), "Signature file is no longer available", Toast.LENGTH_SHORT).show();
            return;
        }

        isExporting = true;
        setExportButtonsEnabled(false);
        showExportLoader(previewOnly
                ? "Preparing preview..."
                : (selectedOnly ? "Extracting pages..." : "Saving PDF..."));

        final Uri sourcePdfUri = (pdfList[0] != null) ? pdfList[0].getUri() : null;
        try {
            executor.execute(() -> {
                try {
                    PdfEditorExporter.exportPagesToPdf(
                            appContext, sourcePdfUri, pagesToExport, activeRenderer, opsSnapshot, outFile);
                    Uri fileUri = FileProvider.getUriForFile(
                            appContext,
                            appContext.getPackageName() + ".provider",
                            outFile
                    );
                    if (!previewOnly) {
                        int pageCount = Page_Count.getPdfPageCount(appContext, fileUri);
                        String fileSize = Byte_MB.convertByte(outFile.length());
                        SaveFile.savePDF(appContext, fileUri, outFile.getName(), pageCount, fileSize, false, "Edit PDF");
                    }

                    handler.post(() -> {
                        isExporting = false;
                        if (isDestroyed || !isAdded() || getView() == null) {
                            return;
                        }
                        hideExportLoader();
                        setExportButtonsEnabled(true);

                        if (!previewOnly) {
                            Toast.makeText(
                                    requireContext(),
                                    selectedOnly ? "Extracted PDF saved" : "Edited PDF saved",
                                    Toast.LENGTH_SHORT
                            ).show();
                        }

                        Intent viewerIntent = new Intent(requireContext(), PdfViewerActivity.class);
                        viewerIntent.setData(fileUri);
                        viewerIntent.putExtra("pdf_uri", fileUri);
                        viewerIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        if (previewOnly) {
                            viewerIntent.putExtra("mode", "preview");
                        }
                        startActivity(viewerIntent);
                    });
                } catch (Exception | OutOfMemoryError e) {
                    handler.post(() -> {
                        isExporting = false;
                        if (isDestroyed || !isAdded() || getView() == null) {
                            return;
                        }
                        hideExportLoader();
                        setExportButtonsEnabled(true);
                        Toast.makeText(requireContext(), "Failed to export PDF", Toast.LENGTH_SHORT).show();
                    });
                } finally {
                    if (exportLease != null) {
                        exportLease.release();
                    }
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            if (exportLease != null) {
                exportLease.release();
            }
            isExporting = false;
            hideExportLoader();
            setExportButtonsEnabled(true);
        }
    }

    private void showExportLoader(String status) {
        if (exportLoaderStatus != null && status != null) {
            exportLoaderStatus.setText(status);
        }
        if (exportLoaderOverlay != null) {
            exportLoaderOverlay.setVisibility(View.VISIBLE);
        }
        if (exportLoaderView != null) {
            exportLoaderView.startAnimation();
        }
    }

    private void hideExportLoader() {
        if (exportLoaderView != null) {
            exportLoaderView.stopAnimation();
        }
        if (exportLoaderOverlay != null) {
            exportLoaderOverlay.setVisibility(View.GONE);
        }
    }

    @Override
    public void onDestroyView() {
        hideExportLoader();
        handler.removeCallbacksAndMessages(null);
        if (recyclerView != null) {
            recyclerView.setAdapter(null);
        }
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        isDestroyed = true;
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        super.onDestroy();
    }

    private void setExportButtonsEnabled(boolean enabled) {
        if (saveChangesBtn != null) {
            saveChangesBtn.setEnabled(enabled);
            saveChangesBtn.setText(enabled ? "Save Changes" : "Saving...");
        }
        if (extractPageTool != null) extractPageTool.setEnabled(enabled);
        if (showPreviewBtn != null) showPreviewBtn.setEnabled(enabled);
    }

    private void showRenamePdfDialog() {
        if (pdfList[0] == null) {
            Toast.makeText(requireContext(), "Load a PDF first", Toast.LENGTH_SHORT).show();
            return;
        }
        String currentName = pdfList[0].getName() != null ? pdfList[0].getName() : "document.pdf";
        String base = currentName.replaceFirst("(?i)\\.pdf$", "");

        android.widget.EditText input = new android.widget.EditText(requireContext());
        input.setText(base);
        input.setSingleLine(true);
        input.setSelection(base.length());
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(requireContext());
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Rename PDF")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Rename", (dialog, which) -> {
                    String entered = input.getText() != null ? input.getText().toString().trim() : "";
                    String sanitized = entered.replaceAll("[\\\\/:*?\"<>|]", "_");
                    if (sanitized.isEmpty()) {
                        Toast.makeText(requireContext(), "Enter a valid file name", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String finalName = sanitized.toLowerCase().endsWith(".pdf") ? sanitized : sanitized + ".pdf";
                    FileItem oldItem = pdfList[0];
                    pdfList[0] = new FileItem(finalName, oldItem.getUri(), oldItem.getFileSize(), oldItem.getPageCount());
                    if (storePdf_edit_pdf != null) {
                        storePdf_edit_pdf.currentPdf = pdfList[0];
                    }
                    pdfName.setText(finalName);
                })
                .show();
    }

    private void showBottomOptionsMenu(View anchor) {
        PopupMenu popupMenu = new PopupMenu(requireContext(), anchor, Gravity.END, 0, R.style.PopupMenuStyle);
        popupMenu.getMenu().add(0, 1, 0, "Rotate");
        popupMenu.getMenu().add(0, 2, 1, "Crop");
        popupMenu.getMenu().add(0, 3, 2, "Watermark");
        popupMenu.getMenu().add(0, 4, 3, "Extract");
        popupMenu.getMenu().add(0, 5, 4, "Delete");
        popupMenu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 4) {
                exportAndSavePages(true, false);
                return true;
            } else if (id == 5) {
                deleteCurrentlySelectedPages();
                return true;
            }
            List<PageItem> selected = sharingData_viewModel != null
                    ? sharingData_viewModel.getSelectedPageItems().getValue()
                    : null;
            if (selected == null || selected.isEmpty()) {
                Toast.makeText(requireContext(), "Select a page first", Toast.LENGTH_SHORT).show();
                return true;
            }
            if (id == 1) {
                openEditPageFragment("rotate");
                return true;
            } else if (id == 2) {
                openEditPageFragment("crop");
                return true;
            } else if (id == 3) {
                openEditPageFragment("watermark");
                return true;
            }
            return false;
        });
        popupMenu.show();
    }

}