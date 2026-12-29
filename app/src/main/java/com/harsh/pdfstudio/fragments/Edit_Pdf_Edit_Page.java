package com.harsh.pdfstudio.fragments;

import static android.app.Activity.RESULT_OK;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputFilter;
import android.text.Spanned;
import android.text.TextWatcher;
import android.util.Log;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.core.view.WindowInsetsCompat;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.cardview.widget.CardView;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.github.chrisbanes.photoview.PhotoView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.FontAdapter;
import com.harsh.pdfstudio.custom_view.AddImageView;
import com.harsh.pdfstudio.custom_view.AddTextView;
import com.harsh.pdfstudio.custom_view.ColorPickerView;
import com.harsh.pdfstudio.custom_view.CropImageView;
import com.harsh.pdfstudio.custom_view.EraserView;
import com.harsh.pdfstudio.custom_view.SignaturePadView;
import com.harsh.pdfstudio.managers.FontManager;
import com.harsh.pdfstudio.model.AddImageObject;
import com.harsh.pdfstudio.model.AddTextObject;
import com.harsh.pdfstudio.model.EditPdfViewModel;
import com.harsh.pdfstudio.model.FontItem;
import com.harsh.pdfstudio.model.ImageObject;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.model.SharingPages_VM_edt_pdf;
import com.harsh.pdfstudio.operations.AddImageOperation;
import com.harsh.pdfstudio.operations.CropOperation;
import com.harsh.pdfstudio.operations.EraseOperation;
import com.harsh.pdfstudio.operations.ExtractOperation;
import com.harsh.pdfstudio.operations.PageOperation;
import com.harsh.pdfstudio.operations.PageRenderContext;
import com.harsh.pdfstudio.operations.ReplaceOperation;
import com.harsh.pdfstudio.operations.RotateOperation;
import com.harsh.pdfstudio.operations.WatermarkOperation;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.Dp_to_Px;
import com.harsh.pdfstudio.utils.GenerateBitmapFromImgUri;
import com.harsh.pdfstudio.utils.GenerateBitmapFromPDF;
import com.harsh.pdfstudio.utils.Image_picker;
import com.harsh.pdfstudio.utils.SaveFile;
import com.harsh.pdfstudio.utils.SignatureSaveHandle;
import com.harsh.pdfstudio.utils.SignatureTempFileTracker;
import com.vertlix.utils.file.File_Size;
import com.vertlix.utils.file.GetFileName;
import com.vertlix.utils.pdf.Page_Count;
import org.jspecify.annotations.NonNull;
import java.io.File;
import java.io.IOException;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Stack;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Edit_Pdf_Edit_Page extends Fragment {

    private  int currentPage;

    PhotoView edit_page_imageView;
    com.harsh.pdfstudio.custom_view.SignatureOverlayView signatureOverlayView;

    int addTextTextColor = Color.BLUE;

    PdfRenderer pdfRenderer;

    FontAdapter fontAdapter;

    private boolean isBold = false;
    private boolean isItalic = false;
    private boolean isUnderline = false;
    private boolean isStrike = false;

    private int selectedWeight = 400;


    private ActivityResultLauncher<Intent> pickImagesLauncher;

    ArrayList<Uri> watermark_logo_list = new ArrayList<>();

    ExecutorService executorService = Executors.newSingleThreadExecutor();

    Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean isViewAlive = false;
    private volatile boolean isFragmentDestroyed = false;
    private SignatureSaveHandle activeSignatureHandle;
    private final java.util.Set<File> stagedSignatureFiles = new java.util.HashSet<>();

    private boolean isUiAlive() {
        return isViewAlive && !isFragmentDestroyed && isAdded()
                && getView() != null && getActivity() != null && !getActivity().isFinishing();
    }

    private void pushOverlay(@Nullable View overlay) {
        if (overlay == null) return;
        if (activeOverlay == null) {
            activeOverlay = new Stack<>();
        }
        if (activeOverlay.isEmpty() || activeOverlay.peek() != overlay) {
            activeOverlay.push(overlay);
        }
    }


    CardView edit_page_cardview;

    String addTextFontSelected ;

    List<PageItem> pdfSelectedPages;

    ImageButton prevPage, nextPage;

    ImageView watermark_logo_imageView , undo,redo ,
            back_arrow_watermark, selected_img_preview,
            back_arrow_editPage, back_arrow_export_page;

    int currentPageIndex = 0;

    TextView pageCounter, btnText, btnImage,loadingBar_text,
            saveChanges,cancelSave_discardLayout ,
            preview_watermark_text ,opacity_value, size_value,
            rotation_value, size_textView, imageNametv, change_img_tv,
            extension_exp_pdf;

    Button btnSelectImage;

    MaterialButton btnApplyWatermark,saveChangesBtn_save_dis_layout,
                  discardChangesBtn_save_dis_layout, exportPage,
                  addMoreText_addtextLayout,
                  cancelEraserBtn;

    MaterialCardView  colorSelector;

    Slider rotationSlider, opacitySlider, sizeSlider;

    EditText edtText , edtTxtExpPage;

    LinearLayout addText, addImage, addWatermark,
            crop, delete, sign, eraser, moreToolsLayout,
            moreToolsClickLayout, replacePage, extractPage,
            rotateLeft, rotateRight;

    View watermarkOverlay, selectedImageCard, exportLayout,loadingBar,
            save_discard_layout,cropLayout, addImageOverlay , addTextOverlay ,
            fontSelector , styleSelector, eraserOverlay;

    ColorPickerView colorPicker;

    MaterialCheckBox checkBoxExpPage;

    private boolean keyboardVisible = false;
    private boolean finishingTextEditing = false;

    ConstraintLayout editPageLayout , exportPdf, exportJpg, exportPng ;

    FrameLayout watermarkPreviewContainer, moreToolsOverlay,
                radioPDF, radioJPEG, radioPNG;

    MaterialAutoCompleteTextView dropdown_position;

    private boolean isImageWatermark;

    private Bitmap logoWatermarkBitmap=null;

    boolean moreToolsClickLayoutVisibility = false;

    PageItem swapImg_addImg_uri=null;

    TextInputEditText hexTextBox;

    AddTextView addTextView;

    boolean hasUnsavedChanges=false;

    EditPdfViewModel pdfOperationModel;

    private final com.harsh.pdfstudio.utils.EditorBitmapCacheBudget.Partition cacheBudget =
            com.harsh.pdfstudio.utils.EditorBitmapCacheBudget.computePartition();

    EditText addTextEditText;

    Slider addTextOpacitySlider, addTextSizeSlider;

    Stack<PageOperation> undoStack=new Stack<>();

    Stack<PageOperation> redoStack=new Stack<>();

    final Map<PageOperation, Long> opPageIdMap = new java.util.IdentityHashMap<>();

    HashMap<Long, List<PageOperation>> modifiedPagesMap = new HashMap<Long, List<PageOperation>>();

    private List<FontItem> fonts;
    private FontManager fontManager;

    CircularProgressIndicator progressBar;
    TextView stylePreview , styleTitle;

    Set<Long> modifiedIdSet=new HashSet<>();

    SharingPages_VM_edt_pdf sharingDateBtwFrag;

    final Map<Long, Integer> committedOpCountsByPage = new HashMap<>();

    boolean isAnyOpPerformed=false;

    private boolean updatingEditText = false;
    private AddTextObject editingObject = null;

    private boolean creatingNewText = false;
    private String originalText;


    Stack<View> activeOverlay;

    private boolean maxTextSizeToastShown = false;
    private boolean addTextBoxListenersAttached = false;
    //
    ImageButton eraserUndoBtn, eraserRedoBtn;
    ImageView backArrowAddText;

    CropImageView cropImageView;
    private com.harsh.pdfstudio.fragments.editor.CropOverlayController cropController;
    private com.harsh.pdfstudio.fragments.editor.EraserOverlayController eraserController;
    private com.harsh.pdfstudio.fragments.editor.ImageOverlayController imageController;
    private com.harsh.pdfstudio.fragments.editor.TextOverlayController textController;

    AddImageView addImageView;

    MaterialButton cancelAddImage,
            applyAddImage, applyTextColor,
            cancelColorPicker, addTextResetBtn,
            cancelAddText, applyAddText;

    TextView fontName;

    private PopupWindow fontPopup;
    private AlertDialog activeSignatureDialog;

    //

    Uri ReplacePageUri=null; //  for  the replacing pdf page

    List<PageItem> addedImageUri=new ArrayList<>(); //  for  the  add image tool

    private final LruCache<Long, Bitmap> cachedBitmap =
            com.harsh.pdfstudio.utils.EditorBitmapCacheBudget.createCache(cacheBudget.editorOriginalKb);

    private final LruCache<Long, Bitmap> modifiedBitmaps =
            com.harsh.pdfstudio.utils.EditorBitmapCacheBudget.createCache(cacheBudget.editorModifiedKb);

    // watermark position

    public enum WatermarkPosition {

        TOP_LEFT("Top Left"),
        TOP_CENTER("Top Center"),
        TOP_RIGHT("Top Right"),
        CENTER_LEFT("Center Left"),
        CENTER("Center"),
        CENTER_RIGHT("Center Right"),
        BOTTOM_LEFT("Bottom Left"),
        BOTTOM_CENTER("Bottom Center"),
        BOTTOM_RIGHT("Bottom Right"),
        CUSTOM("Custom");

        private final String displayName;

        WatermarkPosition(String displayName) {
            this.displayName = displayName;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    private enum ImageRequestType {
        NONE, WATERMARK, REPLACE_PAGE, ADD_IMAGE, SWAP_IMG_ADD_IMAGE;
    }

    public   enum RadioButtonExtract {

        PDF(".pdf"),PNG(".png"),JPEG(".jpg");

        private final  String displayName;

        RadioButtonExtract(String displayName) {this.displayName=displayName;}

    }



    RadioButtonExtract currentRadioBtn= RadioButtonExtract.PDF;

    private ImageRequestType currentRequest = ImageRequestType.NONE;

    private WatermarkPosition currentPosition = WatermarkPosition.CENTER;

    private  PageItem currentPageitem;

    private  GenerateBitmapFromPDF getBitmapFromPDF;

    public Edit_Pdf_Edit_Page() {
        super(R.layout.edit_pdf_edit_page);
        getBitmapFromPDF = new GenerateBitmapFromPDF();
    }

    public Edit_Pdf_Edit_Page(@NonNull PdfRenderer pdfRenderer) {
        this();
        this.pdfRenderer = pdfRenderer;
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceBundle) {

        super.onViewCreated(view, savedInstanceBundle);
        isViewAlive = true;

        if (pdfRenderer == null) {
            pdfRenderer = new ViewModelProvider(requireActivity())
                    .get(com.harsh.pdfstudio.model.Store_pdf_VM_edt_pdf_inp_frag.class).pdfRenderer;
        }

        initializePage(view);

        addTextFontSelected  = "Poppins";

        back_arrow_editPage.setOnClickListener(v ->{


            if(hasUnsavedChanges){

                save_discard_layout.setVisibility(View.VISIBLE);

            }
            else requireActivity().getSupportFragmentManager().popBackStack();


        });

        sharingDateBtwFrag = new ViewModelProvider(requireActivity())
                                                            .get(SharingPages_VM_edt_pdf.class);

        sharingDateBtwFrag.getSelectedPageItems()
                .observe(getViewLifecycleOwner(), pdfPages -> {
            if (pdfPages == null || pdfPages.isEmpty()) {
                return;
            }

            pdfSelectedPages = new ArrayList<>(pdfPages);
            if (currentPageIndex < 0 || currentPageIndex >= pdfSelectedPages.size()) {
                currentPageIndex = 0;
            }

            currentPage = currentPageIndex + 1;
            currentPageitem = pdfSelectedPages.get(currentPageIndex);

            edit_page_cardview.post(() -> {
                if (!isAdded() || pdfSelectedPages == null || pdfSelectedPages.isEmpty()) return;

                pageCounter.setText(currentPage + "/" + pdfSelectedPages.size());

                try {

                    loadPage(pdfSelectedPages.get(currentPageIndex));
                    Bundle args = getArguments();
                    if (args != null) {
                        String action = args.getString("initial_action");
                        args.remove("initial_action");
                        if ("crop".equals(action)) {
                            showCropLayout();
                        } else if ("rotate".equals(action)) {
                            moreToolsClickLayout.setVisibility(View.VISIBLE);
                            moreToolsClickLayoutVisibility = true;
                        } else if ("watermark".equals(action)) {
                            showWatermarkLayout();
                        }
                    }

                } catch (IOException e) {
                    Toast.makeText(requireContext(), "Unable to load page preview", Toast.LENGTH_SHORT).show();
                }


            });

        });

        sharingDateBtwFrag.getModifiedIdSet()
                .observe(getViewLifecycleOwner(), set ->{
            modifiedIdSet=set;

        });

        modifiedPagesMap  =   sharingDateBtwFrag.getModifiedPageOperationsMap();
        snapshotCommittedOperationCounts();

        // actual pdf operations model send the data to all the fragments
        // applying pdf operations pdf model

        pdfOperationModel = new ViewModelProvider(requireActivity())
                                .get(EditPdfViewModel.class);

        //  on swiping the previous pages

        prevPage.setOnClickListener(v -> {

            if (currentPageIndex > 0) {
                currentPageIndex--;
                try {
                    currentPageitem=pdfSelectedPages.get(currentPageIndex);

                    loadPage(currentPageitem);

                } catch (IOException e) {
                    throw new RuntimeException(e);
                }

                pageCounter.setText(currentPageIndex + 1 + "/" + pdfSelectedPages.size());


                currentPage= currentPageIndex;



            }

        });

        // on swiping the next pages

        nextPage.setOnClickListener(v -> {

            if (currentPageIndex < pdfSelectedPages.size() - 1) {

                currentPageIndex++;

                try {
                    currentPageitem=pdfSelectedPages.get(currentPageIndex);

                    loadPage(pdfSelectedPages.get(currentPageIndex));

                }
                catch (IOException e) {
                    throw new RuntimeException(e);
                }

                pageCounter.setText(currentPageIndex + 1 + "/" + pdfSelectedPages.size());

                currentPage = currentPageIndex + 1;


            }
        });

        delete.setOnClickListener(v -> {
            if (pdfSelectedPages == null || pdfSelectedPages.isEmpty() || currentPageitem == null) {
                return;
            }
            if (pdfSelectedPages.size() == 1) {
                Toast.makeText(requireContext(), "At least one page must remain", Toast.LENGTH_SHORT).show();
                return;
            }
            int removedIdx = currentPageIndex;
            PageItem removedItem = pdfSelectedPages.remove(removedIdx);
            if (currentPageIndex >= pdfSelectedPages.size()) {
                currentPageIndex = pdfSelectedPages.size() - 1;
            }
            currentPageitem = pdfSelectedPages.get(currentPageIndex);
            try {
                loadPage(currentPageitem);
            } catch (IOException e) {
                Toast.makeText(requireContext(), "Unable to load page preview", Toast.LENGTH_SHORT).show();
            }
            pageCounter.setText((currentPageIndex + 1) + "/" + pdfSelectedPages.size());

            undoStack.push(new DeletePageUndoOp(removedItem, removedIdx));
            redoStack.clear();
            reconcileSignatureReferences();
            hasUnsavedChanges = true;
            ShowSaveBtn(true);
            awakeUndoRedo(false);
        });

        moreToolsOverlay.setOnClickListener(v -> {

            moreToolsClickLayoutVisibility = !moreToolsClickLayoutVisibility ;

            moreToolsOverlay.setVisibility( moreToolsClickLayoutVisibility
                    ? View.VISIBLE
                    : View.GONE
            );

            moreToolsClickLayout.setVisibility(
                    moreToolsClickLayoutVisibility
                            ? View.VISIBLE
                            : View.GONE
            );


        });

        moreToolsLayout.setOnClickListener(v -> {

           moreToolsVisibility();

        });

        replacePage.setOnClickListener(v -> {

            moreToolsVisibility();

            currentRequest=ImageRequestType.REPLACE_PAGE;

            Intent intent=Image_picker.openImageFiles();
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,false);

            pickImagesLauncher.launch(intent);


        });

        extractPage.setOnClickListener(v -> {
            exportLayout();

        });

        rotateLeft.setOnClickListener(v -> {

            moreToolsVisibility();

            rotateBitmap(-90);

        });

        rotateRight.setOnClickListener(v -> {

            moreToolsVisibility();

            rotateBitmap(90);

        });

        addWatermark.setOnClickListener(v -> {

            showWatermarkLayout();

        });

        saveChanges.setOnClickListener(v -> {
            if (hasUnsavedChanges) {
                saveChangesToPage();
            }
        });

        crop.setOnClickListener(v -> {

            showCropLayout();

        });

        addImage.setOnClickListener(v -> {

            currentRequest=ImageRequestType.ADD_IMAGE;

            Intent intent = Image_picker.openImageFiles();
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,false);
            pickImagesLauncher.launch(intent);




        });

        addText.setOnClickListener(v -> {

           addTextLayout();


        });

        eraser.setOnClickListener(v -> {

            eraserLayout();

        });

        sign.setOnClickListener(v -> showSignatureDialog());


        activeOverlay = new Stack<>();

        setUpColorPicker();
        ShowSaveBtn(false);
        setUpUndoRedo();
        onBackPressedBtn();
        imageLauncher();


    }

    private void initializePage(View view){

        undo = view.findViewById(R.id.undo_btn);
        redo = view.findViewById(R.id.redo_btn);

        loadingBar = view.findViewById(R.id.loading_overlay);
        loadingBar_text = view.findViewById(R.id.text_LoadingBar);

        editPageLayout = view.findViewById(R.id.edit_page);
        edit_page_imageView = view.findViewById(R.id.edit_page_image);
        signatureOverlayView = view.findViewById(R.id.signature_overlay_view);
        if (signatureOverlayView != null) {
            signatureOverlayView.attachPhotoView(edit_page_imageView);
        }
        edit_page_cardview = view.findViewById(R.id.card_edit_pg_img_view);
        prevPage = view.findViewById(R.id.btn_prev_page);
        nextPage = view.findViewById(R.id.btn_next_page);
        pageCounter = view.findViewById(R.id.page_counter);
        addText = view.findViewById(R.id.addText_Layout);
        addImage = view.findViewById(R.id.addImage_layout);
        addWatermark = view.findViewById(R.id.waterMark_Layout);
        sign = view.findViewById(R.id.sign_layout);
        eraser = view.findViewById(R.id.eraserLayout);
        crop = view.findViewById(R.id.cropLayout);
        delete = view.findViewById(R.id.deleteLayout);
        moreToolsLayout = view.findViewById(R.id.moreToolsLayout);
        moreToolsClickLayout = view.findViewById(R.id.more_tools_click_layout);
        replacePage = view.findViewById(R.id.replace_page);
        extractPage = view.findViewById(R.id.extract_page);
        rotateLeft = view.findViewById(R.id.rotate_left);
        rotateRight = view.findViewById(R.id.rotate_right);
        back_arrow_editPage=view.findViewById(R.id.backArrow_edit_pdf_inp_frag);
        saveChanges=view.findViewById(R.id.preview_or_save_edit_pdf);
        saveChanges.setText("Save");
        saveChanges.setPadding(60,10,60,10);
        saveChanges.setBackgroundResource(R.drawable.save_layout_bg);
        saveChanges.setTextColor(ContextCompat.getColor(requireContext(),R.color.white));
        saveChanges.setTypeface(saveChanges.getTypeface(), Typeface.BOLD);
        saveChanges.setTextSize(Dp_to_Px.dpToPx(6));


        //  save or discard changes  layout elements

        save_discard_layout=view.findViewById(R.id.save_discard_Overlay);
        cancelSave_discardLayout=view.findViewById(R.id.btnCancelExit);
        saveChangesBtn_save_dis_layout=view.findViewById(R.id.btnSaveChanges);
        discardChangesBtn_save_dis_layout=view.findViewById(R.id.btnDiscardChanges);
        saveOrDiscardChanges();

        moreToolsOverlay  = view.findViewById(R.id.more_tools_overlay);


        watermarkOverlay = view.findViewById(R.id.watermark_overlay);
        edtText = view.findViewById(R.id.edt_watermark_text);
        btnApplyWatermark = view.findViewById(R.id.btn_apply_watermark);
        watermarkController = new com.harsh.pdfstudio.fragments.editor.WatermarkOverlayController(
                view,
                new com.harsh.pdfstudio.fragments.editor.WatermarkOverlayController.Host() {
                    @NonNull
                    @Override
                    public Context getAppContext() {
                        return requireContext().getApplicationContext();
                    }

                    @Nullable
                    @Override
                    public Context getUiContext() {
                        return getContext();
                    }

                    @Override
                    public boolean isUiAlive() {
                        return Edit_Pdf_Edit_Page.this.isUiAlive();
                    }

                    @Override
                    public boolean isBackgroundExecutorAvailable() {
                        return !isFragmentDestroyed && !executorService.isShutdown();
                    }

                    @Override
                    public void executeBackground(@NonNull Runnable task) {
                        executorService.execute(task);
                    }

                    @Override
                    public void postToMain(@NonNull Runnable task) {
                        handler.post(task);
                    }

                    @Override
                    public void pushOverlay(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.pushOverlay(overlay);
                    }

                    @Override
                    public void popOverlayIfTop(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.popOverlayIfTop(overlay);
                    }

                    @Nullable
                    @Override
                    public PageItem getCurrentPageItem() {
                        return currentPageitem;
                    }

                    @NonNull
                    @Override
                    public CompletableFuture<Bitmap> loadPageBitmap(@NonNull PageItem item) {
                        return getBitmapWithTrailingSignatures(item);
                    }

                    @Override
                    public void commitWatermarkOperation(@NonNull WatermarkOperation operation) {
                        addOperation(operation);
                    }

                    @Override
                    public void launchWatermarkImagePicker() {
                        currentRequest = ImageRequestType.WATERMARK;
                        Intent intent = Image_picker.openImageFiles();
                        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
                        pickImagesLauncher.launch(intent);
                    }
                }
        );


        // main preview page
        edit_page_imageView.setMinimumScale(1f);
        edit_page_imageView.setMediumScale(2.5f);
        edit_page_imageView.setMaximumScale(8f);
        if (signatureOverlayView != null) {
            edit_page_imageView.setOnMatrixChangeListener(rect -> signatureOverlayView.invalidate());
        }

        //  crop layout

        cropLayout = view.findViewById(R.id.cropOverlay);
        cropImageView = view.findViewById(R.id.cropImageView);
        cropController = new com.harsh.pdfstudio.fragments.editor.CropOverlayController(
                view,
                new com.harsh.pdfstudio.fragments.editor.CropOverlayController.Host() {
                    @Nullable
                    @Override
                    public Context getUiContext() {
                        return getContext();
                    }

                    @Override
                    public boolean isUiAlive() {
                        return Edit_Pdf_Edit_Page.this.isUiAlive();
                    }

                    @Nullable
                    @Override
                    public PageItem getCurrentPageItem() {
                        if (pdfSelectedPages == null
                                || currentPageIndex < 0
                                || currentPageIndex >= pdfSelectedPages.size()) {
                            return null;
                        }
                        return pdfSelectedPages.get(currentPageIndex);
                    }

                    @Override
                    public boolean isCurrentPageId(long itemId) {
                        return currentPageitem != null && currentPageitem.getId() == itemId;
                    }

                    @Override
                    public boolean isPageModified(long itemId) {
                        return modifiedIdSet.contains(itemId);
                    }

                    @Nullable
                    @Override
                    public Bitmap getCachedModifiedBitmap(long itemId) {
                        return modifiedBitmaps.get(itemId);
                    }

                    @Override
                    public void putCachedModifiedBitmap(long itemId, @NonNull Bitmap bitmap) {
                        modifiedBitmaps.put(itemId, bitmap);
                    }

                    @NonNull
                    @Override
                    public CompletableFuture<Bitmap> renderModifiedPage(long itemId) {
                        return handleModifiedPage(itemId);
                    }

                    @NonNull
                    @Override
                    public CompletableFuture<Bitmap> generatePageBitmap(@NonNull PageItem item) {
                        return (item.getSource() == PageItem.Source.IMAGE)
                                ? GeneratePdfBitmap(item, true, item.getImageUri())
                                : GeneratePdfBitmap(item, false, null);
                    }

                    @Override
                    public void postToMain(@NonNull Runnable task) {
                        handler.post(task);
                    }

                    @Override
                    public void pushOverlay(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.pushOverlay(overlay);
                    }

                    @Override
                    public void popOverlayIfTop(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.popOverlayIfTop(overlay);
                    }

                    @Override
                    public void commitCropOperation(@NonNull CropOperation operation) {
                        addOperation(operation);
                    }
                }
        );

        // export layout

        back_arrow_export_page = view.findViewById(R.id.back_arrow_export_page);
        exportLayout = view.findViewById(R.id.exportOverlay);
        edtTxtExpPage = view.findViewById(R.id.edit_fileName);
        exportPdf = view.findViewById(R.id.option_pdf);
        exportPng = view.findViewById(R.id.option_png);
        exportJpg = view.findViewById(R.id.option_jpeg);
        exportPage = view.findViewById(R.id.btn_export_page);
        checkBoxExpPage = view.findViewById(R.id.cb_share_after_export);
        radioPDF = view.findViewById(R.id.radio_pdf);
        radioJPEG = view.findViewById(R.id.radio_jpeg);
        radioPNG = view.findViewById(R.id.radio_png);
        extension_exp_pdf = view.findViewById(R.id.tv_extension_exp_pdf);

        // add image view

        addImageView = view.findViewById(R.id.addImageView);
        addImageOverlay = view.findViewById(R.id.addImageOverlay);
        cancelAddImage = view.findViewById(R.id.cancel_add_img);
        applyAddImage = view.findViewById(R.id.apply_add_img);
        imageController = new com.harsh.pdfstudio.fragments.editor.ImageOverlayController(
                view,
                new com.harsh.pdfstudio.fragments.editor.ImageOverlayController.Host() {
                    @Nullable
                    @Override
                    public Context getUiContext() {
                        return getContext();
                    }

                    @Override
                    public boolean isUiAlive() {
                        return Edit_Pdf_Edit_Page.this.isUiAlive();
                    }

                    @Nullable
                    @Override
                    public PageItem getCurrentPageItem() {
                        return currentPageitem;
                    }

                    @NonNull
                    @Override
                    public CompletableFuture<Bitmap> loadPageBitmap(@NonNull PageItem item) {
                        return getBitmapWithTrailingSignatures(item);
                    }

                    @NonNull
                    @Override
                    public CompletableFuture<Bitmap> generateImageBitmap(@NonNull PageItem item, @NonNull Uri imageUri) {
                        return GeneratePdfBitmap(item, true, imageUri);
                    }

                    @Override
                    public void postToMain(@NonNull Runnable task) {
                        handler.post(task);
                    }

                    @Override
                    public void pushOverlay(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.pushOverlay(overlay);
                    }

                    @Override
                    public void popOverlayIfTop(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.popOverlayIfTop(overlay);
                    }

                    @Override
                    public boolean hasUnsavedChanges() {
                        return hasUnsavedChanges;
                    }

                    @Override
                    public void markUnsavedChanges() {
                        hasUnsavedChanges = true;
                    }

                    @Override
                    public void showSaveDiscardPrompt() {
                        save_discard_layout.setVisibility(View.VISIBLE);
                    }

                    @Override
                    public void launchPickImage(boolean isReplace) {
                        Intent intent = Image_picker.openImageFiles();
                        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
                        currentRequest = isReplace
                                ? ImageRequestType.SWAP_IMG_ADD_IMAGE
                                : ImageRequestType.ADD_IMAGE;
                        pickImagesLauncher.launch(intent);
                    }

                    @Override
                    public void stageSignatureFile(@NonNull File file) {
                        stagedSignatureFiles.add(file);
                    }

                    @Override
                    public void releaseStagedSignatureFiles() {
                        Edit_Pdf_Edit_Page.this.releaseStagedSignatureFiles();
                    }

                    @Override
                    public void commitSignatureOperation(com.harsh.pdfstudio.operations.SignatureOperation operation) {
                        addOperation(operation);
                    }

                    @NonNull
                    @Override
                    public List<PageItem> getAddedImageUris() {
                        return addedImageUri;
                    }

                    @Override
                    public void commitAddImageOperation(@NonNull List<AddImageObject> objects) {
                        AddImageOperation addImageOperation = new AddImageOperation(requireContext(), objects);
                        addOperation(addImageOperation);
                    }
                }
        );


        // add text view


        addTextOverlay = view.findViewById(R.id.addTextOverlay);
        addTextView = view.findViewById(R.id.addTextView);
        textController = new com.harsh.pdfstudio.fragments.editor.TextOverlayController(
                view,
                new com.harsh.pdfstudio.fragments.editor.TextOverlayController.Host() {
                    @Nullable
                    @Override
                    public Context getUiContext() {
                        return getContext();
                    }

                    @Nullable
                    @Override
                    public View getWindowDecorView() {
                        return getActivity() != null && getActivity().getWindow() != null
                                ? getActivity().getWindow().getDecorView()
                                : null;
                    }

                    @Override
                    public boolean isUiAlive() {
                        return Edit_Pdf_Edit_Page.this.isUiAlive();
                    }

                    @Nullable
                    @Override
                    public PageItem getCurrentPageItem() {
                        return currentPageitem;
                    }

                    @Override
                    public boolean isCurrentPageId(long itemId) {
                        return currentPageitem != null && currentPageitem.getId() == itemId;
                    }

                    @NonNull
                    @Override
                    public CompletableFuture<Bitmap> loadPageBitmap(@NonNull PageItem item) {
                        return getBitmapWithTrailingSignatures(item);
                    }

                    @Override
                    public void postToMain(@NonNull Runnable task) {
                        handler.post(task);
                    }

                    @Override
                    public void pushOverlay(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.pushOverlay(overlay);
                    }

                    @Override
                    public void popOverlayIfTop(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.popOverlayIfTop(overlay);
                    }

                    @Override
                    public void openColorPicker(int initialColor) {
                        colorPicker.setVisibility(View.VISIBLE);
                        pushOverlay(colorPicker);
                        colorPicker.post(() -> colorPicker.setColor(initialColor));
                    }

                    @Override
                    public void commitTextOperation(@NonNull EraseOperation operation) {
                        addOperation(operation);
                    }
                }
        );



        //  color picker

        colorPicker  = view.findViewById(R.id.colorPicker);
        hexTextBox = view.findViewById(R.id.etHex);
        applyTextColor = colorPicker.findViewById(R.id.apply_add_img);
        cancelColorPicker = colorPicker.findViewById(R.id.cancel_add_img);

        // eraser

        eraserOverlay = view.findViewById(R.id.eraserOverLay);
        cancelEraserBtn = view.findViewById(R.id.btnCancelEraser);
        eraserController = new com.harsh.pdfstudio.fragments.editor.EraserOverlayController(
                view,
                new com.harsh.pdfstudio.fragments.editor.EraserOverlayController.Host() {
                    @Nullable
                    @Override
                    public Context getUiContext() {
                        return getContext();
                    }

                    @Override
                    public boolean isUiAlive() {
                        return Edit_Pdf_Edit_Page.this.isUiAlive();
                    }

                    @Nullable
                    @Override
                    public PageItem getCurrentPageItem() {
                        return currentPageitem;
                    }

                    @Override
                    public boolean isCurrentPageId(long itemId) {
                        return currentPageitem != null && currentPageitem.getId() == itemId;
                    }

                    @NonNull
                    @Override
                    public CompletableFuture<Bitmap> loadPageBitmap(@NonNull PageItem item) {
                        return getBitmapWithTrailingSignatures(item);
                    }

                    @Override
                    public void postToMain(@NonNull Runnable task) {
                        handler.post(task);
                    }

                    @Override
                    public void pushOverlay(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.pushOverlay(overlay);
                    }

                    @Override
                    public void popOverlayIfTop(@NonNull View overlay) {
                        Edit_Pdf_Edit_Page.this.popOverlayIfTop(overlay);
                    }

                    @Override
                    public void openColorPicker(int currentColor) {
                        colorPicker.setVisibility(View.VISIBLE);
                        colorPicker.bringToFront();
                        colorPicker.post(() -> colorPicker.setColor(currentColor));
                        pushOverlay(colorPicker);
                    }

                    @NonNull
                    @Override
                    public String describeColorName(int color) {
                        return Edit_Pdf_Edit_Page.describeColorName(color);
                    }

                    @Override
                    public void commitEraseOperation(@NonNull EraseOperation operation) {
                        addOperation(operation);
                    }
                }
        );


    }

    private void moreToolsVisibility(){
        moreToolsClickLayoutVisibility = !moreToolsClickLayoutVisibility ;

        moreToolsOverlay.setVisibility( moreToolsClickLayoutVisibility
                ? View.VISIBLE
                : View.GONE
        );

        moreToolsClickLayout.setVisibility(
                moreToolsClickLayoutVisibility
                        ? View.VISIBLE
                        : View.GONE
        );



    }

    private void imageLauncher() {

        pickImagesLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),

                        result -> {

                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {

                                Intent data = result.getData();
                                com.harsh.pdfstudio.utils.SafUriPermissionHelper.persistReadPermission(requireContext(), data);

                                if (data.getData() != null) {

                                    if (currentRequest == ImageRequestType.WATERMARK) {
                                        if (watermarkController != null) {
                                            watermarkController.onImagePicked(data.getData());
                                        }
                                    }

                                    else if (currentRequest == ImageRequestType.REPLACE_PAGE) {

                                        ReplacePageUri=data.getData();

                                        handleReplaceBitmapClick();
                                    }

                                    else if (currentRequest == ImageRequestType.ADD_IMAGE) {

                                        if (activeOverlay == null || activeOverlay.isEmpty() || activeOverlay.peek() != addImageOverlay) {
                                            addImageLayout(data.getData());
                                        } else {
                                            PageItem item = new PageItem(data.getData(), -1);
                                            addImage_addImgLayout(item);
                                        }

                                    }

                                    else if (currentRequest == ImageRequestType.SWAP_IMG_ADD_IMAGE) {

                                        swapImg_addImg_uri =  new PageItem(data.getData(), -1) ;

                                        addImage_addImgLayout(swapImg_addImg_uri);


                                    }


                                }
                            }
                        }
                );


    }

    private static int trailingSignatureStartIndex(@Nullable List<PageOperation> ops) {
        if (ops == null || ops.isEmpty()) {
            return 0;
        }
        int idx = ops.size();
        while (idx > 0 && ops.get(idx - 1) instanceof com.harsh.pdfstudio.operations.SignatureOperation) {
            idx--;
        }
        return idx;
    }

    private void updateSignatureOverlayForPage(@Nullable PageItem item) {
        if (signatureOverlayView == null) {
            return;
        }
        if (item == null || modifiedIdSet == null || !modifiedIdSet.contains(item.getId()) || modifiedPagesMap == null) {
            signatureOverlayView.clearOperations();
            return;
        }
        List<PageOperation> ops = modifiedPagesMap.get(item.getId());
        if (ops == null || ops.isEmpty()) {
            signatureOverlayView.clearOperations();
            return;
        }
        int splitIdx = trailingSignatureStartIndex(ops);
        if (splitIdx >= ops.size()) {
            signatureOverlayView.clearOperations();
            return;
        }
        List<com.harsh.pdfstudio.operations.SignatureOperation> trailing = new ArrayList<>();
        for (int i = splitIdx; i < ops.size(); i++) {
            PageOperation op = ops.get(i);
            if (op instanceof com.harsh.pdfstudio.operations.SignatureOperation) {
                trailing.add((com.harsh.pdfstudio.operations.SignatureOperation) op);
            }
        }
        signatureOverlayView.setOperations(trailing);
    }

    private void loadPage(PageItem item) throws IOException {
        updateSignatureOverlayForPage(item);

        List<PageOperation> pageOps = (modifiedIdSet.contains(item.getId()) && modifiedPagesMap != null)
                ? modifiedPagesMap.get(item.getId())
                : null;
        boolean hasRasterOps = pageOps != null && trailingSignatureStartIndex(pageOps) > 0;

        if(modifiedIdSet.contains(item.getId()) && hasRasterOps) {

            Bitmap cachedBitmap_watermark = modifiedBitmaps.get(item.getId());

            if (cachedBitmap_watermark != null &&  !item.isDirty() ) {

                edit_page_imageView.setImageBitmap(cachedBitmap_watermark);

            }

            else {


                edit_page_imageView.setImageResource(R.drawable.applyingchanges);


                handleModifiedPage(item.getId())

                        .thenAccept(bitmap -> handler.post(() -> {
                            if (!isUiAlive()) {
                                return;
                            }
                            item.setDirty(false);
                            if (bitmap != null && !bitmap.isRecycled()) {
                                modifiedBitmaps.put(item.getId(), bitmap);
                                edit_page_imageView.setImageBitmap(bitmap);
                            }
                        }))

                        .exceptionally(e -> {
                            handler.post(() -> {
                                if (!isUiAlive()) return;
                                Toast.makeText(requireContext(), "Something Went Wrong!!", Toast.LENGTH_LONG).show();
                            });
                            return null;
                        });

                }
        }

        else{ // for showing the normal bitmap pdf pages


            Bitmap bitmapCached= cachedBitmap.get(item.getId());

            if(bitmapCached!=null && !bitmapCached.isRecycled()) {
                Glide.with(requireContext())
                        .asBitmap()
                        .load(bitmapCached)
                        .thumbnail(0.2f)
                        .into(edit_page_imageView);
                return;
            }

            if (item.getSource() == PageItem.Source.PDF) {
                GeneratePdfBitmap(item, false, null)
                        .thenAccept(bitmap -> handler.post(() -> {
                            if (!isUiAlive() || bitmap == null || bitmap.isRecycled()) return;
                            edit_page_imageView.setImageBitmap(bitmap);
                        }))
                        .exceptionally(e -> {
                            handler.post(() -> {
                                if (!isUiAlive()) return;
                                Toast.makeText(requireContext(), "Unable to load page", Toast.LENGTH_SHORT).show();
                            });
                            return null;
                        });
            }

            else if (item.getSource() == PageItem.Source.IMAGE) {
                GeneratePdfBitmap(item, true, item.getImageUri())
                        .thenAccept(bitmap -> handler.post(() -> {
                            if (!isUiAlive() || bitmap == null || bitmap.isRecycled()) return;
                            edit_page_imageView.setImageBitmap(bitmap);
                        }))
                        .exceptionally(e -> {
                            handler.post(() -> {
                                if (!isUiAlive()) return;
                                Toast.makeText(requireContext(), "Unable to load image page", Toast.LENGTH_SHORT).show();
                            });
                            return null;
                        });
            }


        }



    }

    private com.harsh.pdfstudio.fragments.editor.WatermarkOverlayController watermarkController;

    private void showWatermarkLayout() {
        if (watermarkController != null) {
            watermarkController.show();
        }
    }

    private CompletableFuture<Bitmap> GeneratePdfBitmap(PageItem item, boolean isImageUri, Uri imageUri) {

        CompletableFuture<Bitmap> future = new CompletableFuture<>();
        if (item == null || isFragmentDestroyed || executorService.isShutdown()) {
            future.complete(null);
            return future;
        }

        final Context appContext = getContext() != null ? getContext().getApplicationContext() : null;
        final int targetWidth = edit_page_imageView != null ? edit_page_imageView.getWidth() : 0;
        final PdfRenderer activeRenderer = this.pdfRenderer;

        if (isImageUri && (appContext == null || imageUri == null)) {
            future.completeExceptionally(new IOException("Image URI or context is unavailable"));
            return future;
        }

        final com.harsh.pdfstudio.utils.SignatureTempFileTracker.ConsumerLease consumerLease =
                (isImageUri && sharingDateBtwFrag != null && appContext != null)
                        ? sharingDateBtwFrag.getSignatureTracker(appContext).acquireConsumerLeaseForUri(imageUri)
                        : null;
        if (isImageUri && sharingDateBtwFrag != null && appContext != null && consumerLease == null) {
            future.completeExceptionally(new IOException("Signature file is no longer available"));
            return future;
        }

        try {
            executorService.execute(() -> {
                try {
                    if (isFragmentDestroyed) {
                        future.complete(null);
                        return;
                    }

                    Bitmap bitmap = null;
                    try {
                        if (isImageUri) {
                            bitmap = GenerateBitmapFromImgUri
                                    .generateBitmapFromUri(appContext, imageUri, .7f);
                        } else {
                            bitmap = getBitmapFromPDF.renderHighQualPage(
                                    item.getPdfPageIndex(),
                                    activeRenderer,
                                    targetWidth);
                        }
                    } catch (IOException | RuntimeException e) {
                        future.completeExceptionally(e);
                        return;
                    }

                    final Bitmap resultBitmap = bitmap;
                    // Complete future on worker immediately so onDestroyView()'s
                    // handler.removeCallbacksAndMessages(null) cannot strand future callers.
                    future.complete(resultBitmap);
                    if (resultBitmap != null && !resultBitmap.isRecycled()) {
                        handler.post(() -> {
                            if (isUiAlive() && !resultBitmap.isRecycled()) {
                                cachedBitmap.put(item.getId(), resultBitmap);
                            }
                        });
                    }
                } finally {
                    if (consumerLease != null) {
                        consumerLease.release();
                    }
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            if (consumerLease != null) {
                consumerLease.release();
            }
            future.completeExceptionally(e);
        }

        return future;
    }

    private CompletableFuture<Bitmap> handleModifiedPage(long id) {

        List<PageOperation> operations = modifiedPagesMap.get(id);




        if (operations == null || operations.isEmpty()) {

            Toast.makeText(requireContext(),"Something Went Wrong!!",Toast.LENGTH_LONG).show();

            return CompletableFuture.completedFuture(null);
        }

        PageItem pageItem = null;

        for (PageItem item : pdfSelectedPages) {
            if (item.getId() == id) {
                pageItem = item;


                break;
            }
        }

        if (pageItem == null) {

            Toast.makeText(requireContext(),"Something Went Wrong!!",Toast.LENGTH_LONG).show();

            return CompletableFuture.completedFuture(null);
        }

        Bitmap cached = cachedBitmap.get(id);

        if (cached != null) {

            return applyOperations(cached, operations);
        }



        if (pageItem.getSource() == PageItem.Source.PDF) {

            final PageItem targetPageItem = pageItem;
            return GeneratePdfBitmap(
                    targetPageItem,
                    false,
                    null
            )
            .thenCompose(bitmap -> {
                if (bitmap == null || bitmap.isRecycled()) {
                    return CompletableFuture.completedFuture(null);
                }
                return applyOperations(bitmap, operations);
            });
        }

        else if (pageItem.getSource() == PageItem.Source.IMAGE){

            final PageItem targetPageItem = pageItem;
            return GeneratePdfBitmap(
                    targetPageItem,
                    true,
                    targetPageItem.getImageUri()

            ).thenCompose(bitmap -> {
                if (bitmap == null || bitmap.isRecycled()) {
                    return CompletableFuture.completedFuture(null);
                }
                return applyOperations(bitmap, operations);
            });

        }

        return CompletableFuture.completedFuture(null);
    }

    private CompletableFuture<Bitmap> applyOperations(Bitmap bitmap,List<PageOperation> operations) {
        if (bitmap == null || operations == null || isFragmentDestroyed || executorService.isShutdown()) {
            return CompletableFuture.completedFuture(bitmap);
        }
        int rasterLimit = trailingSignatureStartIndex(operations);
        final List<PageOperation> opsCopy = new ArrayList<>(operations.subList(0, rasterLimit));
        if (opsCopy.isEmpty()) {
            return CompletableFuture.completedFuture(bitmap);
        }
        final Context appContext = getContext() != null ? getContext().getApplicationContext() : null;
        final com.harsh.pdfstudio.utils.SignatureTempFileTracker.ConsumerLease consumerLease =
                (sharingDateBtwFrag != null && appContext != null)
                        ? sharingDateBtwFrag.getSignatureTracker(appContext).acquireConsumerLeaseForOperations(opsCopy)
                        : null;
        if (sharingDateBtwFrag != null && appContext != null && consumerLease == null) {
            return CompletableFuture.completedFuture(bitmap);
        }

        try {
            return CompletableFuture.supplyAsync(() -> {
                if (bitmap.isRecycled()) {
                    return bitmap;
                }
                Bitmap working = bitmap.copy(Bitmap.Config.ARGB_8888, true);
                final boolean ownsWorking = (working != null && working != bitmap);
                if (working == null) {
                    working = bitmap;
                }

                PageRenderContext renderContext = new PageRenderContext(working);
                Bitmap resultToReturn = bitmap;
                try {
                    for (PageOperation operation : opsCopy) {
                        if (isFragmentDestroyed) {
                            return bitmap;
                        }
                        try {
                            operation.apply(renderContext);
                        } catch (IOException e) {
                            handler.post(() -> {
                                if (isUiAlive()) {
                                    Toast.makeText(requireContext(), "Couldn't apply the edit. Please try again.", Toast.LENGTH_LONG).show();
                                }
                            });
                            return bitmap;
                        }
                    }
                    resultToReturn = renderContext.getBitmap();
                    return resultToReturn;
                } finally {
                    Bitmap active = renderContext.getBitmap();
                    renderContext.releaseOwnedIntermediates();
                    if (active != null && active != bitmap && active != working && active != resultToReturn && !active.isRecycled()) {
                        active.recycle();
                    }
                    if (ownsWorking && working != resultToReturn && !working.isRecycled()) {
                        working.recycle();
                    }
                    if (consumerLease != null) {
                        consumerLease.release();
                    }
                }
            }, executorService);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            if (consumerLease != null) {
                consumerLease.release();
            }
            return CompletableFuture.completedFuture(bitmap);
        }
    }

    private void ShowSaveBtn(boolean show) {
        if (saveChanges == null || !isAdded()) return;
        saveChanges.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            saveChanges.setText("Save");
            saveChanges.setBackgroundResource(R.drawable.save_layout_bg);
            saveChanges.setTextColor(ContextCompat.getColor(requireContext(), R.color.white));
        }
    }

    private void saveOrDiscardChanges(){

        saveChangesBtn_save_dis_layout.setOnClickListener(v ->{

            save_discard_layout.setVisibility(View.GONE);
            if (isFragmentDestroyed || executorService.isShutdown()) {
                return;
            }

            try {
                executorService.execute(() -> {

                    saveChangesToPage();

                    handler.post(() -> {
                        if (!isUiAlive()) {
                            return;
                        }
                        if (activeOverlay != null && !activeOverlay.isEmpty()) {
                            activeOverlay.pop().setVisibility(View.GONE);
                        }
                        else if (!isStateSaved()) {
                            getParentFragmentManager().popBackStack();
                        }

                    });

                });
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
            }




        });

        discardChangesBtn_save_dis_layout.setOnClickListener(v -> {

            save_discard_layout.setVisibility(View.GONE);
            rollbackUncommittedChanges();

            if (activeOverlay != null && !activeOverlay.isEmpty()) {

                activeOverlay.pop().setVisibility(View.GONE);

            }
            else if (isUiAlive() && !isStateSaved()) {
                getParentFragmentManager().popBackStack();
            }

        });

        cancelSave_discardLayout.setOnClickListener(v -> {

            save_discard_layout.setVisibility(View.GONE);

        });


    }

    private void onBackPressedBtn() {

        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {

                    @Override
                    public void handleOnBackPressed() {
                        if (save_discard_layout != null && save_discard_layout.getVisibility() == View.VISIBLE) {
                            save_discard_layout.setVisibility(View.GONE);
                            return;
                        }

                        if (activeOverlay != null && !activeOverlay.isEmpty()) {
                            View top = activeOverlay.pop();
                            top.setVisibility(View.GONE);
                            if (top == addTextOverlay) {
                                if (textController != null) {
                                    textController.onBackPressedCleanup();
                                }
                            } else if (top == addImageOverlay) {
                                if (imageController != null) {
                                    imageController.clearPendingState();
                                }
                            }
                            return;
                        }

                        if (hasUnsavedChanges) {

                            // Show your save/discard overlay
                            save_discard_layout.setVisibility(View.VISIBLE);

                        } else {

                            // No changes, simply go back
                            setEnabled(false);
                            requireActivity().getOnBackPressedDispatcher().onBackPressed();
                        }
                    }
                });
    }

    private void awakeUndoRedo(boolean savedChangesClick){
        android.content.res.ColorStateList whiteTint =
                ContextCompat.getColorStateList(requireContext(), R.color.color_on_primary);
        if (savedChangesClick) {
            undo.setImageTintList(whiteTint);
            redo.setImageTintList(whiteTint);
            undo.setAlpha(0.45f);
            redo.setAlpha(0.45f);
            return;
        }
        undo.setImageTintList(whiteTint);
        redo.setImageTintList(whiteTint);
        undo.setAlpha(undoStack.isEmpty() ? 0.45f : 1.0f);
        redo.setAlpha(redoStack.isEmpty() ? 0.45f : 1.0f);
    }

    private static final class DeletePageUndoOp implements PageOperation {
        final PageItem removedItem;
        final int removedIndex;

        DeletePageUndoOp(PageItem removedItem, int removedIndex) {
            this.removedItem = removedItem;
            this.removedIndex = removedIndex;
        }

        @Override
        public void apply(PageRenderContext renderContext) {
            // Structural page removal/restoration handled in Edit_Pdf_Edit_Page undo/redo
        }
    }

    private void setUpUndoRedo() {

        undo.setOnClickListener(v -> {
            if (undoStack.isEmpty()) {
                return;
            }
            PageOperation op = undoStack.pop();
            if (op instanceof DeletePageUndoOp) {
                DeletePageUndoOp delOp = (DeletePageUndoOp) op;
                if (pdfSelectedPages != null && delOp.removedItem != null) {
                    int insertIdx = Math.max(0, Math.min(delOp.removedIndex, pdfSelectedPages.size()));
                    pdfSelectedPages.add(insertIdx, delOp.removedItem);
                    currentPageIndex = insertIdx;
                    currentPageitem = delOp.removedItem;
                    pageCounter.setText((currentPageIndex + 1) + "/" + pdfSelectedPages.size());
                    try {
                        loadPage(currentPageitem);
                    } catch (IOException e) {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), "Unable to load page", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
                redoStack.push(op);
            } else {
                Long pageId = findAndRemoveOperationPageId(op);
                if (pageId != null) {
                    opPageIdMap.put(op, pageId);
                    redoStack.push(op);
                    refreshPageAfterUndoRedo(pageId);
                }
            }
            boolean stillDirty = hasModifiedCountsChanged() || hasPendingDeleteUndoOps();
            hasUnsavedChanges = stillDirty;
            ShowSaveBtn(stillDirty);
            awakeUndoRedo(false);
        });

        redo.setOnClickListener(v -> {
            if (redoStack.isEmpty()) {
                return;
            }
            PageOperation op = redoStack.pop();
            if (op instanceof DeletePageUndoOp) {
                DeletePageUndoOp delOp = (DeletePageUndoOp) op;
                if (pdfSelectedPages != null && pdfSelectedPages.size() > 1 && delOp.removedItem != null) {
                    pdfSelectedPages.remove(delOp.removedItem);
                    if (currentPageIndex >= pdfSelectedPages.size()) {
                        currentPageIndex = pdfSelectedPages.size() - 1;
                    }
                    currentPageitem = pdfSelectedPages.get(currentPageIndex);
                    pageCounter.setText((currentPageIndex + 1) + "/" + pdfSelectedPages.size());
                    try {
                        loadPage(currentPageitem);
                    } catch (IOException e) {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), "Unable to load page", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
                undoStack.push(op);
            } else {
                Long pageId = opPageIdMap.get(op);
                if (pageId == null && currentPageitem != null) {
                    pageId = currentPageitem.getId();
                }
                if (pageId != null) {
                    modifiedPagesMap.computeIfAbsent(pageId, k -> new ArrayList<>()).add(op);
                    modifiedIdSet.add(pageId);
                    undoStack.push(op);
                    refreshPageAfterUndoRedo(pageId);
                }
            }
            hasUnsavedChanges = true;
            ShowSaveBtn(true);
            awakeUndoRedo(false);
        });

    }

    private boolean hasPendingDeleteUndoOps() {
        for (PageOperation op : undoStack) {
            if (op instanceof DeletePageUndoOp) {
                return true;
            }
        }
        return false;
    }

    private Long findAndRemoveOperationPageId(PageOperation op) {
        if (currentPageitem != null) {
            List<PageOperation> currentOps = modifiedPagesMap.get(currentPageitem.getId());
            if (currentOps != null && currentOps.remove(op)) {
                if (currentOps.isEmpty()) {
                    modifiedPagesMap.remove(currentPageitem.getId());
                    modifiedIdSet.remove(currentPageitem.getId());
                    if (sharingDateBtwFrag != null) {
                        sharingDateBtwFrag.removePageFromModifiedMap(currentPageitem.getId());
                    }
                }
                return currentPageitem.getId();
            }
        }
        java.util.Iterator<Map.Entry<Long, List<PageOperation>>> it = modifiedPagesMap.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, List<PageOperation>> entry = it.next();
            List<PageOperation> ops = entry.getValue();
            if (ops != null && ops.remove(op)) {
                Long pageId = entry.getKey();
                if (ops.isEmpty()) {
                    it.remove();
                    modifiedIdSet.remove(pageId);
                    if (sharingDateBtwFrag != null) {
                        sharingDateBtwFrag.removePageFromModifiedMap(pageId);
                    }
                }
                return pageId;
            }
        }
        return null;
    }

    private void refreshPageAfterUndoRedo(long pageId) {
        modifiedBitmaps.remove(pageId);
        cachedBitmap.remove(pageId);
        PageItem target = null;
        if (currentPageitem != null && currentPageitem.getId() == pageId) {
            target = currentPageitem;
        } else if (pdfSelectedPages != null) {
            for (PageItem p : pdfSelectedPages) {
                if (p != null && p.getId() == pageId) {
                    target = p;
                    break;
                }
            }
        }
        if (target != null) {
            target.setDirty(true);
            if (target == currentPageitem) {
                try {
                    loadPage(currentPageitem);
                } catch (IOException e) {
                    if (isAdded()) {
                        Toast.makeText(requireContext(), "Unable to reload page", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        }
    }

    private boolean hasModifiedCountsChanged() {
        Set<Long> allIds = new HashSet<>();
        if (modifiedPagesMap != null) allIds.addAll(modifiedPagesMap.keySet());
        allIds.addAll(committedOpCountsByPage.keySet());
        for (Long id : allIds) {
            List<PageOperation> ops = modifiedPagesMap != null ? modifiedPagesMap.get(id) : null;
            int currentCount = ops != null ? ops.size() : 0;
            Integer committedObj = committedOpCountsByPage.get(id);
            int committedCount = committedObj != null ? committedObj : 0;
            if (currentCount != committedCount) {
                return true;
            }
        }
        return false;
    }

    private void snapshotCommittedOperationCounts() {
        committedOpCountsByPage.clear();
        if (modifiedPagesMap == null) return;
        for (Map.Entry<Long, List<PageOperation>> entry : modifiedPagesMap.entrySet()) {
            List<PageOperation> ops = entry.getValue();
            committedOpCountsByPage.put(entry.getKey(), ops != null ? ops.size() : 0);
        }
    }

    private void rollbackUncommittedChanges() {
        if (modifiedPagesMap != null) {
            java.util.Iterator<Map.Entry<Long, List<PageOperation>>> it = modifiedPagesMap.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Long, List<PageOperation>> entry = it.next();
                Long pageId = entry.getKey();
                List<PageOperation> ops = entry.getValue();
                Integer committedObj = committedOpCountsByPage.get(pageId);
                int committed = committedObj != null ? committedObj : 0;
                if (ops != null) {
                    while (ops.size() > committed) {
                        ops.remove(ops.size() - 1);
                    }
                }
                if (ops == null || ops.isEmpty()) {
                    it.remove();
                    modifiedIdSet.remove(pageId);
                    if (sharingDateBtwFrag != null) {
                        sharingDateBtwFrag.removePageFromModifiedMap(pageId);
                    }
                }
            }
        }
        hasUnsavedChanges = false;
        isAnyOpPerformed = false;
        ShowSaveBtn(false);
        reconcileSignatureReferences();
    }

    private void saveChangesToPage() {
        HashMap<Long, List<PageOperation>> snapshot = new HashMap<>();
        if (modifiedPagesMap != null) {
            for (Map.Entry<Long, List<PageOperation>> entry : modifiedPagesMap.entrySet()) {
                List<PageOperation> ops = entry.getValue();
                if (ops != null && !ops.isEmpty()) {
                    snapshot.put(entry.getKey(), new ArrayList<>(ops));
                }
            }
        }
        snapshotCommittedOperationCounts();

        handler.post(() -> {
            if (!isUiAlive()) return;
            if (sharingDateBtwFrag != null) {
                sharingDateBtwFrag.setModifiedPagesMap(snapshot);
            }
            undoStack.clear();
            redoStack.clear();
            opPageIdMap.clear();
            hasUnsavedChanges = false;
            isAnyOpPerformed = false;
            ShowSaveBtn(false);
            awakeUndoRedo(true);
            reconcileSignatureReferences();
            Toast.makeText(requireContext(), "Changes saved", Toast.LENGTH_SHORT).show();
        });
    }

    private void popOverlayIfTop(View overlay) {
        if (activeOverlay != null && !activeOverlay.isEmpty() && activeOverlay.peek() == overlay) {
            activeOverlay.pop();
        }
    }

    private void showCropLayout(){
        if (cropController != null) {
            cropController.show();
        }
    }

    private  void  rotateBitmap(int degrees){

        RotateOperation rotateOperation= new RotateOperation(degrees);

        addOperation(rotateOperation);

        moreToolsClickLayout.setVisibility(View.GONE);
        moreToolsClickLayoutVisibility=false;

    }

    private void  addOperation(PageOperation operation){
        if (operation == null || currentPageitem == null) {
            return;
        }

        undoStack.add(operation);
        redoStack.clear();
        reconcileSignatureReferences();

        isAnyOpPerformed=true;

        Long currentPageItemId=currentPageitem.getId();

        modifiedPagesMap
                .computeIfAbsent(currentPageItemId, key -> new ArrayList<>())
                .add(operation);

        modifiedIdSet.add(currentPageItemId);

        try {

            currentPageitem.setDirty(true);

            loadPage(currentPageitem);


        } catch (IOException e) {

            Toast.makeText(requireContext(),"Something went wrong!",Toast.LENGTH_LONG).show();

        }

        awakeUndoRedo(false);

        ShowSaveBtn(true);

        hasUnsavedChanges=true; // save or discard layout

    }

    private  void  handleReplaceBitmapClick(){

        Uri imageUri=ReplacePageUri;

        ReplaceOperation replaceOperation=new ReplaceOperation(requireContext(),imageUri);


        addOperation(replaceOperation);


    }

    private void exportLayout(){

        moreToolsVisibility();

        exportLayout.setVisibility(View.VISIBLE);

        if (activeOverlay != null && (activeOverlay.isEmpty() || activeOverlay.peek() != exportLayout)) {
            activeOverlay.push(exportLayout);
        }

        edtTxtExpPage.setText(
                currentPageitem.getSource() == PageItem.Source.PDF ?
                        "Page_"+ (currentPageitem.getPdfPageIndex()+1) :
                        "Page_"+ (currentPageitem.getImageFakeIndex()+1) );


        updateRadioBtnExpPage();

        edtTxtExpPage.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});

        back_arrow_export_page.setOnClickListener(v -> {
            popOverlayIfTop(exportLayout);
            exportLayout.setVisibility(View.GONE);
        });

        exportPdf.setOnClickListener(v -> {

            currentRadioBtn= RadioButtonExtract.PDF;
            updateRadioBtnExpPage();

        });

        exportPng.setOnClickListener(v -> {
            currentRadioBtn= RadioButtonExtract.PNG;
            updateRadioBtnExpPage();

        });

        exportJpg.setOnClickListener(v -> {
            currentRadioBtn= RadioButtonExtract.JPEG;
            updateRadioBtnExpPage();

        });

        exportPage.setOnClickListener(v -> {

            if (currentPageitem == null) {
                Toast.makeText(requireContext(), "No page selected to export", Toast.LENGTH_SHORT).show();
                return;
            }
            if (isFragmentDestroyed || executorService.isShutdown()) {
                return;
            }

            loadingBar_text.setText(R.string.exporting);

            loadingBar.setVisibility(View.VISIBLE);
            com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoader = loadingBar.findViewById(R.id.operationLoaderView);
            if (opLoader != null) {
                opLoader.setLoaderType(com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.EDT_1);
                opLoader.startAnimation();
            }

            final Context appContext = requireContext().getApplicationContext();
            final String requestedName = edtTxtExpPage.getText() != null
                    ? edtTxtExpPage.getText().toString().trim()
                    : "";
            final RadioButtonExtract selectedFormat = currentRadioBtn != null
                    ? currentRadioBtn
                    : RadioButtonExtract.PDF;
            final boolean shareAfterExport = checkBoxExpPage.isChecked();

            getBitmapForExtractPage(currentPageitem)
                    .thenAccept(bitmap -> {
                        if (bitmap == null || bitmap.isRecycled()) {
                            handler.post(() -> {
                                if (!isUiAlive()) return;
                                com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoaderDone = loadingBar.findViewById(R.id.operationLoaderView);
                                if (opLoaderDone != null) opLoaderDone.stopAnimation();
                                loadingBar.setVisibility(View.GONE);
                                Toast.makeText(requireContext(), "Failed to render page for export", Toast.LENGTH_SHORT).show();
                            });
                            return;
                        }
                        if (isFragmentDestroyed || executorService.isShutdown()) {
                            return;
                        }

                        ExtractOperation extractOperation = new ExtractOperation(
                                appContext,
                                bitmap,
                                selectedFormat,
                                requestedName);

                        try {
                            executorService.execute(() -> {
                                Uri uri = null;
                                try {
                                    uri = extractOperation.getFileUri();
                                } catch (Exception | OutOfMemoryError e) {
                                    uri = null;
                                }

                                if (uri == null) {
                                    handler.post(() -> {
                                        if (!isUiAlive()) return;
                                        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoaderDone = loadingBar.findViewById(R.id.operationLoaderView);
                                if (opLoaderDone != null) opLoaderDone.stopAnimation();
                                loadingBar.setVisibility(View.GONE);
                                        Toast.makeText(requireContext(), "Failed to export page", Toast.LENGTH_SHORT).show();
                                    });
                                    return;
                                }

                                try {
                                    if (selectedFormat == RadioButtonExtract.PDF) {
                                        SaveFile.savePDF(
                                                appContext,
                                                uri,
                                                GetFileName.getFileName(appContext, uri),
                                                Page_Count.getPdfPageCount(appContext, uri),
                                                Byte_MB.convertByte(File_Size.getFileSize(appContext, uri)),
                                                true
                                        );
                                    } else {
                                        SaveFile.saveImageFromUri(
                                                appContext,
                                                uri,
                                                GetFileName.getFileName(appContext, uri),
                                                selectedFormat.displayName
                                        );
                                    }
                                } catch (Exception | OutOfMemoryError e) {
                                    handler.post(() -> {
                                        if (!isUiAlive()) return;
                                        com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoaderDone = loadingBar.findViewById(R.id.operationLoaderView);
                                if (opLoaderDone != null) opLoaderDone.stopAnimation();
                                loadingBar.setVisibility(View.GONE);
                                        Toast.makeText(requireContext(), "Failed to export page", Toast.LENGTH_SHORT).show();
                                    });
                                    return;
                                }

                                final Uri finalUri = uri;
                                handler.post(() -> {
                                    if (!isUiAlive()) return;
                                    com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoaderDone = loadingBar.findViewById(R.id.operationLoaderView);
                                if (opLoaderDone != null) opLoaderDone.stopAnimation();
                                loadingBar.setVisibility(View.GONE);

                                    if (shareAfterExport) {
                                        Intent intent = new Intent(Intent.ACTION_SEND);
                                        intent.setType(selectedFormat == RadioButtonExtract.PDF
                                                ? "application/pdf"
                                                : "image/*");
                                        intent.putExtra(Intent.EXTRA_STREAM, finalUri);
                                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                        try {
                                            requireContext().startActivity(Intent.createChooser(intent, "Share"));
                                        } catch (Exception e) {
                                            Toast.makeText(requireContext(), "No app available to share file", Toast.LENGTH_SHORT).show();
                                        }
                                    }
                                });
                            });
                        } catch (java.util.concurrent.RejectedExecutionException e) {
                            handler.post(() -> {
                                if (!isUiAlive()) return;
                                com.harsh.pdfstudio.custom_view.PdfOperationLoaderView opLoaderDone = loadingBar.findViewById(R.id.operationLoaderView);
                                if (opLoaderDone != null) opLoaderDone.stopAnimation();
                                loadingBar.setVisibility(View.GONE);
                            });
                        }
                    })
                    .exceptionally(throwable -> {
                        handler.post(() -> {
                            if (!isUiAlive()) return;
                            loadingBar.setVisibility(View.GONE);
                            Toast.makeText(requireContext(), "Failed to export page", Toast.LENGTH_SHORT).show();
                        });
                        return null;
                    });

        });

    }

    private void  updateRadioBtnExpPage(){

        boolean asPDF , asPNG, asJPEG = false;

        asPDF = currentRadioBtn == RadioButtonExtract.PDF;
        asJPEG = currentRadioBtn == RadioButtonExtract.JPEG;
        asPNG = currentRadioBtn == RadioButtonExtract.PNG;
        radioPNG.setBackgroundResource(asPNG ? R.drawable.radio_selected : R.drawable.selector_radio_bg);
        radioJPEG.setBackgroundResource(asJPEG ? R.drawable.radio_selected : R.drawable.selector_radio_bg);
        radioPDF.setBackgroundResource(asPDF ? R.drawable.radio_selected : R.drawable.selector_radio_bg);
        exportPdf.setBackgroundResource(asPDF ? R.drawable.bg_segment_selected : R.drawable.selector_option_card);
        exportPng.setBackgroundResource(asPNG ? R.drawable.bg_segment_selected : R.drawable.selector_option_card);
        exportJpg.setBackgroundResource(asJPEG ? R.drawable.bg_segment_selected : R.drawable.selector_option_card);
        extension_exp_pdf.setText(currentRadioBtn.displayName);

    }

    private CompletableFuture<Bitmap> getBitmapWithTrailingSignatures(@NonNull PageItem item) {
        return getBitmapForExtractPage(item).thenApply(baseBitmap -> {
            if (baseBitmap == null || baseBitmap.isRecycled()) {
                return baseBitmap;
            }
            if (modifiedIdSet == null || !modifiedIdSet.contains(item.getId()) || modifiedPagesMap == null) {
                return baseBitmap;
            }
            List<PageOperation> ops = modifiedPagesMap.get(item.getId());
            if (ops == null || ops.isEmpty()) {
                return baseBitmap;
            }
            int splitIdx = trailingSignatureStartIndex(ops);
            if (splitIdx >= ops.size()) {
                return baseBitmap;
            }
            Bitmap composite = baseBitmap.copy(Bitmap.Config.ARGB_8888, true);
            if (composite == null) {
                return baseBitmap;
            }
            PageRenderContext renderContext = new PageRenderContext(composite);
            try {
                for (int i = splitIdx; i < ops.size(); i++) {
                    PageOperation op = ops.get(i);
                    if (op instanceof com.harsh.pdfstudio.operations.SignatureOperation) {
                        op.apply(renderContext);
                    }
                }
                return renderContext.getBitmap();
            } catch (IOException e) {
                return baseBitmap;
            } finally {
                renderContext.releaseOwnedIntermediates();
            }
        });
    }

    private  CompletableFuture<Bitmap> getBitmapForExtractPage(PageItem item) {


        if (modifiedIdSet.contains(item.getId())) {

            Bitmap cached = modifiedBitmaps.get(item.getId());

            if (cached != null && !item.isDirty()) {
                return CompletableFuture.completedFuture(cached);
            }

            return handleModifiedPage(item.getId())
                    .thenApply(bitmap -> {

                        item.setDirty(false);
                        modifiedBitmaps.put(item.getId(), bitmap);

                        return bitmap;
                    });
        }

        if(item.getSource()== PageItem.Source.IMAGE){

            Bitmap Bitmap=cachedBitmap.get(item.getId());

            if(Bitmap!=null) {

                return CompletableFuture.completedFuture(Bitmap);

            }

            return GeneratePdfBitmap(item,true,item.getImageUri())
                    .thenApply(bitmap -> {

                        cachedBitmap.put(item.getId(), bitmap);

                        return bitmap;

                    });



        }

        else {

            Bitmap Bitmap=cachedBitmap.get(item.getId());

            if(Bitmap!=null) {

                return CompletableFuture.completedFuture(Bitmap);

            }


            return GeneratePdfBitmap(item,false,null)
                    .thenApply(bitmap -> {

                        cachedBitmap.put(item.getId(), bitmap);

                        return bitmap;

                    });


        }


    }

    private void addImageLayout() {
        addImageLayout(null);
    }

    private void addImageLayout(@Nullable Uri preloadedImageUri) {
        openAddImageOverlay(preloadedImageUri, null);
    }

    private void openAddImageOverlay(
            @Nullable Uri preloadedImageUri,
            @Nullable SignaturePadView.VectorSignature vectorSig) {
        if (imageController != null) {
            imageController.open(preloadedImageUri, vectorSig);
        }
    }

    private void addImage_addImgLayout(PageItem item) {
        if (imageController != null) {
            imageController.handlePickedImage(item, currentRequest == ImageRequestType.SWAP_IMG_ADD_IMAGE);
        }
    }

    private  void  setUpColorPicker(){

        colorPicker.setOnColorChangedListener(new ColorPickerView.OnColorChangedListener() {
            @Override
            public void onColorChanged(int color) {

            }

            @Override
            public void getHex(String hex) {

                hexTextBox.setText(hex);

            }
        });

        cancelColorPicker.setOnClickListener(v -> {

            if (activeOverlay != null && !activeOverlay.isEmpty() && activeOverlay.peek() instanceof ColorPickerView) {

                colorPicker.setVisibility(View.GONE);
                activeOverlay.pop();

            } else {
                colorPicker.setVisibility(View.GONE);
            }

        });

        applyTextColor.setOnClickListener(v -> {

            if (activeOverlay == null || activeOverlay.isEmpty() || !(activeOverlay.peek() instanceof ColorPickerView)) return;

            Log.d("apply color","apply color");

            colorPicker.setVisibility(View.GONE);

            activeOverlay.pop();
            if (activeOverlay.isEmpty()) return;


            if(activeOverlay.peek() == addTextOverlay){

                if (textController != null) {
                    textController.applySelectedColor(colorPicker.getSelectedColor());
                }

            }

            else if (activeOverlay.peek() == eraserOverlay) {

                int color  = colorPicker.getSelectedColor();

                if (eraserController != null) {
                    eraserController.updateColorSelection(color);
                }

            }

        });

    }

    private void closeAddTextOverlay() {
        if (textController != null) {
            textController.close();
        }
    }

    private void addTextLayout() {
        if (textController != null) {
            textController.show();
        }
    }


    private void closeEraserOverlay() {
        if (eraserController != null) {
            eraserController.close();
        }
    }

    private void eraserLayout() {
        if (eraserController != null) {
            eraserController.show();
        }
    }

    private static String describeColorName(int color) {
        int rgb = color & 0x00FFFFFF;
        if (rgb == 0xFFFFFF) return "White";
        if (rgb == 0x000000) return "Black";
        if (rgb == 0xFF0000) return "Red";
        if (rgb == 0x00FF00) return "Green";
        if (rgb == 0x0000FF) return "Blue";
        if (rgb == 0xFFFF00) return "Yellow";
        if (rgb == 0x00FFFF) return "Cyan";
        if (rgb == 0xFF00FF) return "Magenta";
        return String.format(java.util.Locale.ROOT, "#%06X", rgb);
    }

    private void showSignatureDialog() {
        if (!isUiAlive() || currentPageitem == null) {
            return;
        }
        if (activeSignatureDialog != null && activeSignatureDialog.isShowing()) {
            return;
        }
        if (activeSignatureHandle != null) {
            activeSignatureHandle.cancel();
            activeSignatureHandle = null;
        }

        com.harsh.pdfstudio.fragments.editor.SignatureDialogHelper.show(
                new com.harsh.pdfstudio.fragments.editor.SignatureDialogHelper.Host() {
                    @Nullable
                    @Override
                    public Context getUiContext() {
                        return getContext();
                    }

                    @Override
                    public boolean isUiAlive() {
                        return Edit_Pdf_Edit_Page.this.isUiAlive();
                    }

                    @Override
                    public boolean isBackgroundExecutorAvailable() {
                        return !isFragmentDestroyed && !executorService.isShutdown();
                    }

                    @Override
                    public boolean isCurrentDialog(@NonNull AlertDialog dialog) {
                        return activeSignatureDialog == dialog;
                    }

                    @Override
                    public void onDialogCreated(@NonNull AlertDialog dialog) {
                        activeSignatureDialog = dialog;
                    }

                    @Override
                    public void onCancelActiveHandle() {
                        if (activeSignatureHandle != null) {
                            activeSignatureHandle.cancel();
                        }
                    }

                    @Override
                    public void onDialogDismissed(@NonNull AlertDialog dialog) {
                        if (activeSignatureHandle != null) {
                            // No-op if already HANDED_OFF; cleans up if still ACTIVE/PUBLISHED
                            activeSignatureHandle.cancel();
                            activeSignatureHandle = null;
                        }
                        if (activeSignatureDialog == dialog) {
                            activeSignatureDialog = null;
                        }
                    }

                    @Override
                    public void onSignatureExported(SignaturePadView.VectorSignature vectorSignature) {
                        openAddImageOverlay(null, vectorSignature);
                    }
                }
        );
    }

    static Uri saveSignatureBitmapToCache(Context context, Bitmap signatureBitmap) throws IOException {
        return saveSignatureBitmapToCache(context, signatureBitmap, null);
    }

    static Uri saveSignatureBitmapToCache(
            Context context,
            Bitmap signatureBitmap,
            @Nullable SignatureSaveHandle handle) throws IOException {
        if (context == null || signatureBitmap == null || signatureBitmap.isRecycled()) {
            throw new IOException("Invalid signature bitmap");
        }
        File dir = new File(context.getCacheDir(), "signatures");
        if (!dir.exists() && !dir.mkdirs() && !dir.exists()) {
            throw new IOException("Unable to create signatures directory");
        }
        String id = java.util.UUID.randomUUID().toString();
        File tempFile = new File(dir, "sig_" + id + ".tmp");
        File finalFile = new File(dir, "sig_" + id + ".png");
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tempFile)) {
            if (!signatureBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                throw new IOException("Failed to encode signature PNG");
            }
            fos.flush();
        } catch (IOException e) {
            if (tempFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
            throw e;
        }
        if (handle != null && handle.isCancelled()) {
            if (tempFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
            return null;
        }
        if (!tempFile.renameTo(finalFile)) {
            if (tempFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
            throw new IOException("Failed to finalize signature file");
        }
        if (handle != null && !handle.tryMarkPublished(finalFile)) {
            return null;
        }
        return Uri.fromFile(finalFile);
    }

    private void releaseStagedSignatureFiles() {
        if (stagedSignatureFiles.isEmpty()) {
            return;
        }
        if (sharingDateBtwFrag != null && getContext() != null) {
            reconcileSignatureReferences();
            sharingDateBtwFrag
                    .getSignatureTracker(getContext().getApplicationContext())
                    .releaseStagedSignatures(stagedSignatureFiles);
        }
        stagedSignatureFiles.clear();
    }

    private void reconcileSignatureReferences() {
        if (sharingDateBtwFrag == null || getContext() == null) {
            return;
        }
        List<PageOperation> allOps = new ArrayList<>();
        if (undoStack != null) allOps.addAll(undoStack);
        if (redoStack != null) allOps.addAll(redoStack);
        if (modifiedPagesMap != null) {
            for (List<PageOperation> list : modifiedPagesMap.values()) {
                if (list != null) allOps.addAll(list);
            }
        }
        Map<Long, List<PageOperation>> shared = sharingDateBtwFrag.getModifiedPageOperationsMap();
        if (shared != null) {
            for (List<PageOperation> list : shared.values()) {
                if (list != null) allOps.addAll(list);
            }
        }
        sharingDateBtwFrag
                .getSignatureTracker(getContext().getApplicationContext())
                .reconcileOperationReferences(allOps);
    }

    @Override
    public void onDestroyView() {
        isViewAlive = false;
        if (activeSignatureHandle != null) {
            activeSignatureHandle.cancel();
            activeSignatureHandle = null;
        }
        if (activeSignatureDialog != null && activeSignatureDialog.isShowing()) {
            activeSignatureDialog.dismiss();
            activeSignatureDialog = null;
        }
        releaseStagedSignatureFiles();
        if (watermarkController != null) {
            watermarkController.release();
            watermarkController = null;
        }
        if (cropController != null) {
            cropController.release();
            cropController = null;
        } else if (cropImageView != null) {
            cropImageView.releaseResources();
        }
        if (imageController != null) {
            imageController.release();
            imageController = null;
        } else if (addImageView != null) {
            addImageView.releaseResources();
        }
        if (textController != null) {
            textController.release();
            textController = null;
        } else if (addTextView != null) {
            addTextView.releaseResources();
        }
        if (eraserController != null) {
            eraserController.release();
            eraserController = null;
        }
        if (colorPicker != null) {
            colorPicker.releaseResources();
        }
        handler.removeCallbacksAndMessages(null);
        if (getActivity() != null && getActivity().getWindow() != null) {
            ViewCompat.setOnApplyWindowInsetsListener(
                    getActivity().getWindow().getDecorView(), null
            );
        }
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        isFragmentDestroyed = true;
        if (activeSignatureHandle != null) {
            activeSignatureHandle.cancel();
            activeSignatureHandle = null;
        }
        handler.removeCallbacksAndMessages(null);
        executorService.shutdownNow();
        cachedBitmap.evictAll();
        modifiedBitmaps.evictAll();
        super.onDestroy();
    }

}
