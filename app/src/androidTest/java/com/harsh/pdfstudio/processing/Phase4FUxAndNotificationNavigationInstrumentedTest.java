package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.Configuration;
import androidx.work.WorkManager;
import androidx.work.testing.SynchronousExecutor;
import androidx.work.testing.WorkManagerTestInitHelper;

import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.model.MergePdfItem;
import com.harsh.pdfstudio.model.MergePdfOptions;
import com.harsh.pdfstudio.model.MergePdfViewModel;
import com.harsh.pdfstudio.processing.engines.MergePdfEngine;
import com.harsh.pdfstudio.ui.MergePdfActivity;
import com.harsh.pdfstudio.useCase.MergePdfUseCase;
import com.harsh.pdfstudio.renderer.MergePdfRenderer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class Phase4FUxAndNotificationNavigationInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobRepository repository;
    private WorkManager workManager;
    private PdfProcessingManager manager;
    private File pdf1;
    private File pdf2;
    private File pdf3;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Before
    public void setUp() throws Exception {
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

        pdf1 = createValidPdf("p4f_1_" + System.currentTimeMillis() + ".pdf", 2);
        pdf2 = createValidPdf("p4f_2_" + System.currentTimeMillis() + ".pdf", 3);
        pdf3 = createValidPdf("p4f_3_" + System.currentTimeMillis() + ".pdf", 1);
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
        deleteQuietly(pdf1);
        deleteQuietly(pdf2);
        deleteQuietly(pdf3);
    }

    private File createValidPdf(String name, int pages) throws Exception {
        File f = new File(context.getCacheDir(), name);
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        for (int i = 1; i <= pages; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(200, 300, i).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas c = page.getCanvas();
            c.drawColor(Color.WHITE);
            c.drawText("Page " + i, 20f, 50f, paint);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(f)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
        return f;
    }

    private static void deleteQuietly(File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    @Test
    public void mergeEngineDoesNotReportInputFileCountAsTotalPages() throws Exception {
        MergePdfEngine engine = new MergePdfEngine();
        String jobId = UUID.randomUUID().toString();
        List<JobInputReference> inputs = Arrays.asList(
                new JobInputReference(Uri.fromFile(pdf1).toString(), "p1.pdf", false, pdf1.getAbsolutePath()),
                new JobInputReference(Uri.fromFile(pdf2).toString(), "p2.pdf", false, pdf2.getAbsolutePath())
        );
        ProcessingJobEntity job = new ProcessingJobEntity(
                jobId, PdfProcessingContract.OP_MERGE, JobInputReference.toJson(inputs), "{}",
                ProcessingJobEntity.STATUS_RUNNING, System.currentTimeMillis()
        );
        File attemptFile = JobOutputContract.createAttemptStagingFile(context, jobId, 1, ".pdf");

        List<Integer> reportedTotals = new ArrayList<>();
        List<Integer> reportedPercents = new ArrayList<>();
        PdfProcessingEngine.ExecutionResult res = engine.execute(context, job, inputs, attemptFile,
                new PdfProcessingContract.ProgressReporter() {
                    @Override
                    public void onProgress(int percent, int pagesDone, int totalPages) {
                        reportedPercents.add(percent);
                        reportedTotals.add(totalPages);
                    }

                    @Override
                    public boolean isCancelled() {
                        return false;
                    }
                });

        assertEquals(5, res.totalPages);
        assertFalse(reportedTotals.isEmpty());
        // First progress report must be 0 (preparation), NEVER 2 (the number of input PDFs)
        assertEquals(Integer.valueOf(0), reportedTotals.get(0));
        assertFalse("Input file count 2 must never be reported as totalPages", reportedTotals.contains(2));
        assertTrue(reportedTotals.contains(5));
        for (int i = 1; i < reportedPercents.size(); i++) {
            assertTrue("Progress must be monotonic", reportedPercents.get(i) >= reportedPercents.get(i - 1));
        }
        deleteQuietly(JobOutputContract.getJobFinalDir(context, jobId));
        JobOutputContract.cleanupJobStaging(context, jobId);
    }

    @Test
    public void freshMergeIsolationIgnoresStaleCallbacksAndExplicitCancelStopsOnlyCurrentJob() throws Exception {
        MergePdfViewModel vm = new MergePdfViewModel(new MergePdfUseCase(new MergePdfRenderer()));

        CountDownLatch step1 = new CountDownLatch(1);
        final String[] job1Id = {null};
        final String[] job2Id = {null};

        mainHandler.post(() -> {
            vm.addPdf(new MergePdfItem(Uri.fromFile(pdf1), "p1.pdf", pdf1.length()));
            vm.addPdf(new MergePdfItem(Uri.fromFile(pdf2), "p2.pdf", pdf2.length()));
            vm.merge(context, new MergePdfOptions(MergePdfActivity.PageSizeMode.ORIGINAL, MergePdfActivity.PageMargin.NONE));
            job1Id[0] = vm.getCurrentOperationJobId();
            // Preparation text must NOT say "0/2 pages processed"
            String initialText = vm.getProgressText().getValue();
            assertNotNull(initialText);
            assertTrue(initialText.contains("Preparing 2 PDF files"));

            // Simulate user returning from result and clearing data for fresh merge
            vm.clearAllData();
            assertNull(vm.getMergeResult().getValue());
            assertNull(vm.getCurrentOperationJobId());
            assertEquals(MergePdfActivity.MergePdfState.IDLE, vm.getState().getValue());

            // Start second merge with different PDF
            vm.addPdf(new MergePdfItem(Uri.fromFile(pdf2), "p2.pdf", pdf2.length()));
            vm.addPdf(new MergePdfItem(Uri.fromFile(pdf3), "p3.pdf", pdf3.length()));
            vm.merge(context, new MergePdfOptions(MergePdfActivity.PageSizeMode.ORIGINAL, MergePdfActivity.PageMargin.NONE));
            job2Id[0] = vm.getCurrentOperationJobId();
            step1.countDown();
        });

        assertTrue(step1.await(5, TimeUnit.SECONDS));
        assertNotNull(job1Id[0]);
        assertNotNull(job2Id[0]);
        assertNotEquals(job1Id[0], job2Id[0]);

        // Wait for async staging to insert job2
        Thread.sleep(400);

        // Explicit Back cancellation cancels job2 only; does not affect unrelated active jobs
        String siblingId = UUID.randomUUID().toString();
        repository.insertSync(new ProcessingJobEntity(
                siblingId, PdfProcessingContract.OP_COMPRESS,
                JobInputReference.toJson(Collections.singletonList(
                        new JobInputReference(Uri.fromFile(pdf1).toString(), "p1.pdf", false, pdf1.getAbsolutePath()))),
                "{}", ProcessingJobEntity.STATUS_RUNNING, System.currentTimeMillis()
        ));

        CountDownLatch cancelLatch = new CountDownLatch(1);
        mainHandler.post(() -> {
            vm.cancelCurrentJob(context);
            cancelLatch.countDown();
        });
        assertTrue(cancelLatch.await(5, TimeUnit.SECONDS));
        Thread.sleep(250);

        ProcessingJobEntity cancelledJob2 = repository.getByIdSync(job2Id[0]);
        if (cancelledJob2 != null) {
            assertEquals(ProcessingJobEntity.STATUS_CANCELLED, cancelledJob2.getStatus());
        }
        assertEquals(ProcessingJobEntity.STATUS_RUNNING, repository.getByIdSync(siblingId).getStatus());
    }

    @Test
    public void notificationIdentitiesAndCancelActionAreScopedPerJob() {
        Notification prog1 = PdfNotificationHelper.buildProgressNotification(
                context, "job-alpha", 10000, PdfProcessingContract.OP_MERGE, 0, 0, 0, true
        );
        assertEquals("Preparing document...", prog1.extras.getString(NotificationCompat.EXTRA_TEXT));
        assertEquals(1, prog1.actions.length);
        assertEquals("Cancel", prog1.actions[0].title.toString());

        Notification prog2 = PdfNotificationHelper.buildProgressNotification(
                context, "job-beta", 10002, PdfProcessingContract.OP_MERGE, 50, 2, 4, false
        );
        assertTrue(prog2.extras.getString(NotificationCompat.EXTRA_TEXT).contains("2 / 4 pages"));

        assertNotEquals(
                PdfNotificationHelper.terminalNotificationId(10000),
                PdfNotificationHelper.terminalNotificationId(10002)
        );
        assertNotEquals(
                PdfNotificationHelper.pendingIntentRequestCode(10000),
                PdfNotificationHelper.pendingIntentRequestCode(10002)
        );
        // Terminal notification ID is distinct from foreground progress ID so stopping FG service never removes completion notification
        assertNotEquals(
                PdfNotificationHelper.progressNotificationId(10000),
                PdfNotificationHelper.terminalNotificationId(10000)
        );
    }

    @Test
    public void threePlusFivePageMergeReportsEightActualPagesThroughWorkerAndRoom() throws Exception {
        File pdf3Pages = createValidPdf("p4fa_3p_" + System.currentTimeMillis() + ".pdf", 3);
        File pdf5Pages = createValidPdf("p4fa_5p_" + System.currentTimeMillis() + ".pdf", 5);
        try {
            List<JobInputReference> inputs = Arrays.asList(
                    new JobInputReference(Uri.fromFile(pdf3Pages).toString(), "three.pdf", false, pdf3Pages.getAbsolutePath()),
                    new JobInputReference(Uri.fromFile(pdf5Pages).toString(), "five.pdf", false, pdf5Pages.getAbsolutePath())
            );
            String jobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_MERGE, inputs, "{\"outputFileName\":\"m_3_5.pdf\"}");

            androidx.work.testing.TestListenableWorkerBuilder<PdfProcessingWorker> builder =
                    androidx.work.testing.TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                            .setInputData(new androidx.work.Data.Builder()
                                    .putString(PdfProcessingContract.KEY_JOB_ID, jobId)
                                    .build());
            androidx.work.ListenableWorker.Result result = builder.build().startWork().get(30, TimeUnit.SECONDS);
            assertTrue(result instanceof androidx.work.ListenableWorker.Result.Success);

            ProcessingJobEntity completed = repository.getByIdSync(jobId);
            assertNotNull(completed);
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, completed.getStatus());
            assertEquals(8, completed.getTotalPages());
            assertEquals(8, completed.getPagesDone());
            assertEquals(100, completed.getProgress());
            assertNotNull(completed.getOutputReference());

            deleteQuietly(JobOutputContract.getJobFinalDir(context, jobId));
        } finally {
            deleteQuietly(pdf3Pages);
            deleteQuietly(pdf5Pages);
        }
    }

    @Test
    public void retryThenSuccessCompletesCleanlyAndFailureNeverCompletes() throws Exception {
        String jobId = UUID.randomUUID().toString();
        List<JobInputReference> inputs = Collections.singletonList(
                new JobInputReference(Uri.fromFile(pdf1).toString(), "p1.pdf", false, pdf1.getAbsolutePath())
        );
        repository.insertSync(new ProcessingJobEntity(
                jobId, PdfProcessingContract.OP_ROTATE, JobInputReference.toJson(inputs), "{}",
                ProcessingJobEntity.STATUS_QUEUED, System.currentTimeMillis()
        ));

        final int[] attemptCounter = {0};
        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, in, out, rep) -> {
            attemptCounter[0]++;
            if (attemptCounter[0] == 1) {
                throw new java.io.IOException("Simulated transient I/O");
            }
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write("ok".getBytes());
            }
            File finalFile = JobOutputContract.promoteStagingToFinal(ctx, job.getJobId(), out, "retried.pdf");
            return new PdfProcessingEngine.ExecutionResult(
                    JobOutputContract.toFileProviderUriString(ctx, finalFile), 2
            );
        });

        // Attempt 1 -> Result.retry(), Room back to QUEUED (not COMPLETED)
        PdfProcessingWorker w1 = androidx.work.testing.TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new androidx.work.Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, jobId).build())
                .setRunAttemptCount(0)
                .build();
        assertTrue(w1.startWork().get(10, TimeUnit.SECONDS) instanceof androidx.work.ListenableWorker.Result.Retry);
        assertEquals(ProcessingJobEntity.STATUS_QUEUED, repository.getByIdSync(jobId).getStatus());

        // Attempt 2 -> Result.success(), Room COMPLETED
        PdfProcessingWorker w2 = androidx.work.testing.TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new androidx.work.Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, jobId).build())
                .setRunAttemptCount(1)
                .build();
        assertTrue(w2.startWork().get(10, TimeUnit.SECONDS) instanceof androidx.work.ListenableWorker.Result.Success);
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, repository.getByIdSync(jobId).getStatus());
        deleteQuietly(JobOutputContract.getJobFinalDir(context, jobId));
    }

    @Test
    public void notificationLaunchOpensExactMergeResultFragment() throws Exception {
        String jobId = UUID.randomUUID().toString();
        List<JobInputReference> inputs = Arrays.asList(
                new JobInputReference(Uri.fromFile(pdf1).toString(), "p1.pdf", false, pdf1.getAbsolutePath()),
                new JobInputReference(Uri.fromFile(pdf2).toString(), "p2.pdf", false, pdf2.getAbsolutePath())
        );
        repository.insertSync(new ProcessingJobEntity(
                jobId, PdfProcessingContract.OP_MERGE, JobInputReference.toJson(inputs), "{}",
                ProcessingJobEntity.STATUS_QUEUED, System.currentTimeMillis()
        ));
        repository.markRunningIfEligibleSync(jobId, System.currentTimeMillis(), 1);
        repository.markCompletedSync(jobId, Uri.fromFile(pdf1).toString(), System.currentTimeMillis(), 2);

        android.content.Intent intent = new android.content.Intent(context, MergePdfActivity.class);
        intent.putExtra(PdfProcessingContract.EXTRA_RESULT_JOB_ID, jobId);

        try (androidx.test.core.app.ActivityScenario<MergePdfActivity> scenario =
                     androidx.test.core.app.ActivityScenario.launch(intent)) {
            Thread.sleep(500);
            scenario.onActivity(activity -> {
                androidx.fragment.app.Fragment current = activity.getSupportFragmentManager()
                        .findFragmentById(com.harsh.pdfstudio.R.id.mergeFragmentContainer);
                assertTrue("Expected MergePdfResult fragment to open for notification jobId",
                        current instanceof com.harsh.pdfstudio.fragments.MergePdfResult);
            });
        }
    }
}
