package com.harsh.pdfstudio.fragments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.ViewModelStore;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.EditPDF_adap;
import com.harsh.pdfstudio.creation.PdfEditorExporter;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.model.Store_pdf_VM_edt_pdf_inp_frag;
import com.harsh.pdfstudio.ui.EditPDF;
import com.harsh.pdfstudio.ui.SplitPDF;
import com.harsh.pdfstudio.utils.GenerateBitmapFromPDF;
import com.harsh.pdfstudio.utils.PdfRendererLock;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class Batch2H4A1RendererOwnershipInstrumentedTest {

    private Context context;
    private File testDir;
    private File samplePdf1;
    private File samplePdf2;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch2h4a1_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
        samplePdf1 = new File(testDir, "sample1.pdf");
        samplePdf2 = new File(testDir, "sample2.pdf");
        createSamplePdf(samplePdf1, 2, Color.WHITE);
        createSamplePdf(samplePdf2, 3, Color.LTGRAY);
    }

    @After
    public void tearDown() {
        deleteRecursive(testDir);
    }

    @Test
    public void viewModelOnCleared_releasesOwnedRendererBeforePfd_andPreventsDoubleClose() throws Exception {
        ViewModelStore store = new ViewModelStore();
        Store_pdf_VM_edt_pdf_inp_frag vm = new ViewModelProvider(
                store,
                new ViewModelProvider.NewInstanceFactory()
        ).get(Store_pdf_VM_edt_pdf_inp_frag.class);

        ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdf1, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer = new PdfRenderer(pfd);

        vm.setPdfResources(renderer, pfd);
        assertFalse(PdfRendererLock.isClosed(renderer));
        assertNotNull(vm.getActivePdfRenderer());

        store.clear();

        assertTrue(PdfRendererLock.isClosed(renderer));
        assertNull(vm.getActivePdfRenderer());
        assertNull(vm.pdfRenderer);
        assertNull(vm.pdfFileDescriptor);
        assertNull(vm.adapter);
        assertFalse(vm.hasPdfLoaded);

        assertRendererClosed(renderer);
        assertPfdClosed(pfd);
        assertFalse("Backing kernel FD must be closed after onCleared", hasOpenFdForPath(samplePdf1));

        // Repeated release/close must be an idempotent no-op without throwing IllegalStateException
        vm.releaseOwnedPdfResources();
        PdfRendererLock.closeSafely(renderer, pfd);
    }

    @Test
    public void closeSafely_waitsForActiveRenderLock_andClosesRendererBeforePfd() throws Exception {
        ParcelFileDescriptor realPfd = ParcelFileDescriptor.open(samplePdf1, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer = new PdfRenderer(realPfd);
        final List<String> closeOrder = Collections.synchronizedList(new ArrayList<>());
        ParcelFileDescriptor trackedPfd = new ParcelFileDescriptor(
                ParcelFileDescriptor.open(samplePdf2, ParcelFileDescriptor.MODE_READ_ONLY)) {
            @Override
            public void close() throws IOException {
                // Verify PdfRenderer is already closed when PFD closure executes
                assertRendererClosed(renderer);
                closeOrder.add("pfd_closed");
                super.close();
            }
        };

        CountDownLatch enteredLock = new CountDownLatch(1);
        CountDownLatch proceedWithRender = new CountDownLatch(1);
        AtomicBoolean renderSucceeded = new AtomicBoolean(false);
        AtomicBoolean fdOpenBeforeCloseFinished = new AtomicBoolean(false);
        AtomicReference<Throwable> renderError = new AtomicReference<>();

        Thread renderThread = new Thread(() -> {
            Object lock = PdfRendererLock.forRenderer(renderer);
            synchronized (lock) {
                enteredLock.countDown();
                try {
                    assertTrue(proceedWithRender.await(5, TimeUnit.SECONDS));
                    fdOpenBeforeCloseFinished.set(hasOpenFdForPath(samplePdf1) && isPfdOpen(trackedPfd));
                    try (PdfRenderer.Page page = renderer.openPage(0)) {
                        Bitmap bmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        bmp.recycle();
                        closeOrder.add("render_completed");
                        renderSucceeded.set(true);
                    }
                } catch (Throwable t) {
                    renderError.set(t);
                }
            }
        });
        renderThread.start();
        assertTrue("Render thread did not acquire PdfRendererLock", enteredLock.await(5, TimeUnit.SECONDS));

        CountDownLatch closeFinished = new CountDownLatch(1);
        Thread closeThread = new Thread(() -> {
            PdfRendererLock.closeSafely(renderer, trackedPfd);
            closeFinished.countDown();
        });
        closeThread.start();

        // Wait until closeSafely has marked renderer closed while still waiting on renderThread's lock
        long deadline = System.currentTimeMillis() + 2000;
        while (!PdfRendererLock.isClosed(renderer) && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertTrue("Expected renderer to be marked closed once closure started", PdfRendererLock.isClosed(renderer));
        assertFalse("closeSafely must wait for active render lock before closing", closeFinished.await(80, TimeUnit.MILLISECONDS));
        assertTrue("Tracked PFD must remain open while active render holds lock", isPfdOpen(trackedPfd));
        assertTrue("Sample PDF FD must remain open while active render holds lock", hasOpenFdForPath(samplePdf1));

        proceedWithRender.countDown();
        renderThread.join(5000);
        assertTrue("closeSafely did not finish after lock release", closeFinished.await(5, TimeUnit.SECONDS));

        assertNull("Active render threw unexpectedly: " + renderError.get(), renderError.get());
        assertTrue(renderSucceeded.get());
        assertTrue(fdOpenBeforeCloseFinished.get());
        assertEquals(2, closeOrder.size());
        assertEquals("render_completed", closeOrder.get(0));
        assertEquals("pfd_closed", closeOrder.get(1));
        assertRendererClosed(renderer);
        assertPfdClosed(trackedPfd);
        PdfRendererLock.closeSafely(null, realPfd);
        assertFalse("Backing kernel FD for samplePdf1 must be closed", hasOpenFdForPath(samplePdf1));

        // Partial initialization simulation: null renderer with valid PFD must still close PFD
        ParcelFileDescriptor partialPfd = ParcelFileDescriptor.open(samplePdf2, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRendererLock.closeSafely(null, partialPfd);
        assertPfdClosed(partialPfd);
        assertFalse("Partial PFD FD must be closed", hasOpenFdForPath(samplePdf2));
    }

    @Test
    public void replacingPdfAndPartialInitFailure_inEditPdfFragment_releasesPreviousResourcesWithoutPfdLeak() throws Exception {
        File corruptPdf = new File(testDir, "corrupt_partial.pdf");
        try (FileOutputStream fos = new FileOutputStream(corruptPdf)) {
            fos.write("NOT_A_VALID_PDF".getBytes(StandardCharsets.US_ASCII));
        }

        final PdfRenderer[] r1Holder = new PdfRenderer[1];
        final ParcelFileDescriptor[] pfd1Holder = new ParcelFileDescriptor[1];
        final PdfRenderer[] r2Holder = new PdfRenderer[1];
        final ParcelFileDescriptor[] pfd2Holder = new ParcelFileDescriptor[1];

        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            // 1. Load PDF 1 (async via Edit_pdf_Inp_frag.loadData -> settingUpAdapter)
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getEditInpFrag(activity);
                inp.pdfList[0] = new FileItem(samplePdf1.getName(), Uri.fromFile(samplePdf1), samplePdf1.length(), 2);
                invokeNoArg(inp, "loadData");
            });
            waitForRendererLoaded(scenario, r1Holder, pfd1Holder, null);
            assertFalse(PdfRendererLock.isClosed(r1Holder[0]));
            assertTrue("Expected open kernel FD for samplePdf1", hasOpenFdForPath(samplePdf1));

            // 2. Replace with PDF 2 -> PDF 1's renderer and PFD must be released cleanly
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getEditInpFrag(activity);
                inp.pdfList[0] = new FileItem(samplePdf2.getName(), Uri.fromFile(samplePdf2), samplePdf2.length(), 3);
                invokeNoArg(inp, "loadData");
            });
            waitForRendererLoaded(scenario, r2Holder, pfd2Holder, r1Holder[0]);
            assertTrue("Replaced PdfRenderer must be marked closed", PdfRendererLock.isClosed(r1Holder[0]));
            assertRendererClosed(r1Holder[0]);
            assertPfdClosed(pfd1Holder[0]);
            assertFalse("Replaced samplePdf1 FD must be closed", hasOpenFdForPath(samplePdf1));
            assertNotSame(r1Holder[0], r2Holder[0]);
            assertFalse(PdfRendererLock.isClosed(r2Holder[0]));
            assertTrue("Expected open kernel FD for samplePdf2", hasOpenFdForPath(samplePdf2));

            // 3. Attempt partial load with corrupt file (async open fails cleanly without leaking PFD)
            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getEditInpFrag(activity);
                inp.pdfList[0] = new FileItem(corruptPdf.getName(), Uri.fromFile(corruptPdf), corruptPdf.length(), 1);
                invokeNoArg(inp, "loadData");
            });
            long corruptDeadline = System.currentTimeMillis() + 5000L;
            while (!PdfRendererLock.isClosed(r2Holder[0]) && System.currentTimeMillis() < corruptDeadline) {
                Thread.sleep(50);
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                Store_pdf_VM_edt_pdf_inp_frag vm = new ViewModelProvider(activity).get(Store_pdf_VM_edt_pdf_inp_frag.class);
                assertNull(vm.pdfRenderer);
                assertNull(vm.pdfFileDescriptor);
                assertFalse(vm.hasPdfLoaded);
                assertTrue(PdfRendererLock.isClosed(r2Holder[0]));
                assertPfdClosed(pfd2Holder[0]);
                assertFalse("Previous samplePdf2 FD must be closed", hasOpenFdForPath(samplePdf2));
                assertFalse("Corrupt PDF PFD must not remain open in /proc/self/fd", hasOpenFdForPath(corruptPdf));
            });
        }
    }

    @Test
    public void viewModelHeldAdapter_retainsNoContext_andExistingRenderingRemainsFunctional() throws Exception {
        for (Field field : EditPDF_adap.class.getDeclaredFields()) {
            Class<?> type = field.getType();
            assertFalse("EditPDF_adap must not retain Context field: " + field.getName(),
                    Context.class.isAssignableFrom(type));
            assertFalse("EditPDF_adap must not retain Activity field: " + field.getName(),
                    Activity.class.isAssignableFrom(type));
            assertFalse("EditPDF_adap must not retain Fragment field: " + field.getName(),
                    Fragment.class.isAssignableFrom(type));
            assertFalse("EditPDF_adap must not retain View field: " + field.getName(),
                    View.class.isAssignableFrom(type));
        }

        final PdfRenderer[] vmRenderer = new PdfRenderer[1];
        final ParcelFileDescriptor[] vmPfd = new ParcelFileDescriptor[1];

        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            final RecyclerView[] rvRef = new RecyclerView[1];
            final EditPDF_adap[] legacyAdapRef = new EditPDF_adap[1];

            scenario.onActivity(activity -> {
                Edit_pdf_Inp_frag inp = getEditInpFrag(activity);
                inp.pdfList[0] = new FileItem(samplePdf1.getName(), Uri.fromFile(samplePdf1), samplePdf1.length(), 2);
                invokeNoArg(inp, "loadData");
            });
            waitForRendererLoaded(scenario, vmRenderer, vmPfd, null);

            scenario.onActivity(activity -> {
                Store_pdf_VM_edt_pdf_inp_frag vm = new ViewModelProvider(activity).get(Store_pdf_VM_edt_pdf_inp_frag.class);
                assertNotNull(vm.adapter);

                // Verify deprecated 2-arg constructor still renders thumbnails cleanly via attached RecyclerView without storing Context
                legacyAdapRef[0] = new EditPDF_adap(vm.pdfRenderer, activity);
                legacyAdapRef[0].setFileList(Collections.singletonList(new PageItem(0)));
                RecyclerView rv = new RecyclerView(activity);
                rv.setLayoutManager(new LinearLayoutManager(activity));
                rv.setAdapter(legacyAdapRef[0]);
                FrameLayout root = activity.findViewById(android.R.id.content);
                root.addView(rv, new FrameLayout.LayoutParams(600, 600));
                rv.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY));
                rv.layout(0, 0, 600, 600);
                rvRef[0] = rv;
            });

            // Wait for async thumbnail bitmap render into attached ViewHolder's ImageView
            long deadline = System.currentTimeMillis() + 5000;
            final boolean[] rendered = new boolean[1];
            while (!rendered[0] && System.currentTimeMillis() < deadline) {
                scenario.onActivity(activity -> {
                    RecyclerView.ViewHolder vh = rvRef[0].findViewHolderForAdapterPosition(0);
                    if (vh instanceof EditPDF_adap.ViewHolder) {
                        ImageView preview = getPreviewImageView((EditPDF_adap.ViewHolder) vh);
                        if (preview.getDrawable() instanceof BitmapDrawable) {
                            Bitmap bmp = ((BitmapDrawable) preview.getDrawable()).getBitmap();
                            rendered[0] = bmp != null && !bmp.isRecycled();
                        }
                    }
                });
                if (!rendered[0]) {
                    Thread.sleep(50);
                }
            }
            assertTrue("Expected EditPDF_adap to render thumbnail cleanly", rendered[0]);
        }

        // Scenario close clears ViewModel -> closes renderer and PFD cleanly
        assertTrue(PdfRendererLock.isClosed(vmRenderer[0]));
        assertPfdClosed(vmPfd[0]);
        assertFalse("Backing FD must be closed on ActivityScenario finish", hasOpenFdForPath(samplePdf1));
    }

    @Test
    public void splitPdfFragment_closeRendererResources_usesSharedLockAndCleansCorruptOpen() throws Exception {
        File splitCorrupt = new File(testDir, "split_corrupt.pdf");
        try (FileOutputStream fos = new FileOutputStream(splitCorrupt)) {
            fos.write("BAD_SPLIT_PDF".getBytes(StandardCharsets.US_ASCII));
        }

        try (ActivityScenario<SplitPDF> scenario = ActivityScenario.launch(SplitPDF.class)) {
            final PdfRenderer[] activeRendererHolder = new PdfRenderer[1];
            final ParcelFileDescriptor[] activePfdHolder = new ParcelFileDescriptor[1];

            scenario.onActivity(activity -> {
                SplitPdf_Inp_Frag splitFrag = getSplitInpFrag(activity);
                splitFrag.list.clear();
                splitFrag.list.add(new FileItem(samplePdf1.getName(), Uri.fromFile(samplePdf1), samplePdf1.length(), 2));
                invokeNoArg(splitFrag, "updateUi");
            });
            long splitDeadline = System.currentTimeMillis() + 5000L;
            while (System.currentTimeMillis() < splitDeadline) {
                scenario.onActivity(activity -> {
                    SplitPdf_Inp_Frag splitFrag = getSplitInpFrag(activity);
                    activeRendererHolder[0] = (PdfRenderer) getField(splitFrag, "activePdfRenderer");
                    activePfdHolder[0] = (ParcelFileDescriptor) getField(splitFrag, "activePfd");
                });
                if (activeRendererHolder[0] != null && activePfdHolder[0] != null) break;
                Thread.sleep(50);
            }
            assertNotNull(activeRendererHolder[0]);
            assertNotNull(activePfdHolder[0]);
            assertFalse(PdfRendererLock.isClosed(activeRendererHolder[0]));
            assertTrue("Expected open kernel FD for split samplePdf1", hasOpenFdForPath(samplePdf1));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            PdfRenderer renderer = activeRendererHolder[0];
            ParcelFileDescriptor pfd = activePfdHolder[0];

            CountDownLatch enteredLock = new CountDownLatch(1);
            CountDownLatch releaseLock = new CountDownLatch(1);
            AtomicReference<Throwable> renderErr = new AtomicReference<>();

            Thread worker = new Thread(() -> {
                Object lock = PdfRendererLock.forRenderer(renderer);
                synchronized (lock) {
                    enteredLock.countDown();
                    try {
                        assertTrue(releaseLock.await(5, TimeUnit.SECONDS));
                        try (PdfRenderer.Page page = renderer.openPage(0)) {
                            Bitmap bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                            bmp.recycle();
                        }
                    } catch (Throwable t) {
                        renderErr.set(t);
                    }
                }
            });
            worker.start();
            assertTrue(enteredLock.await(5, TimeUnit.SECONDS));

            CountDownLatch closeStarted = new CountDownLatch(1);
            CountDownLatch closeCompleted = new CountDownLatch(1);
            try {
                Thread closer = new Thread(() -> {
                    closeStarted.countDown();
                    scenario.onActivity(activity -> invokeNoArg(getSplitInpFrag(activity), "closeRendererResources"));
                    closeCompleted.countDown();
                });
                closer.start();
                assertTrue(closeStarted.await(5, TimeUnit.SECONDS));

                long deadline = System.currentTimeMillis() + 5000;
                while (!PdfRendererLock.isClosed(renderer) && System.currentTimeMillis() < deadline) {
                    Thread.sleep(10);
                }
                assertTrue("Expected SplitPdf closeRendererResources to mark renderer closed under lock",
                        PdfRendererLock.isClosed(renderer));
                assertTrue("Split PDF kernel FD must remain open while worker holds shared PdfRendererLock",
                        hasOpenFdForPath(samplePdf1));
            } finally {
                releaseLock.countDown();
            }

            worker.join(5000);
            assertTrue("closeRendererResources did not complete", closeCompleted.await(5, TimeUnit.SECONDS));
            assertNull("Worker hit exception during shared lock hold: " + renderErr.get(), renderErr.get());
            assertRendererClosed(renderer);
            assertPfdClosed(pfd);
            assertFalse("Split PDF kernel FD must be closed after closeRendererResources",
                    hasOpenFdForPath(samplePdf1));

            // Corrupt PDF partial-open cleanup in SplitPdf_Inp_Frag.updateUi
            scenario.onActivity(activity -> {
                SplitPdf_Inp_Frag splitFrag = getSplitInpFrag(activity);
                splitFrag.list.clear();
                splitFrag.list.add(new FileItem(splitCorrupt.getName(), Uri.fromFile(splitCorrupt), splitCorrupt.length(), 2));
                invokeNoArg(splitFrag, "updateUi");
            });
            long corruptDeadline = System.currentTimeMillis() + 3000L;
            while (hasOpenFdForPath(splitCorrupt) && System.currentTimeMillis() < corruptDeadline) {
                Thread.sleep(25);
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                SplitPdf_Inp_Frag splitFrag = getSplitInpFrag(activity);
                assertNull(getField(splitFrag, "activePdfRenderer"));
                assertNull(getField(splitFrag, "activePfd"));
            });
            assertFalse("Corrupt split PDF PFD must not remain open in /proc/self/fd",
                    hasOpenFdForPath(splitCorrupt));
        }
    }

    @Test
    public void preLockRace_closedInsideMonitor_exitsSafelyInGenerateBitmapFromPdfAndExporter() throws Exception {
        // Part A: GenerateBitmapFromPDF (renderPage, renderHighQualPage, getScaleFactor)
        ParcelFileDescriptor pfd1 = ParcelFileDescriptor.open(samplePdf1, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer1 = new PdfRenderer(pfd1);

        CountDownLatch workerPassedPreLock1 = new CountDownLatch(1);
        CountDownLatch allowWorkerMonitor1 = new CountDownLatch(1);
        AtomicReference<Throwable> worker1Error = new AtomicReference<>();
        AtomicReference<Bitmap> renderPageOut = new AtomicReference<>();
        AtomicReference<Bitmap> renderHighQualOut = new AtomicReference<>();
        AtomicReference<Float> scaleFactorOut = new AtomicReference<>();

        Thread renderWorker = new Thread(() -> {
            try {
                // Step 1: Worker passes pre-lock closed-state check cleanly
                assertFalse(PdfRendererLock.isClosed(renderer1));
                workerPassedPreLock1.countDown();

                // Step 2: Deterministically paused before entering synchronized monitor
                assertTrue(allowWorkerMonitor1.await(5, TimeUnit.SECONDS));

                // Step 4: Worker acquires monitor after closeSafely completed; must exit safely
                GenerateBitmapFromPDF helper = new GenerateBitmapFromPDF();
                renderPageOut.set(helper.renderPage(0, renderer1));
                renderHighQualOut.set(helper.renderHighQualPage(0, renderer1, 200));
                scaleFactorOut.set(helper.getScaleFactor(new PageItem(0), renderer1, context));
            } catch (Throwable t) {
                worker1Error.set(t);
            }
        });
        renderWorker.start();
        assertTrue("Worker did not reach pre-lock gate", workerPassedPreLock1.await(5, TimeUnit.SECONDS));

        // Step 3: Closing thread marks closed, acquires monitor, closes renderer & PFD
        PdfRendererLock.closeSafely(renderer1, pfd1);
        assertTrue(PdfRendererLock.isClosed(renderer1));
        assertRendererClosed(renderer1);
        assertPfdClosed(pfd1);

        allowWorkerMonitor1.countDown();
        renderWorker.join(5000);
        assertFalse("Worker hung in monitor", renderWorker.isAlive());
        assertNull("GenerateBitmapFromPDF threw unexpectedly: " + worker1Error.get(), worker1Error.get());
        assertNull(renderPageOut.get());
        assertNull(renderHighQualOut.get());
        assertNotNull(scaleFactorOut.get());
        assertEquals(-1f, scaleFactorOut.get(), 0.0001f);
        assertFalse("Backing FD must stay closed after worker exit", hasOpenFdForPath(samplePdf1));

        // Part B: PdfEditorExporter.exportPagesToPdf (renderPageItemBitmap inside synchronized monitor)
        ParcelFileDescriptor pfd2 = ParcelFileDescriptor.open(samplePdf2, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer2 = new PdfRenderer(pfd2);
        File partialOut = new File(testDir, "closed_mid_race_export.pdf");

        CountDownLatch workerPassedPreLock2 = new CountDownLatch(1);
        CountDownLatch allowWorkerMonitor2 = new CountDownLatch(1);
        AtomicReference<Throwable> exporterThrown = new AtomicReference<>();

        Thread exportWorker = new Thread(() -> {
            try {
                // Step 1: Exporter passes pre-lock closed-state check
                assertFalse(PdfRendererLock.isClosed(renderer2));
                workerPassedPreLock2.countDown();

                // Step 2: Deterministically held before entering monitor inside PdfEditorExporter
                assertTrue(allowWorkerMonitor2.await(5, TimeUnit.SECONDS));

                // Step 4: Exporter acquires monitor, sees closed state, throws IOException cleanly
                PdfEditorExporter.exportPagesToPdf(
                        context,
                        Collections.singletonList(new PageItem(0)),
                        renderer2,
                        Collections.emptyMap(),
                        partialOut
                );
            } catch (Throwable t) {
                exporterThrown.set(t);
            }
        });
        exportWorker.start();
        assertTrue("Export worker did not reach pre-lock gate", workerPassedPreLock2.await(5, TimeUnit.SECONDS));

        // Step 3: Close renderer2 and pfd2 completely before worker acquires monitor
        PdfRendererLock.closeSafely(renderer2, pfd2);
        assertTrue(PdfRendererLock.isClosed(renderer2));
        assertRendererClosed(renderer2);
        assertPfdClosed(pfd2);

        allowWorkerMonitor2.countDown();
        exportWorker.join(5000);
        assertFalse("Export worker hung in monitor", exportWorker.isAlive());
        assertTrue("Expected IOException from PdfEditorExporter when renderer closed inside monitor, got: "
                + exporterThrown.get(), exporterThrown.get() instanceof IOException);
        assertFalse("Failed export must clean up partial output PDF", partialOut.exists());
        assertFalse("Backing FD for samplePdf2 must stay closed", hasOpenFdForPath(samplePdf2));
    }

    private static Edit_pdf_Inp_frag getEditInpFrag(EditPDF activity) {
        Fragment f = activity.getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
        assertTrue("Expected Edit_pdf_Inp_frag, got " + f, f instanceof Edit_pdf_Inp_frag);
        return (Edit_pdf_Inp_frag) f;
    }

    private static SplitPdf_Inp_Frag getSplitInpFrag(SplitPDF activity) {
        Fragment f = activity.getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
        assertTrue("Expected SplitPdf_Inp_Frag, got " + f, f instanceof SplitPdf_Inp_Frag);
        return (SplitPdf_Inp_Frag) f;
    }

    private static ImageView getPreviewImageView(EditPDF_adap.ViewHolder holder) {
        try {
            Field f = EditPDF_adap.ViewHolder.class.getDeclaredField("pagePreview");
            f.setAccessible(true);
            return (ImageView) f.get(holder);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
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

    private static void invokeNoArg(Object target, String name) {
        try {
            Method m = target.getClass().getDeclaredMethod(name);
            m.setAccessible(true);
            m.invoke(target);
        } catch (java.lang.reflect.InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException) {
                throw (RuntimeException) e.getCause();
            }
            throw new RuntimeException(e.getCause());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean isPfdOpen(ParcelFileDescriptor pfd) {
        try {
            pfd.getFd();
            return true;
        } catch (IllegalStateException expectedWhenClosed) {
            return false;
        }
    }

    private static void assertPfdClosed(ParcelFileDescriptor pfd) {
        assertFalse("Expected ParcelFileDescriptor to be closed", isPfdOpen(pfd));
    }

    private static void assertRendererClosed(PdfRenderer renderer) {
        try {
            renderer.getPageCount();
            fail("Expected closed PdfRenderer to throw IllegalStateException");
        } catch (IllegalStateException expected) {
            // expected
        }
    }

    private static boolean hasOpenFdForPath(File targetFile) {
        String expectedPath;
        try {
            expectedPath = targetFile.getCanonicalPath();
        } catch (IOException e) {
            expectedPath = targetFile.getAbsolutePath();
        }
        File fdDir = new File("/proc/self/fd");
        File[] fds = fdDir.listFiles();
        if (fds == null) return false;
        for (File fd : fds) {
            try {
                String link = Os.readlink(fd.getAbsolutePath());
                if (expectedPath.equals(link)) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    private static void createSamplePdf(File file, int pageCount, int bgColor) throws IOException {
        PdfDocument doc = new PdfDocument();
        for (int i = 0; i < pageCount; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(200, 300, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas c = page.getCanvas();
            c.drawColor(bgColor);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
    }

    private static void waitForRendererLoaded(
            ActivityScenario<EditPDF> scenario,
            PdfRenderer[] rendererOut,
            ParcelFileDescriptor[] pfdOut,
            PdfRenderer previousRenderer
    ) throws Exception {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            scenario.onActivity(activity -> {
                Store_pdf_VM_edt_pdf_inp_frag vm = new ViewModelProvider(activity).get(Store_pdf_VM_edt_pdf_inp_frag.class);
                rendererOut[0] = vm.pdfRenderer;
                pfdOut[0] = vm.pdfFileDescriptor;
            });
            if (rendererOut[0] != null && pfdOut[0] != null && rendererOut[0] != previousRenderer) {
                return;
            }
            Thread.sleep(50);
        }
        assertNotNull("Timed out waiting for async PdfRenderer initialization", rendererOut[0]);
        assertNotNull("Timed out waiting for async ParcelFileDescriptor initialization", pfdOut[0]);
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
