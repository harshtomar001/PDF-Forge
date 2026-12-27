package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.Configuration;
import androidx.work.Data;
import androidx.work.ListenableWorker;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.testing.SynchronousExecutor;
import androidx.work.testing.TestListenableWorkerBuilder;
import androidx.work.testing.WorkManagerTestInitHelper;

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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class PdfProcessingWorkerInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobRepository repository;
    private WorkManager workManager;
    private PdfProcessingManager manager;
    private File sampleInputFile;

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

        sampleInputFile = new File(context.getCacheDir(), "phase4b_test_input_" + System.currentTimeMillis() + ".pdf");
        try (FileOutputStream fos = new FileOutputStream(sampleInputFile)) {
            fos.write("%PDF-1.4\n1 0 obj<<>>endobj\n".getBytes());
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
        if (sampleInputFile != null && sampleInputFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            sampleInputFile.delete();
        }
    }

    private List<JobInputReference> validInputs() {
        return Collections.singletonList(
                new JobInputReference("", "test.pdf", false, sampleInputFile.getAbsolutePath())
        );
    }

    @Test
    public void missingJobIdAndMissingRecordFailCleanly() {
        PdfProcessingWorker missingIdWorker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .build();
        assertTrue(missingIdWorker.doWork() instanceof ListenableWorker.Result.Failure);

        PdfProcessingWorker missingRecordWorker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, "nonexistent").build())
                .build();
        assertTrue(missingRecordWorker.doWork() instanceof ListenableWorker.Result.Failure);
    }

    @Test
    public void workerCompletesReportsProgressAndCleansStaging() {
        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, inputs, attemptFile, reporter) -> {
            reporter.onProgress(50, 1, 2);
            try (FileOutputStream fos = new FileOutputStream(attemptFile)) {
                fos.write("done".getBytes());
            }
            File finalFile = JobOutputContract.promoteStagingToFinal(ctx, job.getJobId(), attemptFile, "out.pdf");
            reporter.onProgress(100, 2, 2);
            return new PdfProcessingEngine.ExecutionResult(
                    JobOutputContract.toFileProviderUriString(ctx, finalFile), 2
            );
        });

        String jobId = manager.enqueueHeavyJobWithId("job-ok", PdfProcessingContract.OP_ROTATE, validInputs(), null);
        ProcessingJobEntity completed = repository.getByIdSync(jobId);
        assertNotNull(completed);
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, completed.getStatus());
        assertEquals(100, completed.getProgress());
        assertFalse(JobOutputContract.getJobStagingDir(context, jobId).exists());
    }

    @Test
    public void duplicateJobSchedulingIsIgnored() {
        final int[] executions = {0};
        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, inputs, attemptFile, reporter) -> {
            executions[0]++;
            try (FileOutputStream fos = new FileOutputStream(attemptFile)) {
                fos.write("ok".getBytes());
            }
            return new PdfProcessingEngine.ExecutionResult("content://out", 1);
        });

        manager.enqueueHeavyJobWithId("dup-1", PdfProcessingContract.OP_MERGE, validInputs(), null);
        manager.enqueueHeavyJobWithId("dup-1", PdfProcessingContract.OP_MERGE, validInputs(), null);
        assertEquals(1, executions[0]);
    }

    @Test
    public void revokedSafPermissionFailsFastWithoutRetry() {
        List<JobInputReference> revoked = Collections.singletonList(
                new JobInputReference("content://com.example.revoked/file.pdf", "revoked.pdf", false, null)
        );
        String jobId = manager.enqueueHeavyJobWithId("job-revoked", PdfProcessingContract.OP_SPLIT, revoked, null);
        ProcessingJobEntity entity = repository.getByIdSync(jobId);
        assertNotNull(entity);
        assertEquals(ProcessingJobEntity.STATUS_FAILED, entity.getStatus());
        assertEquals(PdfProcessingContract.ERR_REVOKED_URI, entity.getErrorCode());
    }

    @Test
    public void transientIoTriggersRetryAndPermanentFailureStops() {
        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, inputs, attemptFile, reporter) -> {
            throw new IOException("Transient disk glitch");
        });

        ProcessingJobEntity retryJob = new ProcessingJobEntity(
                "job-retry", PdfProcessingContract.OP_COMPRESS,
                JobInputReference.toJson(validInputs()), null, ProcessingJobEntity.STATUS_QUEUED, 100L
        );
        repository.insertSync(retryJob);

        PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, "job-retry").build())
                .setRunAttemptCount(0)
                .build();
        assertTrue(worker.doWork() instanceof ListenableWorker.Result.Retry);
        assertEquals(ProcessingJobEntity.STATUS_QUEUED, repository.getByIdSync("job-retry").getStatus());

        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, inputs, attemptFile, reporter) -> {
            throw new PdfProcessingEngine.PermanentProcessingException(
                    PdfProcessingContract.ERR_CORRUPT_PDF, "Bad PDF"
            );
        });
        String failId = manager.enqueueHeavyJobWithId("job-perm-fail", PdfProcessingContract.OP_REVERSE, validInputs(), null);
        assertEquals(ProcessingJobEntity.STATUS_FAILED, repository.getByIdSync(failId).getStatus());
        assertEquals(PdfProcessingContract.ERR_CORRUPT_PDF, repository.getByIdSync(failId).getErrorCode());
    }

    @Test
    public void explicitCancellationAndRecoverableStopAreDistinguished() {
        ProcessingJobEntity job = new ProcessingJobEntity(
                "job-cancel-test", PdfProcessingContract.OP_EXTRACT_IMAGES,
                JobInputReference.toJson(validInputs()), null, ProcessingJobEntity.STATUS_QUEUED, 100L
        );
        repository.insertSync(job);
        manager.cancelJob("job-cancel-test");

        PdfProcessingWorker cancelledWorker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, "job-cancel-test").build())
                .build();
        assertTrue(cancelledWorker.doWork() instanceof ListenableWorker.Result.Failure);
        assertEquals(ProcessingJobEntity.STATUS_CANCELLED, repository.getByIdSync("job-cancel-test").getStatus());
    }

    @Test
    public void sharedHeavyQueueRunsSequentiallyAndFailureDoesNotBlockNextJob() throws Exception {
        List<String> executionOrder = new ArrayList<>();
        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, inputs, attemptFile, reporter) -> {
            executionOrder.add(job.getJobId());
            if ("q-fail".equals(job.getJobId())) {
                throw new PdfProcessingEngine.PermanentProcessingException(
                        PdfProcessingContract.ERR_CORRUPT_PDF, "Corrupt"
                );
            }
            try (FileOutputStream fos = new FileOutputStream(attemptFile)) {
                fos.write("ok".getBytes());
            }
            return new PdfProcessingEngine.ExecutionResult("content://ok/" + job.getJobId(), 1);
        });

        manager.enqueueHeavyJobWithId("q-fail", PdfProcessingContract.OP_MERGE, validInputs(), null);
        manager.enqueueHeavyJobWithId("q-next", PdfProcessingContract.OP_COMPRESS, validInputs(), null);

        List<WorkInfo> infos = workManager.getWorkInfosForUniqueWork(PdfProcessingContract.HEAVY_QUEUE_WORK_NAME)
                .get(5, TimeUnit.SECONDS);
        assertNotNull(infos);
        assertEquals("q-fail", executionOrder.get(0));
        assertEquals("q-next", executionOrder.get(1));
        assertEquals(ProcessingJobEntity.STATUS_FAILED, repository.getByIdSync("q-fail").getStatus());
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, repository.getByIdSync("q-next").getStatus());
    }

    @Test
    public void interruptedPublicationReconcilesCompletedOutputIdempotently() throws Exception {
        ProcessingJobEntity job = new ProcessingJobEntity(
                "job-reconcile", PdfProcessingContract.OP_IMAGE_TO_PDF,
                JobInputReference.toJson(validInputs()), null, ProcessingJobEntity.STATUS_RUNNING, 100L
        );
        job.setTotalPages(3);
        repository.insertSync(job);

        File finalDir = JobOutputContract.getJobFinalDir(context, "job-reconcile");
        assertTrue(finalDir.mkdirs() || finalDir.exists());
        File finalFile = new File(finalDir, "result.pdf");
        try (FileOutputStream fos = new FileOutputStream(finalFile)) {
            fos.write("%PDF-1.4".getBytes());
        }

        boolean reconciled = JobOutputContract.reconcileInterruptedPublication(
                context, repository, job, "result.pdf"
        );
        assertTrue(reconciled);
        ProcessingJobEntity updated = repository.getByIdSync("job-reconcile");
        assertNotNull(updated);
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, updated.getStatus());
        assertNotNull(updated.getOutputReference());

        // Terminal COMPLETED state and published final file must not be overwritten by late cancelJob()
        manager.cancelJob("job-reconcile");
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, repository.getByIdSync("job-reconcile").getStatus());
        assertTrue(finalFile.exists());
    }

    @Test
    public void unexpectedRuntimeExceptionMarksFailedAndCleansStaging() {
        PdfProcessingEngine.Registry.setEngineForTest((ctx, job, inputs, attemptFile, reporter) -> {
            throw new IllegalStateException("Simulated unexpected runtime failure");
        });

        String jobId = manager.enqueueHeavyJobWithId("job-runtime-ex", PdfProcessingContract.OP_MERGE, validInputs(), null);
        ProcessingJobEntity failed = repository.getByIdSync(jobId);
        assertNotNull(failed);
        assertEquals(ProcessingJobEntity.STATUS_FAILED, failed.getStatus());
        assertFalse(JobOutputContract.getJobStagingDir(context, jobId).exists());
    }
}
