package com.harsh.pdfstudio.fragments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.widget.FrameLayout;

import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.EditPDF_adap;
import com.harsh.pdfstudio.creation.PdfEditorExporter;
import com.harsh.pdfstudio.custom_view.AddImageView;
import com.harsh.pdfstudio.model.AddImageObject;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.model.SharingPages_VM_edt_pdf;
import com.harsh.pdfstudio.model.Store_pdf_VM_edt_pdf_inp_frag;
import com.harsh.pdfstudio.operations.AddImageOperation;
import com.harsh.pdfstudio.operations.PageRenderContext;
import com.harsh.pdfstudio.renderer.AddImageRenderer;
import com.harsh.pdfstudio.ui.EditPDF;
import com.harsh.pdfstudio.utils.GenerateBitmapFromPDF;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Stack;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class Batch2H1RenderingSafetyInstrumentedTest {

    private Context context;
    private File testDir;
    private File samplePdfFile;
    private File sampleImageFile;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch2h1_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());

        samplePdfFile = new File(testDir, "sample_3pages.pdf");
        createSamplePdf(samplePdfFile, 3);

        sampleImageFile = new File(testDir, "green_stamp.png");
        createSolidImage(sampleImageFile, 200, 100, Color.GREEN);
    }

    @After
    public void tearDown() {
        deleteRecursive(testDir);
    }

    @Test
    public void addImageApply_preservesActiveOverlayStack_andAllowsSubsequentCrop() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            ArrayList<PageItem> selected = new ArrayList<>();
            selected.add(new PageItem(0));
            selected.add(new PageItem(1));

            scenario.onActivity(activity -> {
                Store_pdf_VM_edt_pdf_inp_frag storeVm = new ViewModelProvider(activity)
                        .get(Store_pdf_VM_edt_pdf_inp_frag.class);
                storeVm.pdfRenderer = renderer;

                SharingPages_VM_edt_pdf sharingVm = new ViewModelProvider(activity)
                        .get(SharingPages_VM_edt_pdf.class);
                sharingVm.clearSelectedPageItems();
                for (PageItem p : selected) {
                    sharingVm.addSelectedPageItem(p);
                }

                Edit_Pdf_Edit_Page editFrag = new Edit_Pdf_Edit_Page(renderer);
                activity.getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.Fragment_container, editFrag)
                        .commitNow();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            Thread.sleep(300);

            scenario.onActivity(activity -> {
                Edit_Pdf_Edit_Page editFrag = (Edit_Pdf_Edit_Page) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.Fragment_container);
                assertNotNull(editFrag);
                View root = editFrag.requireView();

                // Open Add Image overlay directly (bypasses external system image picker)
                try {
                    Method addImageLayoutMethod = Edit_Pdf_Edit_Page.class.getDeclaredMethod("addImageLayout");
                    addImageLayoutMethod.setAccessible(true);
                    addImageLayoutMethod.invoke(editFrag);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                assertEquals(View.VISIBLE, root.findViewById(R.id.addImageOverlay).getVisibility());

                // Stage an image directly into AddImageView and apply
                AddImageView addImageView = root.findViewById(R.id.addImageView);
                addImageView.layout(0, 0, 800, 1200);
                Bitmap pageBmp = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888);
                pageBmp.eraseColor(Color.WHITE);
                addImageView.setPageBitmap(pageBmp);

                PageItem imgItem = new PageItem(Uri.fromFile(sampleImageFile), 0);
                editFrag.addedImageUri.add(imgItem);
                Bitmap overlayBmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888);
                overlayBmp.eraseColor(Color.GREEN);
                addImageView.setImageBitmap(overlayBmp, imgItem.getId());

                root.findViewById(R.id.apply_add_img).performClick();
                assertEquals(View.GONE, root.findViewById(R.id.addImageOverlay).getVisibility());

                try {
                    Field overlayField = Edit_Pdf_Edit_Page.class.getDeclaredField("activeOverlay");
                    overlayField.setAccessible(true);
                    Stack<?> stack = (Stack<?>) overlayField.get(editFrag);
                    assertNotNull("activeOverlay must never become null", stack);
                    assertTrue("activeOverlay should be empty after applying Add Image", stack.isEmpty());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }

                // Subsequent tool (Crop) must open cleanly without NullPointerException
                root.findViewById(R.id.cropLayout).performClick();
                assertEquals(View.VISIBLE, root.findViewById(R.id.cropOverlay).getVisibility());
            });
        }
    }

    @Test
    public void sharedPdfRenderer_concurrentThumbnailAndExportAccess_serializesWithoutPageNotClosedCrash() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer sharedRenderer = new PdfRenderer(pfd)) {

            GenerateBitmapFromPDF helperA = new GenerateBitmapFromPDF();
            GenerateBitmapFromPDF helperB = new GenerateBitmapFromPDF();

            List<Callable<Boolean>> tasks = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                final int idx = i;
                tasks.add(() -> {
                    if (idx % 3 == 0) {
                        Bitmap b = helperA.renderPage(idx % 3, sharedRenderer);
                        assertNotNull(b);
                        b.recycle();
                    } else if (idx % 3 == 1) {
                        Bitmap b = helperB.renderHighQualPage(idx % 3, sharedRenderer, 500);
                        assertNotNull(b);
                        b.recycle();
                        float sf = helperA.getScaleFactor(new PageItem(idx % 3), sharedRenderer, context);
                        assertTrue(sf > 0f);
                    } else {
                        File out = new File(testDir, "concurrent_export_" + idx + ".pdf");
                        List<PageItem> pages = Collections.singletonList(new PageItem(idx % 3));
                        PdfEditorExporter.exportPagesToPdf(context, pages, sharedRenderer, Collections.emptyMap(), out);
                        assertTrue(out.exists() && out.length() > 0);
                    }
                    return true;
                });
            }

            List<Future<Boolean>> futures = pool.invokeAll(tasks);
            for (Future<Boolean> f : futures) {
                assertTrue(f.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void addImageRenderer_missingUriOnWorkerThread_throwsIOExceptionWithoutToastCrash() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<Throwable> result = worker.submit(() -> {
                Bitmap target = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888);
                target.eraseColor(Color.WHITE);
                try {
                    AddImageObject missing = new AddImageObject(
                            0,
                            Uri.parse("file:///nonexistent/missing_image_12345.png"),
                            new RectF(0.1f, 0.1f, 0.5f, 0.3f),
                            0f,
                            false,
                            false
                    );
                    AddImageOperation op = new AddImageOperation(context, Collections.singletonList(missing));
                    op.apply(new PageRenderContext(target));
                    return null;
                } catch (Throwable t) {
                    return t;
                } finally {
                    target.recycle();
                }
            });

            Throwable thrown = result.get(10, TimeUnit.SECONDS);
            assertNotNull("Expected IOException for missing image URI", thrown);
            assertTrue("Expected IOException, got: " + thrown.getClass().getName(), thrown instanceof IOException);
        } finally {
            worker.shutdownNow();
        }
    }

    @Test
    public void addImageRenderer_nonSquarePagePlacement_placesPixelsInsideExpectedRegion() throws Exception {
        Bitmap target = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888);
        target.eraseColor(Color.WHITE);
        try {
            // Normalized center quadrant: x in [0.25, 0.75] => [100, 300], y in [0.25, 0.50] => [200, 400]
            AddImageObject obj = new AddImageObject(
                    0,
                    Uri.fromFile(sampleImageFile),
                    new RectF(0.25f, 0.25f, 0.75f, 0.50f),
                    0f,
                    false,
                    false
            );
            AddImageRenderer renderer = new AddImageRenderer(
                    context,
                    new Canvas(target),
                    Collections.singletonList(obj),
                    target
            );
            Bitmap out = renderer.renderImagesOnPages();
            assertEquals(Color.GREEN, out.getPixel(200, 300));
            assertEquals(Color.WHITE, out.getPixel(50, 50));
            assertEquals(Color.WHITE, out.getPixel(350, 700));
        } finally {
            target.recycle();
        }
    }

    @Test
    public void addImageRenderer_mapNormalizedBounds_nonSquareAndZeroDimensions() {
        RectF normalized = new RectF(0.25f, 0.125f, 0.75f, 0.375f);

        RectF portrait = AddImageRenderer.mapNormalizedBoundsToBitmap(normalized, 400, 800);
        assertEquals(100f, portrait.left, 0.01f);
        assertEquals(100f, portrait.top, 0.01f);
        assertEquals(300f, portrait.right, 0.01f);
        assertEquals(300f, portrait.bottom, 0.01f);

        RectF landscape = AddImageRenderer.mapNormalizedBoundsToBitmap(normalized, 1200, 600);
        assertEquals(300f, landscape.left, 0.01f);
        assertEquals(75f, landscape.top, 0.01f);
        assertEquals(900f, landscape.right, 0.01f);
        assertEquals(225f, landscape.bottom, 0.01f);

        assertTrue(AddImageRenderer.mapNormalizedBoundsToBitmap(normalized, 0, 800).isEmpty());
        assertTrue(AddImageRenderer.mapNormalizedBoundsToBitmap(normalized, 400, 0).isEmpty());
        assertTrue(AddImageRenderer.mapNormalizedBoundsToBitmap(null, 400, 800).isEmpty());
    }

    @Test
    public void editPdfAdapter_nullOrFailedThumbnailRender_doesNotCrashLruCache() throws Exception {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            scenario.onActivity(activity -> {
                EditPDF_adap adapter = new EditPDF_adap(null, activity);
                adapter.setFileList(Collections.singletonList(new PageItem(0)));
                FrameLayout parent = new FrameLayout(activity);
                EditPDF_adap.ViewHolder holder = adapter.onCreateViewHolder(parent, 0);
                adapter.onBindViewHolder(holder, 0);
            });
            // Allow background executorService in EditPDF_adap to finish render attempt with null PdfRenderer
            Thread.sleep(500);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        }
    }

    private void createSamplePdf(File file, int pageCount) throws IOException {
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setTextSize(24f);
        for (int i = 0; i < pageCount; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(200, 400, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            paint.setColor(Color.BLACK);
            canvas.drawText("Page " + (i + 1), 20f, 50f, paint);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
    }

    private void createSolidImage(File file, int w, int h, int color) throws IOException {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(color);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } finally {
            bmp.recycle();
        }
    }

    private void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursive(child);
            }
        }
        file.delete();
    }
}
