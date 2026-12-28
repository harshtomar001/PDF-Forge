package com.harsh.pdfstudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.adapter.PdfThumbnailAdapter;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

import static org.junit.Assert.assertEquals;

@RunWith(AndroidJUnit4.class)
public class Phase6DRendererReliabilityInstrumentedTest {

    private Context appContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    private File createSamplePdf(Context context, String name, int pages) throws IOException {
        File file = new File(com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context), name);
        PdfDocument doc = new PdfDocument();
        try {
            for (int i = 0; i < pages; i++) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(240, 320, i + 1).create();
                PdfDocument.Page page = doc.startPage(info);
                Canvas canvas = page.getCanvas();
                canvas.drawColor(Color.WHITE);
                doc.finishPage(page);
            }
            try (FileOutputStream fos = new FileOutputStream(file)) {
                doc.writeTo(fos);
            }
        } finally {
            doc.close();
        }
        return file;
    }

    @Test
    public void pdfThumbnailAdapter_repeatedCreationAndImmediateRelease_isSafe() throws Exception {
        Context ctx = appContext();
        File pdf = createSamplePdf(ctx, "p6d_thumb.pdf", 3);
        Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", pdf);
        try {
            for (int i = 0; i < 5; i++) {
                PdfThumbnailAdapter adapter = new PdfThumbnailAdapter(ctx, uri, 3, 0, pageIndex -> {});
                assertEquals(3, adapter.getItemCount());
                adapter.release();
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            pdf.delete();
        }
    }

    @Test
    public void pdfThumbnailAdapter_handlesInvalidUriAndReleaseSafely() {
        Context ctx = appContext();
        Uri missingUri = Uri.parse("content://" + ctx.getPackageName() + ".provider/missing_p6d.pdf");
        PdfThumbnailAdapter adapter = new PdfThumbnailAdapter(ctx, missingUri, 1, 0, pageIndex -> {});
        assertEquals(1, adapter.getItemCount());
        adapter.release();
    }
}
