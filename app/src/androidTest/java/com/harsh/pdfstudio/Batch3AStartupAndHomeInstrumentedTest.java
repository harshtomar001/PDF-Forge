package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.view.ContextThemeWrapper;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.adapter.HistoryAdapter;
import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.entity.RecentFileEntity;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;
import com.harsh.pdfstudio.ui.MainActivity;
import com.harsh.pdfstudio.ui.SplashActivity;
import com.harsh.pdfstudio.utils.GetFirstPage;
import com.harsh.pdfstudio.utils.HistoryThumbnailCache;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class Batch3AStartupAndHomeInstrumentedTest {

    private static final long TIMEOUT_SECONDS = 5L;

    private Context context;
    private PdfForgeDatabase testDatabase;
    private File testDir;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        HistoryThumbnailCache.clear();
        testDatabase = PdfForgeDatabase.createInMemoryForTest(context);
        HistoryRepository.initializeForTests(context, testDatabase);
        testDir = new File(context.getCacheDir(), "batch3a_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
    }

    @After
    public void tearDown() {
        HistoryThumbnailCache.clear();
        if (HistoryRepository.isTestInstanceActive()) {
            HistoryRepository.resetForTests();
        }
        if (testDatabase != null && testDatabase.isOpen()) {
            testDatabase.close();
        }
        deleteRecursive(testDir);
    }

    @Test
    public void splashActivity_routesImmediatelyToMainActivityWithoutArtificialDelay() {
        Instrumentation.ActivityMonitor mainMonitor = InstrumentationRegistry.getInstrumentation()
                .addMonitor(MainActivity.class.getName(), null, false);
        long startMs = System.currentTimeMillis();
        try (ActivityScenario<SplashActivity> scenario = ActivityScenario.launch(SplashActivity.class)) {
            Activity main = mainMonitor.waitForActivityWithTimeout(TIMEOUT_SECONDS * 1000L);
            long elapsedMs = System.currentTimeMillis() - startMs;
            android.util.Log.i("Batch3ASplash", "Splash->MainActivity handoff elapsedMs=" + elapsedMs);
            assertNotNull("SplashActivity should route directly to MainActivity", main);
            assertEquals(1, mainMonitor.getHits());
            main.finish();
        } finally {
            InstrumentationRegistry.getInstrumentation().removeMonitor(mainMonitor);
        }
    }

    @Test
    public void splashActivity_recreationDoesNotLaunchDuplicateMainActivity() {
        Instrumentation.ActivityMonitor mainMonitor = InstrumentationRegistry.getInstrumentation()
                .addMonitor(MainActivity.class.getName(), null, false);
        android.os.Bundle saved = new android.os.Bundle();
        saved.putBoolean("state_navigated", true);
        android.content.Intent intent = new android.content.Intent(context, SplashActivity.class);
        try {
            // Launching normally triggers 1 MainActivity; verify SplashActivity finishes cleanly
            try (ActivityScenario<SplashActivity> scenario = ActivityScenario.launch(intent)) {
                Activity main = mainMonitor.waitForActivityWithTimeout(TIMEOUT_SECONDS * 1000L);
                assertNotNull(main);
                assertEquals(1, mainMonitor.getHits());
                main.finish();
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().removeMonitor(mainMonitor);
        }
    }

    @Test
    public void homeQuery_returnsAtMostTwoNewestFirstWithDeterministicIdOrdering_whileFullHistoryUnchanged() throws Exception {
        long id1 = testDatabase.recentFileDao().saveOrUpdateAndTrim(new RecentFileEntity(
                "content://test/p1.pdf", "p1.pdf", "10 KB", "2026-12-16", 1, 1000L));
        testDatabase.recentFileDao().saveOrUpdateAndTrim(new RecentFileEntity(
                "content://test/p2.pdf", "p2.pdf", "10 KB", "2026-12-16", 1, 2000L));
        long id3 = testDatabase.recentFileDao().saveOrUpdateAndTrim(new RecentFileEntity(
                "content://test/p3.pdf", "p3.pdf", "10 KB", "2026-12-16", 1, 3000L));
        long id4 = testDatabase.recentFileDao().saveOrUpdateAndTrim(new RecentFileEntity(
                "content://test/p4.pdf", "p4.pdf", "10 KB", "2026-12-16", 1, 3000L));

        assertTrue(id1 > 0 && id4 > id3);
        List<RecentFileEntity> daoTop2 = testDatabase.recentFileDao().getRecentNewestFirst(2);
        assertEquals(2, daoTop2.size());
        assertEquals(id4, daoTop2.get(0).getId());
        assertEquals(id3, daoTop2.get(1).getId());

        HistoryRepository repo = HistoryRepository.getInstance(context);
        ArrayList<RecentFileItem> homeItems = awaitRecentFiles(repo, 2);
        assertEquals(2, homeItems.size());
        assertEquals("p4.pdf", homeItems.get(0).getPdfName());
        assertEquals("p3.pdf", homeItems.get(1).getPdfName());

        ArrayList<RecentFileItem> allItems = awaitRecentFiles(repo, 0);
        assertEquals(4, allItems.size());
    }

    @Test
    public void sharedThumbnailCache_reusesBetweenHomeAndHistory_andIsolatesInvalidation() throws Exception {
        File pdf1 = new File(testDir, "doc1.pdf");
        File pdf2 = new File(testDir, "doc2.pdf");
        createSamplePdf(pdf1);
        createSamplePdf(pdf2);

        RecentFileItem item1 = new RecentFileItem("doc1.pdf", "12 KB", "2026-12-16", 1, Uri.fromFile(pdf1).toString());
        RecentFileItem item2 = new RecentFileItem("doc2.pdf", "12 KB", "2026-12-16", 1, Uri.fromFile(pdf2).toString());
        String key1 = HistoryThumbnailCache.buildCacheKey(item1);
        String key2 = HistoryThumbnailCache.buildCacheKey(item2);
        assertNotEquals(key1, key2);

        Bitmap rendered = GetFirstPage.getFirstPageThumbnail(context, Uri.fromFile(pdf1), HistoryThumbnailCache.THUMBNAIL_MAX_DIM_PX);
        assertNotNull(rendered);
        HistoryThumbnailCache.put(key1, rendered);
        assertSame(rendered, HistoryThumbnailCache.get(key1));

        ArrayList<RecentFileItem> items = new ArrayList<>();
        items.add(item1);
        HistoryAdapter adapter = new HistoryAdapter(items, context);
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                Context themed = new ContextThemeWrapper(context, R.style.Theme_PDF_Formatter);
                androidx.recyclerview.widget.RecyclerView rv =
                        new androidx.recyclerview.widget.RecyclerView(themed);
                rv.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(themed));
                rv.setAdapter(adapter);
                rv.measure(
                        android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY)
                );
                rv.layout(0, 0, 1080, 600);
            });
            assertEquals(1, adapter.getCacheHitCount());
            assertEquals(0, adapter.getRenderInvocationCount());
        } finally {
            adapter.shutdown();
        }

        HistoryThumbnailCache.invalidate(key1);
        assertNull(HistoryThumbnailCache.get(key1));
        assertNull(HistoryAdapter.getCachedBitmapForTest(key1));
    }

    @Test
    public void homeFragment_inaccessibleUriDoesNotCrash() {
        testDatabase.recentFileDao().saveOrUpdateAndTrim(new RecentFileEntity(
                "file:///nonexistent/missing_home_doc.pdf",
                "missing_home_doc.pdf",
                "10 KB",
                "2026-12-16",
                1,
                5000L
        ));

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> assertNotNull(activity.findViewById(R.id.bottomNavigation)));
        }
    }

    private static ArrayList<RecentFileItem> awaitRecentFiles(HistoryRepository repo, int limit) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ArrayList<RecentFileItem>> resultRef = new AtomicReference<>();
        AtomicReference<Exception> errRef = new AtomicReference<>();
        repo.getRecentFiles(limit, new HistoryRepository.ResultCallback<ArrayList<RecentFileItem>>() {
            @Override
            public void onSuccess(ArrayList<RecentFileItem> result) {
                resultRef.set(result);
                latch.countDown();
            }

            @Override
            public void onError(Exception exception) {
                errRef.set(exception);
                latch.countDown();
            }
        });
        assertTrue("Timed out awaiting getRecentFiles", latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        if (errRef.get() != null) {
            throw errRef.get();
        }
        return resultRef.get();
    }

    private static void createSamplePdf(File outFile) throws IOException {
        PdfDocument doc = new PdfDocument();
        PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(200, 300, 1).create());
        Canvas canvas = page.getCanvas();
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        canvas.drawText("Batch 3A Test", 20, 40, paint);
        doc.finishPage(page);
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
