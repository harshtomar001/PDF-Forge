package com.harsh.pdfstudio;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.PdfBookmarkStore;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class PdfViewerInstrumentedTest {

    private File createSamplePdf(Context context, String fileName, int pageCount) throws IOException {
        File outFile = new File(context.getCacheDir(), fileName);
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        paint.setTextSize(28f);

        for (int i = 0; i < pageCount; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(595, 842, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            canvas.drawText("PDF Forge Test Page " + (i + 1) + " / " + pageCount, 60f, 120f, paint);
            doc.finishPage(page);
        }

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
        return outFile;
    }

    @Test
    public void pdfViewerDisplaysLongFilenameAndAccessibleControls() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        String longName = "Very_Long_Quarterly_Financial_Report_2026_Final_Reviewed_Edition.pdf";
        File pdfFile = createSamplePdf(ctx, longName, 6);

        Intent intent = new Intent(ctx, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", Uri.fromFile(pdfFile));
        intent.putExtra("mode", "view");

        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
            Thread.sleep(600);
            scenario.onActivity(activity -> {
                TextView title = activity.findViewById(R.id.tvPdfTitle);
                View btnBack = activity.findViewById(R.id.btnBack);
                View btnMore = activity.findViewById(R.id.btnMore);
                View downloadBtn = activity.findViewById(R.id.download_card_btn);

                assertEquals(longName, title.getText().toString());
                assertEquals(View.GONE, downloadBtn.getVisibility());

                // Verify title does not overlap back or more buttons
                assertTrue(title.getLeft() >= btnBack.getRight());
                assertTrue(title.getRight() <= btnMore.getLeft());

                // Verify >= 48dp touch targets on all interactive controls
                float density = activity.getResources().getDisplayMetrics().density;
                int minPx = (int) Math.floor(48 * density);
                int[] controlIds = {
                        R.id.btnBack, R.id.btnMore,
                        R.id.btnZoomOut, R.id.btnZoomIn,
                        R.id.btnFitWidth, R.id.btnFitPage,
                        R.id.btnThumbnails, R.id.btnBookmarks
                };
                for (int id : controlIds) {
                    View v = activity.findViewById(id);
                    assertEquals(View.VISIBLE, v.getVisibility());
                    assertTrue(v.isClickable());
                    assertTrue("Touch width < 48dp for id " + id, v.getWidth() >= minPx);
                    assertTrue("Touch height < 48dp for id " + id, v.getHeight() >= minPx);
                }

                // Exercise zoom & fit controls
                activity.findViewById(R.id.btnZoomIn).performClick();
                activity.findViewById(R.id.btnZoomOut).performClick();
                activity.findViewById(R.id.btnFitPage).performClick();
                activity.findViewById(R.id.btnFitWidth).performClick();
            });
        }
    }

    @Test
    public void pdfViewerPreviewModeShowsDownloadButton() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File pdfFile = createSamplePdf(ctx, "Short.pdf", 2);

        Intent intent = new Intent(ctx, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", Uri.fromFile(pdfFile));
        intent.putExtra("mode", "preview");

        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
            Thread.sleep(400);
            scenario.onActivity(activity -> {
                View downloadBtn = activity.findViewById(R.id.download_card_btn);
                assertEquals(View.VISIBLE, downloadBtn.getVisibility());
            });
        }
    }

    @Test
    public void bookmarkStorePersistsAndRemovesBookmarks() {
        Context ctx = ApplicationProvider.getApplicationContext();
        PdfBookmarkStore store = new PdfBookmarkStore(ctx);
        Uri uri = Uri.parse("file:///test/bookmark_test_" + System.currentTimeMillis() + ".pdf");

        assertFalse(store.isBookmarked(uri, 0));
        assertTrue(store.addBookmark(uri, 4));
        assertTrue(store.addBookmark(uri, 1));
        assertFalse(store.addBookmark(uri, 4));

        assertTrue(store.isBookmarked(uri, 4));
        List<PdfBookmarkStore.BookmarkItem> list = store.getBookmarks(uri);
        assertEquals(2, list.size());
        assertEquals(1, list.get(0).pageIndex);
        assertEquals(4, list.get(1).pageIndex);

        assertTrue(store.removeBookmark(uri, 1));
        assertFalse(store.isBookmarked(uri, 1));
        assertEquals(1, store.getBookmarks(uri).size());
        store.removeBookmark(uri, 4);
    }

    @Test
    public void pdfViewerOpensThumbnailsAndBookmarksSheet() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File pdfFile = createSamplePdf(ctx, "Thumbnails_Test.pdf", 4);

        Intent intent = new Intent(ctx, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", Uri.fromFile(pdfFile));
        intent.putExtra("mode", "view");

        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
            Thread.sleep(600);
            scenario.onActivity(activity -> activity.findViewById(R.id.btnThumbnails).performClick());
            Thread.sleep(500);
            scenario.onActivity(activity -> activity.findViewById(R.id.btnBookmarks).performClick());
            Thread.sleep(400);
        }
    }

    @Test
    public void pdfViewerAutoHidesAndRestoresControlsWithFastScrollThumb() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File pdfFile = createSamplePdf(ctx, "AutoHide_FastScroll.pdf", 10);

        Intent intent = new Intent(ctx, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", Uri.fromFile(pdfFile));
        intent.putExtra("mode", "view");

        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
            Thread.sleep(400);

            scenario.onActivity(activity ->
                    assertEquals(View.VISIBLE, activity.findViewById(R.id.fastScrollTrackContainer).getVisibility()));

            // Wait > 2.5s without touch for auto-hide
            Thread.sleep(3000);
            scenario.onActivity(activity -> {
                assertEquals(View.GONE, activity.findViewById(R.id.topAppBarContainer).getVisibility());
                assertEquals(View.GONE, activity.findViewById(R.id.bottomFloatingToolbar).getVisibility());
                assertEquals(View.GONE, activity.findViewById(R.id.fastScrollTrackContainer).getVisibility());
            });

            // Simulate touch to restore controls
            scenario.onActivity(activity -> {
                long now = android.os.SystemClock.uptimeMillis();
                android.view.MotionEvent down = android.view.MotionEvent.obtain(
                        now, now, android.view.MotionEvent.ACTION_DOWN, 200f, 400f, 0);
                android.view.MotionEvent up = android.view.MotionEvent.obtain(
                        now, now + 20, android.view.MotionEvent.ACTION_UP, 200f, 400f, 0);
                activity.dispatchTouchEvent(down);
                activity.dispatchTouchEvent(up);
                down.recycle();
                up.recycle();

                assertEquals(View.VISIBLE, activity.findViewById(R.id.topAppBarContainer).getVisibility());
                assertEquals(View.VISIBLE, activity.findViewById(R.id.bottomFloatingToolbar).getVisibility());
                assertEquals(View.VISIBLE, activity.findViewById(R.id.fastScrollTrackContainer).getVisibility());
            });
        }
    }
}
