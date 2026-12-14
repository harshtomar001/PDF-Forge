package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.adapter.EditPDF_adap;
import com.harsh.pdfstudio.adapter.ExtractPdfPagesAdapter;
import com.harsh.pdfstudio.adapter.Split_PDF_Adap_1;
import com.harsh.pdfstudio.custom_view.AddImageView;
import com.harsh.pdfstudio.custom_view.AddTextView;
import com.harsh.pdfstudio.custom_view.ColorPickerView;
import com.harsh.pdfstudio.custom_view.CropImageView;
import com.harsh.pdfstudio.custom_view.EraserView;
import com.harsh.pdfstudio.model.AddTextObject;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.ui.EditPDF;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.Future;

@RunWith(AndroidJUnit4.class)
public class Batch2H4B3AdapterViewLifecycleInstrumentedTest {

    private Context context;
    private File testDir;
    private File samplePdfFile;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch2h4b3_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
        samplePdfFile = new File(testDir, "h4b3_sample_3pages.pdf");
        createSamplePdf(samplePdfFile, 3);
    }

    @After
    public void tearDown() {
        deleteRecursive(testDir);
    }

    @Test
    public void editPdfAdap_recycleInvalidatesRequest_andShutdownIsIdempotent() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            scenario.onActivity(activity -> {
                EditPDF_adap adapter = new EditPDF_adap(renderer);
                adapter.setFileList(Arrays.asList(new PageItem(0), new PageItem(1), new PageItem(2)));
                FrameLayout parent = new FrameLayout(activity);
                EditPDF_adap.ViewHolder holder = adapter.onCreateViewHolder(parent, 0);

                adapter.onBindViewHolder(holder, 0);
                long genBeforeRecycle = getLongField(holder, "renderGeneration");
                adapter.onViewRecycled(holder);
                long genAfterRecycle = getLongField(holder, "renderGeneration");

                assertTrue("renderGeneration must advance on recycle", genAfterRecycle > genBeforeRecycle);
                assertNull("pendingTask must be cleared on recycle", getField(holder, "pendingTask"));
                ImageView preview = (ImageView) getField(holder, "pagePreview");
                assertNull("ImageView drawable must be cleared on recycle", preview.getDrawable());

                // Idempotent shutdown
                adapter.shutdown();
                adapter.shutdown();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void splitPdfAdap1_recycleAndIdempotentShutdown_andSkipsRecycledCache() throws Exception {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd);
             ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {

            scenario.onActivity(activity -> {
                Split_PDF_Adap_1 adapter = new Split_PDF_Adap_1(new ArrayList<>(Arrays.asList(1, 2, 3)), renderer);
                FrameLayout parent = new FrameLayout(activity);
                Split_PDF_Adap_1.ViewHolder holder = adapter.onCreateViewHolder(parent, 0);

                // Seed a recycled bitmap in cache for page 0 -> bind must ignore it without crashing
                LruCache<Integer, Bitmap> cache = (LruCache<Integer, Bitmap>) getField(adapter, "bitmapCache");
                Bitmap recycledBmp = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
                recycledBmp.recycle();
                cache.put(0, recycledBmp);

                adapter.onBindViewHolder(holder, 0);
                long genBefore = getLongField(holder, "renderGeneration");
                adapter.onViewRecycled(holder);
                long genAfter = getLongField(holder, "renderGeneration");

                assertTrue(genAfter > genBefore);
                assertNull(getField(holder, "pendingTask"));
                ImageView iv = (ImageView) getField(holder, "pdfPage");
                assertNull(iv.getDrawable());

                adapter.shutdown();
                adapter.shutdown();
                assertEquals(0, cache.size());
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        }
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void extractPdfPagesAdapter_recycleCancelsPending_andReleaseIsIdempotent() throws Exception {
        ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer = new PdfRenderer(pfd);
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            scenario.onActivity(activity -> {
                ExtractPdfPagesAdapter adapter = new ExtractPdfPagesAdapter(pfd, renderer, null);
                RecyclerView.Adapter rawAdapter = adapter;
                FrameLayout parent = new FrameLayout(activity);
                RecyclerView.ViewHolder holder = rawAdapter.onCreateViewHolder(parent, 0);

                rawAdapter.onBindViewHolder(holder, 0);
                long genBefore = getLongField(holder, "renderGeneration");
                rawAdapter.onViewRecycled(holder);
                long genAfter = getLongField(holder, "renderGeneration");

                assertTrue(genAfter > genBefore);
                assertNull(getField(holder, "pendingTask"));
                assertEquals(RecyclerView.NO_POSITION, ((Integer) getField(holder, "boundPageIndex")).intValue());
                ImageView pageImage = (ImageView) getField(holder, "pageImage");
                assertNull(pageImage.getDrawable());

                adapter.release();
                adapter.release();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        } finally {
            try { renderer.close(); } catch (Exception ignored) {}
            try { pfd.close(); } catch (Exception ignored) {}
        }
    }

    @Test
    public void customViews_releaseResources_isIdempotent_andRespectsBitmapOwnership() {
        try (ActivityScenario<EditPDF> scenario = ActivityScenario.launch(EditPDF.class)) {
            scenario.onActivity(activity -> {
                Bitmap borrowedPage = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888);
                borrowedPage.eraseColor(Color.WHITE);

                try {
                    // 1. EraserView: recycles exclusively owned workingBitmap, never borrowed pageBitmap
                    EraserView eraserView = new EraserView(activity);
                    eraserView.setPageBitmap(borrowedPage);
                    Bitmap working = eraserView.getWorkingBitmap();
                    assertNotNull(working);
                    assertTrue(working != borrowedPage);
                    eraserView.releaseResources();
                    eraserView.releaseResources();
                    assertTrue("Owned workingBitmap must be recycled", working.isRecycled());
                    assertFalse("Borrowed pageBitmap must never be recycled", borrowedPage.isRecycled());
                    assertNull(eraserView.getWorkingBitmap());

                    // 2. AddImageView: clears listener & borrowed reference, preserves borrowed bitmap
                    AddImageView addImageView = new AddImageView(activity);
                    addImageView.layout(0, 0, 400, 600);
                    addImageView.setPageBitmap(borrowedPage);
                    addImageView.setOnImageSelectionListener(img -> {});
                    Bitmap overlayBmp = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
                    addImageView.setImageBitmap(overlayBmp, 1L);
                    addImageView.releaseResources();
                    addImageView.releaseResources();
                    assertFalse(borrowedPage.isRecycled());
                    assertTrue(addImageView.getImageList().isEmpty());
                    assertNull(getField(addImageView, "selectionListener"));

                    // 3. AddTextView: cancels active animator & clears listener without recycling pageBitmap
                    AddTextView addTextView = new AddTextView(activity);
                    addTextView.layout(0, 0, 400, 600);
                    addTextView.setPageBitmap(borrowedPage);
                    addTextView.setAddTextObjectListener(new AddTextView.addTextObjectListener() {
                        @Override public void onTextSizeChanged(float newSize) {}
                        @Override public void objectSelected(AddTextObject object) {}
                        @Override public void onPencilClick(AddTextObject object) {}
                        @Override public void onTouchOutsidePencil(boolean isTouchingInsideSelectedTextBox) {}
                    });
                    AddTextObject textObj = addTextView.addNewText();
                    try {
                        java.lang.reflect.Method shake = AddTextView.class.getDeclaredMethod("showTextLimitFeedback", AddTextObject.class);
                        shake.setAccessible(true);
                        shake.invoke(addTextView, textObj);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                    assertNotNull(getField(addTextView, "activeShakeAnimator"));
                    addTextView.releaseResources();
                    addTextView.releaseResources();
                    assertFalse(borrowedPage.isRecycled());
                    assertNull(getField(addTextView, "activeShakeAnimator"));
                    assertNull(getField(addTextView, "listener"));

                    // 4. CropImageView: clears listener & borrowed bitmap without recycling
                    CropImageView cropView = new CropImageView(activity);
                    cropView.setBitmap(borrowedPage);
                    cropView.setOnCropChangedListener(new CropImageView.OnCropChangedListener() {
                        @Override public void onCropChanged(android.graphics.Rect cropRect) {}
                        @Override public void isCropChanged(boolean isChanged) {}
                    });
                    cropView.releaseResources();
                    cropView.releaseResources();
                    assertFalse(borrowedPage.isRecycled());
                    assertNull(getField(cropView, "listener"));

                    // 5. ColorPickerView + child sliders: clears listeners idempotently
                    ColorPickerView picker = new ColorPickerView(activity);
                    picker.setOnColorChangedListener(new ColorPickerView.OnColorChangedListener() {
                        @Override public void onColorChanged(int color) {}
                        @Override public void getHex(String hex) {}
                    });
                    picker.releaseResources();
                    picker.releaseResources();
                    assertNull(getField(picker, "listener"));
                } finally {
                    if (!borrowedPage.isRecycled()) {
                        borrowedPage.recycle();
                    }
                }
            });
        }
    }

    private static Object getField(Object target, String name) {
        try {
            Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(target);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static long getLongField(Object target, String name) {
        return ((Long) getField(target, name)).longValue();
    }

    private static void createSamplePdf(File file, int pageCount) throws IOException {
        PdfDocument doc = new PdfDocument();
        for (int i = 0; i < pageCount; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(200, 300, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            page.getCanvas().drawColor(Color.WHITE);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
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
        file.delete();
    }
}
