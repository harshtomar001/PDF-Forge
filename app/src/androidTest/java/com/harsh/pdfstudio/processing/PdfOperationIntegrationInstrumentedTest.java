package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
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
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.testing.SynchronousExecutor;
import androidx.work.testing.TestListenableWorkerBuilder;
import androidx.work.testing.WorkManagerTestInitHelper;

import com.harsh.pdfstudio.creation.PDF_Compression;
import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.utils.Page_Count;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class PdfOperationIntegrationInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobRepository repository;
    private WorkManager workManager;
    private PdfProcessingManager manager;
    private File samplePdf1;
    private File samplePdf2;
    private File sampleImage;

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

        samplePdf1 = createRealPdf("phase4d_sample1_" + System.currentTimeMillis() + ".pdf", 2);
        samplePdf2 = createRealPdf("phase4d_sample2_" + System.currentTimeMillis() + ".pdf", 2);
        sampleImage = createRealImage("phase4d_img_" + System.currentTimeMillis() + ".png");
    }

    @After
    public void tearDown() {
        PdfProcessingEngine.Registry.setEngineForTest(null);
        PdfProcessingManager.setInstanceForTest(null);
        ProcessingJobRepository.setInstanceForTest(null);
        if (database != null && database.isOpen()) {
            database.close();
        }
        deleteIfExists(samplePdf1);
        deleteIfExists(samplePdf2);
        deleteIfExists(sampleImage);
    }

    private File createRealPdf(String name, int pages) throws Exception {
        File f = new File(context.getCacheDir(), name);
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        paint.setTextSize(24f);
        for (int i = 1; i <= pages; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(300, 400, i).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas c = page.getCanvas();
            c.drawColor(Color.WHITE);
            c.drawText("Phase 4D Page " + i, 40f, 100f, paint);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(f)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
        return f;
    }

    private File createRealImage(String name) throws Exception {
        File f = new File(context.getCacheDir(), name);
        Bitmap bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.BLUE);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } finally {
            bmp.recycle();
        }
        return f;
    }

    private static void deleteIfExists(File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private ProcessingJobEntity runWorkerForJob(String jobId) throws Exception {
        PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, jobId).build())
                .build();
        ListenableWorker.Result result = worker.startWork().get(30, TimeUnit.SECONDS);
        assertEquals(ListenableWorker.Result.success(), result);
        ProcessingJobEntity entity = repository.getByIdSync(jobId);
        assertNotNull(entity);
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, entity.getStatus());
        assertEquals(100, entity.getProgress());
        assertNotNull(entity.getOutputReference());
        return entity;
    }

    private List<JobInputReference> pdfInput(File f) {
        return Collections.singletonList(
                new JobInputReference(Uri.fromFile(f).toString(), f.getName(), false, f.getAbsolutePath())
        );
    }

    @Test
    public void rotateOperationEndToEnd() throws Exception {
        JSONObject opts = new JSONObject();
        opts.put("rotationDegrees", 90);
        opts.put("outputFileName", "rot_4d.pdf");

        String jobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_ROTATE, pdfInput(samplePdf1), opts.toString());
        ProcessingJobEntity entity = runWorkerForJob(jobId);
        assertEquals(2, Page_Count.getPdfPageCount(context, Uri.parse(entity.getOutputReference())));
    }

    @Test
    public void reverseOperationEndToEnd() throws Exception {
        JSONObject opts = new JSONObject();
        opts.put("outputFileName", "rev_4d.pdf");

        String jobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_REVERSE, pdfInput(samplePdf1), opts.toString());
        ProcessingJobEntity entity = runWorkerForJob(jobId);
        assertEquals(2, Page_Count.getPdfPageCount(context, Uri.parse(entity.getOutputReference())));
    }

    @Test
    public void splitOperationEndToEnd() throws Exception {
        JSONObject opts = new JSONObject();
        opts.put("splitIndividual", false);
        opts.put("fromPage", 1);
        opts.put("toPage", 1);

        String jobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_SPLIT, pdfInput(samplePdf1), opts.toString());
        ProcessingJobEntity entity = runWorkerForJob(jobId);
        assertEquals(1, Page_Count.getPdfPageCount(context, Uri.parse(entity.getOutputReference())));
    }

    @Test
    public void compressOperationEndToEnd() throws Exception {
        JSONObject opts = new JSONObject();
        opts.put("mode", PDF_Compression.CompressMode.LARGE.name());
        opts.put("outputFileName", "comp_4d.pdf");

        String jobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_COMPRESS, pdfInput(samplePdf1), opts.toString());
        ProcessingJobEntity entity = runWorkerForJob(jobId);
        assertEquals(2, Page_Count.getPdfPageCount(context, Uri.parse(entity.getOutputReference())));
    }

    @Test
    public void extractImagesOperationEndToEnd() throws Exception {
        JSONObject opts = new JSONObject();
        opts.put("firstPage", 1);
        opts.put("lastPage", 2);
        opts.put("format", "PNG");
        opts.put("quality", "MEDIUM");
        opts.put("threadCount", 1);

        String jobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_EXTRACT_IMAGES, pdfInput(samplePdf1), opts.toString());
        ProcessingJobEntity entity = runWorkerForJob(jobId);
        JSONArray arr = new JSONArray(entity.getOutputReference());
        assertEquals(2, arr.length());
    }

    @Test
    public void imageToPdfOperationEndToEnd() throws Exception {
        JSONObject opts = new JSONObject();
        opts.put("outputFileName", "img2pdf_4d.pdf");
        List<JobInputReference> imgs = Collections.singletonList(
                new JobInputReference(Uri.fromFile(sampleImage).toString(), sampleImage.getName(), false, sampleImage.getAbsolutePath())
        );

        String jobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_IMAGE_TO_PDF, imgs, opts.toString());
        ProcessingJobEntity entity = runWorkerForJob(jobId);
        assertEquals(1, Page_Count.getPdfPageCount(context, Uri.parse(entity.getOutputReference())));
    }

    @Test
    public void mergeOperationEndToEnd() throws Exception {
        JSONObject opts = new JSONObject();
        opts.put("outputFileName", "merged_4d.pdf");
        List<JobInputReference> inputs = Arrays.asList(
                new JobInputReference(Uri.fromFile(samplePdf1).toString(), samplePdf1.getName(), false, samplePdf1.getAbsolutePath()),
                new JobInputReference(Uri.fromFile(samplePdf2).toString(), samplePdf2.getName(), false, samplePdf2.getAbsolutePath())
        );

        String jobId = manager.enqueueHeavyJob(PdfProcessingContract.OP_MERGE, inputs, opts.toString());
        ProcessingJobEntity entity = runWorkerForJob(jobId);
        assertEquals(4, Page_Count.getPdfPageCount(context, Uri.parse(entity.getOutputReference())));
    }

    @Test
    public void cancellationPreventsCompletionAndPreservesTerminalState() throws Exception {
        String jobId = java.util.UUID.randomUUID().toString();
        ProcessingJobEntity entity = new ProcessingJobEntity(
                jobId,
                PdfProcessingContract.OP_ROTATE,
                JobInputReference.toJson(pdfInput(samplePdf1)),
                "{}",
                ProcessingJobEntity.STATUS_QUEUED,
                System.currentTimeMillis()
        );
        assertTrue(repository.insertSync(entity));

        manager.cancelJob(jobId);

        ProcessingJobEntity cancelled = repository.getByIdSync(jobId);
        assertNotNull(cancelled);
        assertEquals(ProcessingJobEntity.STATUS_CANCELLED, cancelled.getStatus());

        // Even if a worker later starts for this cancelled job, terminal CANCELLED state is preserved.
        PdfProcessingWorker worker = TestListenableWorkerBuilder.from(context, PdfProcessingWorker.class)
                .setInputData(new Data.Builder().putString(PdfProcessingContract.KEY_JOB_ID, jobId).build())
                .build();
        ListenableWorker.Result result = worker.startWork().get(10, TimeUnit.SECONDS);
        assertTrue(result instanceof ListenableWorker.Result.Failure);
        assertEquals(
                PdfProcessingContract.ERR_CANCELLED,
                ((ListenableWorker.Result.Failure) result).getOutputData().getString("error_code")
        );

        ProcessingJobEntity afterWorker = repository.getByIdSync(jobId);
        assertNotNull(afterWorker);
        assertEquals(ProcessingJobEntity.STATUS_CANCELLED, afterWorker.getStatus());
    }
}
