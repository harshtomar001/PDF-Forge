package com.harsh.pdfstudio.fragments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.PdfEditorExporter;
import com.harsh.pdfstudio.custom_view.AddImageView;
import com.harsh.pdfstudio.custom_view.SignaturePadView;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.model.SharingPages_VM_edt_pdf;
import com.harsh.pdfstudio.model.Store_pdf_VM_edt_pdf_inp_frag;
import com.harsh.pdfstudio.operations.AddImageOperation;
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
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Stack;

@RunWith(AndroidJUnit4.class)
public class Batch2H3SignInstrumentedTest {

    private Context context;
    private File testDir;
    private File samplePdfFile;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch2h3_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
        samplePdfFile = new File(testDir, "sign_sample.pdf");
        createSamplePdf(samplePdfFile, 1);
    }

    @After
    public void tearDown() {
        deleteRecursive(testDir);
    }

    @Test
    public void signaturePadView_strokesUndoClearColorAndTransparentTrimmedExport() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            SignaturePadView pad = new SignaturePadView(context);
            pad.layout(0, 0, 400, 200);

            // Empty signature rejected
            assertFalse(pad.hasSignature());
            assertNull(pad.exportTrimmedBitmap());
            assertFalse(pad.undoLastStroke());

            // Draw first stroke in blue
            int blue = Color.parseColor("#1554B7");
            pad.setInkColor(blue);
            simulateStroke(pad, 60f, 80f, 200f, 80f);
            assertTrue(pad.hasSignature());

            // Draw second stroke, then undo it
            simulateStroke(pad, 60f, 140f, 200f, 140f);
            assertTrue(pad.undoLastStroke());
            assertTrue(pad.hasSignature());

            // Export trimmed bitmap
            Bitmap exported = pad.exportTrimmedBitmap(10);
            assertNotNull(exported);
            assertEquals(Bitmap.Config.ARGB_8888, exported.getConfig());
            assertTrue(exported.getWidth() < 400);
            assertTrue(exported.getHeight() < 200);

            // Background corner must be transparent
            assertEquals(Color.TRANSPARENT, exported.getPixel(0, 0));
            assertEquals(0, Color.alpha(exported.getPixel(exported.getWidth() - 1, exported.getHeight() - 1)));

            // Center line must contain the selected blue ink color
            int centerPixel = exported.getPixel(exported.getWidth() / 2, exported.getHeight() / 2);
            assertEquals(255, Color.alpha(centerPixel));
            assertEquals(Color.blue(blue), Color.blue(centerPixel));
            assertEquals(Color.red(blue), Color.red(centerPixel));

            exported.recycle();

            // Clear removes all strokes
            pad.clear();
            assertFalse(pad.hasSignature());
            assertNull(pad.exportTrimmedBitmap());
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    public void signWorkflow_dialogCancelPlaceUndoRedoAndPdfExport_workEndToEnd() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            final long[] pageIdHolder = new long[1];
            scenario.onActivity(activity -> {
                Store_pdf_VM_edt_pdf_inp_frag storeVm = new ViewModelProvider(activity)
                        .get(Store_pdf_VM_edt_pdf_inp_frag.class);
                storeVm.pdfRenderer = renderer;

                SharingPages_VM_edt_pdf sharingVm = new ViewModelProvider(activity)
                        .get(SharingPages_VM_edt_pdf.class);
                sharingVm.clearSelectedPageItems();
                PageItem page0 = new PageItem(0);
                pageIdHolder[0] = page0.getId();
                sharingVm.addSelectedPageItem(page0);

                Edit_Pdf_Edit_Page editFrag = new Edit_Pdf_Edit_Page(renderer);
                activity.getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.Fragment_container, editFrag)
                        .commitNow();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            Thread.sleep(300);

            // 1. Open Sign dialog and cancel -> no operation added
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                AlertDialog dialog = getActiveSignatureDialog(editFrag);
                assertNotNull(dialog);
                assertTrue(dialog.isShowing());

                // Reject empty signature
                dialog.findViewById(R.id.btn_signature_apply).performClick();
                assertTrue(dialog.isShowing());

                // Cancel dialog
                dialog.findViewById(R.id.btn_signature_cancel).performClick();
                assertFalse(dialog.isShowing());
                assertTrue(getUndoStack(editFrag).isEmpty());
            });

            // 2. Open Sign dialog, draw signature, confirm -> opens AddImageOverlay, then cancel placement
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                AlertDialog dialog = getActiveSignatureDialog(editFrag);
                assertNotNull(dialog);

                SignaturePadView pad = dialog.findViewById(R.id.signature_pad_view);
                dialog.findViewById(R.id.btn_ink_red).performClick();
                simulateStroke(pad, 40f, 80f, 240f, 80f);
                dialog.findViewById(R.id.btn_signature_apply).performClick();
            });

            // Wait for background PNG save + AddImageOverlay initialization
            waitForCondition(scenario, editFrag -> {
                AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                return editFrag.requireView().findViewById(R.id.addImageOverlay).getVisibility() == View.VISIBLE
                        && aiv.getImageList() != null && aiv.getImageList().size() == 1;
            });

            // Cancel placement -> no operation added
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.cancel_add_img).performClick();
                assertEquals(View.GONE, editFrag.requireView().findViewById(R.id.addImageOverlay).getVisibility());
                assertTrue(getUndoStack(editFrag).isEmpty());
            });

            // 3. Sign again, place, apply -> creates 1 AddImageOperation, supports Undo & Redo, exports PDF
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                AlertDialog dialog = getActiveSignatureDialog(editFrag);
                assertNotNull(dialog);

                SignaturePadView pad = dialog.findViewById(R.id.signature_pad_view);
                dialog.findViewById(R.id.btn_ink_red).performClick();
                simulateStroke(pad, 40f, 80f, 240f, 80f);
                dialog.findViewById(R.id.btn_signature_apply).performClick();
            });

            waitForCondition(scenario, editFrag -> {
                AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                return editFrag.requireView().findViewById(R.id.addImageOverlay).getVisibility() == View.VISIBLE
                        && aiv.getImageList() != null && aiv.getImageList().size() == 1;
            });

            final Map<Long, List<PageOperation>>[] exportedOpsHolder = new Map[1];
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.apply_add_img).performClick();

                Stack<PageOperation> undo = getUndoStack(editFrag);
                assertEquals(1, undo.size());
                assertTrue(undo.peek() instanceof com.harsh.pdfstudio.operations.SignatureOperation);

                // Undo removes signature
                editFrag.undo.performClick();
                assertTrue(getUndoStack(editFrag).isEmpty());
                List<PageOperation> afterUndo = getModifiedOps(editFrag).get(pageIdHolder[0]);
                assertTrue(afterUndo == null || afterUndo.isEmpty());

                // Redo restores signature
                editFrag.redo.performClick();
                assertEquals(1, getUndoStack(editFrag).size());
                List<PageOperation> afterRedo = getModifiedOps(editFrag).get(pageIdHolder[0]);
                assertNotNull(afterRedo);
                assertEquals(1, afterRedo.size());

                exportedOpsHolder[0] = new HashMap<>(getModifiedOps(editFrag));
            });

            // Export PDF with applied signature and verify non-white signature ink pixels exist on rendered output
            File signedPdf = new File(testDir, "signed_output.pdf");
            PageItem exportItem = new PageItem(0);
            Map<Long, List<PageOperation>> exportOps = new HashMap<>();
            exportOps.put(exportItem.getId(), exportedOpsHolder[0].get(pageIdHolder[0]));

            PdfEditorExporter.exportPagesToPdf(
                    context,
                    Collections.singletonList(exportItem),
                    renderer,
                    exportOps,
                    signedPdf
            );
            assertTrue(signedPdf.exists() && signedPdf.length() > 0);
            assertPdfHeader(signedPdf);

            // Re-render exported PDF and confirm red signature ink pixels exist on page 0
            try (ParcelFileDescriptor outPfd = ParcelFileDescriptor.open(signedPdf, ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfRenderer outRenderer = new PdfRenderer(outPfd);
                 PdfRenderer.Page outPage = outRenderer.openPage(0)) {
                Bitmap renderedOut = Bitmap.createBitmap(outPage.getWidth(), outPage.getHeight(), Bitmap.Config.ARGB_8888);
                renderedOut.eraseColor(Color.WHITE);
                outPage.render(renderedOut, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                boolean foundRedInk = false;
                for (int y = 0; y < renderedOut.getHeight() && !foundRedInk; y += 2) {
                    for (int x = 0; x < renderedOut.getWidth(); x += 2) {
                        int px = renderedOut.getPixel(x, y);
                        if (Color.red(px) > 150 && Color.green(px) < 100 && Color.blue(px) < 100) {
                            foundRedInk = true;
                            break;
                        }
                    }
                }
                renderedOut.recycle();
                assertTrue("Expected red signature ink in exported PDF", foundRedInk);
            }
        }
    }

    @Test
    public void saveSignatureBitmapToCache_nullInput_throwsIOExceptionSafely() {
        try {
            Edit_Pdf_Edit_Page.saveSignatureBitmapToCache(context, null);
            fail("Expected IOException for null signature bitmap");
        } catch (IOException expected) {
            // expected
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void signWorkflow_secondSignatureDoesNotDuplicateAndClearsStaleRedoOnLandscapePage() throws Exception {
        File landscapePdf = new File(testDir, "landscape_sample.pdf");
        PdfDocument doc = new PdfDocument();
        PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(400, 200, 1).create();
        PdfDocument.Page p = doc.startPage(info);
        p.getCanvas().drawColor(Color.WHITE);
        doc.finishPage(p);
        try (FileOutputStream fos = new FileOutputStream(landscapePdf)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }

        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(landscapePdf, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            final long[] pageIdHolder = new long[1];
            scenario.onActivity(activity -> {
                Store_pdf_VM_edt_pdf_inp_frag storeVm = new ViewModelProvider(activity)
                        .get(Store_pdf_VM_edt_pdf_inp_frag.class);
                storeVm.pdfRenderer = renderer;

                SharingPages_VM_edt_pdf sharingVm = new ViewModelProvider(activity)
                        .get(SharingPages_VM_edt_pdf.class);
                sharingVm.clearSelectedPageItems();
                PageItem page0 = new PageItem(0);
                pageIdHolder[0] = page0.getId();
                sharingVm.addSelectedPageItem(page0);

                Edit_Pdf_Edit_Page editFrag = new Edit_Pdf_Edit_Page(renderer);
                activity.getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.Fragment_container, editFrag)
                        .commitNow();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            Thread.sleep(300);

            // Place and apply 1st signature, then undo -> redoStack is non-empty
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                AlertDialog dialog = getActiveSignatureDialog(editFrag);
                SignaturePadView pad = dialog.findViewById(R.id.signature_pad_view);
                simulateStroke(pad, 40f, 80f, 200f, 80f);
                dialog.findViewById(R.id.btn_signature_apply).performClick();
            });

            waitForCondition(scenario, editFrag -> {
                AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                return editFrag.requireView().findViewById(R.id.addImageOverlay).getVisibility() == View.VISIBLE
                        && aiv.getImageList() != null && aiv.getImageList().size() == 1;
            });

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.apply_add_img).performClick();
                assertEquals(1, getUndoStack(editFrag).size());
                editFrag.undo.performClick();
                assertTrue(getUndoStack(editFrag).isEmpty());
                assertEquals(1, getRedoStack(editFrag).size());
            });

            // Place and apply 2nd signature (blue) -> overlay starts with exactly 1 image and clears stale redo
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                AlertDialog dialog = getActiveSignatureDialog(editFrag);
                SignaturePadView pad = dialog.findViewById(R.id.signature_pad_view);
                dialog.findViewById(R.id.btn_ink_blue).performClick();
                simulateStroke(pad, 40f, 80f, 220f, 80f);
                dialog.findViewById(R.id.btn_signature_apply).performClick();
            });

            waitForCondition(scenario, editFrag -> {
                AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                return editFrag.requireView().findViewById(R.id.addImageOverlay).getVisibility() == View.VISIBLE
                        && aiv.getImageList() != null && aiv.getImageList().size() == 1;
            });

            final Map<Long, List<PageOperation>>[] opsHolder = new Map[1];
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                assertEquals(1, aiv.getImageList().size());
                aiv.getImageList().get(0).setRotation(45f);
                editFrag.requireView().findViewById(R.id.apply_add_img).performClick();

                assertEquals(1, getUndoStack(editFrag).size());
                assertTrue("New signature operation must clear stale redo history", getRedoStack(editFrag).isEmpty());
                opsHolder[0] = new HashMap<>(getModifiedOps(editFrag));
            });

            File landscapeOut = new File(testDir, "landscape_signed.pdf");
            PageItem exportItem = new PageItem(0);
            Map<Long, List<PageOperation>> exportOps = new HashMap<>();
            exportOps.put(exportItem.getId(), opsHolder[0].get(pageIdHolder[0]));
            PdfEditorExporter.exportPagesToPdf(
                    context,
                    Collections.singletonList(exportItem),
                    renderer,
                    exportOps,
                    landscapeOut
            );
            assertTrue(landscapeOut.exists() && landscapeOut.length() > 0);
            assertPdfHeader(landscapeOut);
            try (ParcelFileDescriptor outPfd = ParcelFileDescriptor.open(landscapeOut, ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfRenderer outRenderer = new PdfRenderer(outPfd);
                 PdfRenderer.Page outPage = outRenderer.openPage(0)) {
                assertTrue(outPage.getWidth() > outPage.getHeight());
                Bitmap renderedOut = Bitmap.createBitmap(outPage.getWidth(), outPage.getHeight(), Bitmap.Config.ARGB_8888);
                renderedOut.eraseColor(Color.WHITE);
                outPage.render(renderedOut, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                boolean foundBlueInk = false;
                for (int y = 0; y < renderedOut.getHeight() && !foundBlueInk; y += 2) {
                    for (int x = 0; x < renderedOut.getWidth(); x += 2) {
                        int px = renderedOut.getPixel(x, y);
                        if (Color.blue(px) > 130 && Color.red(px) < 100) {
                            foundBlueInk = true;
                            break;
                        }
                    }
                }
                renderedOut.recycle();
                assertTrue("Expected blue rotated signature ink on landscape page", foundBlueInk);
            }
        }
    }

    private static Edit_Pdf_Edit_Page getEditFrag(EditPDF activity) {
        Edit_Pdf_Edit_Page frag = (Edit_Pdf_Edit_Page) activity.getSupportFragmentManager()
                .findFragmentById(R.id.Fragment_container);
        assertNotNull(frag);
        return frag;
    }

    private static AlertDialog getActiveSignatureDialog(Edit_Pdf_Edit_Page frag) {
        try {
            Field f = Edit_Pdf_Edit_Page.class.getDeclaredField("activeSignatureDialog");
            f.setAccessible(true);
            return (AlertDialog) f.get(frag);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Stack<PageOperation> getUndoStack(Edit_Pdf_Edit_Page frag) {
        try {
            Field f = Edit_Pdf_Edit_Page.class.getDeclaredField("undoStack");
            f.setAccessible(true);
            return (Stack<PageOperation>) f.get(frag);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Stack<PageOperation> getRedoStack(Edit_Pdf_Edit_Page frag) {
        try {
            Field f = Edit_Pdf_Edit_Page.class.getDeclaredField("redoStack");
            f.setAccessible(true);
            return (Stack<PageOperation>) f.get(frag);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, List<PageOperation>> getModifiedOps(Edit_Pdf_Edit_Page frag) {
        try {
            Field f = Edit_Pdf_Edit_Page.class.getDeclaredField("modifiedPagesMap");
            f.setAccessible(true);
            return (Map<Long, List<PageOperation>>) f.get(frag);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private interface FragCondition {
        boolean check(Edit_Pdf_Edit_Page frag);
    }

    private static void waitForCondition(ActivityScenario<EditPDF> scenario, FragCondition condition) throws Exception {
        for (int i = 0; i < 40; i++) {
            final boolean[] ok = new boolean[1];
            scenario.onActivity(activity -> ok[0] = condition.check(getEditFrag(activity)));
            if (ok[0]) return;
            Thread.sleep(150);
        }
        fail("Timed out waiting for AddImageOverlay signature placement");
    }

    private static void simulateStroke(SignaturePadView pad, float x1, float y1, float x2, float y2) {
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x1, y1, 0);
        MotionEvent move = MotionEvent.obtain(now, now + 10, MotionEvent.ACTION_MOVE, (x1 + x2) / 2f, (y1 + y2) / 2f, 0);
        MotionEvent up = MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, x2, y2, 0);
        pad.onTouchEvent(down);
        pad.onTouchEvent(move);
        pad.onTouchEvent(up);
        down.recycle();
        move.recycle();
        up.recycle();
    }

    private static void createSamplePdf(File file, int pageCount) throws IOException {
        PdfDocument doc = new PdfDocument();
        for (int i = 0; i < pageCount; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(200, 400, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            page.getCanvas().drawColor(Color.WHITE);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
    }

    private static void assertPdfHeader(File file) throws IOException {
        byte[] header = new byte[5];
        try (FileInputStream fis = new FileInputStream(file)) {
            assertEquals(5, fis.read(header));
        }
        assertEquals("%PDF-", new String(header, StandardCharsets.US_ASCII));
    }

    private static void deleteRecursive(File file) {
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
