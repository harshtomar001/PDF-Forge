package com.harsh.pdfstudio;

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
import android.graphics.RectF;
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

import com.harsh.pdfstudio.creation.PdfEditorExporter;
import com.harsh.pdfstudio.custom_view.AddImageView;
import com.harsh.pdfstudio.custom_view.SignaturePadView;
import com.harsh.pdfstudio.fragments.Edit_Pdf_Edit_Page;
import com.harsh.pdfstudio.model.AddImageObject;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.model.SharingPages_VM_edt_pdf;
import com.harsh.pdfstudio.model.Store_pdf_VM_edt_pdf_inp_frag;
import com.harsh.pdfstudio.operations.AddImageOperation;
import com.harsh.pdfstudio.operations.PageOperation;
import com.harsh.pdfstudio.ui.EditPDF;
import com.harsh.pdfstudio.utils.SignatureSaveHandle;
import com.harsh.pdfstudio.utils.SignatureTempFileTracker;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(AndroidJUnit4.class)
public class Batch2H4B4SignatureFileLifecycleInstrumentedTest {

    private Context context;
    private File testDir;
    private File signaturesDir;
    private File samplePdfFile;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch2h4b4_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
        signaturesDir = new File(testDir, "signatures");
        assertTrue(signaturesDir.mkdirs());
        samplePdfFile = new File(testDir, "h4b4_sample.pdf");
        createSamplePdf(samplePdfFile, 1);
    }

    @After
    public void tearDown() {
        deleteRecursive(testDir);
    }

    @Test
    public void signatureSaveHandle_stateTransitionsAndIdempotency() throws Exception {
        // 1. Cancel before publish -> tryMarkPublished returns false and cleans up candidate file
        SignatureSaveHandle cancelBeforePublish = new SignatureSaveHandle();
        assertEquals(SignatureSaveHandle.State.ACTIVE, cancelBeforePublish.getState());
        assertTrue(cancelBeforePublish.cancel());
        assertTrue(cancelBeforePublish.isCancelled());
        assertEquals(SignatureSaveHandle.State.CANCELLED, cancelBeforePublish.getState());
        assertFalse("Duplicate cancel must be a no-op", cancelBeforePublish.cancel());

        File candidate1 = new File(signaturesDir, "candidate1.png");
        assertTrue(candidate1.createNewFile());
        assertFalse("Cancelled handle must reject publish", cancelBeforePublish.tryMarkPublished(candidate1));
        assertFalse("Rejected publish must delete candidate file", candidate1.exists());
        assertNull(cancelBeforePublish.tryClaimForUiHandoff());

        // 2. Publish then UI handoff -> succeeds once, second handoff returns null
        SignatureSaveHandle publishThenHandoff = new SignatureSaveHandle();
        File candidate2 = new File(signaturesDir, "candidate2.png");
        assertTrue(candidate2.createNewFile());
        assertTrue(publishThenHandoff.tryMarkPublished(candidate2));
        assertEquals(SignatureSaveHandle.State.PUBLISHED, publishThenHandoff.getState());

        File claimed = publishThenHandoff.tryClaimForUiHandoff();
        assertEquals(candidate2, claimed);
        assertEquals(SignatureSaveHandle.State.HANDED_OFF, publishThenHandoff.getState());
        assertNull("Second handoff claim must fail", publishThenHandoff.tryClaimForUiHandoff());
        assertFalse("Cancel after handoff must return false", publishThenHandoff.cancel());
        assertTrue("Handed-off file must remain untouched by late cancel", candidate2.exists());

        // 3. Publish then cancel before UI claims -> deletes published file
        SignatureSaveHandle publishThenCancel = new SignatureSaveHandle();
        File candidate3 = new File(signaturesDir, "candidate3.png");
        assertTrue(candidate3.createNewFile());
        assertTrue(publishThenCancel.tryMarkPublished(candidate3));
        assertTrue(publishThenCancel.cancel());
        assertEquals(SignatureSaveHandle.State.CLEANED, publishThenCancel.getState());
        assertFalse("Cancel of unhanded published file must delete it", candidate3.exists());
        assertNull(publishThenCancel.tryClaimForUiHandoff());

        // 4. releaseRejectedHandoff deletes file safely and tolerates null/missing
        SignatureSaveHandle.releaseRejectedHandoff(null);
        SignatureSaveHandle.releaseRejectedHandoff(candidate2);
        assertFalse(candidate2.exists());
    }

    @Test
    public void saveSignatureBitmapToCache_withHandle_nullCancelledAndSuccessCleanup() throws Exception {
        File appSignaturesDir = new File(context.getCacheDir(), "signatures");
        long beforeTs = System.currentTimeMillis();

        // Null bitmap throws and leaves no .tmp files
        SignatureSaveHandle nullHandle = new SignatureSaveHandle();
        try {
            invokeSaveSignatureBitmapToCache(context, null, nullHandle);
            fail("Expected IOException for null bitmap");
        } catch (IOException expected) {
            // expected
        }

        // Pre-cancelled handle returns null and does not leave any file behind
        Bitmap bmp = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.BLUE);
        SignatureSaveHandle cancelledHandle = new SignatureSaveHandle();
        cancelledHandle.cancel();
        Uri cancelledUri = invokeSaveSignatureBitmapToCache(context, bmp, cancelledHandle);
        assertNull("Cancelled handle must return null Uri", cancelledUri);
        File[] leftoverAfterCancel = appSignaturesDir.listFiles(
                (dir, name) -> (name.endsWith(".tmp") || name.endsWith(".png"))
                        && new File(dir, name).lastModified() >= beforeTs
        );
        assertTrue("Cancelled handle must leave no .tmp or .png files",
                leftoverAfterCancel == null || leftoverAfterCancel.length == 0);

        // Active handle publishes valid PNG inside cacheDir/signatures/
        SignatureSaveHandle activeHandle = new SignatureSaveHandle();
        Uri savedUri = invokeSaveSignatureBitmapToCache(context, bmp, activeHandle);
        bmp.recycle();

        assertNotNull(savedUri);
        File saved = new File(savedUri.getPath());
        try {
            assertTrue(saved.exists());
            assertTrue(saved.length() > 0);
            assertEquals(appSignaturesDir.getCanonicalPath(), saved.getParentFile().getCanonicalPath());
            assertEquals(SignatureSaveHandle.State.PUBLISHED, activeHandle.getState());
            assertEquals(saved, activeHandle.tryClaimForUiHandoff());

            File[] leftoverTmp = appSignaturesDir.listFiles(
                    (dir, name) -> name.endsWith(".tmp") && new File(dir, name).lastModified() >= beforeTs
            );
            assertTrue("No .tmp files should remain in signatures dir",
                    leftoverTmp == null || leftoverTmp.length == 0);
        } finally {
            SignatureSaveHandle.releaseRejectedHandoff(saved);
        }
    }

    @Test
    public void signatureTempFileTracker_stagedLifecycleAndUndoRedoPreservation() throws Exception {
        SignatureTempFileTracker tracker = new SignatureTempFileTracker(signaturesDir);

        File outsideFile = new File(testDir, "outside.png");
        assertTrue(outsideFile.createNewFile());
        assertFalse("Outside path must not be tracked", tracker.registerStagedSignature(outsideFile));

        File stagedOnly = new File(signaturesDir, "staged_only.png");
        assertTrue(stagedOnly.createNewFile());
        assertTrue(tracker.registerStagedSignature(stagedOnly));
        assertTrue(tracker.isTracked(stagedOnly));

        // Releasing staged file deletes it when no operation references it
        tracker.releaseStagedSignatures(Collections.singletonList(stagedOnly));
        assertFalse("Unreferenced staged file must be deleted on release", stagedOnly.exists());
        assertFalse(tracker.isTracked(stagedOnly));

        // File referenced in undo/redo operation survives staged release and undo/redo transitions
        File referencedSig = new File(signaturesDir, "referenced_sig.png");
        assertTrue(referencedSig.createNewFile());
        assertTrue(tracker.registerStagedSignature(referencedSig));

        AddImageOperation op = new AddImageOperation(
                context,
                Collections.singletonList(
                        new AddImageObject(0, Uri.fromFile(referencedSig), new RectF(0.2f, 0.2f, 0.5f, 0.35f), 0f, false, false)
                )
        );
        List<PageOperation> undoList = Collections.singletonList(op);
        List<PageOperation> redoList = Collections.emptyList();

        tracker.reconcileOperationReferences(undoList, redoList);
        tracker.releaseStagedSignatures(Collections.singletonList(referencedSig));
        assertTrue("File referenced by undoList must survive staged release", referencedSig.exists());

        // Move op from undoList to redoList (Undo)
        tracker.reconcileOperationReferences(Collections.emptyList(), Collections.singletonList(op));
        assertTrue("File referenced by redoList must survive Undo", referencedSig.exists());

        // Clear both undoList and redoList (e.g., new operation clears redoStack)
        tracker.reconcileOperationReferences(Collections.emptyList(), Collections.emptyList());
        assertFalse("Orphaned file after clearing redoList must be deleted", referencedSig.exists());
        assertFalse(tracker.isTracked(referencedSig));
    }

    @Test
    public void signatureTempFileTracker_concurrentExportLeasesAndDeferredSessionCleanup() throws Exception {
        SignatureTempFileTracker tracker = new SignatureTempFileTracker(signaturesDir);

        File sigFile = new File(signaturesDir, "export_sig.png");
        assertTrue(sigFile.createNewFile());
        assertTrue(tracker.registerStagedSignature(sigFile));

        AddImageOperation op = new AddImageOperation(
                context,
                Collections.singletonList(
                        new AddImageObject(0, Uri.fromFile(sigFile), new RectF(0.1f, 0.1f, 0.3f, 0.2f), 0f, false, false)
                )
        );
        Map<Long, List<PageOperation>> opsMap = new HashMap<>();
        opsMap.put(1L, Collections.singletonList(op));
        tracker.reconcileOperationReferences(opsMap.get(1L));

        // Acquire two overlapping export leases for the same signature file
        SignatureTempFileTracker.ExportLease lease1 = tracker.acquireExportLease(opsMap);
        SignatureTempFileTracker.ExportLease lease2 = tracker.acquireExportLease(opsMap);
        assertNotNull(lease1);
        assertNotNull(lease2);
        assertEquals(2, tracker.getExportLeaseCount(sigFile));

        // Session cleared while both exports are in flight -> file must stay alive
        tracker.onSessionCleared();
        assertTrue("File must survive onSessionCleared while export leases are active", sigFile.exists());
        assertNull("New export lease must be rejected after session cleared", tracker.acquireExportLease(opsMap));

        // Release first lease -> count drops to 1, file still alive
        lease1.release();
        lease1.release(); // idempotent second call
        assertEquals(1, tracker.getExportLeaseCount(sigFile));
        assertTrue("File must survive until final export lease releases", sigFile.exists());

        // Release final lease -> deferred session cleanup deletes file
        lease2.release();
        assertEquals(0, tracker.getExportLeaseCount(sigFile));
        assertFalse("File must be deleted once final export lease releases after session clear", sigFile.exists());
    }

    @Test
    public void editPdfEditPage_signCancelDeletesStagedPng_andApplyUndoRedoExportPreservesInk() throws Exception {
        File appSignaturesDir = new File(context.getCacheDir(), "signatures");
        final long testStartMs = System.currentTimeMillis();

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

            // 1. Sign -> Save -> Cancel placement -> staged PNG must be deleted
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                AlertDialog dialog = getActiveSignatureDialog(editFrag);
                assertNotNull(dialog);
                SignaturePadView pad = dialog.findViewById(R.id.signature_pad_view);
                dialog.findViewById(R.id.btn_ink_red).performClick();
                simulateStroke(pad, 40f, 80f, 220f, 80f);
                dialog.findViewById(R.id.btn_signature_apply).performClick();
            });

            waitForCondition(5000, () -> {
                final boolean[] ready = new boolean[1];
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                    View overlay = editFrag.requireView().findViewById(R.id.addImageOverlay);
                    ready[0] = overlay != null && overlay.getVisibility() == View.VISIBLE
                            && aiv != null && aiv.getImageList() != null && aiv.getImageList().size() == 1;
                });
                return ready[0];
            });

            File[] createdAfterSign1 = appSignaturesDir.listFiles(
                    (dir, name) -> name.endsWith(".png") && new File(dir, name).lastModified() >= testStartMs
            );
            assertNotNull(createdAfterSign1);
            assertEquals("Expected 1 staged signature PNG after Sign->Save", 1, createdAfterSign1.length);
            File canceledSigFile = createdAfterSign1[0];
            assertTrue(canceledSigFile.exists());

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.cancel_add_img).performClick();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            assertFalse("Cancelling signature placement must delete staged PNG", canceledSigFile.exists());

            // 2. Second Sign -> Save -> Apply -> Undo -> Redo -> Save page changes -> Export PDF with ink
            final long secondSignStartMs = System.currentTimeMillis();
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                AlertDialog dialog = getActiveSignatureDialog(editFrag);
                assertNotNull(dialog);
                SignaturePadView pad = dialog.findViewById(R.id.signature_pad_view);
                dialog.findViewById(R.id.btn_ink_red).performClick();
                simulateStroke(pad, 50f, 90f, 230f, 90f);
                dialog.findViewById(R.id.btn_signature_apply).performClick();
            });

            waitForCondition(5000, () -> {
                final boolean[] ready = new boolean[1];
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                    View overlay = editFrag.requireView().findViewById(R.id.addImageOverlay);
                    ready[0] = overlay != null && overlay.getVisibility() == View.VISIBLE
                            && aiv != null && aiv.getImageList() != null && aiv.getImageList().size() == 1;
                });
                return ready[0];
            });

            File[] createdAfterSign2 = appSignaturesDir.listFiles(
                    (dir, name) -> name.endsWith(".png") && new File(dir, name).lastModified() >= secondSignStartMs
            );
            assertNotNull(createdAfterSign2);
            assertTrue("Expected staged signature PNG for second sign", createdAfterSign2.length >= 1);
            File appliedSigFile = createdAfterSign2[0];

            final Map<Long, List<PageOperation>> exportedOpsHolder = new HashMap<>();
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.apply_add_img).performClick();
                assertTrue(appliedSigFile.exists());

                getViewField(editFrag, "undo").performClick();
                assertTrue("Applied signature PNG must survive Undo", appliedSigFile.exists());

                getViewField(editFrag, "redo").performClick();
                assertTrue("Applied signature PNG must survive Redo", appliedSigFile.exists());

                getViewField(editFrag, "saveChanges").performClick();
                assertTrue("Applied signature PNG must survive Save Changes", appliedSigFile.exists());

                SharingPages_VM_edt_pdf sharingVm = new ViewModelProvider(activity)
                        .get(SharingPages_VM_edt_pdf.class);
                exportedOpsHolder.putAll(sharingVm.getModifiedPageOperationsMap());
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            File signedPdf = new File(testDir, "h4b4_signed_output.pdf");
            PageItem exportItem = new PageItem(0);
            Map<Long, List<PageOperation>> exportOps = new HashMap<>();
            exportOps.put(exportItem.getId(), exportedOpsHolder.get(pageIdHolder[0]));

            PdfEditorExporter.exportPagesToPdf(
                    context,
                    Collections.singletonList(exportItem),
                    renderer,
                    exportOps,
                    signedPdf
            );
            assertTrue(signedPdf.exists() && signedPdf.length() > 0);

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
    public void consumerLease_sessionCleanupDefersUntilFinalConsumerReleases_andRejectsAfterSessionEnd() throws Exception {
        SignatureTempFileTracker tracker = new SignatureTempFileTracker(signaturesDir);
        File sigFile = new File(signaturesDir, "consumer_sig.png");
        assertTrue(sigFile.createNewFile());
        assertTrue(tracker.registerStagedSignature(sigFile));

        SignatureTempFileTracker.ConsumerLease lease1 =
                tracker.acquireConsumerLeaseForUri(Uri.fromFile(sigFile));
        SignatureTempFileTracker.ConsumerLease lease2 =
                tracker.acquireConsumerLeaseForUri(Uri.fromFile(sigFile));
        assertNotNull(lease1);
        assertNotNull(lease2);
        assertEquals(2, tracker.getConsumerLeaseCount(sigFile));

        // Non-managed URI gets a harmless no-op lease
        File nonManaged = new File(testDir, "gallery.png");
        assertTrue(nonManaged.createNewFile());
        SignatureTempFileTracker.ConsumerLease nonManagedLease =
                tracker.acquireConsumerLeaseForUri(Uri.fromFile(nonManaged));
        assertNotNull(nonManagedLease);
        nonManagedLease.release();
        assertTrue(nonManaged.exists());

        // Session cleared while two consumer leases remain -> file must survive
        tracker.onSessionCleared();
        assertTrue("File must survive onSessionCleared while consumer leases are active", sigFile.exists());
        assertNull("New consumer lease must be rejected after session clear",
                tracker.acquireConsumerLeaseForUri(Uri.fromFile(sigFile)));

        lease1.release();
        lease1.release(); // idempotent
        assertEquals(1, tracker.getConsumerLeaseCount(sigFile));
        assertTrue("File must survive until second consumer lease releases", sigFile.exists());

        lease2.release();
        assertEquals(0, tracker.getConsumerLeaseCount(sigFile));
        assertFalse("File must be deleted once final consumer lease releases after session clear", sigFile.exists());
    }

    @Test
    public void consumerLease_workerCancellationMidRead_retainsLeaseUntilWorkerExits() throws Exception {
        SignatureTempFileTracker tracker = new SignatureTempFileTracker(signaturesDir);
        File sigFile = new File(signaturesDir, "worker_read_sig.png");
        assertTrue(sigFile.createNewFile());
        assertTrue(tracker.registerStagedSignature(sigFile));

        SignatureTempFileTracker.ConsumerLease lease =
                tracker.acquireConsumerLeaseForUri(Uri.fromFile(sigFile));
        assertNotNull(lease);

        CountDownLatch enteredRead = new CountDownLatch(1);
        CountDownLatch allowExit = new CountDownLatch(1);
        AtomicBoolean cancelledFlag = new AtomicBoolean(false);
        ExecutorService singleWorker = Executors.newSingleThreadExecutor();
        try {
            Future<?> workerFuture = singleWorker.submit(() -> {
                try {
                    enteredRead.countDown();
                    allowExit.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                } finally {
                    lease.release();
                }
            });

            assertTrue(enteredRead.await(5, TimeUnit.SECONDS));
            cancelledFlag.set(true);
            tracker.onSessionCleared();

            assertEquals(1, tracker.getConsumerLeaseCount(sigFile));
            assertTrue("File must stay alive while worker is still reading despite cancellation", sigFile.exists());

            allowExit.countDown();
            workerFuture.get(5, TimeUnit.SECONDS);

            assertEquals(0, tracker.getConsumerLeaseCount(sigFile));
            assertFalse("File must be deleted once worker releases lease after exiting", sigFile.exists());
        } finally {
            singleWorker.shutdownNow();
        }
    }

    @Test
    public void signatureTempFileTracker_deletionFailureAllowsRetryAndTransitionsToDeleted() throws Exception {
        AtomicInteger deleteAttempts = new AtomicInteger(0);
        AtomicBoolean allowDelete = new AtomicBoolean(false);
        SignatureTempFileTracker tracker = new SignatureTempFileTracker(
                signaturesDir,
                file -> {
                    deleteAttempts.incrementAndGet();
                    if (!allowDelete.get()) {
                        return false;
                    }
                    return !file.exists() || file.delete();
                }
        );

        File sigFile = new File(signaturesDir, "retry_sig.png");
        assertTrue(sigFile.createNewFile());
        assertTrue(tracker.registerStagedSignature(sigFile));

        // First cleanup fails -> deleting flag must reset so entry stays tracked & retryable
        tracker.releaseStagedSignatures(Collections.singletonList(sigFile));
        assertEquals(1, deleteAttempts.get());
        assertTrue("File must remain when deleter returns false", sigFile.exists());
        assertTrue("Entry must remain tracked after failed delete for retry", tracker.isTracked(sigFile));

        // Second attempt with deleter enabled succeeds and marks entry deleted
        allowDelete.set(true);
        tracker.reconcileOperationReferences(Collections.emptyList());
        assertEquals(2, deleteAttempts.get());
        assertFalse("Retry cleanup must delete file", sigFile.exists());
        assertFalse("Successfully deleted entry must no longer be tracked", tracker.isTracked(sigFile));
    }

    @Test
    public void signatureSaveHandle_concurrentCancelVsPublishRace_neverLeaksUnownedFile() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int iter = 0; iter < 25; iter++) {
                SignatureSaveHandle handle = new SignatureSaveHandle();
                File candidate = new File(signaturesDir, "race_" + iter + ".png");
                assertTrue(candidate.createNewFile());

                CyclicBarrier barrier = new CyclicBarrier(2);
                Future<Boolean> publishFuture = pool.submit(() -> {
                    barrier.await(5, TimeUnit.SECONDS);
                    return handle.tryMarkPublished(candidate);
                });
                Future<Boolean> cancelFuture = pool.submit(() -> {
                    barrier.await(5, TimeUnit.SECONDS);
                    return handle.cancel();
                });

                boolean published = publishFuture.get(5, TimeUnit.SECONDS);
                cancelFuture.get(5, TimeUnit.SECONDS);

                if (published && handle.getState() == SignatureSaveHandle.State.PUBLISHED) {
                    File claimed = handle.tryClaimForUiHandoff();
                    assertNotNull(claimed);
                    assertTrue(claimed.exists());
                    SignatureSaveHandle.releaseRejectedHandoff(claimed);
                } else {
                    assertFalse("Cancelled/cleaned race outcome must not leave file on disk", candidate.exists());
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void editPdfEditPage_redoClearOnPageDelete_andInputPageDeletion_reconcileSignatures() throws Exception {
        File twoPagePdf = new File(testDir, "two_page.pdf");
        createSamplePdf(twoPagePdf, 2);
        File appSignaturesDir = new File(context.getCacheDir(), "signatures");
        final long startMs = System.currentTimeMillis();

        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(twoPagePdf, ParcelFileDescriptor.MODE_READ_ONLY);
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
                sharingVm.addSelectedPageItem(new PageItem(1));

                Edit_Pdf_Edit_Page editFrag = new Edit_Pdf_Edit_Page(renderer);
                activity.getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.Fragment_container, editFrag)
                        .commitNow();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            Thread.sleep(300);

            // Apply signature -> Undo (moves to redoStack) -> Delete current page (clears redoStack)
            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.sign_layout).performClick();
                AlertDialog dialog = getActiveSignatureDialog(editFrag);
                SignaturePadView pad = dialog.findViewById(R.id.signature_pad_view);
                dialog.findViewById(R.id.btn_ink_red).performClick();
                simulateStroke(pad, 40f, 80f, 200f, 80f);
                dialog.findViewById(R.id.btn_signature_apply).performClick();
            });

            waitForCondition(5000, () -> {
                final boolean[] ready = new boolean[1];
                scenario.onActivity(activity -> {
                    Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                    AddImageView aiv = editFrag.requireView().findViewById(R.id.addImageView);
                    View overlay = editFrag.requireView().findViewById(R.id.addImageOverlay);
                    ready[0] = overlay != null && overlay.getVisibility() == View.VISIBLE
                            && aiv != null && aiv.getImageList() != null && aiv.getImageList().size() == 1;
                });
                return ready[0];
            });

            File[] created = appSignaturesDir.listFiles(
                    (dir, name) -> name.endsWith(".png") && new File(dir, name).lastModified() >= startMs
            );
            assertNotNull(created);
            assertTrue(created.length >= 1);
            File sigFile = created[0];

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = getEditFrag(activity);
                editFrag.requireView().findViewById(R.id.apply_add_img).performClick();
                assertTrue(sigFile.exists());

                getViewField(editFrag, "undo").performClick();
                assertTrue("Undone signature in redoStack must remain", sigFile.exists());

                // Delete page clears redoStack -> reconcileSignatureReferences must clean undone signature
                getViewField(editFrag, "delete").performClick();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            assertFalse("Clearing redoStack via page delete must clean unreferenced signature PNG", sigFile.exists());
        }
    }

    private static Uri invokeSaveSignatureBitmapToCache(
            Context ctx,
            Bitmap bmp,
            SignatureSaveHandle handle
    ) throws Exception {
        Method m = Edit_Pdf_Edit_Page.class.getDeclaredMethod(
                "saveSignatureBitmapToCache",
                Context.class,
                Bitmap.class,
                SignatureSaveHandle.class
        );
        m.setAccessible(true);
        try {
            return (Uri) m.invoke(null, ctx, bmp, handle);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw new RuntimeException(cause);
        }
    }

    private static Edit_Pdf_Edit_Page getEditFrag(EditPDF activity) {
        return (Edit_Pdf_Edit_Page) activity.getSupportFragmentManager()
                .findFragmentById(R.id.Fragment_container);
    }

    private static View getViewField(Edit_Pdf_Edit_Page frag, String fieldName) {
        try {
            Field f = Edit_Pdf_Edit_Page.class.getDeclaredField(fieldName);
            f.setAccessible(true);
            return (View) f.get(frag);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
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

    private static void simulateStroke(View view, float x1, float y1, float x2, float y2) {
        long downTime = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x1, y1, 0);
        MotionEvent move = MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, x2, y2, 0);
        MotionEvent up = MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_UP, x2, y2, 0);
        view.dispatchTouchEvent(down);
        view.dispatchTouchEvent(move);
        view.dispatchTouchEvent(up);
        down.recycle();
        move.recycle();
        up.recycle();
    }

    private static void waitForCondition(long timeoutMs, Condition condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.isMet()) {
                return;
            }
            Thread.sleep(50);
        }
        assertTrue("Timed out waiting for condition", condition.isMet());
    }

    private interface Condition {
        boolean isMet();
    }

    private static void createSamplePdf(File outFile, int pageCount) throws IOException {
        PdfDocument doc = new PdfDocument();
        try {
            for (int i = 0; i < pageCount; i++) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(300, 400, i + 1).create();
                PdfDocument.Page page = doc.startPage(info);
                Canvas canvas = page.getCanvas();
                canvas.drawColor(Color.WHITE);
                doc.finishPage(page);
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                doc.writeTo(fos);
            }
        } finally {
            doc.close();
        }
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        file.delete();
    }
}
