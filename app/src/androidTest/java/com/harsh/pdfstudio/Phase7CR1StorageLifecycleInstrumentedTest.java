package com.harsh.pdfstudio;

import android.content.Context;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.processing.JobOutputContract;
import com.harsh.pdfstudio.processing.JobStorageLifecycleManager;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.storage.AppStorageManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class Phase7CR1StorageLifecycleInstrumentedTest {

    private Context appContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Test
    public void resolveAppPrivateFile_supportsAllPhase7BRootsAndRejectsTraversal() {
        Context ctx = appContext();
        String auth = ctx.getPackageName() + ".provider";

        assertNotNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://" + auth + "/shared_cache/a.pdf")));
        assertNotNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://" + auth + "/pdfstudio_exports/b.pdf")));
        assertNotNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://" + auth + "/converted_images/c.jpg")));
        assertNotNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://" + auth + "/ocr_camera/d.jpg")));
        assertNotNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://" + auth + "/ocr_exports/e.pdf")));
        assertNotNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://" + auth + "/extract_cache/f.png")));
        assertNotNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://" + auth + "/editor_preview/g.pdf")));
        assertNotNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://" + auth + "/editor_exports/h.pdf")));

        assertNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://" + auth + "/shared_cache/../secret.db")));
        assertNull(AppStorageManager.resolveAppPrivateFile(ctx, Uri.parse("content://other.app.provider/shared_cache/a.pdf")));
    }

    @Test
    public void clearCache_preservesCompletedJobOutputsAndDownloadedFiles() throws Exception {
        Context ctx = appContext();
        ProcessingJobRepository repo = ProcessingJobRepository.getInstance(ctx);
        String completedJobId = "p7cr1_completed_" + System.currentTimeMillis();

        File outDir = JobOutputContract.getJobFinalDir(ctx, completedJobId);
        outDir.mkdirs();
        File completedPdf = new File(outDir, "result.pdf");
        try (FileOutputStream fos = new FileOutputStream(completedPdf)) {
            fos.write("%PDF-1.4\n".getBytes());
        }

        ProcessingJobEntity entity = new ProcessingJobEntity(
                completedJobId,
                PdfProcessingContract.OP_COMPRESS,
                "[]",
                "{}",
                ProcessingJobEntity.STATUS_COMPLETED,
                System.currentTimeMillis()
        );
        entity.setOutputReference(Uri.fromFile(completedPdf).toString());
        repo.insertSync(entity);

        File extDir = new File(ctx.getExternalFilesDir(null), "PDFStudio");
        extDir.mkdirs();
        File downloadedExtPdf = new File(extDir, "p7cr1_downloaded.pdf");
        try (FileOutputStream fos = new FileOutputStream(downloadedExtPdf)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
        AppStorageManager.markDownloadedByUri(ctx, Uri.fromFile(downloadedExtPdf), Uri.fromFile(downloadedExtPdf));

        File disposableCache = new File(ctx.getCacheDir(), "p7cr1_disposable.tmp");
        try (FileOutputStream fos = new FileOutputStream(disposableCache)) {
            fos.write("tmp".getBytes());
        }

        try {
            CountDownLatch latch = new CountDownLatch(1);
            AtomicBoolean ok = new AtomicBoolean(false);
            new AppStorageManager(ctx).clearSelectedStorage(false, true, false, success -> {
                ok.set(success);
                latch.countDown();
            });
            assertTrue(latch.await(10, TimeUnit.SECONDS));
            assertTrue(ok.get());

            assertTrue("Completed job output must survive clearCache", completedPdf.exists());
            assertTrue("Downloaded PDF in PDFStudio must survive clearCache", downloadedExtPdf.exists());
            assertFalse("Disposable cache file should be deleted", disposableCache.exists());
        } finally {
            //noinspection ResultOfMethodCallIgnored
            completedPdf.delete();
            //noinspection ResultOfMethodCallIgnored
            outDir.delete();
            //noinspection ResultOfMethodCallIgnored
            downloadedExtPdf.delete();
            //noinspection ResultOfMethodCallIgnored
            disposableCache.delete();
        }
    }

    @Test
    public void cleanupAbandonedFiles_respectsAgeAndTempPrefixesOnly() throws Exception {
        Context ctx = appContext();
        ProcessingJobRepository repo = ProcessingJobRepository.getInstance(ctx);

        File oldTemp = new File(ctx.getCacheDir(), "cmp_in_old.pdf");
        File freshTemp = new File(ctx.getCacheDir(), "cmp_in_fresh.pdf");
        try (FileOutputStream fos = new FileOutputStream(oldTemp)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
        try (FileOutputStream fos = new FileOutputStream(freshTemp)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
        //noinspection ResultOfMethodCallIgnored
        oldTemp.setLastModified(System.currentTimeMillis() - (30L * 60L * 1000L));

        try {
            JobStorageLifecycleManager.cleanupAbandonedFiles(ctx, repo, 15L * 60L * 1000L);
            assertFalse("Old abandoned temp file should be cleaned", oldTemp.exists());
            assertTrue("Fresh temp file must not be cleaned", freshTemp.exists());
        } finally {
            //noinspection ResultOfMethodCallIgnored
            oldTemp.delete();
            //noinspection ResultOfMethodCallIgnored
            freshTemp.delete();
        }
    }

    @Test
    public void markQueuedForRetrySync_clearsTempOutputPath() {
        Context ctx = appContext();
        ProcessingJobRepository repo = ProcessingJobRepository.getInstance(ctx);
        String jobId = "p7cr1_retry_" + System.currentTimeMillis();

        ProcessingJobEntity entity = new ProcessingJobEntity(
                jobId,
                PdfProcessingContract.OP_MERGE,
                "[]",
                "{}",
                ProcessingJobEntity.STATUS_RUNNING,
                System.currentTimeMillis()
        );
        entity.setTempOutputPath("/tmp/attempt_1.pdf");
        repo.insertSync(entity);

        assertTrue(repo.markQueuedForRetrySync(jobId, null));
        ProcessingJobEntity updated = repo.getByIdSync(jobId);
        assertNotNull(updated);
        assertEquals(ProcessingJobEntity.STATUS_QUEUED, updated.getStatus());
        assertNull(updated.getTempOutputPath());
    }

    @Test
    public void clearCache_preservesQueuedRunningCompleted_cleansFailedCancelled_andIsIdempotent() throws Exception {
        Context ctx = appContext();
        ProcessingJobRepository repo = ProcessingJobRepository.getInstance(ctx);
        long now = System.currentTimeMillis();

        String completedId = "p7dr1_comp_" + now;
        String queuedId = "p7dr1_queued_" + now;
        String runningId = "p7dr1_run_" + now;
        String failedId = "p7dr1_fail_" + now;
        String cancelledId = "p7dr1_cancel_" + now;

        File completedFile = new File(JobOutputContract.getJobFinalDir(ctx, completedId), "out.pdf");
        File queuedFile = new File(JobOutputContract.getJobFinalDir(ctx, queuedId), "out.pdf");
        File runningFile = new File(JobOutputContract.getJobFinalDir(ctx, runningId), "out.pdf");
        File failedFile = new File(JobOutputContract.getJobFinalDir(ctx, failedId), "out.pdf");
        File cancelledFile = new File(JobOutputContract.getJobFinalDir(ctx, cancelledId), "out.pdf");

        File[] allFiles = {completedFile, queuedFile, runningFile, failedFile, cancelledFile};
        try {
            for (File f : allFiles) {
                File parent = f.getParentFile();
                if (parent != null && !parent.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    parent.mkdirs();
                }
                try (FileOutputStream fos = new FileOutputStream(f)) {
                    fos.write("%PDF-1.4\n".getBytes());
                }
            }

            ProcessingJobEntity comp = new ProcessingJobEntity(completedId, PdfProcessingContract.OP_MERGE, "[]", "{}", ProcessingJobEntity.STATUS_COMPLETED, now);
            comp.setOutputReference(Uri.fromFile(completedFile).toString());
            repo.insertSync(comp);
            repo.insertSync(new ProcessingJobEntity(queuedId, PdfProcessingContract.OP_MERGE, "[]", "{}", ProcessingJobEntity.STATUS_QUEUED, now));
            repo.insertSync(new ProcessingJobEntity(runningId, PdfProcessingContract.OP_MERGE, "[]", "{}", ProcessingJobEntity.STATUS_RUNNING, now));
            repo.insertSync(new ProcessingJobEntity(failedId, PdfProcessingContract.OP_MERGE, "[]", "{}", ProcessingJobEntity.STATUS_FAILED, now));
            repo.insertSync(new ProcessingJobEntity(cancelledId, PdfProcessingContract.OP_MERGE, "[]", "{}", ProcessingJobEntity.STATUS_CANCELLED, now));

            AppStorageManager storage = new AppStorageManager(ctx);
            for (int pass = 0; pass < 2; pass++) {
                CountDownLatch latch = new CountDownLatch(1);
                AtomicBoolean ok = new AtomicBoolean(false);
                storage.clearSelectedStorage(false, true, false, success -> {
                    ok.set(success);
                    latch.countDown();
                });
                assertTrue(latch.await(10, TimeUnit.SECONDS));
                assertTrue(ok.get());

                assertTrue("COMPLETED output must survive Clear Cache (pass " + pass + ")", completedFile.exists());
                assertTrue("QUEUED output dir must survive Clear Cache (pass " + pass + ")", queuedFile.exists());
                assertTrue("RUNNING output dir must survive Clear Cache (pass " + pass + ")", runningFile.exists());
                assertFalse("FAILED output dir should be cleaned by Clear Cache", failedFile.exists());
                assertFalse("CANCELLED output dir should be cleaned by Clear Cache", cancelledFile.exists());
            }
        } finally {
            repo.markCancelledSync(queuedId, System.currentTimeMillis());
            repo.markCancelledSync(runningId, System.currentTimeMillis());
            for (File f : allFiles) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
                File p = f.getParentFile();
                if (p != null) {
                    //noinspection ResultOfMethodCallIgnored
                    p.delete();
                }
            }
        }
    }
}
