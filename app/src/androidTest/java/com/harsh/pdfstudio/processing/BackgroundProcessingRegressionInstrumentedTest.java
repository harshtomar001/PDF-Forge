package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.Configuration;
import androidx.work.WorkManager;
import androidx.work.testing.WorkManagerTestInitHelper;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.fragments.CreatePdfSuccessFragment;
import com.harsh.pdfstudio.model.CreatePdfViewModel;
import com.harsh.pdfstudio.ui.CreatePDF;
import com.harsh.pdfstudio.utils.Page_Count;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class BackgroundProcessingRegressionInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobRepository repository;
    private WorkManager workManager;
    private PdfProcessingManager manager;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();

        // Use an asynchronous executor so real WorkManager chaining / APPEND_OR_REPLACE
        // and multi-job background scheduling are exercised faithfully.
        Configuration config = new Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .setExecutor(Executors.newFixedThreadPool(2))
                .build();
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config);
        workManager = WorkManager.getInstance(context);

        database = PdfForgeDatabase.createInMemoryForTest(context);
        repository = new ProcessingJobRepository(database);
        ProcessingJobRepository.setInstanceForTest(repository);

        manager = new PdfProcessingManager(context, repository, workManager);
        PdfProcessingManager.setInstanceForTest(manager);
        PdfProcessingEngine.Registry.setEngineForTest(null);
        AppVisibilityTracker.setForegroundOverrideForTest(null);
    }

    @After
    public void tearDown() throws Exception {
        AppVisibilityTracker.setForegroundOverrideForTest(null);
        PdfProcessingEngine.Registry.setEngineForTest(null);
        PdfProcessingManager.setInstanceForTest(null);
        ProcessingJobRepository.setInstanceForTest(null);
        Thread.sleep(200);
        if (database != null && database.isOpen()) {
            database.close();
        }
    }

    private File createSamplePdf(String name, int pages) throws Exception {
        File f = new File(context.getCacheDir(), name);
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        paint.setTextSize(20f);
        try {
            for (int i = 1; i <= pages; i++) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(595, 842, i).create();
                PdfDocument.Page page = doc.startPage(info);
                Canvas c = page.getCanvas();
                c.drawColor(Color.WHITE);
                c.drawText("Page " + i, 40f, 80f, paint);
                doc.finishPage(page);
            }
            try (FileOutputStream fos = new FileOutputStream(f)) {
                doc.writeTo(fos);
            }
        } finally {
            doc.close();
        }
        return f;
    }

    private File createSampleImage(String name, int color) throws Exception {
        File f = new File(context.getCacheDir(), name);
        Bitmap bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(color);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } finally {
            bmp.recycle();
        }
        return f;
    }

    private static void deleteQuietly(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File child : children) deleteQuietly(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private ProcessingJobEntity awaitTerminalJob(String jobId, long timeoutMs) throws InterruptedException {
        long deadline = SystemClock.elapsedRealtime() + timeoutMs;
        while (SystemClock.elapsedRealtime() < deadline) {
            ProcessingJobEntity job = repository.getByIdSync(jobId);
            if (job != null && job.isTerminal()) {
                return job;
            }
            Thread.sleep(50);
        }
        return repository.getByIdSync(jobId);
    }

    private String enqueueAsync(String opType, List<Uri> uris, List<String> names, String optionsJson) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> errRef = new AtomicReference<>();
        String jobId = manager.enqueueHeavyJobWithStagingAsync(
                opType, uris, names, optionsJson,
                new PdfProcessingManager.EnqueueCallback() {
                    @Override
                    public void onEnqueued(String id) {
                        latch.countDown();
                    }

                    @Override
                    public void onError(Throwable error) {
                        errRef.set(error);
                        latch.countDown();
                    }
                }
        );
        assertTrue("Timed out waiting for enqueue callback", latch.await(15, TimeUnit.SECONDS));
        if (errRef.get() != null) {
            throw new AssertionError("Enqueue failed unexpectedly", errRef.get());
        }
        return jobId;
    }

    @Test
    public void repeatedMergeCompressionCancelAndFailDoNotHang() throws Exception {
        File pdf1 = createSamplePdf("seq_a_" + System.currentTimeMillis() + ".pdf", 2);
        File pdf2 = createSamplePdf("seq_b_" + System.currentTimeMillis() + ".pdf", 3);
        File corrupt = new File(context.getCacheDir(), "seq_bad_" + System.currentTimeMillis() + ".pdf");
        try (FileOutputStream fos = new FileOutputStream(corrupt)) {
            fos.write("NOT_A_PDF".getBytes());
        }

        try {
            List<Uri> mergeUris = Arrays.asList(Uri.fromFile(pdf1), Uri.fromFile(pdf2));
            List<String> mergeNames = Arrays.asList(pdf1.getName(), pdf2.getName());
            List<Uri> compUris = Collections.singletonList(Uri.fromFile(pdf1));
            List<String> compNames = Collections.singletonList(pdf1.getName());

            // 1. Merge -> completion -> Merge again
            String m1 = enqueueAsync(PdfProcessingContract.OP_MERGE, mergeUris, mergeNames, "{\"outputFileName\":\"m1.pdf\"}");
            ProcessingJobEntity m1Done = awaitTerminalJob(m1, 30_000L);
            assertNotNull(m1Done);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, m1Done.getStatus());
            assertEquals(5, m1Done.getTotalPages());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, m1));

            String m2 = enqueueAsync(PdfProcessingContract.OP_MERGE, mergeUris, mergeNames, "{\"outputFileName\":\"m2.pdf\"}");
            ProcessingJobEntity m2Done = awaitTerminalJob(m2, 30_000L);
            assertNotNull(m2Done);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, m2Done.getStatus());
            assertEquals(5, m2Done.getTotalPages());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, m2));

            // 2. Compression -> completion -> Compression again
            String c1 = enqueueAsync(PdfProcessingContract.OP_COMPRESS, compUris, compNames, "{\"mode\":\"LARGE\",\"outputFileName\":\"c1.pdf\"}");
            ProcessingJobEntity c1Done = awaitTerminalJob(c1, 30_000L);
            assertNotNull(c1Done);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, c1Done.getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, c1));

            String c2 = enqueueAsync(PdfProcessingContract.OP_COMPRESS, compUris, compNames, "{\"mode\":\"EXTREME\",\"outputFileName\":\"c2.pdf\"}");
            ProcessingJobEntity c2Done = awaitTerminalJob(c2, 30_000L);
            assertNotNull(c2Done);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, c2Done.getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, c2));

            // 3. Alternating Merge -> Compression -> Merge -> Compression
            String altM1 = enqueueAsync(PdfProcessingContract.OP_MERGE, mergeUris, mergeNames, "{\"outputFileName\":\"altM1.pdf\"}");
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, awaitTerminalJob(altM1, 30_000L).getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, altM1));

            String altC1 = enqueueAsync(PdfProcessingContract.OP_COMPRESS, compUris, compNames, "{\"mode\":\"NORMAL\",\"outputFileName\":\"altC1.pdf\"}");
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, awaitTerminalJob(altC1, 30_000L).getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, altC1));

            String altM2 = enqueueAsync(PdfProcessingContract.OP_MERGE, mergeUris, mergeNames, "{\"outputFileName\":\"altM2.pdf\"}");
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, awaitTerminalJob(altM2, 30_000L).getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, altM2));

            // 4. Cancel one job -> start another job
            String cancelledJob = manager.enqueueHeavyJob(
                    PdfProcessingContract.OP_MERGE,
                    Arrays.asList(
                            new JobInputReference(Uri.fromFile(pdf1).toString(), pdf1.getName(), false, pdf1.getAbsolutePath()),
                            new JobInputReference(Uri.fromFile(pdf2).toString(), pdf2.getName(), false, pdf2.getAbsolutePath())
                    ),
                    "{\"outputFileName\":\"to_cancel.pdf\"}"
            );
            manager.cancelJob(cancelledJob);
            ProcessingJobEntity afterCancel = awaitTerminalJob(cancelledJob, 10_000L);
            assertEquals(ProcessingJobEntity.STATUS_CANCELLED, afterCancel.getStatus());

            String afterCancelNext = enqueueAsync(PdfProcessingContract.OP_MERGE, mergeUris, mergeNames, "{\"outputFileName\":\"after_cancel.pdf\"}");
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, awaitTerminalJob(afterCancelNext, 30_000L).getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, afterCancelNext));

            // 5. Fail one job -> start another job
            String failedJob = enqueueAsync(
                    PdfProcessingContract.OP_MERGE,
                    Arrays.asList(Uri.fromFile(pdf1), Uri.fromFile(corrupt)),
                    Arrays.asList(pdf1.getName(), corrupt.getName()),
                    "{}"
            );
            assertEquals(ProcessingJobEntity.STATUS_FAILED, awaitTerminalJob(failedJob, 30_000L).getStatus());

            String afterFailNext = enqueueAsync(PdfProcessingContract.OP_COMPRESS, compUris, compNames, "{\"mode\":\"LARGE\",\"outputFileName\":\"after_fail.pdf\"}");
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, awaitTerminalJob(afterFailNext, 30_000L).getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, afterFailNext));
        } finally {
            deleteQuietly(pdf1);
            deleteQuietly(pdf2);
            deleteQuietly(corrupt);
        }
    }

    @Test
    public void imageToPdfCreateButtonFlowDoesNotCrashAndCompletesThroughWorker() throws Exception {
        File img1 = createSampleImage("img_1_" + System.currentTimeMillis() + ".png", Color.RED);
        File img2 = createSampleImage("img_2_" + System.currentTimeMillis() + ".png", Color.BLUE);

        try (ActivityScenario<CreatePDF> scenario = ActivityScenario.launch(CreatePDF.class)) {
            final AtomicReference<CreatePdfViewModel> vmRef = new AtomicReference<>();
            scenario.onActivity(activity -> {
                CreatePdfViewModel vm = new ViewModelProvider(activity).get(CreatePdfViewModel.class);
                vmRef.set(vm);
                vm.addImages(Arrays.asList(Uri.fromFile(img1), Uri.fromFile(img2)));
                // Previously threw NullPointerException in CreatePDF observers on setValue(null)
                vm.generatePdf(activity);
            });

            // Wait for background ImageToPdfEngine job to complete and UI to navigate to CreatePdfSuccessFragment
            long deadline = SystemClock.elapsedRealtime() + 30_000L;
            final AtomicReference<Boolean> successShown = new AtomicReference<>(false);
            while (SystemClock.elapsedRealtime() < deadline) {
                scenario.onActivity(activity -> {
                    if (activity.getSupportFragmentManager().findFragmentById(R.id.Fragment_container) instanceof CreatePdfSuccessFragment) {
                        successShown.set(true);
                    }
                });
                if (Boolean.TRUE.equals(successShown.get())) {
                    break;
                }
                Thread.sleep(100);
            }
            assertTrue("CreatePdfSuccessFragment should be displayed after Image-to-PDF completion",
                    Boolean.TRUE.equals(successShown.get()));

            CreatePdfViewModel vm = vmRef.get();
            assertNotNull(vm);
            assertNotNull(vm.getLastOutput().getValue());
            assertEquals(2, Page_Count.getPdfPageCount(context, vm.getLastOutput().getValue().getUri()));
        } finally {
            deleteQuietly(img1);
            deleteQuietly(img2);
        }
    }

    @Test
    public void notificationSuppressedInForegroundAndDeliveredInBackground() {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        assertNotNull(nm);

        String fgJobId = "notif-fg-" + System.currentTimeMillis();
        int fgBaseId = 15000;
        AppVisibilityTracker.setForegroundOverrideForTest(true);
        PdfNotificationHelper.showCompletedNotification(context, fgJobId, fgBaseId, PdfProcessingContract.OP_MERGE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            boolean foundTerminal = false;
            for (StatusBarNotification sbn : nm.getActiveNotifications()) {
                if (sbn.getId() == PdfNotificationHelper.terminalNotificationId(fgBaseId)) {
                    foundTerminal = true;
                }
            }
            assertFalse("Completion notification must be suppressed when app is in foreground", foundTerminal);
        }

        // Foreground-service info must still remain valid regardless of visibility
        assertNotNull(PdfNotificationHelper.createForegroundInfo(
                context, fgJobId, fgBaseId, PdfProcessingContract.OP_MERGE, 50, 2, 4, false
        ));

        // Transition to background before completion -> completion notification must be delivered (when permitted)
        String bgJobId = "notif-bg-" + System.currentTimeMillis();
        int bgBaseId = 15100;
        AppVisibilityTracker.setForegroundOverrideForTest(false);
        PdfNotificationHelper.showCompletedNotification(context, bgJobId, bgBaseId, PdfProcessingContract.OP_MERGE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && PdfNotificationHelper.canPostNotifications(context)) {
            boolean foundBgTerminal = false;
            for (StatusBarNotification sbn : nm.getActiveNotifications()) {
                if (sbn.getId() == PdfNotificationHelper.terminalNotificationId(bgBaseId)) {
                    foundBgTerminal = true;
                }
            }
            assertTrue("Completion notification must be delivered when app is in background", foundBgTerminal);
            nm.cancel(PdfNotificationHelper.terminalNotificationId(bgBaseId));
        }
    }

    @Test
    public void allSevenOperationsExecuteThroughWorkerAndProduceValidOutput() throws Exception {
        File pdfA = createSamplePdf("op7_a_" + System.currentTimeMillis() + ".pdf", 2);
        File pdfB = createSamplePdf("op7_b_" + System.currentTimeMillis() + ".pdf", 3);
        File img = createSampleImage("op7_img_" + System.currentTimeMillis() + ".png", Color.GREEN);

        try {
            // 1. MERGE
            String mergeId = enqueueAsync(
                    PdfProcessingContract.OP_MERGE,
                    Arrays.asList(Uri.fromFile(pdfA), Uri.fromFile(pdfB)),
                    Arrays.asList(pdfA.getName(), pdfB.getName()),
                    "{\"outputFileName\":\"all7_merge.pdf\"}"
            );
            ProcessingJobEntity mergeDone = awaitTerminalJob(mergeId, 30_000L);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, mergeDone.getStatus());
            assertEquals(5, Page_Count.getPdfPageCount(context, Uri.parse(mergeDone.getOutputReference())));
            deleteQuietly(JobOutputContract.getJobFinalDir(context, mergeId));

            // 2. COMPRESS
            String compId = enqueueAsync(
                    PdfProcessingContract.OP_COMPRESS,
                    Collections.singletonList(Uri.fromFile(pdfA)),
                    Collections.singletonList(pdfA.getName()),
                    "{\"mode\":\"LARGE\",\"outputFileName\":\"all7_comp.pdf\"}"
            );
            ProcessingJobEntity compDone = awaitTerminalJob(compId, 30_000L);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, compDone.getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, compId));

            // 3. ROTATE
            String rotId = enqueueAsync(
                    PdfProcessingContract.OP_ROTATE,
                    Collections.singletonList(Uri.fromFile(pdfA)),
                    Collections.singletonList(pdfA.getName()),
                    "{\"rotationDegrees\":90,\"outputFileName\":\"all7_rot.pdf\"}"
            );
            ProcessingJobEntity rotDone = awaitTerminalJob(rotId, 30_000L);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, rotDone.getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, rotId));

            // 4. REVERSE
            String revId = enqueueAsync(
                    PdfProcessingContract.OP_REVERSE,
                    Collections.singletonList(Uri.fromFile(pdfB)),
                    Collections.singletonList(pdfB.getName()),
                    "{\"outputFileName\":\"all7_rev.pdf\"}"
            );
            ProcessingJobEntity revDone = awaitTerminalJob(revId, 30_000L);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, revDone.getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, revId));

            // 5. SPLIT
            String splitId = enqueueAsync(
                    PdfProcessingContract.OP_SPLIT,
                    Collections.singletonList(Uri.fromFile(pdfB)),
                    Collections.singletonList(pdfB.getName()),
                    "{\"splitIndividual\":false,\"fromPage\":1,\"toPage\":2,\"originalPdfName\":\"" + pdfB.getName() + "\"}"
            );
            ProcessingJobEntity splitDone = awaitTerminalJob(splitId, 30_000L);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, splitDone.getStatus());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, splitId));

            // 6. EXTRACT_IMAGES
            String extId = enqueueAsync(
                    PdfProcessingContract.OP_EXTRACT_IMAGES,
                    Collections.singletonList(Uri.fromFile(pdfA)),
                    Collections.singletonList(pdfA.getName()),
                    "{\"firstPage\":1,\"lastPage\":2,\"format\":\"PNG\",\"quality\":90,\"threadCount\":2,\"pdfName\":\"" + pdfA.getName() + "\"}"
            );
            ProcessingJobEntity extDone = awaitTerminalJob(extId, 30_000L);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, extDone.getStatus());
            JSONArray extractedArr = new JSONArray(extDone.getOutputReference());
            assertEquals(2, extractedArr.length());
            deleteQuietly(JobOutputContract.getJobFinalDir(context, extId));

            // 7. IMAGE_TO_PDF
            JSONObject imgOpts = new JSONObject();
            imgOpts.put("outputFileName", "all7_img2pdf");
            String imgId = enqueueAsync(
                    PdfProcessingContract.OP_IMAGE_TO_PDF,
                    Collections.singletonList(Uri.fromFile(img)),
                    Collections.singletonList("img.png"),
                    imgOpts.toString()
            );
            ProcessingJobEntity imgDone = awaitTerminalJob(imgId, 30_000L);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, imgDone.getStatus());
            assertEquals(1, Page_Count.getPdfPageCount(context, Uri.parse(imgDone.getOutputReference())));
            deleteQuietly(JobOutputContract.getJobFinalDir(context, imgId));
        } finally {
            deleteQuietly(pdfA);
            deleteQuietly(pdfB);
            deleteQuietly(img);
        }
    }
}
