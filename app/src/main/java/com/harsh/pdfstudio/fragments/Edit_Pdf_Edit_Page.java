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
import android.view.WindowInsets;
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
            back_arrow_editPage, back_arrow_export_page,
            back_arrow_addImage;

    int currentPageIndex = 0;

    TextView pageCounter, btnText, btnImage,loadingBar_text,
            saveChanges,cancelSave_discardLayout ,
            preview_watermark_text ,opacity_value, size_value,
            rotation_value, size_textView, imageNametv, change_img_tv,
            extension_exp_pdf, eraseSizetv;

    Button btnSelectImage;

    MaterialButton btnApplyWatermark,saveChangesBtn_save_dis_layout,
                  discardChangesBtn_save_dis_layout, exportPage,
                  swapImg_addImg , addMoreText_addtextLayout, applyEraserbtn,
                  cancelEraserBtn;

    MaterialCardView  colorSelector;

    Slider rotationSlider, opacitySlider, sizeSlider, eraserSizeSlider;

    EditText edtText , edtTxtExpPage;

    LinearLayout addText, addImage, addWatermark,
            crop, delete, sign, eraser, moreToolsLayout,
            moreToolsClickLayout, replacePage, extractPage,
            rotateLeft, rotateRight;

    View watermarkOverlay, selectedImageCard, exportLayout,loadingBar,
            save_discard_layout,cropLayout, addImageOverlay , addTextOverlay ,
            fontSelector , styleSelector, eraserOverlay, eraserColorPreview;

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

    List<AddImageObject> addImageObjectList = new ArrayList<>();


    Stack<View> activeOverlay;

    private boolean maxTextSizeToastShown = false;
    private boolean addTextBoxListenersAttached = false;
    //
    ImageButton backArrowCropLayout, eraserUndoBtn, eraserRedoBtn;
    ImageView backArrowEraser, backArrowAddText;

    CropImageView cropImageView;

    EraserView  eraserView;

    AddImageView addImageView;

    MaterialButton applyBtnCropLayout,resetCrop, cancelAddImage,
            applyAddImage, flip_hor, flip_ver, applyTextColor,
            cancelColorPicker, addTextResetBtn, resetEraser,
            cancelAddText, applyAddText;

    TextView cropInfo, fontName;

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
        BOTTOM_RIGHT("Bottom Right");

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


        // for watermark layout screen


        btnText = view.findViewById(R.id.btn_text_watermark);
        btnImage = view.findViewById(R.id.btn_image_watermark);
        edtText = view.findViewById(R.id.edt_watermark_text);
        btnSelectImage = view.findViewById(R.id.upload_watermark_image);
        btnApplyWatermark = view.findViewById(R.id.btn_apply_watermark);
        opacitySlider = view.findViewById(R.id.slider_opacity);
        sizeSlider = view.findViewById(R.id.slider_size);
        rotationSlider = view.findViewById(R.id.slider_rotation);
        watermarkOverlay = view.findViewById(R.id.watermark_overlay);
        back_arrow_watermark = view.findViewById(R.id.backArrow_watermark);
        watermark_logo_imageView = view.findViewById(R.id.watermark_logo_image);
        preview_watermark_text = view.findViewById(R.id.preview_watermark_text);
        opacity_value = view.findViewById(R.id.opacity_value);
        size_value = view.findViewById(R.id.size_value);
        rotation_value = view.findViewById(R.id.rotation_value);
        size_textView = view.findViewById(R.id.size_textview);
        selectedImageCard = view.findViewById(R.id.cardSelectedWatermarkImage);
        selected_img_preview = view.findViewById(R.id.imgSelectedWatermark);
        imageNametv = view.findViewById(R.id.tvWatermarkImageName);
        change_img_tv = view.findViewById(R.id.tvChangeWatermarkImage);
        dropdown_position = view.findViewById(R.id.dropdown_position);
        watermarkPreviewContainer = view.findViewById(R.id.preview_container);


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
        backArrowCropLayout = view.findViewById(R.id.backBtnCropLayout);
        applyBtnCropLayout = view.findViewById(R.id.applyBtnCropLayout);
        cropInfo= view.findViewById(R.id.cropInfoText);
        resetCrop = view.findViewById(R.id.resetBtnCropLayout);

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

        back_arrow_addImage = view.findViewById(R.id.back_arrow_addImage);
        addImageView = view.findViewById(R.id.addImageView);
        addImageOverlay = view.findViewById(R.id.addImageOverlay);
        cancelAddImage = view.findViewById(R.id.cancel_add_img);
        applyAddImage = view.findViewById(R.id.apply_add_img);
        swapImg_addImg = view.findViewById(R.id.swap_image);
        flip_hor = view.findViewById(R.id.btnFlipHorizontal);
        flip_ver = view.findViewById(R.id.btnFlipVertical);


        // add text view


        addTextOverlay = view.findViewById(R.id.addTextOverlay);
        backArrowAddText = addTextOverlay.findViewById(R.id.back_arrow_addText);
        cancelAddText = addTextOverlay.findViewById(R.id.cancel_add_img);
        applyAddText = addTextOverlay.findViewById(R.id.apply_add_img);
        fontSelector = view.findViewById(R.id.fontSelector);
        fontName = fontSelector.findViewById(R.id.tvFontName);
        colorSelector  = view.findViewById(R.id.colorSelector);
        styleSelector = view.findViewById(R.id.weightSelector);
        stylePreview = styleSelector.findViewById(R.id.tvPreview_add_font);
        styleTitle = styleSelector.findViewById(R.id.tvFontName);
        addTextView = view.findViewById(R.id.addTextView);
        addTextEditText = view.findViewById(R.id.etTextEditor);
        addTextOpacitySlider = view.findViewById(R.id.sliderOpacity);
        addTextSizeSlider = view.findViewById(R.id.sliderTextSize);
        addMoreText_addtextLayout = view.findViewById(R.id.addText_addtext);
        addTextResetBtn = view.findViewById(R.id.btnResetText);

        //  default style preview
        updateStylePreview();



        //  color picker

        colorPicker  = view.findViewById(R.id.colorPicker);
        hexTextBox = view.findViewById(R.id.etHex);
        applyTextColor = colorPicker.findViewById(R.id.apply_add_img);
        cancelColorPicker = colorPicker.findViewById(R.id.cancel_add_img);

        // eraser

        eraserOverlay = view.findViewById(R.id.eraserOverLay);
        backArrowEraser = view.findViewById(R.id.back_arrow_eraser);
        eraserUndoBtn = view.findViewById(R.id.btnEraserUndo);
        eraserRedoBtn = view.findViewById(R.id.btnEraserRedo);
        eraserView = view.findViewById(R.id.eraserView);
        resetEraser = view.findViewById(R.id.btnResetEraser);
        eraseSizetv = view.findViewById(R.id.tvEraserSizeValue);
        eraserSizeSlider = view.findViewById(R.id.eraserSizeSlider);
        eraserColorPreview = view.findViewById(R.id.eraserColorPreview);
        applyEraserbtn = view.findViewById(R.id.btnApplyEraser);
        cancelEraserBtn = view.findViewById(R.id.btnCancelEraser);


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

                                    if(currentRequest ==  ImageRequestType.WATERMARK ){

                                        watermark_logo_list.clear();

                                        watermark_logo_list.add(data.getData());

                                        handleImageSelection();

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

    private void showWatermarkLayout() {

        watermarkOverlay.setVisibility(View.VISIBLE);

        pushOverlay(watermarkOverlay);

        watermark_logo_list.clear(); //  clearing up the cached image (if present)

        clearWatermarkPreviewBitmap();

        textWatermarkClick();

        btnText.setOnClickListener(v -> {

            if(!isImageWatermark) return;

            textWatermarkClick();

        });

        btnImage.setOnClickListener(v -> {

            if (isImageWatermark)return;

            imageWatermarkClick();

        });

        btnApplyWatermark.setOnClickListener(v -> {

            Bitmap image=null;
            String watermarkText = null;

            if(isImageWatermark){

                image=logoWatermarkBitmap;
                if (image==null) {
                    Toast.makeText(requireContext(),"Select Watermark Image",Toast.LENGTH_LONG).show();
                    return;
                }


            }
            else {

                watermarkText=edtText.getText().toString();

                if (watermarkText.trim().isEmpty()) {
                    Toast.makeText(requireContext(),"Enter Watermark text",Toast.LENGTH_LONG).show();
                    return;
                }


            }


            float opacity = opacitySlider.getValue();
            float size =  sizeSlider.getValue();

            int rotation=(int) rotationSlider.getValue();

            WatermarkOperation watermarkOperation=new WatermarkOperation(
                            requireContext(),
                            !watermark_logo_list.isEmpty()? watermark_logo_list.get(0):null,
                            isImageWatermark,
                            watermarkText,
                            currentPosition,
                            size,
                            rotation,
                            opacity );




            undoStack.add(watermarkOperation);
            redoStack.clear();

            isAnyOpPerformed=true;

            Long currentPageItemId=currentPageitem.getId();

            modifiedPagesMap
                    .computeIfAbsent(currentPageItemId, key -> new ArrayList<>())
                    .add(watermarkOperation);

            modifiedIdSet.add(currentPageItemId);
            reconcileSignatureReferences();

            try {
                currentPageitem.setDirty(true);

                loadPage(currentPageitem);


            }
            catch (IOException e) {

                Toast.makeText(requireContext(),"Something went wrong!",Toast.LENGTH_LONG).show();

            }

            awakeUndoRedo(false);

            ShowSaveBtn(true);

            hasUnsavedChanges=true; // save or discard layout

            watermarkOverlay.setVisibility(View.GONE);

            popOverlayIfTop(watermarkOverlay);




        });

        back_arrow_watermark.setOnClickListener(v -> {

            watermarkOverlay.setVisibility(View.GONE);
            popOverlayIfTop(watermarkOverlay);

        });

        btnSelectImage.setOnClickListener(v -> {

            currentRequest=ImageRequestType.WATERMARK;
            Intent intent = Image_picker.openImageFiles();
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,false);
            pickImagesLauncher.launch(intent);

        });


        opacitySlider.addOnChangeListener(
                (slider, value, fromUser) -> {

                    float opacity = value;

                    int size = (int) sizeSlider.getValue();

                    int rotation = (int) rotationSlider.getValue();

                    modifyWatermark(opacity, size, rotation, isImageWatermark);


                }
        );

        sizeSlider.addOnChangeListener(
                (slider, value, fromUser) -> {

                    int size = Math.round(value);

                    float opacity = opacitySlider.getValue();

                    int rotation = (int) rotationSlider.getValue();

                    modifyWatermark(opacity, size, rotation, isImageWatermark);


                });

        rotationSlider.addOnChangeListener(
                (slider, value, fromUser) -> {

                    int rotation = Math.round(value);
                    float opacity = opacitySlider.getValue();
                    int size = (int) sizeSlider.getValue();

                    modifyWatermark(opacity, size, rotation, isImageWatermark);


                });



        edtText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                preview_watermark_text.setText(s.toString());
                if (edtText.getText().toString().trim().length() == 0) {
                    preview_watermark_text.setText("Watermark");
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        change_img_tv.setOnClickListener(v ->{

            currentRequest=ImageRequestType.WATERMARK;
            Intent intent=Image_picker.openImageFiles();
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,false);
            pickImagesLauncher.launch(intent);

        });


        // setting up the items of positions

        WatermarkPosition[] positions = WatermarkPosition.values();

        ArrayAdapter<WatermarkPosition> arrayAdapter = new ArrayAdapter<>(
                requireContext(),
                R.layout.edit_pdf_dropdown_item,
                positions);

        dropdown_position.setAdapter(arrayAdapter);
        dropdown_position.setText("Center", false);

        dropdown_position.setOnItemClickListener((parent, view, position, id) -> {

            WatermarkPosition selected = (WatermarkPosition) parent.getItemAtPosition(position);

            currentPosition = selected;


            updateWatermarkPosition();
        });

        dropdown_position.setDropDownBackgroundResource(R.drawable.dropdown_bg);
        dropdown_position.setDropDownVerticalOffset(Dp_to_Px.dpToPx(8));
        dropdown_position.setOnClickListener(v -> dropdown_position.showDropDown());


    }

    // whenever the sliders changes it calls this method
    private void modifyWatermark(float opacity, int size, int rotation, boolean isImageWatermark){

        if (isImageWatermark) {

            float scale = size / 100f;

            watermark_logo_imageView.setAlpha(opacity);
            watermark_logo_imageView.setRotation(rotation);
            watermark_logo_imageView.setScaleX(scale);
            watermark_logo_imageView.setScaleY(scale);


            size_value.setText(size + "%");


        } else {

            preview_watermark_text.setAlpha(opacity);
            preview_watermark_text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
            preview_watermark_text.setRotation(rotation);

            size_value.setText(size + "px");


        }
        DecimalFormat df = new DecimalFormat("#.##");
        opacity_value.setText(df.format(opacity));
        rotation_value.setText(rotation + "°");

    }

    private void setUpSlider(boolean isImageWatermark){

        if (isImageWatermark) {

            sizeSlider.setValueFrom(10);
            sizeSlider.setValueTo(300);
            sizeSlider.setValue(100);
            sizeSlider.setStepSize(1);

            size_value.setText("100%");
            size_textView.setText("Size (%)");

            // setting to default values

            watermark_logo_imageView.setScaleX(1);
            watermark_logo_imageView.setScaleY(1);
            selectedImageCard.setVisibility(View.GONE);


        }
        else {

            sizeSlider.setValueFrom(1);
            sizeSlider.setValueTo(64);
            sizeSlider.setStepSize(1);
            sizeSlider.setValue(24);


            size_textView.setText("Size (px)");
            preview_watermark_text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);

            watermark_logo_list.clear();
            clearWatermarkPreviewBitmap();
            selectedImageCard.setVisibility(View.GONE);



        }

        rotationSlider.setValue(0);
        opacitySlider.setValue(0.3f);
        opacity_value.setText("0.3");
        rotation_value.setText("0°");

    }

    private void textWatermarkClick(){



        edtText.setVisibility(View.VISIBLE);
        btnSelectImage.setVisibility(View.GONE);

        setUpSlider(false);

        isImageWatermark = false;

        size_value.setText("24px");


        watermark_logo_list.clear(); //  clearing up the cached image (if present)

        watermark_logo_imageView.setVisibility(View.GONE);
        preview_watermark_text.setVisibility(View.VISIBLE);

        btnText.setBackgroundResource(R.drawable.bg_segment_selected);
        btnText.setTextColor(ContextCompat.getColor(requireContext(), R.color.blue_color));
        btnText.setAlpha(1);


        btnImage.setBackgroundResource(R.drawable.bg_segment_container);
        btnImage.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_text_secondary));
        btnImage.setAlpha(.3f);

        sizeSlider.setValueFrom(1);
        sizeSlider.setValueTo(64);
        sizeSlider.setStepSize(1);
        sizeSlider.setValue(24);
        size_textView.setText(R.string.size_px);

        watermark_logo_list.clear();
        clearWatermarkPreviewBitmap();
        selectedImageCard.setVisibility(View.GONE);
        rotationSlider.setValue(0);
        opacitySlider.setValue(0.3f);
        opacity_value.setText("0.3");
        rotation_value.setText("0°");
        edtText.setText("");
        preview_watermark_text.setText(R.string.watermark);
        preview_watermark_text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        currentPosition=WatermarkPosition.CENTER;
        preview_watermark_text.setAlpha(0.3f);
        updateWatermarkPosition();


    }

    private void imageWatermarkClick(){



        edtText.setVisibility(View.GONE);
        btnSelectImage.setVisibility(View.VISIBLE);

        watermark_logo_imageView.setVisibility(View.VISIBLE);
        watermark_logo_imageView.setImageBitmap(null);
        preview_watermark_text.setVisibility(View.GONE);

        setUpSlider(true);
        isImageWatermark = true;
        size_value.setText("100%");

        btnImage.setBackgroundResource(R.drawable.bg_segment_selected);
        btnImage.setTextColor(ContextCompat.getColor(requireContext(), R.color.blue_color));
        btnImage.setAlpha(1f);

        btnText.setBackgroundResource(R.drawable.bg_segment_container);
        btnText.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.color_text_secondary)
        );
        btnText.setAlpha(.3f);


    }

    private void clearWatermarkPreviewBitmap() {
        if (watermark_logo_imageView != null) {
            watermark_logo_imageView.setImageBitmap(null);
        }
        if (selected_img_preview != null) {
            selected_img_preview.setImageBitmap(null);
        }
        Bitmap old = logoWatermarkBitmap;
        logoWatermarkBitmap = null;
        if (old != null && !old.isRecycled()) {
            old.recycle();
        }
    }

    //  for generating the  watermark image preview
    private Bitmap generateBitmapFromUri(Context appContext, Uri imageUri) throws IOException{
        if (appContext == null || imageUri == null) {
            throw new IOException("Invalid image URI or context");
        }

        final int maxPreviewDim = 1024;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.Source source =
                    ImageDecoder.createSource(appContext.getContentResolver(), imageUri);

            return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setMutableRequired(true);
                int origW = info.getSize().getWidth();
                int origH = info.getSize().getHeight();
                if (origW > maxPreviewDim || origH > maxPreviewDim) {
                    float scale = Math.min(maxPreviewDim / (float) origW, maxPreviewDim / (float) origH);
                    decoder.setTargetSize(
                            Math.max(1, Math.round(origW * scale)),
                            Math.max(1, Math.round(origH * scale)));
                }
            });
        } else {
            Bitmap raw = MediaStore.Images.Media.getBitmap(
                    appContext.getContentResolver(),
                    imageUri
            );
            if (raw == null) {
                throw new IOException("Failed to decode watermark image");
            }
            try {
                return raw.copy(Bitmap.Config.ARGB_8888, true);
            } finally {
                if (!raw.isRecycled()) {
                    raw.recycle();
                }
            }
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

    private void handleImageSelection(){
        if (isFragmentDestroyed || executorService.isShutdown() || watermark_logo_list.isEmpty()) {
            return;
        }
        final Context appContext = requireContext().getApplicationContext();
        final Uri selectedUri = watermark_logo_list.get(0);

        try {
            executorService.execute(() -> {
                Bitmap bitmap = null;
                try {
                    bitmap = generateBitmapFromUri(appContext, selectedUri);
                } catch (IOException | RuntimeException e) {
                    handler.post(() -> {
                        if (!isUiAlive()) return;
                        Toast.makeText(requireContext(), "Unable to load watermark image", Toast.LENGTH_SHORT).show();
                    });
                    return;
                }

                final Bitmap finalBitmap = bitmap;
                handler.post(() -> {
                    if (!isUiAlive() || finalBitmap == null || finalBitmap.isRecycled()) {
                        if (finalBitmap != null && !finalBitmap.isRecycled()) {
                            finalBitmap.recycle();
                        }
                        return;
                    }
                    clearWatermarkPreviewBitmap();
                    logoWatermarkBitmap = finalBitmap;
                    watermark_logo_imageView.setImageBitmap(finalBitmap);
                    selected_img_preview.setImageBitmap(finalBitmap);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }

        selectedImageCard.setVisibility(View.VISIBLE);
        btnSelectImage.setVisibility(View.GONE);

    }

    private void updateWatermarkPosition(){

        final int margin = Dp_to_Px.dpToPx(12);

        watermarkPreviewContainer.post(() -> {

            int parentWidth = watermarkPreviewContainer.getWidth();
            int parentHeight = watermarkPreviewContainer.getHeight();

            View watermark = isImageWatermark
                    ? watermark_logo_imageView
                    : preview_watermark_text;

            watermark.setPivotX(0f);
            watermark.setPivotY(0f);

            float w = watermark.getWidth() * watermark.getScaleX();
            float h = watermark.getHeight() * watermark.getScaleY();


            switch (currentPosition) {

                case TOP_LEFT:
                    watermark.setX(margin);
                    watermark.setY(margin);
                    break;

                case TOP_CENTER:
                    watermark.setX((parentWidth - w) / 2f);
                    watermark.setY(margin);
                    break;

                case TOP_RIGHT:
                    watermark.setX(parentWidth - w - margin);
                    watermark.setY(margin);
                    break;

                case CENTER_LEFT:
                    watermark.setX(margin);
                    watermark.setY((parentHeight - h) / 2f);
                    break;

                case CENTER:
                    watermark.setX((parentWidth - w) / 2f);
                    watermark.setY((parentHeight - h) / 2f);
                    break;

                case CENTER_RIGHT:
                    watermark.setX(parentWidth - w - margin);
                    watermark.setY((parentHeight - h) / 2f);
                    break;

                case BOTTOM_LEFT:
                    watermark.setX(margin);
                    watermark.setY(parentHeight - h - margin);
                    break;

                case BOTTOM_CENTER:
                    watermark.setX((parentWidth - w) / 2f);
                    watermark.setY(parentHeight - h - margin);
                    break;

                case BOTTOM_RIGHT:
                    watermark.setX(parentWidth - w - margin);
                    watermark.setY(parentHeight - h - margin);
                    break;
            }
        });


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
                                closeKeyboard();
                                if (addTextView != null) {
                                    addTextView.clearTextObjects();
                                }
                            } else if (top == addImageOverlay) {
                                addedImageUri.clear();
                                if (addImageView != null) {
                                    addImageView.clearTrash();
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

        cropLayout.setVisibility(View.VISIBLE);

        pushOverlay(cropLayout);

        backArrowCropLayout.setOnClickListener(v -> {
            popOverlayIfTop(cropLayout);
            cropLayout.setVisibility(View.GONE);
        });

        PageItem item=pdfSelectedPages.get(currentPageIndex);

        if(modifiedIdSet.contains(item.getId())){


            Bitmap bitmap= modifiedBitmaps.get(item.getId());

            if(bitmap != null && !item.isDirty()){

                cropImageView.setBitmap(bitmap);

            }
            else{
                final long targetItemId = item.getId();

                handleModifiedPage(targetItemId)

                        .thenAccept(bitmap1 -> handler.post(() -> {
                            if (!isUiAlive()
                                    || cropLayout.getVisibility() != View.VISIBLE
                                    || currentPageitem == null
                                    || currentPageitem.getId() != targetItemId) {
                                return;
                            }
                            item.setDirty(false);
                            if (bitmap1 != null && !bitmap1.isRecycled()) {
                                modifiedBitmaps.put(targetItemId, bitmap1);
                                cropImageView.setBitmap(bitmap1);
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

        else {
            final long targetItemId = item.getId();
            CompletableFuture<Bitmap> future = (item.getSource() == PageItem.Source.IMAGE)
                    ? GeneratePdfBitmap(item, true, item.getImageUri())
                    : GeneratePdfBitmap(item, false, null);

            future.thenAccept(bitmap -> handler.post(() -> {
                if (!isUiAlive()
                        || cropLayout.getVisibility() != View.VISIBLE
                        || currentPageitem == null
                        || currentPageitem.getId() != targetItemId
                        || bitmap == null
                        || bitmap.isRecycled()) {
                    return;
                }
                cropImageView.setBitmap(bitmap);
            })).exceptionally(e -> {
                handler.post(() -> {
                    if (!isUiAlive()) return;
                    Toast.makeText(requireContext(), "Unable to load page for crop", Toast.LENGTH_SHORT).show();
                });
                return null;
            });
        }

        cropImageView.setOnCropChangedListener(new CropImageView.OnCropChangedListener() {
            @Override
            public void onCropChanged(Rect rect) {
                cropInfo.setText(
                        rect.width() + " × " + rect.height() + " px"
                );
            }

            @Override
            public void isCropChanged(boolean isChanged) {

                if (isChanged) {
                    resetCrop.setVisibility(View.VISIBLE);
                } else {
                    resetCrop.setVisibility(View.GONE);
            }
        }
    });

        resetCrop.setOnClickListener(v ->{

            cropImageView.resetCrop();

        });

        applyBtnCropLayout.setOnClickListener(v -> {

            Rect coordinates=cropImageView.getBitmapCropRect();
            if (coordinates.width() <= 0 || coordinates.height() <= 0) {
                Toast.makeText(requireContext(), "Invalid crop area", Toast.LENGTH_SHORT).show();
                return;
            }

            CropOperation cropOperation = new CropOperation(
                    coordinates,
                    cropImageView.getSourceBitmapWidth(),
                    cropImageView.getSourceBitmapHeight()
            );

            addOperation(cropOperation);

            popOverlayIfTop(cropLayout);
            cropLayout.setVisibility(View.GONE);



        });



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

        releaseStagedSignatureFiles();
        addedImageUri.clear();
        if (addImageView != null) {
            addImageView.clearTrash();
        }
        if (preloadedImageUri != null && "file".equalsIgnoreCase(preloadedImageUri.getScheme())) {
            String path = preloadedImageUri.getPath();
            if (path != null && !path.isEmpty()) {
                stagedSignatureFiles.add(new File(path));
            }
        }

        if (activeOverlay != null && (activeOverlay.isEmpty() || activeOverlay.peek() != addImageOverlay)) {
            activeOverlay.push(addImageOverlay);
        }

        boolean isSignatureMode = preloadedImageUri != null || vectorSig != null;
        if (addImageView != null) {
            addImageView.setSignatureMode(isSignatureMode);
        }
        TextView addImageTitle = addImageOverlay.findViewById(R.id.title);
        if (addImageTitle != null) {
            addImageTitle.setText(isSignatureMode ? "Place Signature" : "Add Image");
        }
        View imageTools = addImageOverlay.findViewById(R.id.layoutImageTools);
        View signatureTools = addImageOverlay.findViewById(R.id.layoutSignatureTools);
        if (swapImg_addImg != null) {
            swapImg_addImg.setVisibility(isSignatureMode ? View.GONE : View.VISIBLE);
        }
        if (imageTools != null) {
            imageTools.setVisibility(isSignatureMode ? View.GONE : View.VISIBLE);
        }
        if (signatureTools != null) {
            signatureTools.setVisibility(isSignatureMode ? View.VISIBLE : View.GONE);
            if (isSignatureMode) {
                float density = getResources().getDisplayMetrics().density;
                float moveStep = Math.max(1f, density * 2f);
                float sizeStep = Math.max(2f, density * 4f);
                View btnSizeMinus = addImageOverlay.findViewById(R.id.btnSignSizeMinus);
                View btnSizePlus = addImageOverlay.findViewById(R.id.btnSignSizePlus);
                View btnLeft = addImageOverlay.findViewById(R.id.btnSignMoveLeft);
                View btnUp = addImageOverlay.findViewById(R.id.btnSignMoveUp);
                View btnDown = addImageOverlay.findViewById(R.id.btnSignMoveDown);
                View btnRight = addImageOverlay.findViewById(R.id.btnSignMoveRight);
                if (btnSizeMinus != null) bindHoldRepeat(btnSizeMinus, () -> addImageView.resizeActiveImageByDelta(-sizeStep));
                if (btnSizePlus != null) bindHoldRepeat(btnSizePlus, () -> addImageView.resizeActiveImageByDelta(sizeStep));
                if (btnLeft != null) bindHoldRepeat(btnLeft, () -> addImageView.nudgeActiveImage(-moveStep, 0f));
                if (btnUp != null) bindHoldRepeat(btnUp, () -> addImageView.nudgeActiveImage(0f, -moveStep));
                if (btnDown != null) bindHoldRepeat(btnDown, () -> addImageView.nudgeActiveImage(0f, moveStep));
                if (btnRight != null) bindHoldRepeat(btnRight, () -> addImageView.nudgeActiveImage(moveStep, 0f));
            }
        }


        back_arrow_addImage.setOnClickListener(v -> {

            if (hasUnsavedChanges) {

                save_discard_layout.setVisibility(View.VISIBLE);

            }
            else {
                popOverlayIfTop(addImageOverlay);
                addImageOverlay.setVisibility(View.GONE);
            }


        });


        addImageView.setOnImageSelectionListener(image -> {

            if(image==null){
                swapImg_addImg.setText("Add Image");
                swapImg_addImg.setIconResource(R.drawable.add_btn);

            }
            else{

                swapImg_addImg.setText("Replace");
                swapImg_addImg.setIconResource(R.drawable.replace_page);

            }

        });


        cancelAddImage.setOnClickListener(v -> {

            addedImageUri.clear();
            addImageView.clearTrash();
            releaseStagedSignatureFiles();
            popOverlayIfTop(addImageOverlay);
            addImageOverlay.setVisibility(View.GONE);


        });


        swapImg_addImg.setOnClickListener(v -> {

            Intent intent = Image_picker.openImageFiles();
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);

            if (addImageView.isImgSelected()) {
                currentRequest = ImageRequestType.SWAP_IMG_ADD_IMAGE;
            } else {
                currentRequest = ImageRequestType.ADD_IMAGE;
            }

            pickImagesLauncher.launch(intent);
        });


        addImageOverlay.setVisibility(View.VISIBLE);





        PageItem item=currentPageitem;


        getBitmapForExtractPage(item)
                .thenAccept(bitmap -> handler.post(() -> {
                    if (!isUiAlive() || bitmap == null || bitmap.isRecycled()) {
                        return;
                    }
                    addImageView.setPageBitmap(bitmap);
                    if (vectorSig != null) {
                        addImageView.setVectorSignature(vectorSig, System.currentTimeMillis());
                    } else if (preloadedImageUri != null) {
                        PageItem sigItem = new PageItem(preloadedImageUri, addedImageUri.size());
                        addedImageUri.add(sigItem);
                        GeneratePdfBitmap(sigItem, true, preloadedImageUri)
                                .thenAccept(sigBitmap -> handler.post(() -> {
                                    if (!isUiAlive() || sigBitmap == null || sigBitmap.isRecycled()) return;
                                    addImageView.setImageBitmap(sigBitmap, sigItem.getId());
                                }))
                                .exceptionally(e -> {
                                    handler.post(() -> {
                                        if (!isUiAlive()) return;
                                        Toast.makeText(requireContext(), "Failed to load image", Toast.LENGTH_SHORT).show();
                                    });
                                    return null;
                                });
                    }
                }))
                .exceptionally(e -> {
                    handler.post(() -> {
                        if (!isUiAlive()) return;
                        Toast.makeText(requireContext(), "Unable to open image editor", Toast.LENGTH_SHORT).show();
                    });
                    return null;
                });


        flip_hor.setOnClickListener(v -> {

            addImageView.flipHorizontal();

        });


        flip_ver.setOnClickListener(v -> {
            addImageView.flipVertical();
        });


        applyAddImage.setOnClickListener(v -> {

            com.harsh.pdfstudio.operations.SignatureOperation vectorSigOp =
                    addImageView.buildVectorSignatureOperation();
            if (vectorSigOp != null) {
                addOperation(vectorSigOp);
                addedImageUri.clear();
                addImageView.clearTrash();
                releaseStagedSignatureFiles();
                popOverlayIfTop(addImageOverlay);
                addImageOverlay.setVisibility(View.GONE);
                return;
            }

            addImageObjectList.clear();

            List<ImageObject> imageList = addImageView.getImageList();
            if (imageList == null || imageList.isEmpty()) {
                popOverlayIfTop(addImageOverlay);
                addImageOverlay.setVisibility(View.GONE);
                return;
            }


            Map<Long, PageItem> pageItemMap = new HashMap<>();


            for (PageItem item_ : addedImageUri) {

                pageItemMap.put(item_.getId(), item_);

            }


            for(int i=0;i<imageList.size();i++){

                ImageObject obj = imageList.get(i);

                long id = obj.getId();

                PageItem foundItem=pageItemMap.get(id);
                if (foundItem == null || foundItem.getImageUri() == null) {
                    continue;
                }

                android.graphics.RectF normalizedBounds = addImageView.convertViewToNormalizedBounds(obj.getBounds());
                if (normalizedBounds.width() <= 0f || normalizedBounds.height() <= 0f) {
                    continue;
                }

                addImageObjectList.add( new AddImageObject(
                        i,
                        foundItem.getImageUri() ,
                        normalizedBounds ,
                        obj.getRotation() ,
                        obj.isFlipHorizontal() ,
                        obj.isFlipVertical())
                );


            }

            if (!addImageObjectList.isEmpty()) {
                AddImageOperation addImageOperation = new AddImageOperation(requireContext(), addImageObjectList);
                addOperation(addImageOperation);
            }

            addedImageUri.clear();
            addImageView.clearTrash();
            releaseStagedSignatureFiles();
            popOverlayIfTop(addImageOverlay);
            addImageOverlay.setVisibility(View.GONE);



        });

    }

    private  void  addImage_addImgLayout(PageItem item){

        if(currentRequest == ImageRequestType.ADD_IMAGE){

            addedImageUri.add(item);

            hasUnsavedChanges=true;


            GeneratePdfBitmap(item, true, item.getImageUri())
                    .thenAccept(bitmap -> handler.post(() -> {
                        if (!isAdded() || bitmap == null) return;
                        addImageView.setImageBitmap(bitmap, item.getId());
                    }));

        } else if (currentRequest == ImageRequestType.SWAP_IMG_ADD_IMAGE) {

            ImageObject img_item = addImageView.getActiveImage();
            if (img_item == null) {
                return;
            }

            hasUnsavedChanges = true;

            for (PageItem item_ : addedImageUri) {
                if (item_.getId() == img_item.getId()) {
                    item_.setImageUri(item.getImageUri());
                }
            }

            GeneratePdfBitmap(item, true, item.getImageUri())
                    .thenAccept(bitmap -> handler.post(() -> {
                        if (!isAdded() || bitmap == null) return;
                        addImageView.setReplaceBitmap(bitmap);
                    }));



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

                Log.d("addTextView", "addTextView");

                addTextTextColor = colorPicker.getSelectedColor();

                AddTextObject object = addTextView.getSelectedTextObject();

                if(object !=   null) {

                    object.setTextColor(addTextTextColor);

                    addTextView.updateTextObject(object);

                    colorPicker.post(() -> {

                        colorSelector.setCardBackgroundColor(addTextTextColor);

                    });

                }


            }

            else if (activeOverlay.peek() == eraserOverlay) {

                int color  = colorPicker.getSelectedColor();

                updateEraserColorSelection(color);

            }

        });

    }

    private void closeAddTextOverlay() {
        closeKeyboard();
        popOverlayIfTop(addTextOverlay);
        addTextView.clearTextObjects();
        addTextOverlay.setVisibility(View.GONE);
    }

    private void addTextLayout() {
        if (currentPageitem == null) {
            return;
        }
        if (activeOverlay == null) {
            activeOverlay = new Stack<>();
        }
        if (activeOverlay.isEmpty() || activeOverlay.peek() != addTextOverlay) {
            activeOverlay.push(addTextOverlay);
        }

        addTextOverlay.setVisibility(View.VISIBLE);

        PageItem item = currentPageitem;

        initializeFontAdapter();

        final long targetTextItemId = item.getId();
        getBitmapForExtractPage(item)
                .thenAccept(bitmap -> handler.post(() -> {
                    if (!isUiAlive()
                            || addTextOverlay.getVisibility() != View.VISIBLE
                            || currentPageitem == null
                            || currentPageitem.getId() != targetTextItemId
                            || bitmap == null
                            || bitmap.isRecycled()) {
                        return;
                    }
                    if (!addTextBoxListenersAttached) {
                        setUpAddTextEditTextBox();
                        finishAddTextEditTextBox();
                        addTextBoxListenersAttached = true;
                    }
                    addTextView.setPageBitmap(bitmap);
                    addTextEditText.post(this::addNewText);
                }))
                .exceptionally(e -> {
                    handler.post(() -> {
                        if (!isUiAlive()) return;
                        Toast.makeText(requireContext(), "Unable to load page for text", Toast.LENGTH_SHORT).show();
                    });
                    return null;
                });

        if (backArrowAddText != null) {
            backArrowAddText.setOnClickListener(v -> closeAddTextOverlay());
        }
        if (cancelAddText != null) {
            cancelAddText.setOnClickListener(v -> closeAddTextOverlay());
        }
        if (applyAddText != null) {
            applyAddText.setOnClickListener(v -> {
                if (addTextView.hasTextObjects()) {
                    Bitmap rendered = addTextView.exportTextOverlayBitmap();
                    if (rendered != null) {
                        try {
                            addOperation(EraseOperation.fromOverlay(rendered));
                        } finally {
                            if (!rendered.isRecycled()) {
                                rendered.recycle();
                            }
                        }
                    }
                }
                closeAddTextOverlay();
            });
        }


        fontSelector.setOnClickListener(v ->{

            showFontPopup(v);

        });

        stylePreview.setTextColor(
                 ContextCompat.getColorStateList(
                         requireContext(),
                         R.color.color_text_primary)
        );

        stylePreview.setTypeface(Typeface.DEFAULT);


        styleTitle.setTypeface(Typeface.DEFAULT);

        styleSelector.setOnClickListener(v -> {

            showStylesPopup(v);

        });

        colorSelector.setOnClickListener(v -> {

            colorPicker.setVisibility(View.VISIBLE);

            activeOverlay.push( colorPicker );

            colorPicker.post(() -> {

                colorPicker.setColor(Color.BLUE);

            });

        });



        addTextOpacitySlider.clearOnChangeListeners();
        addTextOpacitySlider.addOnChangeListener(
                (slider , value, fromUser) -> {


            DecimalFormat df = new DecimalFormat("0.00");

            float opacity = Float.parseFloat(df.format(value));

            AddTextObject addTextObject = addTextView.getSelectedTextObject();

            if(addTextObject ==  null) return;

            addTextObject.setOpacity(opacity);

            addTextView.updateTextObject(addTextObject);



        });


        addTextSizeSlider.setValue(Dp_to_Px.dpToPx(24));

        addTextSizeSlider.clearOnChangeListeners();
        addTextSizeSlider.addOnChangeListener(
                (slider, value, fromUser) -> {

                    if (!fromUser) return;

                    AddTextObject object = addTextView.getSelectedTextObject();

                    if (object == null) return;

                    float validSize = addTextView.getLargestFittingTextSize(
                                    object,
                                    value
                    );

                    boolean cannotIncrease =
                            value > object.getTextSize()
                                    && validSize <= object.getTextSize();

                    if (cannotIncrease && !maxTextSizeToastShown) {

                        Toast.makeText(
                                getContext(),
                                "Maximum text size reached!",
                                Toast.LENGTH_SHORT
                        ).show();

                        maxTextSizeToastShown = true;
                    }

                    // User moved the slider back down.
                    // Allow the toast to appear again when they try increasing.
                    if (value < object.getTextSize()) {
                        maxTextSizeToastShown = false;
                    }

                    object.setTextSize(validSize);

                    addTextView.updateTextObject(object);
                });

        addTextView.setAddTextObjectListener(
                new AddTextView.addTextObjectListener() {
                    @Override
                    public void onTextSizeChanged(float newSize) {

                       addTextSizeSlider.setValue( (int) newSize );

                    }

                    @Override
                    public void objectSelected(AddTextObject object) {

                        addTextEditText.requestFocus();

                        selectTextObjectForEditing(object);

                        updateAddTextObjHelpers(object);


                    }

                    @Override
                    public  void  onPencilClick(AddTextObject object){

                        if(object == null) return;

                        selectTextObjectForEditing(object);

                        openKeyboard();

                    }

                    @Override
                    public  void  onTouchOutsidePencil(boolean isInsideSameTextBox){

                        if(!isInsideSameTextBox)  closeKeyboard();


                    }

                });


        // if user add  more text
        addMoreText_addtextLayout.setOnClickListener(v -> {

            if (activeOverlay == null || activeOverlay.isEmpty() || activeOverlay.peek() != addTextOverlay) return;

            addNewText();


        });

        addTextResetBtn.setOnClickListener(v -> {

         AddTextObject addTextObject = addTextView.getSelectedTextObject();

         if(addTextObject != null){

             addTextView.resetTextObject(addTextObject);

         }

        });

        setUpKeyboard();


    }

    private void setUpAddTextEditTextBox() {

        addTextEditText.addTextChangedListener(
                new TextWatcher() {

                    @Override
                    public void beforeTextChanged(
                            CharSequence s,
                            int start,
                            int count,
                            int after) {
                    }

                    @Override
                    public void onTextChanged(
                            CharSequence s,
                            int start,
                            int before,
                            int count) {

                        if (updatingEditText) {
                            return;
                        }

                        if (editingObject == null) {
                            return;
                        }

                        editingObject.setText(s.toString());
                        editingObject.setHint(false);

                        addTextView.updateTextObject(editingObject);
                    }

                    @Override
                    public void afterTextChanged(Editable s) {
                    }
                });



        addTextEditText.setFilters(
                new InputFilter[] {

                        new InputFilter() {

                            @Override
                            public CharSequence filter(
                                    CharSequence source,
                                    int start,
                                    int end,
                                    Spanned dest,
                                    int dstart,
                                    int dend) {

                                if (updatingEditText) {
                                    return null;
                                }

                                AddTextObject object = editingObject;

                                if (object == null) {
                                    return null;
                                }

                                // Always allow deletion
                                if (source.length() == 0) {
                                    return null;
                                }

                                String currentText =
                                        dest.toString();

                                String incomingText =
                                        source.subSequence(
                                                start,
                                                end
                                        ).toString();

                                String newText =
                                        currentText.substring(
                                                0,
                                                dstart
                                        )
                                                +
                                                incomingText
                                                +
                                                currentText.substring(
                                                        dend
                                                );

                                if (addTextView.canFitText(
                                        object,
                                        newText
                                )) {

                                    return null;
                                }

                                return "";
                            }
                        }
                });
    }

    private void finishAddTextEditTextBox() {

        addTextEditText.setOnEditorActionListener(
                (v, actionId, event) -> {

                    if (actionId == EditorInfo.IME_ACTION_DONE) {

                        finishTextEditing(editingObject);

                        return true;
                    }

                    return false;
                });
    }

    private void setUpKeyboard() {

        View root = requireActivity()
                .getWindow()
                .getDecorView();

        root.setOnApplyWindowInsetsListener((v, insets) -> {

            boolean currentlyVisible =
                    false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                currentlyVisible = insets.isVisible(WindowInsets.Type.ime());
            }

            // Keyboard changed from visible -> hidden
            if (keyboardVisible
                    && !currentlyVisible
                    && editingObject != null
                    && !finishingTextEditing) {

                AddTextObject object = editingObject;

                finishTextEditing(object);
            }

            keyboardVisible = currentlyVisible;

            return insets;
        });

        // Make sure the listener receives the current state.
        ViewCompat.requestApplyInsets(root);
    }

    private void selectTextObjectForEditing(AddTextObject object) {

        editingObject = object;

        updatingEditText = true;

        try {

            if (object == null) {

                addTextEditText.setText("");

                return;
            }

            String text = object.isHint()
                    ? ""
                    : object.getText();

            originalText = text;

            creatingNewText =  object.isHint() ? true : false;

            addTextEditText.setText(text);

            addTextEditText.setSelection(
                    addTextEditText.length()
            );

        } finally {

            updatingEditText = false;
        }
    }

    private void addNewText() {

        AddTextObject object = addTextView.addNewText();

        // Default font
        object.setFontFamily(addTextFontSelected);

        // Default weight
        object.setFontWeight(selectedWeight);

        // Default formatting
        object.setBold(isBold);
        object.setItalic(isItalic);
        object.setUnderline(isUnderline);
        object.setStrikeThrough(isStrike);

        addTextView.updateTextObject(object);


        addTextEditText.setSelection(addTextEditText.length());

        addTextEditText.setVisibility(View.VISIBLE);

        addTextEditText.requestFocus();

        selectTextObjectForEditing(object);

        updateAddTextObjHelpers(object);

        updatingEditText = false;

        openKeyboard();
    }

    private void openKeyboard() {

        addTextEditText.setVisibility(View.VISIBLE);

        addTextEditText.requestFocus();

        addTextEditText.post(() -> {

            InputMethodManager imm =
                    (InputMethodManager) requireContext()
                            .getSystemService(
                                    Context.INPUT_METHOD_SERVICE
                            );

            if (imm != null) {

                imm.showSoftInput(
                        addTextEditText,
                        InputMethodManager.SHOW_IMPLICIT
                );
            }
        });
    }

    private void closeKeyboard() {

        addTextEditText.clearFocus();

        InputMethodManager imm =
                (InputMethodManager) requireContext()
                        .getSystemService(
                                Context.INPUT_METHOD_SERVICE
                        );

        if (imm != null) {

            imm.hideSoftInputFromWindow(
                    addTextEditText.getWindowToken(),
                    0
            );
        }
    }

    private void finishTextEditing(AddTextObject object) {

        if (object == null || finishingTextEditing) {
            return;
        }

        finishingTextEditing = true;

        try {

            boolean wasCreatingNewText = creatingNewText;



            String text = object.getText();

            if (text == null || text.trim().isEmpty()) {

                if (wasCreatingNewText) {

                    // New empty textbox -> remove it
                    addTextView.removeTextObject(object);

                    Log.d("if block","");

                }

                else {

                    // Existing textbox -> restore original text
                    object.setText(
                            originalText != null
                                    ? originalText
                                    : ""
                    );

                    addTextView.updateTextObject(object);
                }
            }

            editingObject = null;
            creatingNewText = false;
            originalText = null;


            addTextEditText.clearFocus();


            addTextEditText.setVisibility(View.GONE);

            InputMethodManager imm =
                    (InputMethodManager)
                            requireContext()
                                    .getSystemService(
                                            Context.INPUT_METHOD_SERVICE
                                    );

            if (imm != null) {

                imm.hideSoftInputFromWindow(
                        addTextEditText.getWindowToken(),
                        0
                );
            }

        }
        finally {

            finishingTextEditing = false;
        }
    }

    private void showFontPopup(View anchor) {

        View view = LayoutInflater.from(requireContext())
                .inflate(R.layout.popup_font, null);

        RecyclerView recyclerView =
                view.findViewById(R.id.rvFonts);

        recyclerView.setLayoutManager(
                new LinearLayoutManager(requireContext())
        );

        recyclerView.setAdapter(fontAdapter);

        fontPopup = new PopupWindow(
                view,
                550,
                700,
                true
        );

        fontPopup.setElevation(10f);

        fontPopup.setOutsideTouchable(true);

        fontPopup.showAsDropDown(anchor);
    }

    private void initializeFontAdapter() {
        if (fontManager == null) {
            fontManager = new FontManager(requireContext());
        }

        fonts = new ArrayList<>();
        String[] supportedFonts = new String[]{
                "Poppins",
                "Inter",
                "Roboto",
                "Montserrat",
                "Lato",
                "Nunito",
                "Merriweather",
                "Playfair Display",
                "JetBrains Mono",
                "Roboto Mono",
                "Pacifico",
                "Inconsolata",
                "Source Code Pro",
                "Asul",
                "Bitcount Prop Double",
                "Sekuya"
        };

        for (String name : supportedFonts) {
            boolean local = fontManager.isFontAvailableLocally(name, 400);
            Typeface tf = local
                    ? fontManager.getFont(name, 400, false).getTypeface()
                    : Typeface.DEFAULT;
            fonts.add(new FontItem(name, tf, local));
        }

        fontAdapter = new FontAdapter(fonts, null);

        fontAdapter.setOnFontClickListener(item -> {
            if (item.isDownloaded()) {
                applySelectedFont(item.getFontName());
                if (fontPopup != null && fontPopup.isShowing()) {
                    fontPopup.dismiss();
                }
                return;
            }

            if (item.isDownloading()) {
                return;
            }

            item.setDownloading(true);
            fontAdapter.notifyFontUpdated(item.getFontName());

            fontManager.ensureFontDownloaded(item.getFontName(), 400, new FontManager.FontDownloadListener() {
                @Override
                public void onFontLoaded(String family, int weight, Typeface typeface) {
                    if (!isAdded()) return;
                    item.setDownloading(false);
                    item.setDownloaded(true);
                    item.setTypeface(typeface != null ? typeface : Typeface.DEFAULT);
                    fontAdapter.notifyFontUpdated(family);
                    applySelectedFont(family);
                    if (fontPopup != null && fontPopup.isShowing()) {
                        fontPopup.dismiss();
                    }
                }

                @Override
                public void onFontFailed(String family, int weight, String error) {
                    if (!isAdded()) return;
                    item.setDownloading(false);
                    fontAdapter.notifyFontUpdated(family);
                    Toast.makeText(requireContext(),
                            "Could not download " + family + ". Check internet connection.",
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void applySelectedFont(String fontFamilyName) {
        addTextFontSelected = fontFamilyName;
        AddTextObject object = addTextView.getSelectedTextObject();
        if (object != null) {
            addTextView.changeFont(object, addTextFontSelected);
            addTextView.updateTextObject(object);
        }
        fontName.setText(fontFamilyName);
    }

    private void showStylesPopup(View anchor) {

        View view = LayoutInflater.from(requireContext())
                    .inflate(R.layout.popup_styles, null);

        PopupWindow popup = new PopupWindow(
                view,
                550,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true
        );

        popup.setOutsideTouchable(true);
        popup.setElevation(12f);



        MaterialCardView cardLight = view.findViewById(R.id.cardLight);

        MaterialCardView cardRegular = view.findViewById(R.id.cardRegular);

        MaterialCardView cardMedium = view.findViewById(R.id.cardMedium);

        MaterialCardView cardSemiBold = view.findViewById(R.id.cardSemiBold);

        MaterialCardView cardBold = view.findViewById(R.id.cardBold);


        cardLight.setTag(300);
        cardRegular.setTag(400);
        cardMedium.setTag(500);
        cardSemiBold.setTag(600);
        cardBold.setTag(700);


        AddTextObject selectedObject = addTextView.getSelectedTextObject();

        if (selectedObject != null) {

            selectedWeight = selectedObject.getFontWeight();

            isBold = selectedObject.isBold();

            isItalic = selectedObject.isItalic();

            isUnderline = selectedObject.isUnderline();

            isStrike = selectedObject.isStrikeThrough();

        }


        // Select the correct weight card
        updateWeightCardSelection(
                cardLight,
                cardRegular,
                cardMedium,
                cardSemiBold,
                cardBold
        );

        View.OnClickListener weightListener = v -> {

            int newWeight = (int) v.getTag();

            selectedWeight = newWeight;


            AddTextObject object = addTextView.getSelectedTextObject();

            if (object != null) {

                object.setFontWeight(newWeight);

                addTextView.updateTextObject(object);

            }

            // Update popup UI
            updateWeightCardSelection(
                    cardLight,
                    cardRegular,
                    cardMedium,
                    cardSemiBold,
                    cardBold
            );
        };


        cardLight.setOnClickListener(weightListener);
        cardRegular.setOnClickListener(weightListener);
        cardMedium.setOnClickListener(weightListener);
        cardSemiBold.setOnClickListener(weightListener);
        cardBold.setOnClickListener(weightListener);


        // ============================================================
        // FORMATTING CARDS
        // ============================================================

        MaterialCardView cardFmtBold = view.findViewById(R.id.cardFmtBold);

        MaterialCardView cardFmtItalic = view.findViewById(R.id.cardFmtItalic);

        MaterialCardView cardFmtUnderline = view.findViewById(R.id.cardFmtUnderline);

        MaterialCardView cardFmtStrike = view.findViewById(R.id.cardFmtStrike);


        TextView tvFmtBold = view.findViewById(R.id.tvFmtBold);

        TextView tvFmtItalic = view.findViewById(R.id.tvFmtItalic);

        TextView tvFmtUnderline = view.findViewById(R.id.tvFmtUnderline);

        TextView tvFmtStrike = view.findViewById(R.id.tvFmtStrike);


        // Initial selection
        setSelected(
                cardFmtBold,
                tvFmtBold,
                isBold
        );

        setSelected(
                cardFmtItalic,
                tvFmtItalic,
                isItalic
        );

        setSelected(
                cardFmtUnderline,
                tvFmtUnderline,
                isUnderline
        );

        setSelected(
                cardFmtStrike,
                tvFmtStrike,
                isStrike
        );


        cardFmtBold.setOnClickListener(v -> {

            isBold = !isBold;


            // Update default
            // isBold is now the default for new objects.


            // Update selected object
            AddTextObject object = addTextView.getSelectedTextObject();

            if (object != null) {

                object.setBold(isBold);

                addTextView.updateTextObject(object);
            }


            setSelected(
                    cardFmtBold,
                    tvFmtBold,
                    isBold
            );

            updateStylePreview();
        });

        cardFmtItalic.setOnClickListener(v -> {

            isItalic = !isItalic;


            AddTextObject object = addTextView.getSelectedTextObject();

            if (object != null) {

                object.setItalic(isItalic);

                addTextView.updateTextObject(object);
            }


            setSelected(
                    cardFmtItalic,
                    tvFmtItalic,
                    isItalic
            );

            updateStylePreview();

        });

        cardFmtUnderline.setOnClickListener(v -> {

            isUnderline = !isUnderline;


            AddTextObject object =
                    addTextView.getSelectedTextObject();

            if (object != null) {

                object.setUnderline(isUnderline);

                addTextView.updateTextObject(object);
            }


            setSelected(
                    cardFmtUnderline,
                    tvFmtUnderline,
                    isUnderline
            );

            updateStylePreview();
        });

        cardFmtStrike.setOnClickListener(v -> {

            isStrike = !isStrike;


            AddTextObject object =
                    addTextView.getSelectedTextObject();

            if (object != null) {

                object.setStrikeThrough(isStrike);

                addTextView.updateTextObject(object);
            }


            setSelected(
                    cardFmtStrike,
                    tvFmtStrike,
                    isStrike
            );

            updateStylePreview();
        });


        // Initial preview
        updateStylePreview();


        popup.showAsDropDown(anchor);
    }

    private void setSelected(MaterialCardView card, TextView tv, boolean selected) {

        if (selected) {

            card.setCardBackgroundColor(
                    ContextCompat.getColor(
                            requireContext(),
                            R.color.color_primary
                    )
            );

            card.setStrokeColor(
                    ContextCompat.getColor(
                            requireContext(),
                            R.color.color_primary
                    )
            );

            tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_on_primary));

        } else {

            card.setCardBackgroundColor(
                    ContextCompat.getColor(
                            requireContext(),
                            R.color.color_surface
                    )
            );

            card.setStrokeColor(
                    ContextCompat.getColor(
                            requireContext(),
                            R.color.color_border
                    )
            );

            tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_text_primary));
        }
    }

    private void updateWeightCardSelection(
            MaterialCardView cardLight,
            MaterialCardView cardRegular,
            MaterialCardView cardMedium,
            MaterialCardView cardSemiBold,
            MaterialCardView cardBold
    ) {

        // Remove selection from all cards

        setSelected(
                cardLight,
                (TextView) cardLight.getChildAt(0),
                false
        );

        setSelected(
                cardRegular,
                (TextView) cardRegular.getChildAt(0),
                false
        );

        setSelected(
                cardMedium,
                (TextView) cardMedium.getChildAt(0),
                false
        );

        setSelected(
                cardSemiBold,
                (TextView) cardSemiBold.getChildAt(0),
                false
        );

        setSelected(
                cardBold,
                (TextView) cardBold.getChildAt(0),
                false
        );


        MaterialCardView selectedCard;


        switch (selectedWeight) {

            case 300:
                selectedCard = cardLight;
                break;

            case 500:
                selectedCard = cardMedium;
                break;

            case 600:
                selectedCard = cardSemiBold;
                break;

            case 700:
                selectedCard = cardBold;
                break;

            case 400:
            default:
                selectedWeight = 400;
                selectedCard = cardRegular;
                break;
        }


        TextView selectedText =
                (TextView) selectedCard.getChildAt(0);


        setSelected(
                selectedCard,
                selectedText,
                true
        );
    }

    private void updateStylePreview() {

        int typefaceStyle = Typeface.NORMAL;


        if (isBold && isItalic) {

            typefaceStyle = Typeface.BOLD_ITALIC;

            stylePreview.setText("BI");
        }


        else if (isBold) {

            typefaceStyle = Typeface.BOLD;

            stylePreview.setText("B");
        }


        else if (isItalic) {

            typefaceStyle = Typeface.ITALIC;

            stylePreview.setText("I");
        }

        else {

            stylePreview.setText("D");

        }


        stylePreview.setTypeface(
                stylePreview.getTypeface(),
                typefaceStyle
        );




        int flags = stylePreview.getPaintFlags();

        flags &= ~Paint.UNDERLINE_TEXT_FLAG;
        flags &= ~Paint.STRIKE_THRU_TEXT_FLAG;


        if (isUnderline) {

            flags |= Paint.UNDERLINE_TEXT_FLAG;

        }

        if (isStrike) {

            flags |= Paint.STRIKE_THRU_TEXT_FLAG;

        }


        stylePreview.setPaintFlags(flags);


        // Same style for title

        styleTitle.setTypeface(
                styleTitle.getTypeface(),
                typefaceStyle
        );

        styleTitle.setPaintFlags(flags);

        if (isBold) {

            styleTitle.setText("Bold");

        }

        else if (isItalic) {

            styleTitle.setText("Italic");

        }

        else if (isUnderline) {

            styleTitle.setText("Underline");

        }

        else if (isStrike) {

            styleTitle.setText("Strikethrough");

        }

        else {

            styleTitle.setText("Default");
        }


    }

    private  void  updateAddTextObjHelpers(AddTextObject object){

        if(object == null) return;

        addTextOpacitySlider.setValue(object.getOpacity());
        addTextSizeSlider.setValue( (int)  object.getTextSize());
        colorSelector.setCardBackgroundColor(object.getTextColor());

        String fontFamily = object.getFontFamily() != null ?
                object.getFontFamily() :
                addTextFontSelected;

        fontAdapter.setFontItem(fontFamily);
        fontName.setText(fontFamily);

        selectedWeight = Objects.requireNonNullElse(
                object.getFontWeight(),
                400
        );

        addTextFontSelected = fontFamily;

        isBold = object.isBold();
        isItalic = object.isItalic();
        isUnderline = object.isUnderline();
        isStrike = object.isStrikeThrough();



        updateStylePreview();




    }

    private Typeface loadFont(String path) {
        try {
            return Typeface.createFromAsset(
                    requireContext().getAssets(),
                    "fonts/" + path
            );
        } catch (Exception e) {
            return Typeface.DEFAULT;
        }
    }


    private void closeEraserOverlay() {
        popOverlayIfTop(eraserOverlay);
        eraserOverlay.setVisibility(View.GONE);
        if (eraserView != null) {
            eraserView.releaseResources();
        }
    }

    private void eraserLayout() {

        if (activeOverlay == null) {
            activeOverlay = new Stack<>();
        }
        if (activeOverlay.isEmpty() || activeOverlay.peek() != eraserOverlay) {
            activeOverlay.push(eraserOverlay);
        }

        eraserOverlay.setVisibility(View.VISIBLE);

        PageItem item = currentPageitem;
        if (item != null) {
            final long targetEraserItemId = item.getId();
            getBitmapForExtractPage(item)
                    .thenAccept(bitmap -> handler.post(() -> {
                        if (!isUiAlive()
                                || eraserOverlay.getVisibility() != View.VISIBLE
                                || currentPageitem == null
                                || currentPageitem.getId() != targetEraserItemId
                                || bitmap == null
                                || bitmap.isRecycled()) {
                            return;
                        }
                        eraserView.setPageBitmap(bitmap);
                    }))
                    .exceptionally(e -> {
                        handler.post(() -> {
                            if (!isUiAlive()) return;
                            Toast.makeText(requireContext(), "Unable to load page for eraser", Toast.LENGTH_SHORT).show();
                        });
                        return null;
                    });
        }

        if (backArrowEraser != null) {
            backArrowEraser.setOnClickListener(v -> closeEraserOverlay());
        }

        if (eraserUndoBtn != null) {
            eraserUndoBtn.setOnClickListener(v -> eraserView.undo());
        }

        if (eraserRedoBtn != null) {
            eraserRedoBtn.setOnClickListener(v -> eraserView.redo());
        }

        resetEraser.setOnClickListener(v -> eraserView.resetEraser());

        eraserSizeSlider.clearOnChangeListeners();
        eraserSizeSlider.addOnChangeListener((slider, value, fromUser) -> {
            int intVal = (int) value;
            DecimalFormat df = new DecimalFormat("0.##");
            eraseSizetv.setText(df.format(intVal));
            eraserView.setEraserSize(intVal);
        });

        updateEraserColorSelection(Color.WHITE);

        eraserColorPreview.setOnClickListener(v -> {
            colorPicker.setVisibility(View.VISIBLE);
            colorPicker.bringToFront();

            int currentColor = eraserView != null ? eraserView.getEraserColor() : Color.WHITE;
            colorPicker.post(() -> colorPicker.setColor(currentColor));

            pushOverlay(colorPicker);
        });

        applyEraserbtn.setOnClickListener(v -> {
            if (eraserView.hasEdits()) {
                EraseOperation eraseOp = eraserView.createEraseOperation();
                if (eraseOp != null) {
                    addOperation(eraseOp);
                }
            }
            closeEraserOverlay();
        });

        cancelEraserBtn.setOnClickListener(v -> closeEraserOverlay());

    }

    private void updateEraserColorSelection(int color) {
        if (eraserView != null) {
            eraserView.setEraserColor(color);
        }
        if (eraserColorPreview != null) {
            eraserColorPreview.setBackgroundColor(color);
        }
        if (eraserOverlay != null) {
            TextView tvColorName = eraserOverlay.findViewById(R.id.tvEraserColorName);
            if (tvColorName != null) {
                tvColorName.setText(describeColorName(color));
            }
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

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void bindHoldRepeat(View button, Runnable action) {
        final android.os.Handler repeatHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable repeatRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isUiAlive() || !button.isAttachedToWindow()) {
                    return;
                }
                action.run();
                repeatHandler.postDelayed(this, 45L);
            }
        };
        button.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    repeatHandler.removeCallbacks(repeatRunnable);
                    action.run();
                    repeatHandler.postDelayed(repeatRunnable, 220L);
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    repeatHandler.removeCallbacks(repeatRunnable);
                    return true;
                default:
                    return false;
            }
        });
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

        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_signature_pad, null, false);

        SignaturePadView signaturePad = dialogView.findViewById(R.id.signature_pad_view);
        MaterialButton undoStrokeBtn = dialogView.findViewById(R.id.btn_signature_undo);
        MaterialButton clearBtn = dialogView.findViewById(R.id.btn_signature_clear);
        MaterialCardView inkBlack = dialogView.findViewById(R.id.btn_ink_black);
        MaterialCardView inkBlue = dialogView.findViewById(R.id.btn_ink_blue);
        MaterialCardView inkRed = dialogView.findViewById(R.id.btn_ink_red);
        MaterialButton cancelBtn = dialogView.findViewById(R.id.btn_signature_cancel);
        MaterialButton applyBtn = dialogView.findViewById(R.id.btn_signature_apply);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setView(dialogView)
                .setCancelable(true)
                .create();
        activeSignatureDialog = dialog;

        undoStrokeBtn.setOnClickListener(v -> signaturePad.undoLastStroke());
        clearBtn.setOnClickListener(v -> signaturePad.clear());

        inkBlack.setOnClickListener(v -> {
            signaturePad.setInkColor(Color.BLACK);
            updateInkSelection(inkBlack, inkBlue, inkRed, inkBlack);
        });
        inkBlue.setOnClickListener(v -> {
            signaturePad.setInkColor(Color.parseColor("#1554B7"));
            updateInkSelection(inkBlack, inkBlue, inkRed, inkBlue);
        });
        inkRed.setOnClickListener(v -> {
            signaturePad.setInkColor(Color.parseColor("#D32F2F"));
            updateInkSelection(inkBlack, inkBlue, inkRed, inkRed);
        });

        cancelBtn.setOnClickListener(v -> {
            if (activeSignatureHandle != null) {
                activeSignatureHandle.cancel();
            }
            dialog.cancel();
        });

        dialog.setOnCancelListener(d -> {
            if (activeSignatureHandle != null) {
                activeSignatureHandle.cancel();
            }
        });

        applyBtn.setOnClickListener(v -> {
            if (!isUiAlive() || activeSignatureDialog != dialog || !dialog.isShowing()) {
                return;
            }
            if (!signaturePad.hasSignature()) {
                Toast.makeText(requireContext(), "Please draw a signature first", Toast.LENGTH_SHORT).show();
                return;
            }
            if (isFragmentDestroyed || executorService.isShutdown()) {
                return;
            }

            SignaturePadView.VectorSignature vectorSig = signaturePad.exportVectorSignature();
            if (vectorSig == null) {
                Toast.makeText(requireContext(), "Unable to export signature", Toast.LENGTH_SHORT).show();
                return;
            }

            dialog.dismiss();
            openAddImageOverlay(null, vectorSig);
        });

        dialog.setOnDismissListener(d -> {
            if (activeSignatureHandle != null) {
                // No-op if already HANDED_OFF; cleans up if still ACTIVE/PUBLISHED
                activeSignatureHandle.cancel();
                activeSignatureHandle = null;
            }
            if (activeSignatureDialog == dialog) {
                activeSignatureDialog = null;
            }
        });
        dialog.show();
    }

    private void updateInkSelection(
            MaterialCardView blackCard,
            MaterialCardView blueCard,
            MaterialCardView redCard,
            MaterialCardView selectedCard) {
        int activeStroke = ContextCompat.getColor(requireContext(), R.color.color_primary);
        int inactiveStroke = ContextCompat.getColor(requireContext(), R.color.color_border);
        int activeWidth = Math.round(3 * getResources().getDisplayMetrics().density);
        int inactiveWidth = Math.round(1 * getResources().getDisplayMetrics().density);

        MaterialCardView[] cards = new MaterialCardView[]{blackCard, blueCard, redCard};
        for (MaterialCardView card : cards) {
            boolean isSelected = card == selectedCard;
            card.setStrokeColor(isSelected ? activeStroke : inactiveStroke);
            card.setStrokeWidth(isSelected ? activeWidth : inactiveWidth);
        }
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
        if (cropImageView != null) {
            cropImageView.releaseResources();
        }
        if (addImageView != null) {
            addImageView.releaseResources();
        }
        if (addTextView != null) {
            addTextView.releaseResources();
        }
        if (eraserView != null) {
            eraserView.releaseResources();
        }
        if (colorPicker != null) {
            colorPicker.releaseResources();
        }
        handler.removeCallbacksAndMessages(null);
        if (getActivity() != null && getActivity().getWindow() != null) {
            getActivity().getWindow().getDecorView().setOnApplyWindowInsetsListener(null);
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