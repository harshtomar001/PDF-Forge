package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.adapter.HistoryAdapter;
import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.entity.RecentFileEntity;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;
import com.harsh.pdfstudio.ui.History;
import com.harsh.pdfstudio.utils.GetFirstPage;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class HistoryThumbnailCachingInstrumentedTest {

    private Context context;
    private File testDir;
    private File highResPdf;
    private File corruptPdf;

    private PdfForgeDatabase testDatabase;

    @Before
    public void setUp() throws Exception {

        context = InstrumentationRegistry.getInstrumentation().getTargetContext();

        HistoryAdapter.clearCache();

        testDatabase = PdfForgeDatabase.createInMemoryForTest(context);

        HistoryRepository.initializeForTests(context, testDatabase);

        testDir = new File(
                context.getCacheDir(),
                "batch2e_test_" + System.currentTimeMillis()
        );

        assertTrue(testDir.mkdirs());

        highResPdf = new File(testDir, "high_res_1200x1600.pdf");

        createSamplePdf(highResPdf, 1200, 1600, 1);

        corruptPdf = new File(testDir, "corrupt.pdf");

        try (FileOutputStream fos = new FileOutputStream(corruptPdf)) {
            fos.write("NOT A PDF".getBytes(StandardCharsets.UTF_8));
        }
    }

    @After
    public void tearDown() {

        HistoryAdapter.clearCache();

        HistoryRepository.resetForTests();

        deleteRecursive(testDir);
    }

    @Test
    public void getFirstPageThumbnail_scalesBoundsPreservesAspectWhiteBgAndHandlesErrors() {

        Bitmap thumb = GetFirstPage.getFirstPageThumbnail(
                context,
                Uri.fromFile(highResPdf),
                300
        );

        assertNotNull(thumb);

        try {

            assertTrue(Math.max(thumb.getWidth(), thumb.getHeight()) <= 300);

            assertEquals(225, thumb.getWidth());

            assertEquals(300, thumb.getHeight());

            assertEquals(Color.WHITE, thumb.getPixel(1, 1));

        } finally {

            thumb.recycle();

        }

        Bitmap compat = GetFirstPage.getFirstPageBitmap(
                context,
                Uri.fromFile(highResPdf)
        );

        assertNotNull(compat);

        try {

            assertTrue(
                    Math.max(
                            compat.getWidth(),
                            compat.getHeight()
                    ) <= GetFirstPage.DEFAULT_MAX_THUMBNAIL_DIM
            );

        } finally {

            compat.recycle();

        }

        assertNull(
                GetFirstPage.getFirstPageThumbnail(
                        context,
                        Uri.fromFile(new File(testDir, "missing.pdf")),
                        300
                )
        );

        assertNull(
                GetFirstPage.getFirstPageThumbnail(
                        context,
                        Uri.fromFile(corruptPdf),
                        300
                )
        );

        assertNull(
                GetFirstPage.getFirstPageThumbnail(
                        context,
                        null,
                        300
                )
        );
    }

    @Test
    public void historyAdapter_cachesReusesDeduplicatesInvalidatesAndShutsDown() throws Exception {

        Uri uri = Uri.fromFile(highResPdf);

        RecentFileItem item1 = new RecentFileItem(
                "doc1.pdf",
                "12 KB",
                "2026-12-07",
                1,
                uri.toString()
        );

        RecentFileItem itemModified = new RecentFileItem(
                "doc1.pdf",
                "99 KB",
                "2026-12-08",
                2,
                uri.toString()
        );

        String key1 = HistoryAdapter.buildCacheKey(item1);

        String keyMod = HistoryAdapter.buildCacheKey(itemModified);

        assertNotEquals(key1, keyMod);

        ArrayList<RecentFileItem> list = new ArrayList<>();

        list.add(item1);

        list.add(item1);

        final HistoryAdapter[] holderAdapter = new HistoryAdapter[1];

        final RecyclerView[] holderRv = new RecyclerView[1];

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {

            Context themedContext = new android.view.ContextThemeWrapper(
                    context,
                    com.google.android.material.R.style.Theme_MaterialComponents_DayNight_NoActionBar
            );

            RecyclerView rv = new RecyclerView(themedContext);

            rv.setLayoutManager(new LinearLayoutManager(themedContext));

            HistoryAdapter adapter = new HistoryAdapter(list, themedContext);

            rv.setAdapter(adapter);

            rv.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(
                            1080,
                            android.view.View.MeasureSpec.EXACTLY
                    ),
                    android.view.View.MeasureSpec.makeMeasureSpec(
                            1920,
                            android.view.View.MeasureSpec.EXACTLY
                    )
            );

            rv.layout(0, 0, 1080, 1920);

            holderAdapter[0] = adapter;

            holderRv[0] = rv;
        });

        for (int i = 0; i < 40; i++) {

            if (HistoryAdapter.getCachedBitmapForTest(key1) != null) {
                break;
            }

            Thread.sleep(100);
        }

        assertNotNull(HistoryAdapter.getCachedBitmapForTest(key1));

        assertEquals(1, holderAdapter[0].getRenderInvocationCount());

        assertTrue(
                HistoryAdapter.getCacheCurrentKb()
                        <= HistoryAdapter.getCacheSizeKb()
        );

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {

            RecyclerView.ViewHolder vh =
                    holderRv[0].findViewHolderForAdapterPosition(0);

            assertNotNull(vh);

            @SuppressWarnings("unchecked")
            RecyclerView.Adapter<RecyclerView.ViewHolder> rawAdapter =
                    (RecyclerView.Adapter<RecyclerView.ViewHolder>)
                            (RecyclerView.Adapter<?>) holderAdapter[0];

            rawAdapter.bindViewHolder(vh, 0);

            assertTrue(holderAdapter[0].getCacheHitCount() >= 1);

            assertEquals(1, holderAdapter[0].getRenderInvocationCount());

            rawAdapter.onViewRecycled(vh);

            holderAdapter[0].shutdown();

            assertTrue(holderAdapter[0].isExecutorShutdown());

            ArrayList<RecentFileItem> modList = new ArrayList<>();

            modList.add(itemModified);

            holderAdapter[0].updateList(modList);

            holderRv[0].measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(
                            1080,
                            android.view.View.MeasureSpec.EXACTLY
                    ),
                    android.view.View.MeasureSpec.makeMeasureSpec(
                            1920,
                            android.view.View.MeasureSpec.EXACTLY
                    )
            );

            holderRv[0].layout(0, 0, 1080, 1920);

            assertFalse(holderAdapter[0].isExecutorShutdown());
        });

        HistoryAdapter.invalidateCacheKey(key1);

        assertNull(HistoryAdapter.getCachedBitmapForTest(key1));

        HistoryAdapter.clearCache();

        assertEquals(0, HistoryAdapter.getCacheCurrentKb());

        holderAdapter[0].shutdown();
    }

    @Test
    public void historyActivity_largeListScrollingAndRecreation_remainsStable() throws Exception {

        List<RecentFileEntity> entities = new ArrayList<>();

        String uriStr = Uri.fromFile(highResPdf).toString();

        long baseTime = System.currentTimeMillis();

        for (int i = 0; i < 20; i++) {

            entities.add(
                    new RecentFileEntity(
                            uriStr + "?item=" + i,
                            "hist_" + i + ".pdf",
                            (10 + i) + " KB",
                            "2026-12-07",
                            1,
                            baseTime - i
                    )
            );
        }

        testDatabase.recentFileDao().importLegacy(entities);

        try (ActivityScenario<History> scenario =
                     ActivityScenario.launch(History.class)) {

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {

                RecyclerView rv = activity.findViewById(
                        R.id.recycler_view_recent_files
                );

                assertNotNull(rv);

                assertEquals(20, rv.getAdapter().getItemCount());

                rv.scrollToPosition(19);
            });

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {

                RecyclerView rv = activity.findViewById(
                        R.id.recycler_view_recent_files
                );

                rv.scrollToPosition(0);
            });

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.recreate();

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {

                RecyclerView rv = activity.findViewById(
                        R.id.recycler_view_recent_files
                );

                assertNotNull(rv);

                assertEquals(20, rv.getAdapter().getItemCount());
            });
        }
    }

    private void createSamplePdf(
            File file,
            int width,
            int height,
            int pages
    ) throws IOException {

        PdfDocument doc = new PdfDocument();

        Paint paint = new Paint();

        paint.setTextSize(32f);

        for (int i = 0; i < pages; i++) {

            PdfDocument.PageInfo info =
                    new PdfDocument.PageInfo.Builder(
                            width,
                            height,
                            i + 1
                    ).create();

            PdfDocument.Page page = doc.startPage(info);

            Canvas canvas = page.getCanvas();

            canvas.drawColor(Color.WHITE);

            paint.setColor(Color.BLACK);

            canvas.drawText(
                    "History Page " + (i + 1),
                    40f,
                    100f,
                    paint
            );

            doc.finishPage(page);
        }

        try (FileOutputStream fos = new FileOutputStream(file)) {

            doc.writeTo(fos);

        } finally {

            doc.close();

        }
    }

    private void deleteRecursive(File file) {

        if (file == null || !file.exists()) {
            return;
        }

        File[] children = file.listFiles();

        if (children != null) {

            for (File child : children) {
                deleteRecursive(child);
            }
        }

        file.delete();
    }
}