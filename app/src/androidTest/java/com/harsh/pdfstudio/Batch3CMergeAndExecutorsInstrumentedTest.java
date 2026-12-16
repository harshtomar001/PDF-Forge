package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.creation.PDF_Merging;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.utils.AppExecutors;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class Batch3CMergeAndExecutorsInstrumentedTest {

    private Context context;
    private File testDir;
    private final ArrayList<File> createdExternalOutputs = new ArrayList<>();

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch3c_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
    }

    @After
    public void tearDown() {
        for (File f : createdExternalOutputs) {
            if (f != null && f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        createdExternalOutputs.clear();
        deleteRecursive(testDir);
    }

    @Test
    public void mergePDFs_preservesOrderPageCountAndDoesNotLeakOpenFds() throws Exception {
        File pdf1 = new File(testDir, "part1.pdf");
        File pdf2 = new File(testDir, "part2.pdf");
        File pdf3 = new File(testDir, "part3.pdf");
        createPdf(pdf1, 2);
        createPdf(pdf2, 1);
        createPdf(pdf3, 3);

        ArrayList<FileItem> inputs = new ArrayList<>();
        inputs.add(new FileItem("part1", Uri.fromFile(pdf1), pdf1.length(), 2));
        inputs.add(new FileItem("part2", Uri.fromFile(pdf2), pdf2.length(), 1));
        inputs.add(new FileItem("part3", Uri.fromFile(pdf3), pdf3.length(), 3));

        int fdBefore = countOpenFds();
        long startNs = System.nanoTime();
        FileItem merged = PDF_Merging.mergePDFs(context, inputs);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
        int fdAfter = countOpenFds();

        assertNotNull("Merged output should not be null (elapsedMs=" + elapsedMs + ")", merged);
        assertEquals(6, merged.getPageCount());
        assertTrue(merged.getFileSize() > 0);

        File outDir = new File(context.getExternalFilesDir(null), "PDFStudio");
        File outFile = new File(outDir, merged.getName() + ".pdf");
        createdExternalOutputs.add(outFile);
        assertTrue(outFile.exists());

        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(outFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {
            assertEquals(6, renderer.getPageCount());
        }

        assertTrue("Open FD count should not grow significantly across merge: before="
                        + fdBefore + " after=" + fdAfter,
                fdAfter <= fdBefore + 2);
    }

    @Test
    public void mergePDFs_invalidAndCorruptInputs_returnNullWithoutLeakingPartialOutput() throws Exception {
        assertNull(PDF_Merging.mergePDFs(context, null));
        assertNull(PDF_Merging.mergePDFs(context, new ArrayList<>()));

        File corrupt = new File(testDir, "corrupt.pdf");
        try (FileOutputStream fos = new FileOutputStream(corrupt)) {
            fos.write("INVALID_PDF_DATA".getBytes(StandardCharsets.UTF_8));
        }
        ArrayList<FileItem> inputs = new ArrayList<>();
        inputs.add(new FileItem("corrupt", Uri.fromFile(corrupt), corrupt.length(), 1));

        File outDir = new File(context.getExternalFilesDir(null), "PDFStudio");
        int beforeCount = outDir.exists() && outDir.listFiles() != null ? outDir.listFiles().length : 0;
        assertNull(PDF_Merging.mergePDFs(context, inputs));
        int afterCount = outDir.exists() && outDir.listFiles() != null ? outDir.listFiles().length : 0;
        assertEquals(beforeCount, afterCount);
    }

    @Test
    public void mergePDFs_interruptedThread_returnsNullWithoutPartialOutput() throws Exception {
        File pdf1 = new File(testDir, "cancel1.pdf");
        createPdf(pdf1, 2);
        ArrayList<FileItem> inputs = new ArrayList<>();
        inputs.add(new FileItem("cancel1", Uri.fromFile(pdf1), pdf1.length(), 2));

        File outDir = new File(context.getExternalFilesDir(null), "PDFStudio");
        int beforeCount = outDir.exists() && outDir.listFiles() != null ? outDir.listFiles().length : 0;

        Thread.currentThread().interrupt();
        try {
            assertNull(PDF_Merging.mergePDFs(context, inputs));
        } finally {
            Thread.interrupted();
        }

        int afterCount = outDir.exists() && outDir.listFiles() != null ? outDir.listFiles().length : 0;
        assertEquals(beforeCount, afterCount);
    }

    @Test
    public void sharedExecutors_runConcurrentTasksSafelyAndStayActive() throws Exception {
        CountDownLatch latch = new CountDownLatch(3);
        AppExecutors.diskIo().execute(latch::countDown);
        AppExecutors.networkIo().execute(latch::countDown);
        AppExecutors.cpu().execute(latch::countDown);

        assertTrue(latch.await(5, TimeUnit.SECONDS));
        assertFalse(AppExecutors.diskIo().isShutdown());
        assertFalse(AppExecutors.networkIo().isShutdown());
        assertFalse(AppExecutors.cpu().isShutdown());
    }

    private static int countOpenFds() {
        File fdDir = new File("/proc/self/fd");
        String[] list = fdDir.list();
        return list != null ? list.length : 0;
    }

    private static void createPdf(File outFile, int pages) throws IOException {
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        for (int i = 1; i <= pages; i++) {
            PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(200, 300, i).create());
            Canvas canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            canvas.drawText("Merge Page " + i, 20, 40, paint);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursive(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
