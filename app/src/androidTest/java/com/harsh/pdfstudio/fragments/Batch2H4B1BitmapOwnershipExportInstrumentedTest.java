package com.harsh.pdfstudio.fragments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.creation.PdfEditorExporter;
import com.harsh.pdfstudio.custom_view.AddTextView;
import com.harsh.pdfstudio.custom_view.EraserView;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.CropOperation;
import com.harsh.pdfstudio.operations.EraseOperation;
import com.harsh.pdfstudio.operations.PageOperation;
import com.harsh.pdfstudio.operations.PageRenderContext;
import com.harsh.pdfstudio.operations.RotateOperation;
import com.harsh.pdfstudio.operations.WatermarkOperation;
import com.harsh.pdfstudio.renderer.WatermarkRenderer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RunWith(AndroidJUnit4.class)
public class Batch2H4B1BitmapOwnershipExportInstrumentedTest {

    private Context context;
    private final List<File> tempFiles = new ArrayList<>();

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @After
    public void tearDown() {
        for (File f : tempFiles) {
            if (f != null && f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        tempFiles.clear();
    }

    private File createColoredPdf(int pageWidthPt, int pageHeightPt, int bgColor) throws IOException {
        File pdfFile = File.createTempFile("b2h4b1_src_", ".pdf", context.getCacheDir());
        tempFiles.add(pdfFile);
        PdfDocument doc = new PdfDocument();
        PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, 1).create();
        PdfDocument.Page page = doc.startPage(info);
        page.getCanvas().drawColor(bgColor);
        doc.finishPage(page);
        try (FileOutputStream fos = new FileOutputStream(pdfFile)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
        return pdfFile;
    }

    private File createImageFile(int width, int height, int color) throws IOException {
        File imgFile = File.createTempFile("b2h4b1_wm_", ".png", context.getCacheDir());
        tempFiles.add(imgFile);
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(color);
        try (FileOutputStream fos = new FileOutputStream(imgFile)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } finally {
            bmp.recycle();
        }
        return imgFile;
    }

    @Test
    public void pageRenderContext_replaceBitmap_tracksAndReleasesOnlyOwnedIntermediates() {
        Bitmap initial = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Bitmap inter1 = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Bitmap inter2 = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Bitmap recycledArg = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        recycledArg.recycle();

        try {
            PageRenderContext ctx = new PageRenderContext(initial);

            // Same-reference replace does not recycle
            ctx.replaceBitmap(initial);
            assertSame(initial, ctx.getBitmap());
            assertFalse(initial.isRecycled());

            // Null & recycled replace are ignored safely
            ctx.replaceBitmap(null);
            ctx.replaceBitmap(recycledArg);
            assertSame(initial, ctx.getBitmap());
            assertFalse(initial.isRecycled());

            // Replace initial -> inter1 -> inter2
            ctx.replaceBitmap(inter1);
            assertFalse(initial.isRecycled());
            assertFalse(inter1.isRecycled());

            ctx.replaceBitmap(inter2);
            assertSame(inter2, ctx.getBitmap());
            assertFalse("inter1 should remain unrecycled until releaseOwnedIntermediates()", inter1.isRecycled());

            // Release intermediates: inter1 is recycled, initial and active inter2 remain valid
            ctx.releaseOwnedIntermediates();
            assertFalse("Caller-owned initialBitmap must never be recycled", initial.isRecycled());
            assertTrue("Superseded intermediate inter1 must be recycled", inter1.isRecycled());
            assertFalse("Current active bitmap inter2 must remain valid", inter2.isRecycled());
        } finally {
            if (!initial.isRecycled()) initial.recycle();
            if (!inter1.isRecycled()) inter1.recycle();
            if (!inter2.isRecycled()) inter2.recycle();
        }
    }

    @Test
    public void chainedOperations_rotateCropErase_cleanUpIntermediatesOnSuccessAndFailure()
            throws IOException {
        Bitmap initial = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888);
        initial.eraseColor(Color.DKGRAY);

        PageRenderContext ctx = new PageRenderContext(initial);
        List<Bitmap> observed = new ArrayList<>();
        try {
            new RotateOperation(90).apply(ctx);
            Bitmap afterRotate = ctx.getBitmap();
            observed.add(afterRotate);

            new CropOperation(new Rect(10, 10, 290, 190)).apply(ctx);
            Bitmap afterCrop = ctx.getBitmap();
            observed.add(afterCrop);

            EraseOperation.StrokeData stroke = new EraseOperation.StrokeData(
                    Arrays.asList(
                            new android.graphics.PointF(20f, 20f),
                            new android.graphics.PointF(100f, 100f)),
                    24f,
                    Color.WHITE);
            EraseOperation.fromStrokes(Collections.singletonList(stroke), 280, 180).apply(ctx);

            ctx.releaseOwnedIntermediates();

            assertFalse("Caller initial must stay valid", initial.isRecycled());
            assertTrue("Rotated intermediate must be recycled", afterRotate.isRecycled());
            assertFalse("Final cropped+erased bitmap must remain valid", afterCrop.isRecycled());
            assertEquals(280, afterCrop.getWidth());
            assertEquals(180, afterCrop.getHeight());
        } finally {
            for (Bitmap b : observed) {
                if (b != null && !b.isRecycled()) b.recycle();
            }
            if (!initial.isRecycled()) initial.recycle();
        }

        // Failure mid-chain via PdfEditorExporter still cleans up intermediates and partial file
        File pdfFile = createColoredPdf(600, 800, Color.LTGRAY);
        File outFile = File.createTempFile("b2h4b1_fail_out_", ".pdf", context.getCacheDir());
        //noinspection ResultOfMethodCallIgnored
        outFile.delete();
        tempFiles.add(outFile);

        ParcelFileDescriptor pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer = new PdfRenderer(pfd);
        final Bitmap[] capturedIntermediate = new Bitmap[1];
        try {
            PageItem page = new PageItem(0);
            Map<Long, List<PageOperation>> opsMap = new HashMap<>();
            opsMap.put(page.getId(), Arrays.asList(
                    new RotateOperation(90),
                    renderContext -> {
                        capturedIntermediate[0] = renderContext.getBitmap();
                        throw new IOException("Simulated mid-chain failure");
                    }
            ));
            try {
                PdfEditorExporter.exportPagesToPdf(
                        context,
                        Collections.singletonList(page),
                        renderer,
                        opsMap,
                        outFile);
                fail("Expected IOException from simulated failure");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("Simulated mid-chain failure"));
            }
            assertNotNull(capturedIntermediate[0]);
            assertTrue("Intermediate bitmap must be recycled on mid-chain failure",
                    capturedIntermediate[0].isRecycled());
            assertFalse("Partial output PDF must be deleted on failure", outFile.exists());
        } finally {
            renderer.close();
            pfd.close();
        }
    }

    @Test
    public void eraseAndAddText_preserveHighResolutionExportAndCoordinates() throws IOException {
        // Create a 1200x1600 PDF page (high-res export will render at 2400x3200 / capped 2480)
        File pdfFile = createColoredPdf(1200, 1600, Color.rgb(30, 30, 30));
        File outFile = File.createTempFile("b2h4b1_erase_hires_", ".pdf", context.getCacheDir());
        tempFiles.add(outFile);

        // Simulate preview-sized EraserView (300x400) erasing the center with WHITE
        Bitmap previewBitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888);
        previewBitmap.eraseColor(Color.rgb(30, 30, 30));

        // Draw a stroke at (150, 320) -> (0.5w, 0.8h) in preview coordinates
        EraseOperation.StrokeData eraseStroke = new EraseOperation.StrokeData(
                Arrays.asList(
                        new android.graphics.PointF(150f, 320f),
                        new android.graphics.PointF(155f, 320f)),
                40f,
                Color.WHITE);
        EraseOperation eraseOp = EraseOperation.fromStrokes(
                Collections.singletonList(eraseStroke), 300, 400);

        // Simulate AddTextView transparent overlay at preview size (300x400) on main thread
        final Bitmap[] overlayHolder = new Bitmap[1];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            AddTextView addTextView = new AddTextView(context);
            addTextView.layout(0, 0, 300, 400);
            addTextView.setPageBitmap(previewBitmap);
            com.harsh.pdfstudio.model.AddTextObject textObj = addTextView.addNewText();
            textObj.setText("Hi");
            textObj.setTextColor(Color.RED);
            textObj.setHint(false);
            addTextView.updateTextObject(textObj);
            overlayHolder[0] = addTextView.exportTextOverlayBitmap();
        });
        Bitmap textOverlay = overlayHolder[0];
        assertNotNull(textOverlay);
        assertEquals(300, textOverlay.getWidth());
        assertEquals(400, textOverlay.getHeight());
        EraseOperation textOp = EraseOperation.fromOverlay(textOverlay);
        textOverlay.recycle();
        previewBitmap.recycle();

        ParcelFileDescriptor pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer = new PdfRenderer(pfd);
        try {
            PageItem page = new PageItem(0);
            Map<Long, List<PageOperation>> opsMap = new HashMap<>();
            opsMap.put(page.getId(), Arrays.asList(eraseOp, textOp));

            File exported = PdfEditorExporter.exportPagesToPdf(
                    context,
                    Collections.singletonList(page),
                    renderer,
                    opsMap,
                    outFile);
            assertTrue(exported.exists() && exported.length() > 0);

            try (ParcelFileDescriptor outPfd = ParcelFileDescriptor.open(exported, ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfRenderer outRenderer = new PdfRenderer(outPfd);
                 PdfRenderer.Page outPage = outRenderer.openPage(0)) {
                // Must NOT be downgraded to preview 300x400!
                assertTrue("Exported width must remain high-res (>1200), was " + outPage.getWidth(),
                        outPage.getWidth() > 1200);
                assertTrue("Exported height must remain high-res (>1600), was " + outPage.getHeight(),
                        outPage.getHeight() > 1600);

                // Verify the erase stroke scaled accurately to the center of the high-res page
                Bitmap verifyBmp = Bitmap.createBitmap(
                        outPage.getWidth(), outPage.getHeight(), Bitmap.Config.ARGB_8888);
                try {
                    outPage.render(verifyBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    int erasedPixel = verifyBmp.getPixel(
                            verifyBmp.getWidth() / 2, Math.round(verifyBmp.getHeight() * 0.8f));
                    assertTrue("Pixel at (0.5w, 0.8h) should be bright white from scaled erase stroke, got "
                                    + Integer.toHexString(erasedPixel),
                            Color.red(erasedPixel) > 200
                                    && Color.green(erasedPixel) > 200
                                    && Color.blue(erasedPixel) > 200);
                    int textPixel = verifyBmp.getPixel(
                            verifyBmp.getWidth() / 2, verifyBmp.getHeight() / 2);
                    assertTrue("Center pixel should be red from AddText overlay, got "
                                    + Integer.toHexString(textPixel),
                            Color.red(textPixel) > 200
                                    && Color.green(textPixel) < 50
                                    && Color.blue(textPixel) < 50);
                } finally {
                    verifyBmp.recycle();
                }
            }
        } finally {
            renderer.close();
            pfd.close();
        }
    }

    @Test
    public void watermarkRenderer_preservesCallerPageBitmapAndHandlesInvalidUriSafely()
            throws IOException {
        File wmFile = createImageFile(200, 100, Color.BLUE);
        Uri wmUri = Uri.fromFile(wmFile);

        Bitmap callerPage = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888);
        callerPage.eraseColor(Color.WHITE);
        Canvas canvas = new Canvas(callerPage);

        WatermarkOperation op = new WatermarkOperation(
                context,
                wmUri,
                true,
                "",
                Edit_Pdf_Edit_Page.WatermarkPosition.CENTER,
                50f,
                0,
                1.0f);

        WatermarkRenderer.applyWatermark(callerPage, canvas, op);
        assertFalse("Caller pageBitmap must remain unrecycled", callerPage.isRecycled());
        int centerPixel = callerPage.getPixel(200, 300);
        assertTrue("Blue watermark should be drawn at center",
                Color.blue(centerPixel) > 200 && Color.red(centerPixel) < 50);

        // Invalid URI must throw IOException safely without corrupting/recycling callerPage
        WatermarkOperation badOp = new WatermarkOperation(
                context,
                Uri.fromFile(new File(context.getCacheDir(), "nonexistent_wm_2h4b1.png")),
                true,
                "",
                Edit_Pdf_Edit_Page.WatermarkPosition.CENTER,
                50f,
                0,
                1.0f);
        try {
            WatermarkRenderer.applyWatermark(callerPage, canvas, badOp);
            fail("Expected IOException for missing watermark URI");
        } catch (IOException expected) {
            // Expected
        }
        assertFalse("Caller pageBitmap must still be valid after watermark failure",
                callerPage.isRecycled());
        callerPage.recycle();
    }
}
