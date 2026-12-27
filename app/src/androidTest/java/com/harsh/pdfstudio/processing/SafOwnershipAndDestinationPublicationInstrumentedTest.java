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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(AndroidJUnit4.class)
public class SafOwnershipAndDestinationPublicationInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobRepository repository;
    private WorkManager workManager;
    private PdfProcessingManager manager;
    private File samplePdf;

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

        samplePdf = createValidPdf("phase4ea_valid_" + System.currentTimeMillis() + ".pdf", 2);
    }

    @After
    public void tearDown() throws Exception {
        JobStorageLifecycleManager.setPermissionReleaseDelegateForTest(null);
        PdfProcessingManager.setInstanceForTest(null);
        ProcessingJobRepository.setInstanceForTest(null);
        Thread.sleep(150);
        if (database != null && database.isOpen()) {
            database.close();
        }
        if (samplePdf != null && samplePdf.exists()) {
            //noinspection ResultOfMethodCallIgnored
            samplePdf.delete();
        }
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

    private ProcessingJobEntity insertJob(String jobId, String opType, String status, List<JobInputReference> refs) {
        ProcessingJobEntity entity = new ProcessingJobEntity(
                jobId, opType, JobInputReference.toJson(refs), "{}", status, System.currentTimeMillis()
        );
        assertTrue(repository.insertSync(entity));
        return entity;
    }

    @Test
    public void permissionReleaseRaceWithStagingJobIsPrevented() {
        String sharedUriStr = "content://com.example.saf/docs/shared_1.pdf";
        Uri sharedUri = Uri.parse(sharedUriStr);
        AtomicInteger releaseCount = new AtomicInteger(0);
        JobStorageLifecycleManager.setPermissionReleaseDelegateForTest((ctx, uri) -> {
            if (sharedUriStr.equals(uri.toString())) {
                releaseCount.incrementAndGet();
            }
            return true;
        });

        List<JobInputReference> refs = Collections.singletonList(
                new JobInputReference(sharedUriStr, "shared_1.pdf", true, null)
        );
        String jobA = UUID.randomUUID().toString();
        String jobB = UUID.randomUUID().toString();
        insertJob(jobA, PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_RUNNING, refs);

        // Job B reserves URI BEFORE staging and BEFORE its Room row exists
        JobStorageLifecycleManager.reserveUriPermissions(jobB, Collections.singletonList(sharedUri));
        assertTrue(JobStorageLifecycleManager.isUriReserved(sharedUriStr));

        // Job A finishes while Job B is still staging -> must NOT release sharedUri
        repository.markCompletedSync(jobA, "content://out/a.pdf", System.currentTimeMillis(), 2);
        JobStorageLifecycleManager.cleanupOnTerminalJob(context, repository, jobA, refs);
        assertEquals(0, releaseCount.get());

        // Job B inserts Room row and releases its in-flight reservation -> Room now owns it
        insertJob(jobB, PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_QUEUED, refs);
        JobStorageLifecycleManager.releaseUriReservation(jobB);
        assertFalse(JobStorageLifecycleManager.isUriReserved(sharedUriStr));

        // Even if cleanupOnTerminalJob runs again for A, Job B's active Room row protects sharedUri
        JobStorageLifecycleManager.cleanupOnTerminalJob(context, repository, jobA, refs);
        assertEquals(0, releaseCount.get());

        // Once Job B completes, no owner remains -> permission is released
        repository.markCompletedSync(jobB, "content://out/b.pdf", System.currentTimeMillis(), 2);
        JobStorageLifecycleManager.cleanupOnTerminalJob(context, repository, jobB, refs);
        assertEquals(1, releaseCount.get());
    }

    @Test
    public void concurrentReservationsAndEnqueueFailureNeverLeakOwnership() throws Exception {
        String uriStr = "content://com.example.saf/docs/concurrent.pdf";
        Uri uri = Uri.parse(uriStr);
        AtomicInteger releaseCount = new AtomicInteger(0);
        JobStorageLifecycleManager.setPermissionReleaseDelegateForTest((ctx, u) -> {
            releaseCount.incrementAndGet();
            return true;
        });

        String job1 = UUID.randomUUID().toString();
        String job2 = UUID.randomUUID().toString();
        JobStorageLifecycleManager.reserveUriPermissions(job1, Collections.singletonList(uri));
        JobStorageLifecycleManager.reserveUriPermissions(job2, Collections.singletonList(uri));
        assertTrue(JobStorageLifecycleManager.isUriReserved(uriStr));

        // Releasing job1 leaves job2's reservation intact
        JobStorageLifecycleManager.releaseUriReservation(job1);
        assertTrue(JobStorageLifecycleManager.isUriReserved(uriStr));
        JobStorageLifecycleManager.releaseUnusedSafPermissions(
                context, repository, "other",
                Collections.singletonList(new JobInputReference(uriStr, "c.pdf", true, null))
        );
        assertEquals(0, releaseCount.get());

        // Releasing job2 (e.g. on staging/Room/enqueue failure) clears reservation completely
        JobStorageLifecycleManager.releaseUriReservation(job2);
        assertFalse(JobStorageLifecycleManager.isUriReserved(uriStr));

        // Enqueue failure via missing content URI cleans up reservation automatically
        CountDownLatch errLatch = new CountDownLatch(1);
        String failedEnqueueId = manager.enqueueHeavyJobWithStagingAsync(
                PdfProcessingContract.OP_ROTATE,
                Collections.singletonList(Uri.parse("content://com.example.nonexistent/missing.pdf")),
                Collections.singletonList("missing.pdf"),
                "{}",
                new PdfProcessingManager.EnqueueCallback() {
                    @Override
                    public void onEnqueued(@NonNull String jobId) {
                        fail("Expected staging failure");
                    }

                    @Override
                    public void onError(@NonNull Throwable error) {
                        errLatch.countDown();
                    }
                }
        );
        assertTrue(errLatch.await(5, TimeUnit.SECONDS));
        assertFalse(JobStorageLifecycleManager.isUriReserved("content://com.example.nonexistent/missing.pdf"));
        assertFalse(JobOutputContract.getJobStagingDir(context, failedEnqueueId).exists());
    }

    @Test
    public void safDestinationRefusesOverwritePreservesExistingAndDetectsInterruption() throws Exception {
        FakeSafGateway gateway = new FakeSafGateway();
        Uri existingDoc = Uri.parse("content://fake.saf/existing.pdf");
        gateway.docs.put(existingDoc, "ORIGINAL_USER_DATA".getBytes());

        // 1. Existing non-empty destination document is never silently truncated
        try {
            JobOutputContract.publishToSafUri(context, samplePdf, existingDoc, gateway);
            fail("Expected SafOverwriteRejectedException");
        } catch (JobOutputContract.SafOverwriteRejectedException expected) {
            assertEquals("ORIGINAL_USER_DATA", new String(gateway.docs.get(existingDoc)));
            assertEquals(0, gateway.openOutCalls);
        }

        // 1b. Existing zero-byte destination document is ALSO rejected (fail closed)
        Uri existingZeroByte = Uri.parse("content://fake.saf/existing_zero.pdf");
        gateway.docs.put(existingZeroByte, new byte[0]);
        try {
            JobOutputContract.publishToSafUri(context, samplePdf, existingZeroByte, gateway);
            fail("Expected SafOverwriteRejectedException for existing zero-byte doc");
        } catch (JobOutputContract.SafOverwriteRejectedException expected) {
            assertEquals(0, gateway.openOutCalls);
        }

        // 1c. Unknown document size (-1L) fails closed
        Uri unknownSizeDoc = Uri.parse("content://fake.saf/unknown_size.pdf");
        gateway.reportedSizeOverride = -1L;
        try {
            JobOutputContract.publishToSafUri(context, samplePdf, unknownSizeDoc, gateway);
            fail("Expected SafOverwriteRejectedException for unknown size");
        } catch (JobOutputContract.SafOverwriteRejectedException expected) {
            assertEquals(0, gateway.openOutCalls);
        } finally {
            gateway.reportedSizeOverride = null;
        }

        // 1d. Unavailable metadata (documentExists == null) fails closed
        Uri unavailMetaDoc = Uri.parse("content://fake.saf/unavail_meta.pdf");
        gateway.metadataUnavailable = true;
        try {
            JobOutputContract.publishToSafUri(context, samplePdf, unavailMetaDoc, gateway);
            fail("Expected SafOverwriteRejectedException when metadata unavailable");
        } catch (JobOutputContract.SafOverwriteRejectedException expected) {
            assertEquals(0, gateway.openOutCalls);
        } finally {
            gateway.metadataUnavailable = false;
        }

        // 2. Interruption during writing to a new destination leaves Room non-terminal & never deletes user document
        Uri newDest = Uri.parse("content://fake.saf/new_dest.pdf");
        gateway.failMidWrite = true;
        String jobId = UUID.randomUUID().toString();
        insertJob(jobId, PdfProcessingContract.OP_ROTATE, ProcessingJobEntity.STATUS_RUNNING, Collections.emptyList());

        try {
            JobOutputContract.publishToSafUri(context, samplePdf, newDest, gateway);
            fail("Expected IOException on mid-write interruption");
        } catch (IOException expected) {
            assertTrue(gateway.docs.containsKey(newDest));
            assertEquals(0, gateway.deletedCount);
            assertEquals(
                    JobOutputContract.ReconciliationState.INCOMPLETE_TEMP_OUTPUT,
                    JobOutputContract.reconcileSafDestinationPublication(
                            context, repository, repository.getByIdSync(jobId), newDest, gateway
                    )
            );
            assertFalse(repository.getByIdSync(jobId).isTerminal());
        }

        // 3. Read-back validation failure prevents completion
        gateway.failMidWrite = false;
        gateway.readBackValid = false;
        Uri invalidReadBackDest = Uri.parse("content://fake.saf/bad_readback.pdf");
        try {
            JobOutputContract.publishToSafUri(context, samplePdf, invalidReadBackDest, gateway);
            fail("Expected IOException on read-back validation failure");
        } catch (IOException expected) {
            assertTrue(gateway.docs.containsKey(invalidReadBackDest));
        }

        // 4. Provider unavailability fails safely without corrupting Room
        gateway.providerUnavailable = true;
        Uri unavailDest = Uri.parse("content://fake.saf/unavail.pdf");
        try {
            JobOutputContract.publishToSafUri(context, samplePdf, unavailDest, gateway);
            fail("Expected IOException when provider unavailable");
        } catch (IOException expected) {
            assertFalse(repository.getByIdSync(jobId).isTerminal());
        }
    }

    @Test
    public void safNewDocumentHandlesRenameFallbackAndRestartReconciliation() throws Exception {
        FakeSafGateway gateway = new FakeSafGateway();
        Uri treeUri = Uri.parse("content://fake.saf/tree");

        // 1. Provider WITH rename support
        Uri published = JobOutputContract.publishToNewSafDocument(
                context, samplePdf, treeUri, "application/pdf", "output_rename.pdf", gateway
        );
        assertEquals("content://fake.saf/tree/output_rename.pdf", published.toString());
        assertTrue(gateway.validatePdfReadBack(context, published));

        // 2. Provider WITHOUT rename support retains validated pending artifact and does NOT write final name directly
        gateway.renameSupported = false;
        String noRenameJobId = UUID.randomUUID().toString();
        insertJob(noRenameJobId, PdfProcessingContract.OP_COMPRESS, ProcessingJobEntity.STATUS_RUNNING, Collections.emptyList());
        try {
            JobOutputContract.publishToNewSafDocument(
                    context, repository, noRenameJobId, samplePdf, treeUri, "application/pdf", "output_norename.pdf", gateway
            );
            fail("Expected SafRenameUnsupportedException when rename unsupported");
        } catch (JobOutputContract.SafRenameUnsupportedException expected) {
            Uri finalNameUri = Uri.parse("content://fake.saf/tree/output_norename.pdf");
            assertFalse(gateway.docs.containsKey(finalNameUri));
            assertTrue(gateway.docs.containsKey(expected.retainedPendingUri));
            assertTrue(gateway.validatePdfReadBack(context, expected.retainedPendingUri));
            assertEquals(expected.retainedPendingUri.toString(), repository.getByIdSync(noRenameJobId).getTempOutputPath());

            // Reconciliation distinguishes retained pending artifact (RECOVERABLE_STAGED_OUTPUT) from COMPLETED
            assertEquals(
                    JobOutputContract.ReconciliationState.RECOVERABLE_STAGED_OUTPUT,
                    JobOutputContract.reconcileSafDestinationPublication(
                            context, repository, repository.getByIdSync(noRenameJobId), expected.retainedPendingUri, gateway
                    )
            );
            assertFalse(repository.getByIdSync(noRenameJobId).isTerminal());
        }

        // 3. Restart reconciliation marks valid published SAF output COMPLETED idempotently without duplicates
        String jobId = UUID.randomUUID().toString();
        insertJob(jobId, PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_RUNNING, Collections.emptyList());
        int docCountBefore = gateway.docs.size();
        assertEquals(
                JobOutputContract.ReconciliationState.VALID_PUBLISHED_OUTPUT,
                JobOutputContract.reconcileSafDestinationPublication(
                        context, repository, repository.getByIdSync(jobId), published, gateway
                )
        );
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, repository.getByIdSync(jobId).getStatus());
        assertEquals(
                JobOutputContract.ReconciliationState.ALREADY_COMPLETED,
                JobOutputContract.reconcileSafDestinationPublication(
                        context, repository, repository.getByIdSync(jobId), published, gateway
                )
        );
        assertEquals(docCountBefore, gateway.docs.size());
    }

    @Test
    public void workManagerEnqueueFailureAfterRoomInsertDoesNotLeaveQueuedOrLeakSharedUri() {
        String sharedUriStr = "content://com.example.saf/docs/enqueue_fail_shared.pdf";
        AtomicInteger releaseCount = new AtomicInteger(0);
        JobStorageLifecycleManager.setPermissionReleaseDelegateForTest((ctx, uri) -> {
            if (sharedUriStr.equals(uri.toString())) {
                releaseCount.incrementAndGet();
            }
            return true;
        });

        List<JobInputReference> sharedRefs = Collections.singletonList(
                new JobInputReference(sharedUriStr, "shared.pdf", true, null)
        );
        // Active sibling job holds the shared URI
        String siblingId = UUID.randomUUID().toString();
        insertJob(siblingId, PdfProcessingContract.OP_MERGE, ProcessingJobEntity.STATUS_RUNNING, sharedRefs);

        // WorkManager double that throws when beginUniqueWork() is invoked
        WorkManager failingWm = new WorkManager() {
            @NonNull
            @Override
            public androidx.work.Operation enqueue(@NonNull List<? extends androidx.work.WorkRequest> requests) {
                throw new IllegalStateException("Simulated enqueue failure");
            }

            @NonNull
            @Override
            public androidx.work.WorkContinuation beginWith(@NonNull List<androidx.work.OneTimeWorkRequest> work) {
                throw new IllegalStateException("Simulated enqueue failure");
            }

            @NonNull
            @Override
            public androidx.work.WorkContinuation beginUniqueWork(@NonNull String uniqueWorkName, @NonNull androidx.work.ExistingWorkPolicy existingWorkPolicy, @NonNull List<androidx.work.OneTimeWorkRequest> work) {
                throw new IllegalStateException("Simulated WorkManager enqueue failure");
            }

            @NonNull
            @Override
            public androidx.work.Operation enqueueUniqueWork(@NonNull String uniqueWorkName, @NonNull androidx.work.ExistingWorkPolicy existingWorkPolicy, @NonNull List<androidx.work.OneTimeWorkRequest> work) {
                throw new IllegalStateException("Simulated WorkManager enqueue failure");
            }

            @NonNull
            @Override
            public androidx.work.Operation enqueueUniqueWork(@NonNull String uniqueWorkName, @NonNull androidx.work.ExistingWorkPolicy existingWorkPolicy, @NonNull androidx.work.OneTimeWorkRequest work) {
                throw new IllegalStateException("Simulated WorkManager enqueue failure");
            }

            @NonNull @Override public androidx.work.Operation enqueueUniquePeriodicWork(@NonNull String uniqueWorkName, @NonNull androidx.work.ExistingPeriodicWorkPolicy existingPeriodicWorkPolicy, @NonNull androidx.work.PeriodicWorkRequest periodicWork) { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.work.Operation cancelWorkById(@NonNull UUID id) { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.work.Operation cancelAllWorkByTag(@NonNull String tag) { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.work.Operation cancelUniqueWork(@NonNull String uniqueWorkName) { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.work.Operation cancelAllWork() { throw new UnsupportedOperationException(); }
            @NonNull @Override public android.app.PendingIntent createCancelPendingIntent(@NonNull UUID id) { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.work.Operation pruneWork() { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.lifecycle.LiveData<Long> getLastCancelAllTimeMillisLiveData() { throw new UnsupportedOperationException(); }
            @NonNull @Override public com.google.common.util.concurrent.ListenableFuture<Long> getLastCancelAllTimeMillis() { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.lifecycle.LiveData<androidx.work.WorkInfo> getWorkInfoByIdLiveData(@NonNull UUID id) { throw new UnsupportedOperationException(); }
            @NonNull @Override public com.google.common.util.concurrent.ListenableFuture<androidx.work.WorkInfo> getWorkInfoById(@NonNull UUID id) { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.lifecycle.LiveData<List<androidx.work.WorkInfo>> getWorkInfosByTagLiveData(@NonNull String tag) { throw new UnsupportedOperationException(); }
            @NonNull @Override public com.google.common.util.concurrent.ListenableFuture<List<androidx.work.WorkInfo>> getWorkInfosByTag(@NonNull String tag) { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.lifecycle.LiveData<List<androidx.work.WorkInfo>> getWorkInfosForUniqueWorkLiveData(@NonNull String uniqueWorkName) { throw new UnsupportedOperationException(); }
            @NonNull @Override public com.google.common.util.concurrent.ListenableFuture<List<androidx.work.WorkInfo>> getWorkInfosForUniqueWork(@NonNull String uniqueWorkName) { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.lifecycle.LiveData<List<androidx.work.WorkInfo>> getWorkInfosLiveData(@NonNull androidx.work.WorkQuery workQuery) { throw new UnsupportedOperationException(); }
            @NonNull @Override public com.google.common.util.concurrent.ListenableFuture<List<androidx.work.WorkInfo>> getWorkInfos(@NonNull androidx.work.WorkQuery workQuery) { throw new UnsupportedOperationException(); }
            @NonNull @Override public androidx.work.Configuration getConfiguration() { throw new UnsupportedOperationException(); }
            @NonNull @Override public kotlinx.coroutines.flow.Flow<androidx.work.WorkInfo> getWorkInfoByIdFlow(@NonNull UUID id) { throw new UnsupportedOperationException(); }
            @NonNull @Override public kotlinx.coroutines.flow.Flow<List<androidx.work.WorkInfo>> getWorkInfosByTagFlow(@NonNull String tag) { throw new UnsupportedOperationException(); }
            @NonNull @Override public kotlinx.coroutines.flow.Flow<List<androidx.work.WorkInfo>> getWorkInfosForUniqueWorkFlow(@NonNull String uniqueWorkName) { throw new UnsupportedOperationException(); }
            @NonNull @Override public kotlinx.coroutines.flow.Flow<List<androidx.work.WorkInfo>> getWorkInfosFlow(@NonNull androidx.work.WorkQuery workQuery) { throw new UnsupportedOperationException(); }
            @NonNull @Override public com.google.common.util.concurrent.ListenableFuture<androidx.work.WorkManager.UpdateResult> updateWork(@NonNull androidx.work.WorkRequest request) { throw new UnsupportedOperationException(); }
        };

        PdfProcessingManager failingManager = new PdfProcessingManager(context, repository, failingWm);
        String failedJobId = UUID.randomUUID().toString();
        JobStorageLifecycleManager.reserveUriPermissions(failedJobId, Collections.singletonList(Uri.parse(sharedUriStr)));
        try {
            failingManager.enqueueHeavyJobWithId(failedJobId, PdfProcessingContract.OP_ROTATE, sharedRefs, "{}");
            fail("Expected IllegalStateException from failing WorkManager");
        } catch (IllegalStateException expected) {
            // Expected
        } finally {
            JobStorageLifecycleManager.releaseUriReservation(failedJobId);
        }

        // Job is FAILED (not indefinitely QUEUED), reservation released, shared URI retained for sibling
        ProcessingJobEntity failed = repository.getByIdSync(failedJobId);
        assertNotNull(failed);
        assertEquals(ProcessingJobEntity.STATUS_FAILED, failed.getStatus());
        assertFalse(JobStorageLifecycleManager.isUriReserved(sharedUriStr));
        assertEquals(0, releaseCount.get());
    }

    private static final class FakeSafGateway implements JobOutputContract.SafPublishGateway {
        final Map<Uri, byte[]> docs = new HashMap<>();
        boolean renameSupported = true;
        boolean failMidWrite = false;
        boolean readBackValid = true;
        boolean providerUnavailable = false;
        boolean metadataUnavailable = false;
        Long reportedSizeOverride = null;
        int openOutCalls = 0;
        int deletedCount = 0;

        @Nullable
        @Override
        public Boolean documentExists(@NonNull Context context, @NonNull Uri uri) {
            if (metadataUnavailable) return null;
            return docs.containsKey(uri);
        }

        @Nullable
        @Override
        public Boolean childExists(@NonNull Context context, @NonNull Uri parentTreeUri, @NonNull String displayName) {
            if (metadataUnavailable) return null;
            return docs.containsKey(Uri.parse(parentTreeUri.toString() + "/" + displayName));
        }

        @Nullable
        @Override
        public Uri createDocument(@NonNull Context context, @NonNull Uri parentTreeUri,
                                  @NonNull String mimeType, @NonNull String displayName) throws IOException {
            if (providerUnavailable) throw new IOException("Provider unavailable");
            Uri u = Uri.parse(parentTreeUri.toString() + "/" + displayName);
            docs.put(u, new byte[0]);
            return u;
        }

        @Nullable
        @Override
        public Uri renameDocument(@NonNull Context context, @NonNull Uri documentUri, @NonNull String displayName) {
            if (!renameSupported) return null;
            byte[] data = docs.remove(documentUri);
            Uri renamed = Uri.parse("content://fake.saf/tree/" + displayName);
            docs.put(renamed, data != null ? data : new byte[0]);
            return renamed;
        }

        @Override
        public boolean deleteOwnTempDocument(@NonNull Context context, @NonNull Uri tempDocumentUri) {
            deletedCount++;
            return docs.remove(tempDocumentUri) != null;
        }

        @Nullable
        @Override
        public OutputStream openOutputStream(@NonNull Context context, @NonNull Uri destinationUri) throws IOException {
            if (providerUnavailable) throw new IOException("Provider unavailable");
            openOutCalls++;
            final ByteArrayOutputStream baos = new ByteArrayOutputStream();
            return new OutputStream() {
                @Override
                public void write(int b) throws IOException {
                    if (failMidWrite) {
                        baos.write(b);
                        docs.put(destinationUri, baos.toByteArray());
                        throw new IOException("Simulated process interruption mid-write");
                    }
                    baos.write(b);
                }

                @Override
                public void write(byte[] b, int off, int len) throws IOException {
                    if (failMidWrite) {
                        baos.write(b, off, Math.min(len, 16));
                        docs.put(destinationUri, baos.toByteArray());
                        throw new IOException("Simulated process interruption mid-write");
                    }
                    baos.write(b, off, len);
                }

                @Override
                public void close() throws IOException {
                    baos.close();
                    docs.put(destinationUri, baos.toByteArray());
                }
            };
        }

        @Override
        public long getDocumentSize(@NonNull Context context, @NonNull Uri uri) {
            if (reportedSizeOverride != null) return reportedSizeOverride;
            byte[] b = docs.get(uri);
            return b != null ? b.length : 0L;
        }

        @Override
        public boolean validatePdfReadBack(@NonNull Context context, @NonNull Uri uri) {
            byte[] b = docs.get(uri);
            return readBackValid && b != null && b.length > 100;
        }
    }
}
