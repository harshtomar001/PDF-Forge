package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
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

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@RunWith(AndroidJUnit4.class)
public class DurableOutputAndStorageLifecycleInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobRepository repository;
    private WorkManager workManager;
    private PdfProcessingManager manager;
    private File samplePdf;
    private File corruptFile;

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

        samplePdf = createValidPdf("phase4e_valid_" + System.currentTimeMillis() + ".pdf", 2);
        corruptFile = new File(context.getCacheDir(), "phase4e_corrupt_" + System.currentTimeMillis() + ".pdf");
        try (FileOutputStream fos = new FileOutputStream(corruptFile)) {
            fos.write("NOT_A_PDF_PARTIAL_BYTES".getBytes());
        }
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
        deleteQuietly(samplePdf);
        deleteQuietly(corruptFile);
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
            c.drawText("P" + i, 20f, 50f, paint);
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
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteQuietly(c);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private ProcessingJobEntity insertJob(String jobId, String opType, String status, List<JobInputReference> refs) {
        ProcessingJobEntity entity = new ProcessingJobEntity(
                jobId, opType, JobInputReference.toJson(refs), "{}", status, System.currentTimeMillis()
        );
        assertTrue(repository.insertSync(entity));
        return entity;
    }

    @Test
    public void nonPersistableUriStagingAndRevokedInputFailureCleanup() throws Exception {
        String jobId = UUID.randomUUID().toString();
        String stagedInput = JobInputReference.stageInputCopy(context, jobId, Uri.fromFile(samplePdf), 0);
        File stagedFile = new File(stagedInput);
        assertTrue(stagedFile.exists() && stagedFile.length() > 0);
        JobInputReference.cleanupJobInputs(context, jobId);
        assertFalse(stagedFile.exists());

        // Revoked / unreadable content URI fails cleanly and cleans up staging
        String revokedJobId = UUID.randomUUID().toString();
        List<JobInputReference> revokedRefs = Collections.singletonList(
                new JobInputReference("content://com.example.revoked/doc/999", "revoked.pdf", true, null)
        );
        insertJob(revokedJobId, PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_QUEUED, revokedRefs);

        PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, revokedJobId).build())
                .build();
        ListenableWorker.Result result = worker.startWork().get(10, TimeUnit.SECONDS);
        assertTrue(result instanceof ListenableWorker.Result.Failure);

        ProcessingJobEntity failed = repository.getByIdSync(revokedJobId);
        assertNotNull(failed);
        assertEquals(ProcessingJobEntity.STATUS_FAILED, failed.getStatus());
        assertEquals(PdfProcessingContract.ERR_REVOKED_URI, failed.getErrorCode());
    }

    @Test
    public void atomicOutputPublicationIdempotencyAndInvalidOutputRejection() throws Exception {
        String jobId = UUID.randomUUID().toString();
        File staged1 = JobOutputContract.createAttemptStagingFile(context, jobId, 1, ".pdf");
        try (java.io.FileInputStream fis = new java.io.FileInputStream(samplePdf);
             FileOutputStream fos = new FileOutputStream(staged1)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = fis.read(buf)) > 0) fos.write(buf, 0, len);
        }

        File final1 = JobOutputContract.promoteValidatedPdfToFinal(context, jobId, staged1, "result.pdf");
        assertTrue(JobOutputContract.isValidPublishedPdf(context, final1));
        assertFalse(staged1.exists());
        long originalModified = final1.lastModified();

        // Idempotent retry: promoting again when final1 already exists & is valid preserves final1
        File staged2 = JobOutputContract.createAttemptStagingFile(context, jobId, 2, ".pdf");
        try (FileOutputStream fos = new FileOutputStream(staged2)) {
            fos.write("NEW_ATTEMPT".getBytes());
        }
        File final2 = JobOutputContract.promoteValidatedPdfToFinal(context, jobId, staged2, "result.pdf");
        assertEquals(final1.getAbsolutePath(), final2.getAbsolutePath());
        assertEquals(originalModified, final2.lastModified());
        assertTrue(JobOutputContract.isValidPublishedPdf(context, final2));

        // Corrupt staged output is rejected without creating final output or leaving .publishing_*.tmp
        String badJobId = UUID.randomUUID().toString();
        File badStaged = JobOutputContract.createAttemptStagingFile(context, badJobId, 1, ".pdf");
        try (FileOutputStream fos = new FileOutputStream(badStaged)) {
            fos.write("PARTIAL_CORRUPT".getBytes());
        }
        try {
            JobOutputContract.promoteValidatedPdfToFinal(context, badJobId, badStaged, "bad.pdf");
            fail("Expected IOException for corrupt staged PDF");
        } catch (IOException expected) {
            File badFinal = new File(JobOutputContract.getJobFinalDir(context, badJobId), "bad.pdf");
            File badTemp = new File(JobOutputContract.getJobFinalDir(context, badJobId),
                    JobOutputContract.TEMP_PUBLISHING_PREFIX + "bad.pdf" + JobOutputContract.TEMP_PUBLISHING_SUFFIX);
            assertFalse(badFinal.exists());
            assertFalse(badTemp.exists());
        }

        deleteQuietly(JobOutputContract.getJobFinalDir(context, jobId));
        deleteQuietly(JobOutputContract.getJobFinalDir(context, badJobId));
        JobOutputContract.cleanupJobStaging(context, badJobId);
    }

    @Test
    public void safStreamPublicationRejectsInvalidPdfAndWritesValidPdf() throws Exception {
        File safTarget = new File(context.getCacheDir(), "saf_dest_" + System.currentTimeMillis() + ".pdf");
        try {
            JobOutputContract.publishToSafUri(context, corruptFile, Uri.fromFile(safTarget));
            fail("Expected IOException for corrupt source PDF");
        } catch (IOException expected) {
            assertFalse(safTarget.exists());
        }

        JobOutputContract.publishToSafUri(context, samplePdf, Uri.fromFile(safTarget));
        assertTrue(JobOutputContract.isValidPublishedPdf(context, safTarget));
        deleteQuietly(safTarget);
    }

    @Test
    public void interruptedPublicationReconcilesAllBoundaries() throws Exception {
        List<JobInputReference> refs = Collections.singletonList(
                new JobInputReference(Uri.fromFile(samplePdf).toString(), "sample.pdf", false, samplePdf.getAbsolutePath())
        );

        // 1. Partial/corrupt temp output -> INCOMPLETE_TEMP_OUTPUT, temp deleted, job stays QUEUED
        String partialJobId = UUID.randomUUID().toString();
        insertJob(partialJobId, PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_RUNNING, refs);
        File partialStaged = JobOutputContract.createAttemptStagingFile(context, partialJobId, 1, ".pdf");
        try (FileOutputStream fos = new FileOutputStream(partialStaged)) {
            fos.write("PARTIAL".getBytes());
        }
        repository.updateTempOutputPathSync(partialJobId, partialStaged.getAbsolutePath());
        ProcessingJobEntity partialEntity = repository.getByIdSync(partialJobId);
        assertEquals(
                JobOutputContract.ReconciliationState.INCOMPLETE_TEMP_OUTPUT,
                JobOutputContract.reconcileInterruptedPublication(context, repository, partialEntity)
        );
        assertFalse(partialStaged.exists());
        assertFalse(repository.getByIdSync(partialJobId).isTerminal());

        // 2. Engine finished writing valid staged PDF, died before publication -> RECOVERABLE_STAGED_OUTPUT -> COMPLETED
        String stagedOkJobId = UUID.randomUUID().toString();
        insertJob(stagedOkJobId, PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_RUNNING, refs);
        File validStaged = JobOutputContract.createAttemptStagingFile(context, stagedOkJobId, 1, ".pdf");
        try (java.io.FileInputStream fis = new java.io.FileInputStream(samplePdf);
             FileOutputStream fos = new FileOutputStream(validStaged)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = fis.read(buf)) > 0) fos.write(buf, 0, len);
        }
        repository.updateTempOutputPathSync(stagedOkJobId, validStaged.getAbsolutePath());
        assertEquals(
                JobOutputContract.ReconciliationState.RECOVERABLE_STAGED_OUTPUT,
                JobOutputContract.reconcileInterruptedPublication(context, repository, repository.getByIdSync(stagedOkJobId))
        );
        ProcessingJobEntity recovered = repository.getByIdSync(stagedOkJobId);
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, recovered.getStatus());
        assertNotNull(recovered.getOutputReference());

        // 3. Publication succeeded before Room update; worker retry reconciles without re-running engine
        String pubOkJobId = UUID.randomUUID().toString();
        insertJob(pubOkJobId, PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_RUNNING, refs);
        File finalDir = JobOutputContract.getJobFinalDir(context, pubOkJobId);
        assertTrue(finalDir.mkdirs() || finalDir.exists());
        File prePublished = new File(finalDir, "pre_published.pdf");
        try (java.io.FileInputStream fis = new java.io.FileInputStream(samplePdf);
             FileOutputStream fos = new FileOutputStream(prePublished)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = fis.read(buf)) > 0) fos.write(buf, 0, len);
        }
        AtomicBoolean engineCalled = new AtomicBoolean(false);
        PdfProcessingEngine.Registry.setEngineForTest((ctx, j, in, out, rep) -> {
            engineCalled.set(true);
            return new PdfProcessingEngine.ExecutionResult("", 0);
        });
        PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, pubOkJobId).build())
                .build();
        ListenableWorker.Result workerRes = worker.startWork().get(10, TimeUnit.SECONDS);
        assertTrue(workerRes instanceof ListenableWorker.Result.Success);
        assertFalse(engineCalled.get());
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, repository.getByIdSync(pubOkJobId).getStatus());

        deleteQuietly(JobOutputContract.getJobFinalDir(context, stagedOkJobId));
        deleteQuietly(JobOutputContract.getJobFinalDir(context, pubOkJobId));
    }

    @Test
    public void cleanupProtectsActiveAndCompletedJobsAndRespectsOrphanAge() throws Exception {
        List<JobInputReference> refs = Collections.singletonList(
                new JobInputReference(Uri.fromFile(samplePdf).toString(), "sample.pdf", false, samplePdf.getAbsolutePath())
        );

        String activeId = UUID.randomUUID().toString();
        String completedId = UUID.randomUUID().toString();
        String failedId = UUID.randomUUID().toString();
        String freshOrphanId = "orphan_fresh_" + UUID.randomUUID();
        String oldOrphanId = "orphan_old_" + UUID.randomUUID();

        insertJob(activeId, PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_RUNNING, refs);
        insertJob(completedId, PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_COMPLETED, refs);
        insertJob(failedId, PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_FAILED, refs);

        File activeStaging = JobOutputContract.createAttemptStagingFile(context, activeId, 1, ".pdf");
        try (FileOutputStream fos = new FileOutputStream(activeStaging)) { fos.write(1); }

        File completedStaging = JobOutputContract.createAttemptStagingFile(context, completedId, 1, ".pdf");
        try (FileOutputStream fos = new FileOutputStream(completedStaging)) { fos.write(1); }
        File completedFinalDir = JobOutputContract.getJobFinalDir(context, completedId);
        assertTrue(completedFinalDir.mkdirs() || completedFinalDir.exists());
        File completedFinal = new File(completedFinalDir, "done.pdf");
        try (FileOutputStream fos = new FileOutputStream(completedFinal)) { fos.write(1); }
        File completedTempPub = new File(completedFinalDir, JobOutputContract.TEMP_PUBLISHING_PREFIX + "done.pdf" + JobOutputContract.TEMP_PUBLISHING_SUFFIX);
        try (FileOutputStream fos = new FileOutputStream(completedTempPub)) { fos.write(1); }

        File failedStaging = JobOutputContract.createAttemptStagingFile(context, failedId, 1, ".pdf");
        try (FileOutputStream fos = new FileOutputStream(failedStaging)) { fos.write(1); }

        File freshOrphanDir = JobOutputContract.getJobStagingDir(context, freshOrphanId);
        assertTrue(freshOrphanDir.mkdirs());
        File oldOrphanDir = JobOutputContract.getJobStagingDir(context, oldOrphanId);
        assertTrue(oldOrphanDir.mkdirs());
        assertTrue(oldOrphanDir.setLastModified(System.currentTimeMillis() - 60_000L));

        JobStorageLifecycleManager.cleanupAbandonedFiles(context, repository, 30_000L);

        assertTrue(activeStaging.exists());
        assertFalse(completedStaging.exists());
        assertTrue(completedFinal.exists());
        assertFalse(completedTempPub.exists());
        assertFalse(failedStaging.exists());
        assertTrue(freshOrphanDir.exists());
        assertFalse(oldOrphanDir.exists());

        deleteQuietly(activeStaging.getParentFile());
        deleteQuietly(completedFinalDir);
        deleteQuietly(freshOrphanDir);
    }

    @Test
    public void cancelOneJobPreservesSharedInputForSiblingJob() throws Exception {
        String sharedUri = Uri.fromFile(samplePdf).toString();
        List<JobInputReference> refs = Collections.singletonList(
                new JobInputReference(sharedUri, "shared.pdf", false, samplePdf.getAbsolutePath())
        );

        String jobA = UUID.randomUUID().toString();
        String jobB = UUID.randomUUID().toString();
        insertJob(jobA, PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_QUEUED, refs);
        insertJob(jobB, PdfProcessingContract.OP_REVERSE, ProcessingJobEntity.STATUS_RUNNING, refs);

        manager.cancelJob(jobA);

        assertEquals(ProcessingJobEntity.STATUS_CANCELLED, repository.getByIdSync(jobA).getStatus());
        assertEquals(ProcessingJobEntity.STATUS_RUNNING, repository.getByIdSync(jobB).getStatus());
        // Shared source file remains readable for sibling job B
        assertTrue(samplePdf.exists() && samplePdf.canRead());
    }
}
