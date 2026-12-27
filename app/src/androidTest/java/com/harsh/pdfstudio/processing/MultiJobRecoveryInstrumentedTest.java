package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.Configuration;
import androidx.work.WorkManager;
import androidx.work.testing.SynchronousExecutor;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class MultiJobRecoveryInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobRepository repository;
    private WorkManager workManager;
    private PdfProcessingManager manager;
    private File sampleInputFile;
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

        sampleInputFile = new File(context.getCacheDir(), "multi_job_test_" + System.currentTimeMillis() + ".pdf");
        try (FileOutputStream fos = new FileOutputStream(sampleInputFile)) {
            fos.write("%PDF-1.4\n1 0 obj<<>>endobj\n".getBytes());
        }
    }

    @After
    public void tearDown() throws Exception {
        PdfProcessingEngine.Registry.setEngineForTest(null);
        PdfProcessingManager.setInstanceForTest(null);
        ProcessingJobRepository.setInstanceForTest(null);
        // Allow in-flight RoomTrackingLiveData coroutines to quiesce before closing the in-memory DB.
        Thread.sleep(200);
        if (database != null && database.isOpen()) {
            database.close();
        }
        if (sampleInputFile != null && sampleInputFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            sampleInputFile.delete();
        }
    }

    private ProcessingJobEntity insertJob(String opType, String status, long createdAt) {
        String jobId = UUID.randomUUID().toString();
        String inputs = JobInputReference.toJson(Collections.singletonList(
                new JobInputReference("", "sample.pdf", false, sampleInputFile.getAbsolutePath())
        ));
        ProcessingJobEntity entity = new ProcessingJobEntity(
                jobId, opType, inputs, "{}", status, createdAt
        );
        assertTrue(repository.insertSync(entity));
        return entity;
    }

    @Test
    public void twoMergeJobsRemainIndependentlyRecoverable() throws Exception {
        ProcessingJobEntity mergeA = insertJob(PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_QUEUED, 1000L);
        ProcessingJobEntity mergeB = insertJob(PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_RUNNING, 2000L);
        assertNotEquals(mergeA.getJobId(), mergeB.getJobId());

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<List<ProcessingJobEntity>> activeRef = new AtomicReference<>();
        manager.getActiveJobsForOperationAsync(PdfProcessingContract.OP_MERGE, new ProcessingJobRepository.Callback<List<ProcessingJobEntity>>() {
            @Override
            public void onSuccess(List<ProcessingJobEntity> result) {
                activeRef.set(result);
                latch.countDown();
            }
        });
        assertTrue(latch.await(5, TimeUnit.SECONDS));

        List<ProcessingJobEntity> active = activeRef.get();
        assertNotNull(active);
        assertEquals(2, active.size());
        Set<String> ids = new HashSet<>();
        for (ProcessingJobEntity e : active) {
            ids.add(e.getJobId());
        }
        assertTrue(ids.contains(mergeA.getJobId()));
        assertTrue(ids.contains(mergeB.getJobId()));
    }

    @Test
    public void twoCompressionJobsPreserveDistinctIdentity() throws Exception {
        ProcessingJobEntity compA = insertJob(PdfProcessingContract.OP_COMPRESS, ProcessingJobEntity.STATUS_QUEUED, 1000L);
        ProcessingJobEntity compB = insertJob(PdfProcessingContract.OP_COMPRESS, ProcessingJobEntity.STATUS_QUEUED, 2000L);

        CountDownLatch latchA = new CountDownLatch(1);
        AtomicReference<ProcessingJobEntity> recA = new AtomicReference<>();
        manager.resolveRecoverableJobAsync(PdfProcessingContract.OP_COMPRESS, compA.getJobId(),
                new ProcessingJobRepository.Callback<ProcessingJobEntity>() {
                    @Override
                    public void onSuccess(ProcessingJobEntity result) {
                        recA.set(result);
                        latchA.countDown();
                    }
                });

        CountDownLatch latchB = new CountDownLatch(1);
        AtomicReference<ProcessingJobEntity> recB = new AtomicReference<>();
        manager.resolveRecoverableJobAsync(PdfProcessingContract.OP_COMPRESS, compB.getJobId(),
                new ProcessingJobRepository.Callback<ProcessingJobEntity>() {
                    @Override
                    public void onSuccess(ProcessingJobEntity result) {
                        recB.set(result);
                        latchB.countDown();
                    }
                });

        assertTrue(latchA.await(5, TimeUnit.SECONDS));
        assertTrue(latchB.await(5, TimeUnit.SECONDS));
        assertEquals(compA.getJobId(), recA.get().getJobId());
        assertEquals(compB.getJobId(), recB.get().getJobId());
    }

    @Test
    public void recreatedObserversReceiveIndependentProgressAndTerminalStates() throws Exception {
        ProcessingJobEntity jobA = insertJob(PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_RUNNING, 1000L);
        ProcessingJobEntity jobB = insertJob(PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_RUNNING, 2000L);

        List<Integer> progressA = new ArrayList<>();
        List<String> statusB = new ArrayList<>();
        CountDownLatch doneLatch = new CountDownLatch(2);

        AtomicReference<LiveData<ProcessingJobEntity>> liveA = new AtomicReference<>();
        AtomicReference<LiveData<ProcessingJobEntity>> liveB = new AtomicReference<>();
        AtomicReference<Observer<ProcessingJobEntity>> obsA = new AtomicReference<>();
        AtomicReference<Observer<ProcessingJobEntity>> obsB = new AtomicReference<>();

        mainHandler.post(() -> {
            liveA.set(repository.observeById(jobA.getJobId()));
            obsA.set(entity -> {
                if (entity == null) return;
                progressA.add(entity.getProgress());
                if (ProcessingJobEntity.STATUS_COMPLETED.equals(entity.getStatus())) {
                    doneLatch.countDown();
                }
            });
            liveA.get().observeForever(obsA.get());

            liveB.set(repository.observeById(jobB.getJobId()));
            obsB.set(entity -> {
                if (entity == null) return;
                statusB.add(entity.getStatus());
                if (ProcessingJobEntity.STATUS_FAILED.equals(entity.getStatus())) {
                    doneLatch.countDown();
                }
            });
            liveB.get().observeForever(obsB.get());
        });

        Thread.sleep(200);
        repository.updateProgressSync(jobA.getJobId(), 45, 2, 4);
        Thread.sleep(100);
        repository.markCompletedSync(jobA.getJobId(), "content://out/a.pdf", System.currentTimeMillis(), 4);
        repository.markFailedSync(jobB.getJobId(), PdfProcessingContract.ERR_CORRUPT_PDF, "Corrupt B", System.currentTimeMillis());

        assertTrue(doneLatch.await(5, TimeUnit.SECONDS));
        assertTrue(progressA.contains(45));
        assertTrue(progressA.contains(100));
        assertTrue(statusB.contains(ProcessingJobEntity.STATUS_FAILED));

        CountDownLatch cleanupLatch = new CountDownLatch(1);
        mainHandler.post(() -> {
            if (liveA.get() != null && obsA.get() != null) liveA.get().removeObserver(obsA.get());
            if (liveB.get() != null && obsB.get() != null) liveB.get().removeObserver(obsB.get());
            cleanupLatch.countDown();
        });
        assertTrue(cleanupLatch.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void cancelOneJobDoesNotCancelSiblingJob() {
        ProcessingJobEntity jobA = insertJob(PdfProcessingContract.OP_COMPRESS, ProcessingJobEntity.STATUS_QUEUED, 1000L);
        ProcessingJobEntity jobB = insertJob(PdfProcessingContract.OP_COMPRESS, ProcessingJobEntity.STATUS_RUNNING, 2000L);

        manager.cancelJob(jobA.getJobId());

        ProcessingJobEntity afterA = repository.getByIdSync(jobA.getJobId());
        ProcessingJobEntity afterB = repository.getByIdSync(jobB.getJobId());
        assertNotNull(afterA);
        assertNotNull(afterB);
        assertEquals(ProcessingJobEntity.STATUS_CANCELLED, afterA.getStatus());
        assertEquals(ProcessingJobEntity.STATUS_RUNNING, afterB.getStatus());
    }

    @Test
    public void staleTerminalReferencesDoNotReactivateAndSingleJobRecoveryWorks() throws Exception {
        ProcessingJobEntity doneJob = insertJob(PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_COMPLETED, 1000L);
        ProcessingJobEntity failedJob = insertJob(PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_FAILED, 2000L);
        ProcessingJobEntity cancelledJob = insertJob(PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_CANCELLED, 3000L);

        CountDownLatch noneLatch = new CountDownLatch(1);
        AtomicReference<ProcessingJobEntity> noneResult = new AtomicReference<>();
        manager.resolveRecoverableJobAsync(PdfProcessingContract.OP_ROTATE, null,
                new ProcessingJobRepository.Callback<ProcessingJobEntity>() {
                    @Override
                    public void onSuccess(ProcessingJobEntity result) {
                        noneResult.set(result);
                        noneLatch.countDown();
                    }
                });
        assertTrue(noneLatch.await(5, TimeUnit.SECONDS));
        assertNull(noneResult.get());

        // Single active job is recovered cleanly when present
        ProcessingJobEntity activeJob = insertJob(PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_RUNNING, 4000L);
        CountDownLatch activeLatch = new CountDownLatch(1);
        AtomicReference<ProcessingJobEntity> activeResult = new AtomicReference<>();
        manager.resolveRecoverableJobAsync(PdfProcessingContract.OP_ROTATE, null,
                new ProcessingJobRepository.Callback<ProcessingJobEntity>() {
                    @Override
                    public void onSuccess(ProcessingJobEntity result) {
                        activeResult.set(result);
                        activeLatch.countDown();
                    }
                });
        assertTrue(activeLatch.await(5, TimeUnit.SECONDS));
        assertNotNull(activeResult.get());
        assertEquals(activeJob.getJobId(), activeResult.get().getJobId());
        assertNotEquals(doneJob.getJobId(), activeResult.get().getJobId());
        assertNotEquals(failedJob.getJobId(), activeResult.get().getJobId());
        assertNotEquals(cancelledJob.getJobId(), activeResult.get().getJobId());
    }

    @Test
    public void freshRelaunchWithoutPreferredIdRecoversBothMergeAndBothCompressJobsIndependently() throws Exception {
        verifyFreshRelaunchRecoversAllActiveJobs(PdfProcessingContract.OP_MERGE);
        verifyFreshRelaunchRecoversAllActiveJobs(PdfProcessingContract.OP_COMPRESS);
    }

    private void verifyFreshRelaunchRecoversAllActiveJobs(String operationType) throws Exception {
        ProcessingJobEntity jobA = insertJob(operationType, ProcessingJobEntity.STATUS_QUEUED, 1000L);
        ProcessingJobEntity jobB = insertJob(operationType, ProcessingJobEntity.STATUS_RUNNING, 2000L);

        // Fresh relaunch without preferredJobId: UI queries getActiveJobsForOperationAsync
        CountDownLatch discoveryLatch = new CountDownLatch(1);
        AtomicReference<List<ProcessingJobEntity>> discoveredRef = new AtomicReference<>();
        manager.getActiveJobsForOperationAsync(operationType, new ProcessingJobRepository.Callback<List<ProcessingJobEntity>>() {
            @Override
            public void onSuccess(List<ProcessingJobEntity> result) {
                discoveredRef.set(result);
                discoveryLatch.countDown();
            }
        });
        assertTrue(discoveryLatch.await(5, TimeUnit.SECONDS));

        List<ProcessingJobEntity> discovered = discoveredRef.get();
        assertNotNull(discovered);
        assertEquals(2, discovered.size());

        CountDownLatch completionLatch = new CountDownLatch(2);
        Set<String> completedIds = Collections.synchronizedSet(new HashSet<>());
        List<LiveData<ProcessingJobEntity>> liveDatas = new ArrayList<>();
        List<Observer<ProcessingJobEntity>> observers = new ArrayList<>();

        CountDownLatch attachLatch = new CountDownLatch(1);
        mainHandler.post(() -> {
            for (ProcessingJobEntity job : discovered) {
                LiveData<ProcessingJobEntity> ld = repository.observeById(job.getJobId());
                Observer<ProcessingJobEntity> obs = entity -> {
                    if (entity != null && ProcessingJobEntity.STATUS_COMPLETED.equals(entity.getStatus())) {
                        if (completedIds.add(entity.getJobId())) {
                            completionLatch.countDown();
                        }
                    }
                };
                liveDatas.add(ld);
                observers.add(obs);
                ld.observeForever(obs);
            }
            attachLatch.countDown();
        });
        assertTrue(attachLatch.await(5, TimeUnit.SECONDS));

        repository.markCompletedSync(jobA.getJobId(), "content://out/" + jobA.getJobId() + ".pdf", System.currentTimeMillis(), 2);
        repository.markCompletedSync(jobB.getJobId(), "content://out/" + jobB.getJobId() + ".pdf", System.currentTimeMillis(), 2);

        assertTrue(completionLatch.await(5, TimeUnit.SECONDS));
        assertTrue(completedIds.contains(jobA.getJobId()));
        assertTrue(completedIds.contains(jobB.getJobId()));

        CountDownLatch detachLatch = new CountDownLatch(1);
        mainHandler.post(() -> {
            for (int i = 0; i < liveDatas.size(); i++) {
                liveDatas.get(i).removeObserver(observers.get(i));
            }
            detachLatch.countDown();
        });
        assertTrue(detachLatch.await(5, TimeUnit.SECONDS));
    }
}
