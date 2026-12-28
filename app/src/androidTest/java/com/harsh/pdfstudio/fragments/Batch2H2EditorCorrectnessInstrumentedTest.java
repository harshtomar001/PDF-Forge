package com.harsh.pdfstudio.fragments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.View;

import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.AddImageObject;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.model.SharingPages_VM_edt_pdf;
import com.harsh.pdfstudio.model.Store_pdf_VM_edt_pdf_inp_frag;
import com.harsh.pdfstudio.operations.AddImageOperation;
import com.harsh.pdfstudio.operations.PageOperation;
import com.harsh.pdfstudio.operations.RotateOperation;
import com.harsh.pdfstudio.ui.EditPDF;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Stack;

@RunWith(AndroidJUnit4.class)
public class Batch2H2EditorCorrectnessInstrumentedTest {

    private Context context;
    private File testDir;
    private File samplePdfFile;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch2h2_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());

        samplePdfFile = new File(testDir, "sample_3pages.pdf");
        createSamplePdf(samplePdfFile, 3);
    }

    @After
    public void tearDown() {
        deleteRecursive(testDir);
    }

    @Test
    public void addImageOperation_defensiveSnapshot_survivesCallerListClearAndRectMutation() {
        RectF callerBounds = new RectF(0.1f, 0.2f, 0.5f, 0.6f);
        Uri imgUri = Uri.parse("file:///tmp/test_img.png");
        List<AddImageObject> callerList = new ArrayList<>();
        callerList.add(new AddImageObject(0, imgUri, callerBounds, 45f, true, false));

        AddImageOperation op = new AddImageOperation(context, callerList);

        // Mutate both the caller's RectF and the caller's list after construction
        callerBounds.set(0.9f, 0.9f, 1.0f, 1.0f);
        callerList.clear();

        List<AddImageObject> snapshot = op.getAddImageObjectList();
        assertEquals(1, snapshot.size());
        AddImageObject saved = snapshot.get(0);
        assertEquals(imgUri, saved.getImageUri());
        assertEquals(0.1f, saved.getBounds().left, 0.001f);
        assertEquals(0.2f, saved.getBounds().top, 0.001f);
        assertEquals(0.5f, saved.getBounds().right, 0.001f);
        assertEquals(0.6f, saved.getBounds().bottom, 0.001f);
        assertEquals(45f, saved.getRotation(), 0.001f);
        assertTrue(saved.isFlipHorizontal());
        assertFalse(saved.isFlipVertical());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void editPage_undoThenNewEdit_clearsRedoStack_andCancelledEditPreservesRedo() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            scenario.onActivity(activity -> {
                Store_pdf_VM_edt_pdf_inp_frag storeVm = new ViewModelProvider(activity)
                        .get(Store_pdf_VM_edt_pdf_inp_frag.class);
                storeVm.pdfRenderer = renderer;

                SharingPages_VM_edt_pdf sharingVm = new ViewModelProvider(activity)
                        .get(SharingPages_VM_edt_pdf.class);
                sharingVm.clearSelectedPageItems();
                sharingVm.addSelectedPageItem(new PageItem(0));

                Edit_Pdf_Edit_Page editFrag = new Edit_Pdf_Edit_Page(renderer);
                activity.getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.Fragment_container, editFrag)
                        .commitNow();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {
                try {
                    Edit_Pdf_Edit_Page editFrag = (Edit_Pdf_Edit_Page) activity.getSupportFragmentManager()
                            .findFragmentById(R.id.Fragment_container);
                    assertNotNull(editFrag);

                    Field undoField = Edit_Pdf_Edit_Page.class.getDeclaredField("undoStack");
                    undoField.setAccessible(true);
                    Stack<PageOperation> undoStack = (Stack<PageOperation>) undoField.get(editFrag);

                    Field redoField = Edit_Pdf_Edit_Page.class.getDeclaredField("redoStack");
                    redoField.setAccessible(true);
                    Stack<PageOperation> redoStack = (Stack<PageOperation>) redoField.get(editFrag);

                    Method addOpMethod = Edit_Pdf_Edit_Page.class.getDeclaredMethod("addOperation", PageOperation.class);
                    addOpMethod.setAccessible(true);

                    PageOperation opA = new RotateOperation(90);
                    PageOperation opB = new RotateOperation(90);
                    PageOperation opC = new RotateOperation(-90);

                    addOpMethod.invoke(editFrag, opA);
                    addOpMethod.invoke(editFrag, opB);
                    assertEquals(2, undoStack.size());
                    assertTrue(redoStack.isEmpty());

                    // Undo B, then cancel Eraser -> redoStack must still contain B
                    editFrag.undo.performClick();
                    assertEquals(1, undoStack.size());
                    assertEquals(1, redoStack.size());

                    editFrag.eraser.performClick();
                    editFrag.cancelEraserBtn.performClick();
                    assertEquals(1, redoStack.size());

                    // Apply new operation C -> redoStack must be cleared; Redo cannot reapply B
                    addOpMethod.invoke(editFrag, opC);
                    assertTrue(redoStack.isEmpty());
                    assertEquals(2, undoStack.size());
                    assertEquals(opC, undoStack.peek());

                    editFrag.redo.performClick();
                    assertEquals(2, undoStack.size());
                    assertEquals(opC, undoStack.peek());

                    // Multiple undo -> multiple redo
                    editFrag.undo.performClick();
                    editFrag.undo.performClick();
                    assertTrue(undoStack.isEmpty());
                    assertEquals(2, redoStack.size());

                    editFrag.redo.performClick();
                    editFrag.redo.performClick();
                    assertEquals(2, undoStack.size());
                    assertTrue(redoStack.isEmpty());
                    assertEquals(opC, undoStack.peek());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }

    @Test
    public void inpFrag_addImagesToPageList_supportsSingleUndoAndRedo_andIgnoresEmpty() throws Exception {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            scenario.onActivity(activity -> {
                try {
                    Edit_pdf_Inp_frag inp = (Edit_pdf_Inp_frag) activity.getSupportFragmentManager()
                            .findFragmentById(R.id.Fragment_container);
                    assertNotNull(inp);

                    FileItem fileItem = new FileItem("sample_3pages.pdf", Uri.fromFile(samplePdfFile), samplePdfFile.length(), 3);
                    inp.pdfList[0] = fileItem;
                    Method loadData = Edit_pdf_Inp_frag.class.getDeclaredMethod("loadData");
                    loadData.setAccessible(true);
                    loadData.invoke(inp);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });

            long deadline = System.currentTimeMillis() + 5000L;
            final int[] loadedSize = new int[1];
            while (System.currentTimeMillis() < deadline) {
                scenario.onActivity(activity -> {
                    Edit_pdf_Inp_frag inp = (Edit_pdf_Inp_frag) activity.getSupportFragmentManager()
                            .findFragmentById(R.id.Fragment_container);
                    loadedSize[0] = inp != null && inp.pdfPages != null ? inp.pdfPages.size() : 0;
                });
                if (loadedSize[0] == 3) break;
                Thread.sleep(50);
            }

            scenario.onActivity(activity -> {
                try {
                    Edit_pdf_Inp_frag inp = (Edit_pdf_Inp_frag) activity.getSupportFragmentManager()
                            .findFragmentById(R.id.Fragment_container);
                    assertNotNull(inp);
                    assertEquals(3, inp.pdfPages.size());

                    Uri img1 = Uri.parse("file:///tmp/img_1.png");
                    Uri img2 = Uri.parse("file:///tmp/img_2.png");

                    // Empty list must not record undo history
                    inp.addImagesToPageList(Collections.emptyList());
                    assertEquals(3, inp.pdfPages.size());

                    // Add 2 images in one logical action
                    inp.addImagesToPageList(Arrays.asList(img1, img2));
                    assertEquals(5, inp.pdfPages.size());
                    assertEquals(img1, inp.pdfPages.get(3).getImageUri());
                    assertEquals(img2, inp.pdfPages.get(4).getImageUri());

                    // Single undo reverses both added images, preserving original 3 PDF pages
                    inp.requireView().findViewById(R.id.undo_btn).performClick();
                    assertEquals(3, inp.pdfPages.size());
                    assertEquals(0, inp.pdfPages.get(0).getPdfPageIndex());
                    assertEquals(1, inp.pdfPages.get(1).getPdfPageIndex());
                    assertEquals(2, inp.pdfPages.get(2).getPdfPageIndex());

                    // Redo restores both images in original order
                    inp.requireView().findViewById(R.id.redo_btn).performClick();
                    assertEquals(5, inp.pdfPages.size());
                    assertEquals(img1, inp.pdfPages.get(3).getImageUri());
                    assertEquals(img2, inp.pdfPages.get(4).getImageUri());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void editPage_exportLayoutBackArrow_removesFromActiveOverlayWithoutDuplicates() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            scenario.onActivity(activity -> {
                Store_pdf_VM_edt_pdf_inp_frag storeVm = new ViewModelProvider(activity)
                        .get(Store_pdf_VM_edt_pdf_inp_frag.class);
                storeVm.pdfRenderer = renderer;

                SharingPages_VM_edt_pdf sharingVm = new ViewModelProvider(activity)
                        .get(SharingPages_VM_edt_pdf.class);
                sharingVm.clearSelectedPageItems();
                sharingVm.addSelectedPageItem(new PageItem(0));

                Edit_Pdf_Edit_Page editFrag = new Edit_Pdf_Edit_Page(renderer);
                activity.getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.Fragment_container, editFrag)
                        .commitNow();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {
                try {
                    Edit_Pdf_Edit_Page editFrag = (Edit_Pdf_Edit_Page) activity.getSupportFragmentManager()
                            .findFragmentById(R.id.Fragment_container);
                    assertNotNull(editFrag);

                    Field overlayField = Edit_Pdf_Edit_Page.class.getDeclaredField("activeOverlay");
                    overlayField.setAccessible(true);
                    Stack<View> activeOverlay = (Stack<View>) overlayField.get(editFrag);

                    Method exportLayoutMethod = Edit_Pdf_Edit_Page.class.getDeclaredMethod("exportLayout");
                    exportLayoutMethod.setAccessible(true);

                    // Repeat open/close cycles via back arrow
                    for (int i = 0; i < 3; i++) {
                        exportLayoutMethod.invoke(editFrag);
                        assertEquals(View.VISIBLE, editFrag.exportLayout.getVisibility());
                        assertEquals(1, activeOverlay.size());
                        assertEquals(editFrag.exportLayout, activeOverlay.peek());

                        editFrag.back_arrow_export_page.performClick();
                        assertEquals(View.GONE, editFrag.exportLayout.getVisibility());
                        assertTrue(activeOverlay.isEmpty());
                    }

                    // Open once more and verify system Back dismisses it cleanly
                    exportLayoutMethod.invoke(editFrag);
                    assertEquals(1, activeOverlay.size());
                    activity.getOnBackPressedDispatcher().onBackPressed();
                    assertEquals(View.GONE, editFrag.exportLayout.getVisibility());
                    assertTrue(activeOverlay.isEmpty());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }

    private void createSamplePdf(File file, int pageCount) throws IOException {
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setTextSize(24f);
        for (int i = 0; i < pageCount; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(200, 400, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            paint.setColor(Color.BLACK);
            canvas.drawText("Page " + (i + 1), 20f, 50f, paint);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
    }

    private void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursive(child);
            }
        }
        file.delete();
    }
}
