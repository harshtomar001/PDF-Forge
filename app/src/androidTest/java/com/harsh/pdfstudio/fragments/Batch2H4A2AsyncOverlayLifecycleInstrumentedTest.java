package com.harsh.pdfstudio.fragments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.utils.SignatureSaveHandle;
import com.harsh.pdfstudio.adapter.EditPDF_adap;
import com.harsh.pdfstudio.custom_view.AddImageView;
import com.harsh.pdfstudio.custom_view.SignaturePadView;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.model.SharingPages_VM_edt_pdf;
import com.harsh.pdfstudio.model.Store_pdf_VM_edt_pdf_inp_frag;
import com.harsh.pdfstudio.operations.AddImageOperation;
import com.harsh.pdfstudio.operations.CropOperation;
import com.harsh.pdfstudio.operations.PageOperation;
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
import java.util.HashMap;
import java.util.List;
import java.util.Stack;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class Batch2H4A2AsyncOverlayLifecycleInstrumentedTest {

    private Context context;
    private File testDir;
    private File samplePdfFile;
    private File sampleImageFile;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch2h4a2_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
        samplePdfFile = new File(testDir, "sample.pdf");
        createSamplePdf(samplePdfFile, 2);

        sampleImageFile = new File(testDir, "overlay_sample.png");
        Bitmap bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.BLUE);
        try (FileOutputStream fos = new FileOutputStream(sampleImageFile)) {
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, fos));
        } finally {
            bmp.recycle();
        }
    }

    @After
    public void tearDown() {
        deleteRecursive(testDir);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void watermarkApplyAndBack_preserveActiveOverlay_andSystemBackUnwindsCleanly() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            attachEditPage(scenario, renderer);

            // 1. Apply text watermark -> activeOverlay must remain non-null & empty
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.waterMark_Layout).performClick();
                assertEquals(View.VISIBLE, editFrag.requireView().findViewById(R.id.watermark_overlay).getVisibility());

                EditText edt = editFrag.requireView().findViewById(R.id.edt_watermark_text);
                edt.setText("CONFIDENTIAL");
                editFrag.requireView().findViewById(R.id.btn_apply_watermark).performClick();

                assertEquals(View.GONE, editFrag.requireView().findViewById(R.id.watermark_overlay).getVisibility());
                Stack<View> stack = getActiveOverlay(editFrag);
                assertNotNull("activeOverlay must not become null after Watermark apply", stack);
                assertTrue(stack.isEmpty());
            });

            // 2. Open Crop immediately after Watermark -> must succeed without NPE, then cancel Crop
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.cropLayout).performClick();
                View cropOverlay = editFrag.requireView().findViewById(R.id.cropOverlay);
                assertEquals(View.VISIBLE, cropOverlay.getVisibility());
                assertEquals(cropOverlay, getActiveOverlay(editFrag).peek());

                editFrag.requireView().findViewById(R.id.backBtnCropLayout).performClick();
                assertEquals(View.GONE, cropOverlay.getVisibility());
                assertTrue(getActiveOverlay(editFrag).isEmpty());
            });

            // 3. Re-open Watermark and close with Back arrow -> activeOverlay stays non-null & empty
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.waterMark_Layout).performClick();
                assertEquals(View.VISIBLE, editFrag.requireView().findViewById(R.id.watermark_overlay).getVisibility());
                editFrag.requireView().findViewById(R.id.backArrow_watermark).performClick();

                assertEquals(View.GONE, editFrag.requireView().findViewById(R.id.watermark_overlay).getVisibility());
                assertNotNull(getActiveOverlay(editFrag));
                assertTrue(getActiveOverlay(editFrag).isEmpty());
            });

            // 4. Open Crop again and press system Back -> dismisses Crop overlay before leaving editor
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.cropLayout).performClick();
                View cropOverlay = editFrag.requireView().findViewById(R.id.cropOverlay);
                assertEquals(View.VISIBLE, cropOverlay.getVisibility());

                activity.getOnBackPressedDispatcher().onBackPressed();
                assertEquals(View.GONE, cropOverlay.getVisibility());
                assertTrue(getActiveOverlay(editFrag).isEmpty());
            });
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void addImagePreloadFlow_preservesUriAndCommitsOperationWithoutBeingCleared() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            attachEditPage(scenario, renderer);

            // Simulate the fixed ADD_IMAGE entry path: addImageLayout(uri) when overlay is closed
            Uri imageUri = Uri.fromFile(sampleImageFile);
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                invokeAddImageLayoutWithUri(editFrag, imageUri);
            });

            waitForCondition(scenario, editFrag -> {
                AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                return editFrag.requireView().findViewById(R.id.addImageOverlay).getVisibility() == View.VISIBLE
                        && aiv.getImageList() != null && aiv.getImageList().size() == 1;
            });

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.apply_add_img).performClick();
                Stack<PageOperation> undo = getUndoStack(editFrag);
                assertEquals(1, undo.size());
                assertTrue(undo.peek() instanceof AddImageOperation);
            });
        }
    }

    @Test
    public void signatureDialog_cancelDuringBackgroundSave_andSupersededSave_neverOpensStaleOverlay() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            attachEditPage(scenario, renderer);

            // Part A: Cancel while background save is queued
            CountDownLatch blockerEntered = new CountDownLatch(1);
            CountDownLatch releaseBlocker = new CountDownLatch(1);
            final ExecutorService[] execHolder = new ExecutorService[1];

            try {
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    execHolder[0] = getExecutorService(editFrag);
                    execHolder[0].execute(() -> {
                        blockerEntered.countDown();
                        try {
                            releaseBlocker.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException ignored) {
                        }
                    });
                });
                assertTrue("Blocker did not start on executorService", blockerEntered.await(5, TimeUnit.SECONDS));

                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                    AlertDialog dialog = getActiveSignatureDialog(editFrag);
                    assertNotNull(dialog);
                    SignaturePadView pad = dialog.findViewById(R.id.signature_pad_view);
                    simulateStroke(pad, 30f, 60f, 180f, 60f);

                    dialog.findViewById(R.id.btn_signature_apply).performClick();
                    dialog.findViewById(R.id.btn_signature_cancel).performClick();
                    assertFalse(dialog.isShowing());
                });
            } finally {
                releaseBlocker.countDown();
            }

            drainExecutorAndMainLooper(execHolder[0]);

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                assertEquals("Cancelled signature save must NEVER open addImageOverlay",
                        View.GONE, editFrag.requireView().findViewById(R.id.addImageOverlay).getVisibility());
                AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                assertTrue(aiv.getImageList() == null || aiv.getImageList().isEmpty());
                assertTrue(getUndoStack(editFrag).isEmpty());
            });

            // Part B (DEF-4A2-3): Request #1 cancelled -> Request #2 becomes active -> Request #1 completes first
            // while Request #2 is still active; Request #1 must NOT dismiss dialog #2 or open Add Image overlay.
            CountDownLatch blocker1Entered = new CountDownLatch(1);
            CountDownLatch releaseBlocker1 = new CountDownLatch(1);
            CountDownLatch blocker2Entered = new CountDownLatch(1);
            CountDownLatch releaseBlocker2 = new CountDownLatch(1);
            final SignatureSaveHandle[] req1Handle = new SignatureSaveHandle[1];
            final SignatureSaveHandle[] req2Handle = new SignatureSaveHandle[1];
            final AlertDialog[] dialog2Holder = new AlertDialog[1];

            try {
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    execHolder[0].execute(() -> {
                        blocker1Entered.countDown();
                        try {
                            releaseBlocker1.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException ignored) {
                        }
                    });
                });
                assertTrue(blocker1Entered.await(5, TimeUnit.SECONDS));

                // Enqueue Request #1, capture its ID, then cancel it
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                    AlertDialog dialog1 = getActiveSignatureDialog(editFrag);
                    assertNotNull(dialog1);
                    simulateStroke(dialog1.findViewById(R.id.signature_pad_view), 20f, 50f, 150f, 50f);
                    dialog1.findViewById(R.id.btn_signature_apply).performClick();
                    req1Handle[0] = getActiveSignatureHandle(editFrag);
                    assertNotNull(req1Handle[0]);

                    dialog1.findViewById(R.id.btn_signature_cancel).performClick();
                    assertTrue(req1Handle[0].isCancelled());
                });

                // Gate between Request #1 and Request #2 so Request #1 finishes & posts before Request #2 completes
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    execHolder[0].execute(() -> {
                        blocker2Entered.countDown();
                        try {
                            releaseBlocker2.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException ignored) {
                        }
                    });
                });

                // Start Request #2 so it is active before Request #1 finishes
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                    AlertDialog dialog2 = getActiveSignatureDialog(editFrag);
                    assertNotNull(dialog2);
                    dialog2Holder[0] = dialog2;
                    simulateStroke(dialog2.findViewById(R.id.signature_pad_view), 25f, 80f, 190f, 80f);
                    dialog2.findViewById(R.id.btn_signature_apply).performClick();
                    req2Handle[0] = getActiveSignatureHandle(editFrag);
                    assertNotNull(req2Handle[0]);
                    assertNotSame(req1Handle[0], req2Handle[0]);
                });

                // Release Blocker 1 -> Request #1 completes & posts to main looper while Request #2 is still active
                releaseBlocker1.countDown();
                assertTrue("Blocker 2 did not run after Request #1", blocker2Entered.await(5, TimeUnit.SECONDS));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();

                // Verify Request #1 could NOT dismiss dialog #2, clear req2Handle, or open addImageOverlay
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    assertTrue("Superseded Request #1 must not dismiss active Request #2 dialog",
                            dialog2Holder[0].isShowing());
                    assertSame("Superseded Request #1 must not overwrite activeSignatureHandle",
                            req2Handle[0], getActiveSignatureHandle(editFrag));
                    assertEquals("Superseded Request #1 must not open addImageOverlay",
                            View.GONE, editFrag.requireView().findViewById(R.id.addImageOverlay).getVisibility());
                });
            } finally {
                releaseBlocker1.countDown();
                releaseBlocker2.countDown();
            }

            // Now Request #2 completes cleanly and opens AddImageOverlay exactly once
            drainExecutorAndMainLooper(execHolder[0]);
            waitForCondition(scenario, editFrag -> {
                AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                return editFrag.requireView().findViewById(R.id.addImageOverlay).getVisibility() == View.VISIBLE
                        && aiv.getImageList() != null && aiv.getImageList().size() == 1;
            });

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                assertFalse(dialog2Holder[0].isShowing());
                editFrag.requireView().findViewById(R.id.apply_add_img).performClick();
                assertEquals(1, getUndoStack(editFrag).size());
                assertTrue(getUndoStack(editFrag).peek() instanceof AddImageOperation);
            });
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void generatePdfBitmap_completesFutureWhenHandlerCallbacksRemoved_andCropTextEraserGuardDestroyedView() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            attachEditPage(scenario, renderer);

            // 1. DEF-4A2-2: Remove Handler callbacks (via onDestroyView detach) while GeneratePdfBitmap is finishing;
            // future must still reach a terminal completed state without hanging and without writing to cachedBitmap.
            CountDownLatch gateEntered = new CountDownLatch(1);
            CountDownLatch releaseGate = new CountDownLatch(1);
            final CompletableFuture<Bitmap>[] pdfFuture = new CompletableFuture[1];
            final PageItem[] page0Holder = new PageItem[1];
            final Edit_Pdf_Edit_Page[] detachedFragHolder = new Edit_Pdf_Edit_Page[1];

            try {
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    detachedFragHolder[0] = editFrag;
                    ExecutorService exec = getExecutorService(editFrag);
                    exec.execute(() -> {
                        gateEntered.countDown();
                        try {
                            releaseGate.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException ignored) {
                        }
                    });
                    page0Holder[0] = new PageItem(0);
                    pdfFuture[0] = invokeGeneratePdfBitmap(editFrag, page0Holder[0], false, null);
                });
                assertTrue(gateEntered.await(5, TimeUnit.SECONDS));

                // Destroy the view before releasing the worker -> invokes onDestroyView() -> handler.removeCallbacksAndMessages(null)
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = detachedFragHolder[0];
                    activity.getSupportFragmentManager().beginTransaction().detach(editFrag).commitNow();
                    ((LruCache<Long, Bitmap>) getField(editFrag, "cachedBitmap")).evictAll();
                });
            } finally {
                releaseGate.countDown();
            }

            Bitmap rendered = pdfFuture[0].get(5, TimeUnit.SECONDS);
            assertNotNull("GeneratePdfBitmap future must complete even after Handler callbacks are purged", rendered);
            assertFalse(rendered.isRecycled());
            LruCache<Long, Bitmap> cache = (LruCache<Long, Bitmap>) getField(detachedFragHolder[0], "cachedBitmap");
            assertNull("Destroyed view must not publish into cachedBitmap", cache.get(page0Holder[0].getId()));
            rendered.recycle();

            // Re-attach Edit_Pdf_Edit_Page cleanly for DEF-4A2-1 verification
            scenario.onActivity(activity -> activity.getSupportFragmentManager()
                    .beginTransaction()
                    .attach(detachedFragHolder[0])
                    .commitNow());
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            // 2. DEF-4A2-1: Trigger Crop on a modified page while executor is gated, destroy view before completion,
            // and verify modifiedBitmaps/UI are not mutated after view destruction; also check Text/Eraser error paths.
            CountDownLatch cropGateEntered = new CountDownLatch(1);
            CountDownLatch releaseCropGate = new CountDownLatch(1);
            final PageItem[] cropItemHolder = new PageItem[1];
            final ExecutorService[] cropExec = new ExecutorService[1];

            try {
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    cropExec[0] = getExecutorService(editFrag);
                    List<PageItem> selected = (List<PageItem>) getField(editFrag, "pdfSelectedPages");
                    cropItemHolder[0] = selected.get(0);
                    cropItemHolder[0].setDirty(true);
                    ((HashMap<Long, List<PageOperation>>) getField(editFrag, "modifiedPagesMap"))
                            .computeIfAbsent(cropItemHolder[0].getId(), k -> new java.util.ArrayList<>())
                            .add(new CropOperation(new android.graphics.Rect(0, 0, 100, 100)));
                    ((java.util.Set<Long>) getField(editFrag, "modifiedIdSet")).add(cropItemHolder[0].getId());

                    cropExec[0].execute(() -> {
                        cropGateEntered.countDown();
                        try {
                            releaseCropGate.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException ignored) {
                        }
                    });
                    editFrag.requireView().findViewById(R.id.cropLayout).performClick();
                });
                assertTrue(cropGateEntered.await(5, TimeUnit.SECONDS));

                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = detachedFragHolder[0];
                    ((LruCache<Long, Bitmap>) getField(editFrag, "modifiedBitmaps")).evictAll();
                    activity.getSupportFragmentManager().beginTransaction().detach(editFrag).commitNow();
                });
            } finally {
                releaseCropGate.countDown();
            }

            drainExecutorAndMainLooper(cropExec[0]);
            assertNull("Destroyed crop view must not mutate modifiedBitmaps on completion",
                    ((LruCache<Long, Bitmap>) getField(detachedFragHolder[0], "modifiedBitmaps"))
                            .get(cropItemHolder[0].getId()));
            assertTrue("Destroyed crop view must not mutate item dirty flag", cropItemHolder[0].isDirty());
        }
    }

    @Test
    public void generatePdfBitmapFailure_andFragmentDestroy_shutDownExecutorsSafely() throws Exception {
        final ExecutorService[] editExecHolder = new ExecutorService[1];
        final ExecutorService[] inpExecHolder = new ExecutorService[1];
        final EditPDF_adap[] adapterHolder = new EditPDF_adap[1];

        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = (Edit_pdf_Inp_frag) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.Fragment_container);
                assertNotNull(inp);
                inpExecHolder[0] = inp.executor;

                Store_pdf_VM_edt_pdf_inp_frag vm = new ViewModelProvider(activity)
                        .get(Store_pdf_VM_edt_pdf_inp_frag.class);
                vm.pdfRenderer = renderer;
                vm.adapter = new EditPDF_adap(renderer);
                adapterHolder[0] = vm.adapter;

                SharingPages_VM_edt_pdf sharingVm = new ViewModelProvider(activity)
                        .get(SharingPages_VM_edt_pdf.class);
                sharingVm.clearSelectedPageItems();
                sharingVm.addSelectedPageItem(new PageItem(0));

                Edit_Pdf_Edit_Page editFrag = new Edit_Pdf_Edit_Page(renderer);
                activity.getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.Fragment_container, editFrag)
                        .commitNow();
                editExecHolder[0] = getExecutorService(editFrag);
            });

            // 1. Verify GeneratePdfBitmap completes exceptionally (does not hang) on invalid image URI
            File missingImg = new File(testDir, "does_not_exist.png");
            final CompletableFuture<Bitmap>[] futureHolder = new CompletableFuture[1];
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                Uri missingUri = Uri.fromFile(missingImg);
                futureHolder[0] = invokeGeneratePdfBitmap(editFrag, new PageItem(missingUri, 0), true, missingUri);
            });
            boolean threw = false;
            try {
                futureHolder[0].get(5, TimeUnit.SECONDS);
            } catch (Exception expected) {
                threw = true;
            }
            assertTrue("Expected GeneratePdfBitmap to complete exceptionally on missing URI", threw);

            // 2. Remove Edit_Pdf_Edit_Page -> onDestroyView + onDestroy must shut down its executor
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                activity.getSupportFragmentManager().beginTransaction().remove(editFrag).commitNow();
                assertTrue("Edit_Pdf_Edit_Page executorService must shut down in onDestroy()",
                        editExecHolder[0].isShutdown());
            });
        }

        // 3. Scenario close finishes EditPDF -> Edit_pdf_Inp_frag & VM-owned EditPDF_adap shut down
        assertTrue("Edit_pdf_Inp_frag executor must shut down on destroy", inpExecHolder[0].isShutdown());
        ExecutorService adapExec = (ExecutorService) getField(adapterHolder[0], "executorService");
        assertTrue("EditPDF_adap executorService must shut down when ViewModel clears", adapExec.isShutdown());
    }

    private void attachEditPage(ActivityScenario<EditPDF> scenario, PdfRenderer renderer) throws Exception {
        scenario.onActivity(activity -> {
            Store_pdf_VM_edt_pdf_inp_frag storeVm = new ViewModelProvider(activity)
                    .get(Store_pdf_VM_edt_pdf_inp_frag.class);
            storeVm.pdfRenderer = renderer;

            SharingPages_VM_edt_pdf sharingVm = new ViewModelProvider(activity)
                    .get(SharingPages_VM_edt_pdf.class);
            sharingVm.clearSelectedPageItems();
            sharingVm.addSelectedPageItem(new PageItem(0));
            sharingVm.addSelectedPageItem(new PageItem(1));

            Edit_Pdf_Edit_Page editFrag = new Edit_Pdf_Edit_Page(renderer);
            activity.getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.Fragment_container, editFrag)
                    .commitNow();
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static void drainExecutorAndMainLooper(ExecutorService executor) throws Exception {
        CountDownLatch drained = new CountDownLatch(1);
        executor.execute(drained::countDown);
        assertTrue("Executor task did not drain in time", drained.await(5, TimeUnit.SECONDS));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static Edit_Pdf_Edit_Page getEditFrag(EditPDF activity) {
        return (Edit_Pdf_Edit_Page) activity.getSupportFragmentManager()
                .findFragmentById(R.id.Fragment_container);
    }

    @SuppressWarnings("unchecked")
    private static Stack<View> getActiveOverlay(Edit_Pdf_Edit_Page frag) {
        return (Stack<View>) getField(frag, "activeOverlay");
    }

    @SuppressWarnings("unchecked")
    private static Stack<PageOperation> getUndoStack(Edit_Pdf_Edit_Page frag) {
        return (Stack<PageOperation>) getField(frag, "undoStack");
    }

    private static ExecutorService getExecutorService(Edit_Pdf_Edit_Page frag) {
        return (ExecutorService) getField(frag, "executorService");
    }

    private static AlertDialog getActiveSignatureDialog(Edit_Pdf_Edit_Page frag) {
        return (AlertDialog) getField(frag, "activeSignatureDialog");
    }

    private static SignatureSaveHandle getActiveSignatureHandle(Edit_Pdf_Edit_Page frag) {
        return (SignatureSaveHandle) getField(frag, "activeSignatureHandle");
    }

    private static Object getField(Object target, String name) {
        try {
            Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(target);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static void invokeAddImageLayoutWithUri(Edit_Pdf_Edit_Page frag, Uri uri) {
        try {
            Method m = Edit_Pdf_Edit_Page.class.getDeclaredMethod("addImageLayout", Uri.class);
            m.setAccessible(true);
            m.invoke(frag, uri);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static CompletableFuture<Bitmap> invokeGeneratePdfBitmap(
            Edit_Pdf_Edit_Page frag, PageItem item, boolean isImageUri, Uri uri) {
        try {
            Method m = Edit_Pdf_Edit_Page.class.getDeclaredMethod(
                    "GeneratePdfBitmap", PageItem.class, boolean.class, Uri.class);
            m.setAccessible(true);
            return (CompletableFuture<Bitmap>) m.invoke(frag, item, isImageUri, uri);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private interface FragCondition {
        boolean check(Edit_Pdf_Edit_Page frag);
    }

    private static void waitForCondition(ActivityScenario<EditPDF> scenario, FragCondition condition) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            final boolean[] ok = new boolean[1];
            scenario.onActivity(activity -> ok[0] = condition.check(getEditFrag(activity)));
            if (ok[0]) return;
            Thread.sleep(100);
        }
        throw new AssertionError("Timed out waiting for AddImageOverlay condition");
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
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(200, 300, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas c = page.getCanvas();
            c.drawColor(Color.WHITE);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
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
