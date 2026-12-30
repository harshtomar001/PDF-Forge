package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.adapter.MergePdfAdapter;
import com.harsh.pdfstudio.model.MergePdfItem;
import com.harsh.pdfstudio.model.MergePdfViewModel;
import com.harsh.pdfstudio.ui.MergePdfActivity;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.HistoryThumbnailCache;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class MergePdfIconAndViewerNavigationInstrumentedTest {

    private Context context;
    private File testDir;
    private File validPdf1;
    private File validPdf2;
    private File corruptPdf;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        testDir = new File(context.getCacheDir(), "merge_pdf_icon_nav_test");
        if (!testDir.exists()) {
            assertTrue(testDir.mkdirs());
        }
        validPdf1 = createSamplePdf(new File(testDir, "first_doc.pdf"), Color.BLUE, "First");
        validPdf2 = createSamplePdf(new File(testDir, "second_doc.pdf"), Color.GREEN, "Second");
        corruptPdf = new File(testDir, "corrupt_doc.pdf");
        try (FileOutputStream fos = new FileOutputStream(corruptPdf)) {
            fos.write("not-a-valid-pdf".getBytes(StandardCharsets.UTF_8));
        }
        HistoryThumbnailCache.clear();
    }

    @After
    public void tearDown() {
        HistoryThumbnailCache.clear();
        if (testDir != null && testDir.exists()) {
            File[] files = testDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
            //noinspection ResultOfMethodCallIgnored
            testDir.delete();
        }
    }

    @Test
    public void adapter_rendersThumbnailForValidPdf_andFallbackForCorruptPdf() throws Exception {
        MergePdfItem validItem = new MergePdfItem(Uri.fromFile(validPdf1), validPdf1.getName(), validPdf1.length());
        MergePdfItem corruptItem = new MergePdfItem(Uri.fromFile(corruptPdf), corruptPdf.getName(), corruptPdf.length());

        AtomicReference<MergePdfAdapter.PdfViewHolder> validHolderRef = new AtomicReference<>();
        AtomicReference<MergePdfAdapter.PdfViewHolder> corruptHolderRef = new AtomicReference<>();
        CountDownLatch boundLatch = new CountDownLatch(1);

        Instrumentation instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            MergePdfAdapter adapter = new MergePdfAdapter(new MergePdfAdapter.Listener() {
                @Override public void onItemClicked(MergePdfItem item) {}
                @Override public void onItemDeleted(MergePdfItem item) {}
                @Override public void onItemMoved(int fromPosition, int toPosition) {}
                @Override public void onDragHandleTouched(MergePdfAdapter.PdfViewHolder holder) {}
            });
            adapter.submitList(Arrays.asList(validItem, corruptItem));

            Context themedContext = new android.view.ContextThemeWrapper(context, R.style.Theme_PDF_Formatter);
            FrameLayout parent = new FrameLayout(themedContext);
            MergePdfAdapter.PdfViewHolder h1 = adapter.onCreateViewHolder(parent, 0);
            MergePdfAdapter.PdfViewHolder h2 = adapter.onCreateViewHolder(parent, 0);
            adapter.onBindViewHolder(h1, 0);
            adapter.onBindViewHolder(h2, 1);

            validHolderRef.set(h1);
            corruptHolderRef.set(h2);
            boundLatch.countDown();
        });

        assertTrue(boundLatch.await(5, TimeUnit.SECONDS));

        // Wait up to 5 seconds for async diskIo thumbnail rendering to post back to main thread
        long deadline = System.currentTimeMillis() + 5000L;
        boolean hasBitmap = false;
        while (System.currentTimeMillis() < deadline) {
            CountDownLatch checkLatch = new CountDownLatch(1);
            AtomicReference<Boolean> bitmapReady = new AtomicReference<>(false);
            instrumentation.runOnMainSync(() -> {
                ImageView iv = validHolderRef.get().itemView.findViewById(R.id.ivPdfThumbnail);
                bitmapReady.set(iv != null && iv.getDrawable() instanceof BitmapDrawable);
                checkLatch.countDown();
            });
            assertTrue(checkLatch.await(2, TimeUnit.SECONDS));
            if (Boolean.TRUE.equals(bitmapReady.get())) {
                hasBitmap = true;
                break;
            }
            Thread.sleep(50);
        }

        assertTrue("Expected valid PDF item to render a BitmapDrawable thumbnail", hasBitmap);

        CountDownLatch corruptCheckLatch = new CountDownLatch(1);
        instrumentation.runOnMainSync(() -> {
            ImageView ivCorrupt = corruptHolderRef.get().itemView.findViewById(R.id.ivPdfThumbnail);
            assertNotNull(ivCorrupt);
            assertNotNull(ivCorrupt.getDrawable());
            assertFalse(
                    "Corrupt PDF must keep vector fallback icon instead of BitmapDrawable",
                    ivCorrupt.getDrawable() instanceof BitmapDrawable
            );
            corruptCheckLatch.countDown();
        });
        assertTrue(corruptCheckLatch.await(2, TimeUnit.SECONDS));
    }

    @Test
    public void adapter_itemClickAndDeleteClick_remainIndependent_andRecycledViewResets() throws Exception {
        MergePdfItem item1 = new MergePdfItem(Uri.fromFile(validPdf1), validPdf1.getName(), validPdf1.length());
        MergePdfItem item2 = new MergePdfItem(Uri.fromFile(validPdf2), validPdf2.getName(), validPdf2.length());

        AtomicReference<MergePdfItem> clickedRef = new AtomicReference<>();
        AtomicReference<MergePdfItem> deletedRef = new AtomicReference<>();
        AtomicInteger movedCount = new AtomicInteger(0);

        Instrumentation instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation();
        CountDownLatch latch = new CountDownLatch(1);

        instrumentation.runOnMainSync(() -> {
            Context themedContext = new android.view.ContextThemeWrapper(context, R.style.Theme_PDF_Formatter);
            RecyclerView rv = new RecyclerView(themedContext);
            rv.setLayoutManager(new LinearLayoutManager(themedContext));
            MergePdfAdapter adapter = new MergePdfAdapter(new MergePdfAdapter.Listener() {
                @Override public void onItemClicked(MergePdfItem item) { clickedRef.set(item); }
                @Override public void onItemDeleted(MergePdfItem item) { deletedRef.set(item); }
                @Override public void onItemMoved(int fromPosition, int toPosition) { movedCount.incrementAndGet(); }
                @Override public void onDragHandleTouched(MergePdfAdapter.PdfViewHolder holder) {}
            });
            rv.setAdapter(adapter);
            adapter.submitList(Arrays.asList(item1, item2));

            rv.measure(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            rv.layout(0, 0, 1080, 1000);

            RecyclerView.ViewHolder vh0 = rv.findViewHolderForAdapterPosition(0);
            RecyclerView.ViewHolder vh1 = rv.findViewHolderForAdapterPosition(1);
            assertNotNull(vh0);
            assertNotNull(vh1);

            // Tapping item 1 opens item 1 without deleting
            vh1.itemView.performClick();
            assertEquals(item2, clickedRef.get());
            assertEquals(null, deletedRef.get());

            // Tapping delete on item 0 deletes item 0 without changing clickedRef
            vh0.itemView.findViewById(R.id.ivDelete).performClick();
            assertEquals(item1, deletedRef.get());
            assertEquals(item2, clickedRef.get());

            // Recycling resets fallback icon cleanly
            adapter.onViewRecycled((MergePdfAdapter.PdfViewHolder) vh0);
            ImageView iv0 = vh0.itemView.findViewById(R.id.ivPdfThumbnail);
            assertFalse(iv0.getDrawable() instanceof BitmapDrawable);

            adapter.onItemMove(0, 1);
            assertEquals(1, movedCount.get());
            latch.countDown();
        });

        assertTrue(latch.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void mergePdfInputFragment_tappingSecondPdf_launchesPdfViewerWithExactUri() {
        Instrumentation instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(
                PdfViewerActivity.class.getName(),
                null,
                false
        );
        Activity launchedViewer = null;
        try (ActivityScenario<MergePdfActivity> scenario = ActivityScenario.launch(MergePdfActivity.class)) {
            MergePdfItem first = new MergePdfItem(Uri.fromFile(validPdf1), validPdf1.getName(), validPdf1.length());
            MergePdfItem second = new MergePdfItem(Uri.fromFile(validPdf2), validPdf2.getName(), validPdf2.length());

            scenario.onActivity(activity -> {
                MergePdfViewModel vm = new ViewModelProvider(activity).get(MergePdfViewModel.class);
                vm.addPdf(first);
                vm.addPdf(second);
            });

            scenario.onActivity(activity -> {
                RecyclerView rv = activity.findViewById(R.id.selectedPdfRecyclerView);
                assertNotNull(rv);
                RecyclerView.ViewHolder vh1 = rv.findViewHolderForAdapterPosition(1);
                assertNotNull("Expected second Merge PDF item ViewHolder", vh1);
                vh1.itemView.performClick();
            });

            launchedViewer = monitor.waitForActivityWithTimeout(5000L);
            assertNotNull("Expected PdfViewerActivity to launch on item click", launchedViewer);
            Intent intent = launchedViewer.getIntent();
            assertNotNull(intent);
            assertEquals(second.getUri(), intent.getData());
            assertEquals(second.getUri(), intent.getParcelableExtra("pdf_uri"));
            assertEquals("view", intent.getStringExtra("mode"));
            assertTrue(
                    "Expected FLAG_GRANT_READ_URI_PERMISSION on viewer intent",
                    (intent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
            );
        } finally {
            instrumentation.removeMonitor(monitor);
            if (launchedViewer != null) {
                launchedViewer.finish();
            }
        }
    }

    private static File createSamplePdf(File target, int color, String label) throws Exception {
        PdfDocument doc = new PdfDocument();
        PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(200, 300, 1).create();
        PdfDocument.Page page = doc.startPage(info);
        Canvas canvas = page.getCanvas();
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint();
        paint.setColor(color);
        paint.setTextSize(24f);
        canvas.drawText(label, 24f, 80f, paint);
        doc.finishPage(page);
        try (FileOutputStream fos = new FileOutputStream(target)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
        return target;
    }
}
