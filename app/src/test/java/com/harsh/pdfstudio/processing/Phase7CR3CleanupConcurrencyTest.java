package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Deterministic JVM concurrency tests for Phase 7C-R3 shared temporary-file cleanup
 * vs. job registration, enqueue, activation, and temporary-file ownership.
 */
public class Phase7CR3CleanupConcurrencyTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private static final long ORPHAN_AGE_MS = 15L * 60L * 1000L;

    private static final class InMemoryJobStore implements JobStorageLifecycleManager.ActiveJobStore {
        private final Map<String, ProcessingJobEntity> jobs = new ConcurrentHashMap<>();

        @NonNull
        @Override
        public List<ProcessingJobEntity> getActiveJobsSync() {
            List<ProcessingJobEntity> active = new ArrayList<>();
            for (ProcessingJobEntity e : jobs.values()) {
                if (!e.isTerminal()) {
                    active.add(e);
                }
            }
            return active;
        }

        @Nullable
        @Override
        public ProcessingJobEntity getByIdSync(@NonNull String jobId) {
            return jobs.get(jobId);
        }

        @Override
        public boolean insertJobSync(@NonNull ProcessingJobEntity entity) {
            return jobs.putIfAbsent(entity.getJobId(), entity) == null;
        }

        void markTerminal(@NonNull String jobId, @NonNull String status) {
            ProcessingJobEntity e = jobs.get(jobId);
            if (e != null) {
                e.setStatus(status);
            }
        }
    }

    @After
    public void tearDown() {
        JobStorageLifecycleManager.setCleanupTestHookForTest(null);
    }

    private File createAgedFile(File dir, String name) throws Exception {
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File f = new File(dir, name);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
        //noinspection ResultOfMethodCallIgnored
        f.setLastModified(System.currentTimeMillis() - (30L * 60L * 1000L));
        return f;
    }

    /**
     * Scenario A: Cleanup starts before enqueue, pauses after checking Room and before deletion.
     * Enqueue/registration must block on SHARED_TEMP_CLEANUP_LOCK until cleanup exits its
     * critical section; it cannot enter a state where cleanup deletes its newly registered file.
     */
    @Test
    public void scenarioA_cleanupStartsBeforeEnqueue_enqueueBlocksUntilCleanupCriticalSectionCompletes() throws Exception {
        File cacheDir = tempFolder.newFolder("cacheA");
        File filesDir = tempFolder.newFolder("filesA");
        InMemoryJobStore store = new InMemoryJobStore();

        File agedOrphan = createAgedFile(cacheDir, "cmp_in_orphan.pdf");
        CountDownLatch cleanupInsideCriticalSection = new CountDownLatch(1);
        CountDownLatch releaseCleanup = new CountDownLatch(1);
        AtomicBoolean enqueueCompletedDuringCleanup = new AtomicBoolean(false);
        AtomicBoolean enqueueStarted = new AtomicBoolean(false);

        JobStorageLifecycleManager.setCleanupTestHookForTest(() -> {
            cleanupInsideCriticalSection.countDown();
            try {
                assertTrue("Timed out waiting to release cleanup", releaseCleanup.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> cleanupFuture = pool.submit(() ->
                    JobStorageLifecycleManager.cleanupAbandonedFilesInternal(
                            cacheDir, filesDir, "com.harsh.pdfstudio", Collections.emptySet(), store, ORPHAN_AGE_MS
                    )
            );

            assertTrue(cleanupInsideCriticalSection.await(5, TimeUnit.SECONDS));

            Future<?> enqueueFuture = pool.submit(() -> {
                enqueueStarted.set(true);
                ProcessingJobEntity job = new ProcessingJobEntity(
                        "job_a", PdfProcessingContract.OP_COMPRESS, "[]", "{}",
                        ProcessingJobEntity.STATUS_QUEUED, System.currentTimeMillis()
                );
                assertTrue(JobStorageLifecycleManager.insertJobIfAbsentUnderLock(store, job));
                enqueueCompletedDuringCleanup.set(true);
            });

            // Yield briefly to confirm enqueue is blocked on SHARED_TEMP_CLEANUP_LOCK while cleanup is paused
            Thread.sleep(80);
            assertTrue(enqueueStarted.get());
            assertFalse("Enqueue must block while cleanup holds SHARED_TEMP_CLEANUP_LOCK", enqueueCompletedDuringCleanup.get());

            releaseCleanup.countDown();
            cleanupFuture.get(5, TimeUnit.SECONDS);
            enqueueFuture.get(5, TimeUnit.SECONDS);

            assertFalse("Aged unowned orphan should be cleaned by the earlier sweep", agedOrphan.exists());
            assertTrue("Enqueue must complete cleanly once cleanup releases the lock", enqueueCompletedDuringCleanup.get());
            assertFalse("Enqueued job must now be active in store", store.getActiveJobsSync().isEmpty());
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Scenario B & C: Job registration / shared temp file ownership starts before cleanup.
     * Cleanup must respect both in-flight registration and explicit shared temp file registration.
     */
    @Test
    public void scenarioBC_enqueueAndTempOwnershipBeforeCleanup_preservesRequiredFiles() throws Exception {
        File cacheDir = tempFolder.newFolder("cacheBC");
        File filesDir = tempFolder.newFolder("filesBC");
        InMemoryJobStore store = new InMemoryJobStore();

        File sharedDir = new File(cacheDir, "shared_cache");
        File agedShared = createAgedFile(sharedDir, "pg_1_splt_in_use.pdf");
        File agedCmp = createAgedFile(cacheDir, "cmp_in_owned.pdf");

        String jobId = "job_bc";
        JobStorageLifecycleManager.beginInFlightJobRegistration(jobId);
        JobStorageLifecycleManager.registerProtectedSharedTempFile(agedCmp);
        try {
            // While in-flight registration is active (even before Room insert), cleanup skips shared sweep
            JobStorageLifecycleManager.cleanupAbandonedFilesInternal(
                    cacheDir, filesDir, "com.harsh.pdfstudio", Collections.emptySet(), store, ORPHAN_AGE_MS
            );
            assertTrue("In-flight registration must protect shared_cache file", agedShared.exists());
            assertTrue("In-flight registration must protect cmp_in file", agedCmp.exists());

            // Insert QUEUED job under lock, then end in-flight registration
            ProcessingJobEntity job = new ProcessingJobEntity(
                    jobId, PdfProcessingContract.OP_COMPRESS, "[]", "{}",
                    ProcessingJobEntity.STATUS_QUEUED, System.currentTimeMillis()
            );
            assertTrue(JobStorageLifecycleManager.insertJobIfAbsentUnderLock(store, job));
            JobStorageLifecycleManager.endInFlightJobRegistration(jobId);

            // Cleanup still preserves both because job is QUEUED
            JobStorageLifecycleManager.cleanupAbandonedFilesInternal(
                    cacheDir, filesDir, "com.harsh.pdfstudio", Collections.emptySet(), store, ORPHAN_AGE_MS
            );
            assertTrue(agedShared.exists());
            assertTrue(agedCmp.exists());

            // Even after job completes, explicitly registered shared temp file remains protected until unregistered
            store.markTerminal(jobId, ProcessingJobEntity.STATUS_COMPLETED);
            JobStorageLifecycleManager.cleanupAbandonedFilesInternal(
                    cacheDir, filesDir, "com.harsh.pdfstudio", Collections.emptySet(), store, ORPHAN_AGE_MS
            );
            assertFalse("Unregistered shared_cache file should be cleaned after completion", agedShared.exists());
            assertTrue("Explicitly owned cmp_in file must survive until unregistered", agedCmp.exists());

            JobStorageLifecycleManager.unregisterProtectedSharedTempFile(agedCmp);
            JobStorageLifecycleManager.cleanupAbandonedFilesInternal(
                    cacheDir, filesDir, "com.harsh.pdfstudio", Collections.emptySet(), store, ORPHAN_AGE_MS
            );
            assertFalse("Unregistered cmp_in file should be cleaned once no longer owned", agedCmp.exists());
        } finally {
            JobStorageLifecycleManager.endInFlightJobRegistration(jobId);
            JobStorageLifecycleManager.unregisterProtectedSharedTempFile(agedCmp);
        }
    }

    /**
     * Scenario D, E, F & G: Active QUEUED/RUNNING protection, terminal resumption,
     * overlapping concurrent cleanups, and per-job staging + downloaded-path isolation.
     */
    @Test
    public void scenarioDEFG_activeAndTerminalCleanup_concurrentSweeps_andIsolation() throws Exception {
        File cacheDir = tempFolder.newFolder("cacheDEFG");
        File filesDir = tempFolder.newFolder("filesDEFG");
        InMemoryJobStore store = new InMemoryJobStore();

        File agedRaw = createAgedFile(cacheDir, "input_old.pdf");
        File downloadedFile = createAgedFile(cacheDir, "cmp_in_downloaded.pdf");
        Set<String> downloadedPaths = Collections.singleton(downloadedFile.getAbsolutePath());

        File activeStaging = new File(cacheDir, "job_staging/active_job");
        File terminalStaging = new File(cacheDir, "job_staging/terminal_job");
        createAgedFile(activeStaging, "staged.pdf");
        createAgedFile(terminalStaging, "staged.pdf");

        store.insertJobSync(new ProcessingJobEntity(
                "active_job", PdfProcessingContract.OP_MERGE, "[]", "{}",
                ProcessingJobEntity.STATUS_RUNNING, System.currentTimeMillis()
        ));
        store.insertJobSync(new ProcessingJobEntity(
                "terminal_job", PdfProcessingContract.OP_MERGE, "[]", "{}",
                ProcessingJobEntity.STATUS_CANCELLED, System.currentTimeMillis()
        ));

        // Concurrent overlapping cleanups while active_job is RUNNING
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                futures.add(pool.submit(() ->
                        JobStorageLifecycleManager.cleanupAbandonedFilesInternal(
                                cacheDir, filesDir, "com.harsh.pdfstudio", downloadedPaths, store, ORPHAN_AGE_MS
                        )
                ));
            }
            for (Future<?> f : futures) {
                f.get(5, TimeUnit.SECONDS);
            }

            assertTrue("Aged raw temp must survive while RUNNING job exists", agedRaw.exists());
            assertTrue("Active job staging must survive", activeStaging.exists());
            assertFalse("Terminal job staging must be cleaned independently", terminalStaging.exists());
            assertTrue("Downloaded file must remain protected", downloadedFile.exists());

            // Transition active_job to COMPLETED -> aged raw temp is cleaned, downloaded stays
            store.markTerminal("active_job", ProcessingJobEntity.STATUS_COMPLETED);
            JobStorageLifecycleManager.cleanupAbandonedFilesInternal(
                    cacheDir, filesDir, "com.harsh.pdfstudio", downloadedPaths, store, ORPHAN_AGE_MS
            );
            assertFalse("Aged raw temp must be cleaned once all jobs are terminal", agedRaw.exists());
            assertTrue("Downloaded file must remain protected even after all jobs complete", downloadedFile.exists());
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Phase 7C-R3-R1: Atomic createProtectedTempFile + ref-counted multi-owner protection
     * + zero stale path accumulation across repeated operations.
     */
    @Test
    public void ownershipLifecycle_refCountingAndBoundedCleanup_noStaleAccumulation() throws Exception {
        File cacheDir = tempFolder.newFolder("cacheR1");
        File filesDir = tempFolder.newFolder("filesR1");
        InMemoryJobStore store = new InMemoryJobStore();

        int baselineCount = JobStorageLifecycleManager.getProtectedSharedTempPathCountForTest();
        File protectedTemp = JobStorageLifecycleManager.createProtectedTempFile("cmp_in_", ".pdf", cacheDir);
        try {
            // Age the file beyond 15 minutes while still owned
            //noinspection ResultOfMethodCallIgnored
            protectedTemp.setLastModified(System.currentTimeMillis() - (30L * 60L * 1000L));
            assertEquals(baselineCount + 1, JobStorageLifecycleManager.getProtectedSharedTempPathCountForTest());

            // Second owner registers the same path (refCount = 2)
            JobStorageLifecycleManager.registerProtectedSharedTempFile(protectedTemp);
            assertEquals(baselineCount + 1, JobStorageLifecycleManager.getProtectedSharedTempPathCountForTest());

            // First owner unregisters (refCount = 1): cleanup still must NOT delete it
            JobStorageLifecycleManager.unregisterProtectedSharedTempFile(protectedTemp);
            JobStorageLifecycleManager.cleanupAbandonedFilesInternal(
                    cacheDir, filesDir, "com.harsh.pdfstudio", Collections.emptySet(), store, ORPHAN_AGE_MS
            );
            assertTrue("Second owner must keep file protected after first owner releases", protectedTemp.exists());
            assertEquals(baselineCount + 1, JobStorageLifecycleManager.getProtectedSharedTempPathCountForTest());

            // Second owner unregisters (refCount = 0): path removed from map, cleanup deletes aged file
            JobStorageLifecycleManager.unregisterProtectedSharedTempFile(protectedTemp);
            assertEquals(baselineCount, JobStorageLifecycleManager.getProtectedSharedTempPathCountForTest());

            JobStorageLifecycleManager.cleanupAbandonedFilesInternal(
                    cacheDir, filesDir, "com.harsh.pdfstudio", Collections.emptySet(), store, ORPHAN_AGE_MS
            );
            assertFalse("Aged file must be cleaned once all owners have unregistered", protectedTemp.exists());
        } finally {
            JobStorageLifecycleManager.unregisterProtectedSharedTempFile(protectedTemp);
            JobStorageLifecycleManager.unregisterProtectedSharedTempFile(protectedTemp);
            //noinspection ResultOfMethodCallIgnored
            protectedTemp.delete();
        }

        // Repeated operations must not accumulate stale entries
        for (int i = 0; i < 50; i++) {
            File f = JobStorageLifecycleManager.createProtectedTempFile("cmp_in_", ".pdf", cacheDir);
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            JobStorageLifecycleManager.unregisterProtectedSharedTempFile(f);
        }
        assertEquals(
                "Repeated create/delete/unregister cycles must leave zero stale entries",
                baselineCount,
                JobStorageLifecycleManager.getProtectedSharedTempPathCountForTest()
        );
    }
}
