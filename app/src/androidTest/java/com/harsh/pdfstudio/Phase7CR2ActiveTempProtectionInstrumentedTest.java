package com.harsh.pdfstudio;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.processing.JobStorageLifecycleManager;
import com.harsh.pdfstudio.processing.PdfProcessingContract;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class Phase7CR2ActiveTempProtectionInstrumentedTest {

    private Context appContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Test
    public void cleanupAbandonedFiles_preservesAgedSharedTempFiles_whileJobIsRunningOrQueued() throws Exception {
        Context ctx = appContext();
        ProcessingJobRepository repo = ProcessingJobRepository.getInstance(ctx);
        String jobId = "p7cr2_active_" + System.currentTimeMillis();

        // Ensure no unrelated stale active jobs pollute the test state
        List<ProcessingJobEntity> preExisting = repo.getActiveJobsSync();
        for (ProcessingJobEntity stale : preExisting) {
            repo.markCancelledSync(stale.getJobId(), System.currentTimeMillis());
        }

        File oldRawTemp = new File(ctx.getCacheDir(), "cmp_in_p7cr2_" + System.currentTimeMillis() + ".pdf");
        File sharedCacheDir = new File(ctx.getCacheDir(), "shared_cache");
        if (!sharedCacheDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            sharedCacheDir.mkdirs();
        }
        File oldSharedTemp = new File(sharedCacheDir, "pg_1_splt_p7cr2_" + System.currentTimeMillis() + ".pdf");

        try {
            try (FileOutputStream fos = new FileOutputStream(oldRawTemp)) {
                fos.write("%PDF-1.4\n".getBytes());
            }
            try (FileOutputStream fos = new FileOutputStream(oldSharedTemp)) {
                fos.write("%PDF-1.4\n".getBytes());
            }
            long thirtyMinutesAgo = System.currentTimeMillis() - (30L * 60L * 1000L);
            //noinspection ResultOfMethodCallIgnored
            oldRawTemp.setLastModified(thirtyMinutesAgo);
            //noinspection ResultOfMethodCallIgnored
            oldSharedTemp.setLastModified(thirtyMinutesAgo);

            ProcessingJobEntity runningJob = new ProcessingJobEntity(
                    jobId,
                    PdfProcessingContract.OP_COMPRESS,
                    "[]",
                    "{}",
                    ProcessingJobEntity.STATUS_RUNNING,
                    thirtyMinutesAgo
            );
            repo.insertSync(runningJob);

            JobStorageLifecycleManager.cleanupAbandonedFiles(ctx, repo, 15L * 60L * 1000L);
            assertTrue("Aged raw cache temp file must survive while RUNNING job exists", oldRawTemp.exists());
            assertTrue("Aged shared_cache temp file must survive while RUNNING job exists", oldSharedTemp.exists());

            assertTrue(repo.markQueuedForRetrySync(jobId, null));
            JobStorageLifecycleManager.cleanupAbandonedFiles(ctx, repo, 15L * 60L * 1000L);
            assertTrue("Aged raw cache temp file must survive while QUEUED job exists", oldRawTemp.exists());
            assertTrue("Aged shared_cache temp file must survive while QUEUED job exists", oldSharedTemp.exists());

            assertTrue(repo.markCompletedSync(jobId, "content://dummy/out.pdf", System.currentTimeMillis(), 1));
            JobStorageLifecycleManager.cleanupAbandonedFiles(ctx, repo, 15L * 60L * 1000L);
            assertFalse("Aged raw cache temp file should be cleaned once no active job exists", oldRawTemp.exists());
            assertFalse("Aged shared_cache temp file should be cleaned once no active job exists", oldSharedTemp.exists());
        } finally {
            repo.markCancelledSync(jobId, System.currentTimeMillis());
            //noinspection ResultOfMethodCallIgnored
            oldRawTemp.delete();
            //noinspection ResultOfMethodCallIgnored
            oldSharedTemp.delete();
        }
    }

    @Test
    public void cleanupAbandonedFiles_preservesActiveStagingWhileCleaningTerminalStaging() throws Exception {
        Context ctx = appContext();
        ProcessingJobRepository repo = ProcessingJobRepository.getInstance(ctx);
        long now = System.currentTimeMillis();
        String activeJobId = "p7cr2_stg_active_" + now;
        String terminalJobId = "p7cr2_stg_done_" + now;

        File stagingRoot = new File(ctx.getCacheDir(), "job_staging");
        File activeDir = new File(stagingRoot, activeJobId);
        File terminalDir = new File(stagingRoot, terminalJobId);
        //noinspection ResultOfMethodCallIgnored
        activeDir.mkdirs();
        //noinspection ResultOfMethodCallIgnored
        terminalDir.mkdirs();

        File activeFile = new File(activeDir, "work.pdf");
        File terminalFile = new File(terminalDir, "work.pdf");
        try {
            try (FileOutputStream fos = new FileOutputStream(activeFile)) {
                fos.write("%PDF-1.4\n".getBytes());
            }
            try (FileOutputStream fos = new FileOutputStream(terminalFile)) {
                fos.write("%PDF-1.4\n".getBytes());
            }

            repo.insertSync(new ProcessingJobEntity(
                    activeJobId,
                    PdfProcessingContract.OP_MERGE,
                    "[]",
                    "{}",
                    ProcessingJobEntity.STATUS_RUNNING,
                    now
            ));
            repo.insertSync(new ProcessingJobEntity(
                    terminalJobId,
                    PdfProcessingContract.OP_MERGE,
                    "[]",
                    "{}",
                    ProcessingJobEntity.STATUS_COMPLETED,
                    now
            ));

            JobStorageLifecycleManager.cleanupAbandonedFiles(ctx, repo, 15L * 60L * 1000L);
            assertTrue("Active job staging must remain intact", activeFile.exists());
            assertFalse("Terminal job staging must be cleaned even while another job is active", terminalDir.exists());
        } finally {
            repo.markCancelledSync(activeJobId, System.currentTimeMillis());
            //noinspection ResultOfMethodCallIgnored
            activeFile.delete();
            //noinspection ResultOfMethodCallIgnored
            activeDir.delete();
            //noinspection ResultOfMethodCallIgnored
            terminalFile.delete();
            //noinspection ResultOfMethodCallIgnored
            terminalDir.delete();
        }
    }

    @Test
    public void cleanupAbandonedFiles_serializesWithInFlightRegistrationAndJobInsert() throws Exception {
        Context ctx = appContext();
        ProcessingJobRepository repo = ProcessingJobRepository.getInstance(ctx);
        for (ProcessingJobEntity stale : repo.getActiveJobsSync()) {
            repo.markCancelledSync(stale.getJobId(), System.currentTimeMillis());
        }

        String jobId = "p7cr3_race_" + System.currentTimeMillis();
        CountDownLatch enteredCriticalSection = new CountDownLatch(1);
        CountDownLatch releaseCleanup = new CountDownLatch(1);
        AtomicBoolean insertFinishedDuringCleanup = new AtomicBoolean(false);

        JobStorageLifecycleManager.setCleanupTestHookForTest(() -> {
            enteredCriticalSection.countDown();
            try {
                assertTrue(releaseCleanup.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> cleanupFuture = pool.submit(() ->
                    JobStorageLifecycleManager.cleanupAbandonedFiles(ctx, repo, 15L * 60L * 1000L)
            );
            assertTrue(enteredCriticalSection.await(5, TimeUnit.SECONDS));

            Future<?> enqueueFuture = pool.submit(() -> {
                JobStorageLifecycleManager.beginInFlightJobRegistration(jobId);
                try {
                    ProcessingJobEntity entity = new ProcessingJobEntity(
                            jobId,
                            PdfProcessingContract.OP_COMPRESS,
                            "[]",
                            "{}",
                            ProcessingJobEntity.STATUS_QUEUED,
                            System.currentTimeMillis()
                    );
                    assertTrue(JobStorageLifecycleManager.insertJobIfAbsentUnderLock(repo, entity));
                    insertFinishedDuringCleanup.set(true);
                } finally {
                    JobStorageLifecycleManager.endInFlightJobRegistration(jobId);
                }
            });

            Thread.sleep(80);
            assertFalse("Job registration must wait for cleanup critical section", insertFinishedDuringCleanup.get());

            releaseCleanup.countDown();
            cleanupFuture.get(5, TimeUnit.SECONDS);
            enqueueFuture.get(5, TimeUnit.SECONDS);
            assertTrue(insertFinishedDuringCleanup.get());
        } finally {
            JobStorageLifecycleManager.setCleanupTestHookForTest(null);
            JobStorageLifecycleManager.endInFlightJobRegistration(jobId);
            repo.markCancelledSync(jobId, System.currentTimeMillis());
            pool.shutdownNow();
        }
    }
}
