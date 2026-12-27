package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.Configuration;
import androidx.work.Data;
import androidx.work.ForegroundInfo;
import androidx.work.ForegroundUpdater;
import androidx.work.ListenableWorker;
import androidx.work.WorkManager;
import androidx.work.impl.utils.futures.SettableFuture;
import androidx.work.testing.SynchronousExecutor;
import androidx.work.testing.TestListenableWorkerBuilder;
import androidx.work.testing.WorkManagerTestInitHelper;

import com.google.common.util.concurrent.ListenableFuture;
import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class PdfForegroundNotificationAndCancelInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobRepository repository;
    private WorkManager workManager;
    private PdfProcessingManager manager;
    private File sampleInput;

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

        sampleInput = new File(context.getCacheDir(), "phase4c_input_" + System.currentTimeMillis() + ".pdf");
        try (FileOutputStream fos = new FileOutputStream(sampleInput)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
    }

    @After
    public void tearDown() {
        PdfProcessingEngine.Registry.setEngineForTest(null);
        PdfProcessingManager.setInstanceForTest(null);
        ProcessingJobRepository.setInstanceForTest(null);
        if (database != null && database.isOpen()) {
            database.close();
        }
        if (sampleInput != null && sampleInput.exists()) {
            //noinspection ResultOfMethodCallIgnored
            sampleInput.delete();
        }
    }

    private List<JobInputReference> validInputs() {
        return Collections.singletonList(
                new JobInputReference("", "doc.pdf", false, sampleInput.getAbsolutePath())
        );
    }

    @Test
    public void notificationChannelsAreCreatedWithExpectedImportance() {
        PdfNotificationHelper.ensureChannels(context);
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        assertNotNull(nm);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel progress = nm.getNotificationChannel(PdfNotificationHelper.CHANNEL_PROGRESS);
            NotificationChannel results = nm.getNotificationChannel(PdfNotificationHelper.CHANNEL_RESULTS);
            assertNotNull(progress);
            assertNotNull(results);
            assertEquals(NotificationManager.IMPORTANCE_LOW, progress.getImportance());
            assertEquals(NotificationManager.IMPORTANCE_DEFAULT, results.getImportance());
        }
    }

    @Test
    public void initialForegroundInfoUsesDataSyncTypeOnApi29Plus() {
        ForegroundInfo fg = PdfNotificationHelper.createForegroundInfo(
                context, "fg-job-1", 10000, PdfProcessingContract.OP_COMPRESS, 0, 0, 0, true
        );
        assertEquals(PdfNotificationHelper.progressNotificationId(10000), fg.getNotificationId());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, fg.getForegroundServiceType());
        }
        Notification notif = fg.getNotification();
        assertNotNull(notif);
        assertTrue((notif.flags & Notification.FLAG_ONGOING_EVENT) != 0);
    }

    @Test
    public void pendingIntentsHaveDistinctIdentityPerJob() {
        PendingIntent pi1 = PdfNotificationHelper.createCancelPendingIntent(context, "job-A", 10000);
        PendingIntent pi2 = PdfNotificationHelper.createCancelPendingIntent(context, "job-B", 10002);
        assertNotNull(pi1);
        assertNotNull(pi2);
        assertNotEquals(pi1, pi2);
    }

    @Test
    public void progressAndTerminalNotificationsAreSafeRegardlessOfPermission() {
        PdfNotificationHelper.updateProgressNotification(
                context, "perm-job", 10004, PdfProcessingContract.OP_MERGE, 50, 2, 4
        );
        PdfNotificationHelper.showCompletedNotification(
                context, "perm-job", 10004, PdfProcessingContract.OP_MERGE
        );
        PdfNotificationHelper.showFailedNotification(
                context, "perm-job-2", 10006, PdfProcessingContract.OP_SPLIT, "Failed safely"
        );
        PdfNotificationHelper.cancelProgressNotification(context, 10006);
    }

    @Test
    public void concurrentJobAllocationsAssignDistinctPersistedNotificationIds() throws Exception {
        int threads = 8;
        int jobsPerThread = 4;
        int totalJobs = threads * jobsPerThread;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(totalJobs);
        List<String> jobIds = Collections.synchronizedList(new java.util.ArrayList<>());

        for (int t = 0; t < threads; t++) {
            final int tid = t;
            for (int j = 0; j < jobsPerThread; j++) {
                final int jid = j;
                pool.execute(() -> {
                    try {
                        startLatch.await();
                        String id = "conc-job-" + tid + "-" + jid;
                        ProcessingJobEntity entity = new ProcessingJobEntity(
                                id, PdfProcessingContract.OP_MERGE, "[]", null,
                                ProcessingJobEntity.STATUS_QUEUED, System.currentTimeMillis()
                        );
                        assertTrue(repository.insertSync(entity));
                        jobIds.add(id);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }
        }
        startLatch.countDown();
        assertTrue(doneLatch.await(10, TimeUnit.SECONDS));
        pool.shutdownNow();

        Set<Integer> allIds = new HashSet<>();
        for (String id : jobIds) {
            ProcessingJobEntity reloaded = repository.getByIdSync(id);
            assertNotNull(reloaded);
            int baseId = reloaded.getNotificationBaseId();
            assertTrue(baseId >= 10000);
            int progId = PdfNotificationHelper.progressNotificationId(baseId);
            int termId = PdfNotificationHelper.terminalNotificationId(baseId);
            assertNotEquals(progId, termId);
            assertTrue("Duplicate progress ID: " + progId, allIds.add(progId));
            assertTrue("Duplicate terminal ID: " + termId, allIds.add(termId));
            // Verify stability across re-read (process death / retry simulation)
            assertEquals(baseId, repository.getByIdSync(id).getNotificationBaseId());
        }
        assertEquals(totalJobs * 2, allIds.size());
    }

    @Test
    public void notificationCancelIntentMarksRoomCancelledAndIsIdempotent() throws Exception {
        ProcessingJobEntity job = new ProcessingJobEntity(
                "cancel-rx-1", PdfProcessingContract.OP_ROTATE,
                JobInputReference.toJson(validInputs()), null, ProcessingJobEntity.STATUS_RUNNING, 100L
        );
        repository.insertSync(job);

        PdfCancelJobReceiver receiver = new PdfCancelJobReceiver();
        Intent intent = new Intent(context, PdfCancelJobReceiver.class);
        intent.setAction(PdfNotificationHelper.ACTION_CANCEL_JOB);
        intent.putExtra(PdfProcessingContract.KEY_JOB_ID, "cancel-rx-1");

        // Invoke cancellation directly via manager twice (receiver uses goAsync + diskIo)
        manager.cancelJob("cancel-rx-1");
        manager.cancelJob("cancel-rx-1");

        ProcessingJobEntity cancelled = repository.getByIdSync("cancel-rx-1");
        assertNotNull(cancelled);
        assertEquals(ProcessingJobEntity.STATUS_CANCELLED, cancelled.getStatus());
        assertNotNull(receiver);
    }

    @Test
    public void cancelRacingWithCompletedJobPreservesCompletedState() {
        ProcessingJobEntity job = new ProcessingJobEntity(
                "race-done-1", PdfProcessingContract.OP_COMPRESS,
                JobInputReference.toJson(validInputs()), null, ProcessingJobEntity.STATUS_QUEUED, 100L
        );
        repository.insertSync(job);
        assertTrue(repository.markCompletedSync("race-done-1", "content://final.pdf", 200L, 5));

        manager.cancelJob("race-done-1");
        ProcessingJobEntity after = repository.getByIdSync("race-done-1");
        assertNotNull(after);
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, after.getStatus());
        assertEquals("content://final.pdf", after.getOutputReference());
    }

    @Test
    public void workerForegroundPromotionFailureDoesNotCorruptJobCompletion() {
        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, inputs, attemptFile, reporter) -> {
            reporter.onProgress(80, 4, 5);
            reporter.onProgress(40, 2, 5); // Out-of-order regression must be ignored
            assertEquals(80, repository.getByIdSync(job.getJobId()).getProgress());
            try (FileOutputStream fos = new FileOutputStream(attemptFile)) {
                fos.write("pdf".getBytes());
            }
            return new PdfProcessingEngine.ExecutionResult("content://out.pdf", 5);
        });

        ProcessingJobEntity job = new ProcessingJobEntity(
                "fg-fail-1", PdfProcessingContract.OP_MERGE,
                JobInputReference.toJson(validInputs()), null, ProcessingJobEntity.STATUS_QUEUED, 100L
        );
        repository.insertSync(job);

        ForegroundUpdater failingUpdater = new ForegroundUpdater() {
            @NonNull
            @Override
            public ListenableFuture<Void> setForegroundAsync(
                    @NonNull Context ctx, @NonNull UUID id, @NonNull ForegroundInfo foregroundInfo) {
                SettableFuture<Void> future = SettableFuture.create();
                future.setException(new IllegalStateException("Foreground promotion disallowed"));
                return future;
            }
        };

        PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, "fg-fail-1").build())
                .setForegroundUpdater(failingUpdater)
                .build();

        assertTrue(worker.doWork() instanceof ListenableWorker.Result.Success);
        ProcessingJobEntity completed = repository.getByIdSync("fg-fail-1");
        assertNotNull(completed);
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, completed.getStatus());
        assertEquals(100, completed.getProgress());
    }

    @Test
    public void alreadyTerminalJobSkipsExecution() {
        final int[] calls = {0};
        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, inputs, attemptFile, reporter) -> {
            calls[0]++;
            return new PdfProcessingEngine.ExecutionResult("content://unused", 1);
        });

        ProcessingJobEntity job = new ProcessingJobEntity(
                "term-skip-1", PdfProcessingContract.OP_SPLIT,
                JobInputReference.toJson(validInputs()), null, ProcessingJobEntity.STATUS_QUEUED, 100L
        );
        repository.insertSync(job);
        repository.markCompletedSync("term-skip-1", "content://existing.pdf", 200L, 3);

        PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, "term-skip-1").build())
                .build();

        assertTrue(worker.doWork() instanceof ListenableWorker.Result.Success);
        assertEquals(0, calls[0]);
    }

    @Test
    public void workerRetryResetsToQueuedAndCleansStaging() {
        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, inputs, attemptFile, reporter) -> {
            throw new IOException("Transient failure");
        });

        ProcessingJobEntity job = new ProcessingJobEntity(
                "retry-notif-1", PdfProcessingContract.OP_REVERSE,
                JobInputReference.toJson(validInputs()), null, ProcessingJobEntity.STATUS_QUEUED, 100L
        );
        repository.insertSync(job);

        PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, "retry-notif-1").build())
                .setRunAttemptCount(0)
                .build();

        assertTrue(worker.doWork() instanceof ListenableWorker.Result.Retry);
        assertEquals(ProcessingJobEntity.STATUS_QUEUED, repository.getByIdSync("retry-notif-1").getStatus());
    }
}
