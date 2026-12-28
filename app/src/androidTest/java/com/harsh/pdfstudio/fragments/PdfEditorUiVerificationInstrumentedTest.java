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
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.View;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.fragment.app.Fragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.PageOperation;
import com.harsh.pdfstudio.ui.EditPDF;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@RunWith(AndroidJUnit4.class)
public class PdfEditorUiVerificationInstrumentedTest {

    private Context context;
    private File testDir;
    private File samplePdfFile;
    private File sampleImageFile;
    private File exportsDir;
    private File previewDir;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch2d_ui_qa_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());

        samplePdfFile = new File(testDir, "ui_sample_3pages.pdf");
        createSamplePdf(samplePdfFile, 3);

        sampleImageFile = new File(testDir, "ui_added_image.png");
        createSampleImage(sampleImageFile, 300, 150);

        exportsDir = new File(context.getCacheDir(), "editor_exports");
        previewDir = new File(context.getCacheDir(), "editor_preview");
        deleteRecursive(exportsDir);
        deleteRecursive(previewDir);
    }

    @After
    public void tearDown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        );
        deleteRecursive(testDir);
        deleteRecursive(exportsDir);
        deleteRecursive(previewDir);
    }

    @Test
    public void singlePageEditor_cropApplySaveAndExport_preservesCroppedRegionAndPreview() throws Exception {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            loadSamplePdfIntoFragment(scenario);

            final long[] page0Id = new long[1];
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                PageItem page0 = inp.pdfPages.get(0);
                page0Id[0] = page0.getId();
                inp.sharingData_viewModel.clearSelectedPageItems();
                inp.sharingData_viewModel.addSelectedPageItem(page0);
                invokePrivate(inp, "openEditPageFragment", new Class<?>[]{String.class}, (Object) null);
            });
            waitForFragment(scenario, Edit_Pdf_Edit_Page.class);

            // Open Crop overlay and wait for preview bitmap inside CropImageView
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                editFrag.crop.performClick();
                assertEquals(View.VISIBLE, editFrag.cropLayout.getVisibility());
            });
            for (int i = 0; i < 40; i++) {
                final boolean[] ready = new boolean[1];
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                    ready[0] = editFrag.cropImageView.getSourceBitmapWidth() > 0;
                });
                if (ready[0]) break;
                Thread.sleep(150);
            }

            // Apply a non-default wide landscape crop on portrait page 0 (e.g. 1280x1750 -> top third)
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                int srcW = editFrag.cropImageView.getSourceBitmapWidth();
                int srcH = editFrag.cropImageView.getSourceBitmapHeight();
                assertTrue(srcW > 0 && srcH > 0);
                android.graphics.Rect cropRect = new android.graphics.Rect(0, 0, srcW, Math.max(20, srcH / 4));
                com.harsh.pdfstudio.operations.CropOperation cropOp =
                        new com.harsh.pdfstudio.operations.CropOperation(cropRect, srcW, srcH);
                invokePrivate(editFrag, "addOperation",
                        new Class<?>[]{com.harsh.pdfstudio.operations.PageOperation.class}, cropOp);
                invokePrivate(editFrag, "popOverlayIfTop", new Class<?>[]{View.class}, editFrag.cropLayout);
                editFrag.cropLayout.setVisibility(View.GONE);
                editFrag.saveChanges.performClick();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            // Return to multi-page editor and export via Save Changes
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                assertFalse(editFrag.hasUnsavedChanges);
                assertEquals(1, editFrag.sharingDateBtwFrag.getModifiedPageOperationsMap().get(page0Id[0]).size());
                activity.getOnBackPressedDispatcher().onBackPressed();
            });
            waitForFragment(scenario, Edit_pdf_Inp_frag.class);

            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                inp.saveChangesBtn.performClick();
            });
            File exported = waitForSinglePdfInDir(exportsDir);
            assertPdfHeader(exported);
            try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(exported, ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfRenderer renderer = new PdfRenderer(pfd)) {
                assertEquals(3, renderer.getPageCount());
                // Page 0 was portrait (200x400), cropped to top quarter -> landscape
                try (PdfRenderer.Page p0 = renderer.openPage(0)) {
                    assertTrue("Expected cropped page 0 to be landscape", p0.getWidth() > p0.getHeight());
                }
            }

            // Also generate Preview and verify valid cropped PDF
            Thread.sleep(800);
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                inp.showPreviewBtn.performClick();
            });
            File previewed = waitForSinglePdfInDir(previewDir);
            assertPdfHeader(previewed);
            assertEquals(3, countPdfPages(previewed));
        }
    }

    @Test
    public void singlePageEditor_eraserCancelAndWatermark_workWithoutCrashAndSave() throws Exception {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            loadSamplePdfIntoFragment(scenario);

            final long[] page0Id = new long[1];
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                PageItem page0 = inp.pdfPages.get(0);
                page0Id[0] = page0.getId();
                inp.sharingData_viewModel.clearSelectedPageItems();
                inp.sharingData_viewModel.addSelectedPageItem(page0);
                invokePrivate(inp, "openEditPageFragment", new Class<?>[]{String.class}, (Object) null);
            });
            waitForFragment(scenario, Edit_Pdf_Edit_Page.class);

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                // 1. Open eraser and tap cancelEraserBtn -> verifies Defect #1 fix
                editFrag.eraser.performClick();
                assertEquals(View.VISIBLE, editFrag.eraserOverlay.getVisibility());
                editFrag.cancelEraserBtn.performClick();
                assertEquals(View.GONE, editFrag.eraserOverlay.getVisibility());

                // 2. Apply watermark -> Save -> verify operation committed
                editFrag.addWatermark.performClick();
                assertEquals(View.VISIBLE, editFrag.watermarkOverlay.getVisibility());
                editFrag.edtText.setText("CONFIDENTIAL");
                editFrag.btnApplyWatermark.performClick();
                assertTrue(editFrag.hasUnsavedChanges);
                editFrag.saveChanges.performClick();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                assertFalse(editFrag.hasUnsavedChanges);
                assertEquals(1, editFrag.sharingDateBtwFrag.getModifiedPageOperationsMap().get(page0Id[0]).size());
            });
        }
    }

    @Test
    public void singlePageEditor_cropController_backAndApply_preserveStackAndOperation() throws Exception {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            loadSamplePdfIntoFragment(scenario);

            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                PageItem page0 = inp.pdfPages.get(0);
                inp.sharingData_viewModel.clearSelectedPageItems();
                inp.sharingData_viewModel.addSelectedPageItem(page0);
                invokePrivate(inp, "openEditPageFragment", new Class<?>[]{String.class}, (Object) null);
            });
            waitForFragment(scenario, Edit_Pdf_Edit_Page.class);

            // 1. Open Crop overlay -> verify activeOverlay -> dismiss via backBtnCropLayout
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                editFrag.crop.performClick();
                assertEquals(View.VISIBLE, editFrag.cropLayout.getVisibility());
                assertEquals(editFrag.cropLayout, editFrag.activeOverlay.peek());
                editFrag.requireView().findViewById(R.id.backBtnCropLayout).performClick();
                assertEquals(View.GONE, editFrag.cropLayout.getVisibility());
                assertTrue(editFrag.activeOverlay.isEmpty());
            });

            // 2. Reopen Crop overlay -> wait for bitmap -> apply via applyBtnCropLayout
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                editFrag.crop.performClick();
                assertEquals(View.VISIBLE, editFrag.cropLayout.getVisibility());
            });
            for (int i = 0; i < 40; i++) {
                final boolean[] ready = new boolean[1];
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                    ready[0] = editFrag.cropImageView.getSourceBitmapWidth() > 0;
                });
                if (ready[0]) break;
                Thread.sleep(150);
            }
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                assertTrue(editFrag.cropImageView.getSourceBitmapWidth() > 0);
                editFrag.requireView().findViewById(R.id.applyBtnCropLayout).performClick();
                assertEquals(View.GONE, editFrag.cropLayout.getVisibility());
                assertTrue(editFrag.activeOverlay.isEmpty());
                assertTrue(editFrag.hasUnsavedChanges);
                assertEquals(1, editFrag.undoStack.size());
                assertTrue(editFrag.undoStack.peek() instanceof com.harsh.pdfstudio.operations.CropOperation);
            });
        }
    }

    @Test
    public void singlePageEditor_eraserController_backAndSliderAndColorUpdate_preserveStack() throws Exception {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            loadSamplePdfIntoFragment(scenario);

            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                PageItem page0 = inp.pdfPages.get(0);
                inp.sharingData_viewModel.clearSelectedPageItems();
                inp.sharingData_viewModel.addSelectedPageItem(page0);
                invokePrivate(inp, "openEditPageFragment", new Class<?>[]{String.class}, (Object) null);
            });
            waitForFragment(scenario, Edit_Pdf_Edit_Page.class);

            // 1. Open Eraser overlay -> verify activeOverlay -> wait for bitmap
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                editFrag.eraser.performClick();
                assertEquals(View.VISIBLE, editFrag.eraserOverlay.getVisibility());
                assertEquals(editFrag.eraserOverlay, editFrag.activeOverlay.peek());
            });
            for (int i = 0; i < 40; i++) {
                final boolean[] ready = new boolean[1];
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                    com.harsh.pdfstudio.custom_view.EraserView ev =
                            editFrag.requireView().findViewById(R.id.eraserView);
                    ready[0] = ev != null && ev.getWorkingBitmap() != null;
                });
                if (ready[0]) break;
                Thread.sleep(150);
            }

            // 2. Adjust slider -> open color picker -> apply color -> dismiss eraser via back arrow
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                com.google.android.material.slider.Slider slider =
                        editFrag.requireView().findViewById(R.id.eraserSizeSlider);
                android.widget.TextView sizeTv =
                        editFrag.requireView().findViewById(R.id.tvEraserSizeValue);
                slider.setValue(30f);
                assertEquals("30", sizeTv.getText().toString());

                editFrag.requireView().findViewById(R.id.eraserColorPreview).performClick();
                assertEquals(View.VISIBLE, editFrag.colorPicker.getVisibility());
                assertEquals(editFrag.colorPicker, editFrag.activeOverlay.peek());
                editFrag.applyTextColor.performClick();
                assertEquals(View.GONE, editFrag.colorPicker.getVisibility());
                assertEquals(editFrag.eraserOverlay, editFrag.activeOverlay.peek());

                editFrag.requireView().findViewById(R.id.back_arrow_eraser).performClick();
                assertEquals(View.GONE, editFrag.eraserOverlay.getVisibility());
                assertTrue(editFrag.activeOverlay.isEmpty());
                assertFalse(editFrag.hasUnsavedChanges);
            });
        }
    }

    @Test
    public void singlePageEditor_rotateSaveRepeatedSaveAndDiscard_retainsStateAndSavesValidPdf() throws Exception {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            loadSamplePdfIntoFragment(scenario);

            // Select page 0 and open single-page editor
            final long[] page0Id = new long[1];
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                PageItem page0 = inp.pdfPages.get(0);
                page0Id[0] = page0.getId();
                inp.sharingData_viewModel.clearSelectedPageItems();
                inp.sharingData_viewModel.addSelectedPageItem(page0);
                invokePrivate(inp, "openEditPageFragment", new Class<?>[]{String.class}, (Object) null);
            });
            waitForFragment(scenario, Edit_Pdf_Edit_Page.class);

            // Rotate right once -> unsaved changes + Save button visible + 1 op
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                editFrag.rotateRight.performClick();
                assertTrue(editFrag.hasUnsavedChanges);
                assertEquals(View.VISIBLE, editFrag.saveChanges.getVisibility());
                List<PageOperation> ops = editFrag.modifiedPagesMap.get(page0Id[0]);
                assertNotNull(ops);
                assertEquals(1, ops.size());

                // Tap Save
                editFrag.saveChanges.performClick();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            // Verify committed and repeated Save does not duplicate operations
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                assertFalse(editFrag.hasUnsavedChanges);
                assertEquals(View.GONE, editFrag.saveChanges.getVisibility());
                assertEquals(1, editFrag.sharingDateBtwFrag.getModifiedPageOperationsMap().get(page0Id[0]).size());

                // Repeated Save
                editFrag.saveChanges.performClick();
                assertEquals(1, editFrag.sharingDateBtwFrag.getModifiedPageOperationsMap().get(page0Id[0]).size());

                // Rotate a 2nd time, then trigger Back -> save/discard dialog -> Discard
                editFrag.rotateRight.performClick();
                assertTrue(editFrag.hasUnsavedChanges);
                assertEquals(2, editFrag.modifiedPagesMap.get(page0Id[0]).size());
                activity.getOnBackPressedDispatcher().onBackPressed();
                assertEquals(View.VISIBLE, editFrag.save_discard_layout.getVisibility());
                editFrag.discardChangesBtn_save_dis_layout.performClick();
            });
            waitForFragment(scenario, Edit_pdf_Inp_frag.class);

            // Verify only the 1st saved rotation is retained, then export via Save Changes button
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                Map<Long, List<PageOperation>> map = inp.sharingData_viewModel.getModifiedPageOperationsMap();
                assertNotNull(map.get(page0Id[0]));
                assertEquals(1, map.get(page0Id[0]).size());
                inp.saveChangesBtn.performClick();
            });

            File exported = waitForSinglePdfInDir(exportsDir);
            assertPdfHeader(exported);
            try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(exported, ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfRenderer renderer = new PdfRenderer(pfd)) {
                assertEquals(3, renderer.getPageCount());
                // Page 0 was portrait (200x400), rotated 90 deg -> landscape
                try (PdfRenderer.Page p0 = renderer.openPage(0)) {
                    assertTrue(p0.getWidth() > p0.getHeight());
                }
            }
        }
    }

    @Test
    public void singlePageEditor_saveAndExit_andUndoThenSave() throws Exception {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            loadSamplePdfIntoFragment(scenario);

            final long[] page0Id = new long[1];
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                PageItem page0 = inp.pdfPages.get(0);
                page0Id[0] = page0.getId();
                inp.sharingData_viewModel.clearSelectedPageItems();
                inp.sharingData_viewModel.addSelectedPageItem(page0);
                invokePrivate(inp, "openEditPageFragment", new Class<?>[]{String.class}, (Object) null);
            });
            waitForFragment(scenario, Edit_Pdf_Edit_Page.class);

            // Rotate -> Back -> Save & Exit
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                editFrag.rotateRight.performClick();
                activity.getOnBackPressedDispatcher().onBackPressed();
                assertEquals(View.VISIBLE, editFrag.save_discard_layout.getVisibility());
                editFrag.saveChangesBtn_save_dis_layout.performClick();
            });
            waitForFragment(scenario, Edit_pdf_Inp_frag.class);

            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                assertEquals(1, inp.sharingData_viewModel.getModifiedPageOperationsMap().get(page0Id[0]).size());

                // Re-open single-page editor, rotate, then click Undo
                invokePrivate(inp, "openEditPageFragment", new Class<?>[]{String.class}, (Object) null);
            });
            waitForFragment(scenario, Edit_Pdf_Edit_Page.class);

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditPageFragment(activity);
                editFrag.rotateRight.performClick();
                assertEquals(2, editFrag.modifiedPagesMap.get(page0Id[0]).size());
                editFrag.undo.performClick();
                assertEquals(1, editFrag.modifiedPagesMap.get(page0Id[0]).size());
                assertEquals(1, editFrag.redoStack.size());
                editFrag.redo.performClick();
                assertEquals(2, editFrag.modifiedPagesMap.get(page0Id[0]).size());
                assertTrue(editFrag.redoStack.isEmpty());
                editFrag.undo.performClick();
                assertEquals(1, editFrag.modifiedPagesMap.get(page0Id[0]).size());
                editFrag.saveChanges.performClick();

                // Verify ADD_IMAGE with empty activeOverlay does not throw EmptyStackException
                PageItem addedImg = new PageItem(Uri.fromFile(sampleImageFile), -1);
                invokePrivate(editFrag, "addImage_addImgLayout", new Class<?>[]{PageItem.class}, addedImg);
                if (editFrag.activeOverlay == null || editFrag.activeOverlay.isEmpty()
                        || editFrag.activeOverlay.peek() != editFrag.addImageOverlay) {
                    invokePrivate(editFrag, "addImageLayout", new Class<?>[0]);
                }
                assertEquals(View.VISIBLE, editFrag.addImageOverlay.getVisibility());
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        }
    }

    @Test
    public void multiPageEditor_emptySelectionRejected_extractReorderDeleteAddImageAndPreview() throws Exception {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            // Before PDF load, Preview button must remain GONE
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                assertEquals(View.GONE, inp.showPreviewBtn.getVisibility());
            });

            loadSamplePdfIntoFragment(scenario);

            // After PDF load, Preview button must be VISIBLE
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                assertEquals(View.VISIBLE, inp.showPreviewBtn.getVisibility());
            });

            // 1. Empty selection -> Extract rejected, no file created
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                inp.sharingData_viewModel.clearSelectedPageItems();
                inp.extractPageTool.performClick();
            });
            Thread.sleep(500);
            assertTrue(!exportsDir.exists() || exportsDir.listFiles() == null || exportsDir.listFiles().length == 0);

            // 2. Select first & last pages (0 and 2) -> Extract -> 2-page PDF
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                // Delete page 1, then Undo & Redo deletion in multi-page editor
                inp.sharingData_viewModel.clearSelectedPageItems();
                inp.sharingData_viewModel.addSelectedPageItem(inp.pdfPages.get(1));
                inp.deletePages.performClick();
                assertEquals(2, inp.pdfPages.size());
                activity.findViewById(R.id.undo_btn).performClick();
                assertEquals(3, inp.pdfPages.size());
                activity.findViewById(R.id.redo_btn).performClick();
                assertEquals(2, inp.pdfPages.size());
                activity.findViewById(R.id.undo_btn).performClick();
                assertEquals(3, inp.pdfPages.size());

                inp.sharingData_viewModel.clearSelectedPageItems();
                inp.sharingData_viewModel.addSelectedPageItem(inp.pdfPages.get(0));
                inp.sharingData_viewModel.addSelectedPageItem(inp.pdfPages.get(2));
                inp.extractPageTool.performClick();
            });
            File extracted = waitForSinglePdfInDir(exportsDir);
            assertPdfHeader(extracted);
            assertEquals(2, countPdfPages(extracted));

            // 3. Wait briefly for handler.post to reset isExporting, then reorder [2, 0], delete page 1, add image -> Save Changes -> 3-page PDF
            deleteRecursive(exportsDir);
            Thread.sleep(800);
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                PageItem p0 = inp.pdfPages.get(0);
                PageItem p2 = inp.pdfPages.get(2);
                inp.pdfPages.clear();
                inp.pdfPages.add(p2);
                inp.pdfPages.add(new PageItem(Uri.fromFile(sampleImageFile), 3));
                inp.pdfPages.add(p0);
                inp.adapter.setFileList(inp.pdfPages);
                inp.saveChangesBtn.performClick();
            });
            File savedEdited = waitForSinglePdfInDir(exportsDir);
            assertPdfHeader(savedEdited);
            assertEquals(3, countPdfPages(savedEdited));

            // 4. Tap Preview button -> generates preview PDF in editor_preview
            Thread.sleep(800);
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                inp.showPreviewBtn.performClick();
            });
            File previewed = waitForSinglePdfInDir(previewDir);
            assertPdfHeader(previewed);
            assertEquals(3, countPdfPages(previewed));
        }
    }

    @Test
    public void themeWalkthrough_lightAndDarkMode_editorControlsVisible() throws Exception {
        int[] modes = new int[]{AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES};
        for (int mode : modes) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    AppCompatDelegate.setDefaultNightMode(mode)
            );
            try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
                loadSamplePdfIntoFragment(scenario);
                scenario.onActivity(activity -> {
                    Edit_pdf_Inp_frag inp = getInpFragment(activity);
                    assertEquals(View.VISIBLE, inp.saveChangesBtn.getVisibility());
                    assertEquals(View.VISIBLE, inp.showPreviewBtn.getVisibility());
                    assertTrue(inp.saveChangesBtn.getWidth() > 0);
                    invokePrivate(inp, "modifyUiForPageSelected", new Class<?>[]{boolean.class, boolean.class}, true, true);
                    assertEquals(View.VISIBLE, inp.extractPageTool.getVisibility());
                });
            }
        }
    }

    private void loadSamplePdfIntoFragment(ActivityScenario<EditPDF> scenario) throws InterruptedException {
        scenario.onActivity(activity -> {
            Edit_pdf_Inp_frag inp = getInpFragment(activity);
            inp.pdfList[0] = new FileItem(
                    samplePdfFile.getName(),
                    Uri.fromFile(samplePdfFile),
                    samplePdfFile.length(),
                    3
            );
            invokePrivate(inp, "loadData", new Class<?>[0]);
        });
        for (int i = 0; i < 50; i++) {
            final boolean[] loaded = new boolean[1];
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getInpFragment(activity);
                loaded[0] = inp.pdfPages != null && !inp.pdfPages.isEmpty();
            });
            if (loaded[0]) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Timed out waiting for sample PDF pages to load");
    }

    private Edit_pdf_Inp_frag getInpFragment(EditPDF activity) {
        Fragment f = activity.getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
        assertTrue("Expected Edit_pdf_Inp_frag, got " + f, f instanceof Edit_pdf_Inp_frag);
        return (Edit_pdf_Inp_frag) f;
    }

    private Edit_Pdf_Edit_Page getEditPageFragment(EditPDF activity) {
        Fragment f = activity.getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
        assertTrue("Expected Edit_Pdf_Edit_Page, got " + f, f instanceof Edit_Pdf_Edit_Page);
        return (Edit_Pdf_Edit_Page) f;
    }

    private void waitForFragment(ActivityScenario<EditPDF> scenario, Class<?> expectedClass) throws InterruptedException {
        for (int i = 0; i < 40; i++) {
            final boolean[] matched = new boolean[1];
            scenario.onActivity(activity -> {
                Fragment f = activity.getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
                matched[0] = expectedClass.isInstance(f);
            });
            if (matched[0]) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                return;
            }
            Thread.sleep(150);
        }
        throw new AssertionError("Timed out waiting for fragment " + expectedClass.getSimpleName());
    }

    private File waitForSinglePdfInDir(File dir) throws InterruptedException {
        for (int i = 0; i < 60; i++) {
            File[] files = dir.exists() ? dir.listFiles((d, name) -> name.endsWith(".pdf")) : null;
            if (files != null && files.length > 0 && files[0].length() > 0) {
                File f = files[0];
                try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
                     PdfRenderer r = new PdfRenderer(pfd)) {
                    if (r.getPageCount() > 0) {
                        return f;
                    }
                } catch (Exception ignored) {
                    // Still writing; wait for completion
                }
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Timed out waiting for exported PDF in " + dir.getAbsolutePath());
    }

    private Object invokePrivate(Object target, String methodName, Class<?>[] paramTypes, Object... args) {
        try {
            Method m = target.getClass().getDeclaredMethod(methodName, paramTypes);
            m.setAccessible(true);
            return m.invoke(target, args);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void createSamplePdf(File file, int pageCount) throws IOException {
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setTextSize(24f);
        for (int i = 0; i < pageCount; i++) {
            int width = (i % 2 == 0) ? 200 : 400;
            int height = (i % 2 == 0) ? 400 : 200;
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(width, height, i + 1).create();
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

    private void createSampleImage(File file, int width, int height) throws IOException {
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.BLUE);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } finally {
            bmp.recycle();
        }
    }

    private void assertPdfHeader(File file) throws IOException {
        byte[] header = new byte[5];
        try (FileInputStream fis = new FileInputStream(file)) {
            assertEquals(5, fis.read(header));
        }
        assertEquals("%PDF-", new String(header, StandardCharsets.US_ASCII));
    }

    private int countPdfPages(File file) throws IOException {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {
            return renderer.getPageCount();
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
