package com.harsh.pdfstudio.processing;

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
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.Configuration;
import androidx.work.Data;
import androidx.work.ListenableWorker;
import androidx.work.WorkManager;
import androidx.work.testing.SynchronousExecutor;
import androidx.work.testing.TestListenableWorkerBuilder;
import androidx.work.testing.WorkManagerTestInitHelper;

import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.utils.Page_Count;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class MergePreparationHangAndLargePdfInstrumentedTest {

    private static final String TAG = "MergeHangTest";

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobRepository repository;
    private WorkManager workManager;
    private PdfProcessingManager manager;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();

        Configuration config = new Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .setExecutor(new SynchronousExecutor())
                .build();
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config);
        workManager = WorkManager.getInstance(context);

        database = PdfForgeDatabase.createInMemoryForTest(context);
        repository = new ProcessingJobRepository(database);
        ProcessingJobRepository.setInstanceForTest(repository);

        manager = new PdfProcessingManager(context, repository, workManager);
        PdfProcessingManager.setInstanceForTest(manager);
        PdfProcessingEngine.Registry.setEngineForTest(null);
    }

    @After
    public void tearDown() throws Exception {
        PdfProcessingEngine.Registry.setEngineForTest(null);
        PdfProcessingManager.setInstanceForTest(null);
        ProcessingJobRepository.setInstanceForTest(null);
        Thread.sleep(150);
        if (database != null && database.isOpen()) {
            database.close();
        }
    }

    private File createPdf(String name, int pages, boolean withLargeBitmap) throws Exception {
        File f = new File(context.getCacheDir(), name);
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        paint.setTextSize(20f);
        Bitmap bmp = null;
        if (withLargeBitmap) {
            bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888);
            bmp.eraseColor(Color.CYAN);
        }
        try {
            for (int i = 1; i <= pages; i++) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(595, 842, i).create();
                PdfDocument.Page page = doc.startPage(info);
                Canvas c = page.getCanvas();
                c.drawColor(Color.WHITE);
                if (bmp != null) {
                    c.drawBitmap(bmp, 20f, 40f, null);
                }
                c.drawText("Page " + i, 40f, 80f, paint);
                doc.finishPage(page);
            }
            try (FileOutputStream fos = new FileOutputStream(f)) {
                doc.writeTo(fos);
            }
        } finally {
            doc.close();
            if (bmp != null) bmp.recycle();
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

    @Test
    public void twoLargePdfsAndLargePageCountMergeWithoutHanging() throws Exception {
        // 1. Two large PDFs with bitmap payloads (30 + 30 pages)
        File largeA = createPdf("large_a_" + System.currentTimeMillis() + ".pdf", 30, true);
        File largeB = createPdf("large_b_" + System.currentTimeMillis() + ".pdf", 30, true);
        // 2. Large page count PDFs (100 + 80 = 180 pages)
        File manyA = createPdf("many_a_" + System.currentTimeMillis() + ".pdf", 100, false);
        File manyB = createPdf("many_b_" + System.currentTimeMillis() + ".pdf", 80, false);

        try {
            long t0 = SystemClock.elapsedRealtime();
            List<JobInputReference> largeInputs = Arrays.asList(
                    new JobInputReference(Uri.fromFile(largeA).toString(), largeA.getName(), false, largeA.getAbsolutePath()),
                    new JobInputReference(Uri.fromFile(largeB).toString(), largeB.getName(), false, largeB.getAbsolutePath())
            );
            String largeJobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_MERGE, largeInputs, "{\"outputFileName\":\"large_merged.pdf\"}");
            PdfProcessingWorker largeWorker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                    .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, largeJobId).build())
                    .build();
            ListenableWorker.Result largeRes = largeWorker.startWork().get(120, TimeUnit.SECONDS);
            long largeElapsed = SystemClock.elapsedRealtime() - t0;
            Log.d(TAG, "Large 30+30 bitmap PDF merge completed in " + largeElapsed + "ms");

            assertTrue(largeRes instanceof ListenableWorker.Result.Success);
            ProcessingJobEntity largeDone = repository.getByIdSync(largeJobId);
            assertNotNull(largeDone);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, largeDone.getStatus());
            assertEquals(60, largeDone.getTotalPages());
            assertEquals(60, Page_Count.getPdfPageCount(context, Uri.parse(largeDone.getOutputReference())));
            deleteQuietly(JobOutputContract.getJobFinalDir(context, largeJobId));

            long t1 = SystemClock.elapsedRealtime();
            List<JobInputReference> manyInputs = Arrays.asList(
                    new JobInputReference(Uri.fromFile(manyA).toString(), manyA.getName(), false, manyA.getAbsolutePath()),
                    new JobInputReference(Uri.fromFile(manyB).toString(), manyB.getName(), false, manyB.getAbsolutePath())
            );
            String manyJobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_MERGE, manyInputs, "{\"outputFileName\":\"many_merged.pdf\"}");
            PdfProcessingWorker manyWorker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                    .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, manyJobId).build())
                    .build();
            ListenableWorker.Result manyRes = manyWorker.startWork().get(120, TimeUnit.SECONDS);
            long manyElapsed = SystemClock.elapsedRealtime() - t1;
            Log.d(TAG, "Large page-count 100+80 PDF merge completed in " + manyElapsed + "ms");

            assertTrue(manyRes instanceof ListenableWorker.Result.Success);
            ProcessingJobEntity manyDone = repository.getByIdSync(manyJobId);
            assertNotNull(manyDone);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, manyDone.getStatus());
            assertEquals(180, manyDone.getTotalPages());
            assertEquals(180, Page_Count.getPdfPageCount(context, Uri.parse(manyDone.getOutputReference())));
            deleteQuietly(JobOutputContract.getJobFinalDir(context, manyJobId));
        } finally {
            deleteQuietly(largeA);
            deleteQuietly(largeB);
            deleteQuietly(manyA);
            deleteQuietly(manyB);
        }
    }

    @Test
    public void malformedPdfTransitionsToFailedInsteadOfHanging() throws Exception {
        File valid = createPdf("valid_m_" + System.currentTimeMillis() + ".pdf", 2, false);
        File malformed = new File(context.getCacheDir(), "malformed_" + System.currentTimeMillis() + ".pdf");
        try (FileOutputStream fos = new FileOutputStream(malformed)) {
            fos.write("CORRUPT_HEADER_BYTES_NOT_A_PDF".getBytes());
        }

        try {
            List<JobInputReference> inputs = Arrays.asList(
                    new JobInputReference(Uri.fromFile(valid).toString(), valid.getName(), false, valid.getAbsolutePath()),
                    new JobInputReference(Uri.fromFile(malformed).toString(), malformed.getName(), false, malformed.getAbsolutePath())
            );
            String jobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_MERGE, inputs, "{}");
            PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                    .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, jobId).build())
                    .build();
            ListenableWorker.Result res = worker.startWork().get(30, TimeUnit.SECONDS);
            assertTrue(res instanceof ListenableWorker.Result.Failure);

            ProcessingJobEntity failed = repository.getByIdSync(jobId);
            assertNotNull(failed);
            assertEquals(ProcessingJobEntity.STATUS_FAILED, failed.getStatus());
        } finally {
            deleteQuietly(valid);
            deleteQuietly(malformed);
        }
    }

    @Test
    public void cancellationDuringPreparationStopsCooperativelyAndCleansUp() throws Exception {
        File largeA = createPdf("cancel_a_" + System.currentTimeMillis() + ".pdf", 40, true);
        File largeB = createPdf("cancel_b_" + System.currentTimeMillis() + ".pdf", 40, true);

        try {
            List<JobInputReference> inputs = Arrays.asList(
                    new JobInputReference(Uri.fromFile(largeA).toString(), largeA.getName(), false, largeA.getAbsolutePath()),
                    new JobInputReference(Uri.fromFile(largeB).toString(), largeB.getName(), false, largeB.getAbsolutePath())
            );
            String jobId = "cancel-prep-" + UUID.randomUUID().toString();
            long now = System.currentTimeMillis();
            ProcessingJobEntity job = new ProcessingJobEntity(
                    jobId,
                    PdfProcessingContract.OP_MERGE,
                    JobInputReference.toJson(inputs),
                    "{\"outputFileName\":\"cancel_merged.pdf\"}",
                    ProcessingJobEntity.STATUS_QUEUED,
                    now
            );
            repository.insertSync(job);

            PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                    .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, jobId).build())
                    .build();

            final java.util.concurrent.atomic.AtomicReference<ListenableWorker.Result> resultRef =
                    new java.util.concurrent.atomic.AtomicReference<>();
            final java.util.concurrent.CountDownLatch startedLatch = new java.util.concurrent.CountDownLatch(1);
            final java.util.concurrent.CountDownLatch finishedLatch = new java.util.concurrent.CountDownLatch(1);
            Thread workerThread = new Thread(() -> {
                startedLatch.countDown();
                try {
                    resultRef.set(worker.startWork().get(30, TimeUnit.SECONDS));
                } catch (Throwable ignored) {
                } finally {
                    finishedLatch.countDown();
                }
            }, "TestMergeCancelWorker");
            workerThread.start();
            assertTrue(startedLatch.await(2, TimeUnit.SECONDS));
            Thread.sleep(40);
            manager.cancelJob(jobId);
            workerThread.interrupt();
            worker.onStopped();
            assertTrue("Worker should stop promptly after cancellation", finishedLatch.await(10, TimeUnit.SECONDS));

            // Allow cooperative cancellation and finally cleanup to settle
            long deadline = SystemClock.elapsedRealtime() + 5_000L;
            ProcessingJobEntity cancelled = null;
            while (SystemClock.elapsedRealtime() < deadline) {
                cancelled = repository.getByIdSync(jobId);
                if (cancelled != null && ProcessingJobEntity.STATUS_CANCELLED.equals(cancelled.getStatus())) {
                    break;
                }
                Thread.sleep(50);
            }
            assertNotNull(cancelled);
            assertEquals(ProcessingJobEntity.STATUS_CANCELLED, cancelled.getStatus());

            File stagingDir = JobOutputContract.getJobStagingDir(context, jobId);
            File[] leftoverStaging = stagingDir.listFiles();
            assertTrue("Staging directory should be empty after cancellation",
                    !stagingDir.exists() || leftoverStaging == null || leftoverStaging.length == 0);
            File finalDir = JobOutputContract.getJobFinalDir(context, jobId);
            File[] leftoverFinal = finalDir.listFiles();
            assertFalse("Final output should not exist after cancellation",
                    finalDir.exists() && leftoverFinal != null && leftoverFinal.length > 0);
        } finally {
            deleteQuietly(largeA);
            deleteQuietly(largeB);
        }
    }
}
