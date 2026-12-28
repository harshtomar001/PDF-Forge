package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.PageOperation;
import com.harsh.pdfstudio.operations.PageRenderContext;
import com.harsh.pdfstudio.operations.SignatureOperation;
import com.harsh.pdfstudio.utils.PdfRendererLock;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;
import com.tom_roush.pdfbox.util.Matrix;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.List;
import java.util.Map;

/**
 * Exports ordered PageItems (PDF pages, added images, and persisted PageOperations)
 * into a valid PDF file with temp-file-backed PDFBox memory and strict bitmap cleanup.
 */
public final class PdfEditorExporter {

    private static final int MAX_RENDER_DIM = 2480;

    private PdfEditorExporter() {
    }

    public static File exportPagesToPdf(
            Context context,
            List<PageItem> pages,
            PdfRenderer pdfRenderer,
            Map<Long, List<PageOperation>> pageOperations,
            File outputFile) throws IOException {
        return exportPagesToPdf(context, null, pages, pdfRenderer, pageOperations, outputFile);
    }

    public static File exportPagesToPdf(
            Context context,
            @Nullable Uri sourcePdfUri,
            List<PageItem> pages,
            PdfRenderer pdfRenderer,
            Map<Long, List<PageOperation>> pageOperations,
            File outputFile) throws IOException {
        if (context == null) {
            throw new IOException("Context is null");
        }
        if (pages == null || pages.isEmpty()) {
            throw new IOException("No pages selected for export");
        }
        if (outputFile == null) {
            throw new IOException("Output file is null");
        }

        com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(context);

        File parent = outputFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Unable to create output directory");
        }

        boolean success = false;
        PDDocument sourceDoc = openSourcePdfQuietly(context, sourcePdfUri);
        try (PDDocument document = new PDDocument(MemoryUsageSetting.setupTempFileOnly())) {
            for (PageItem item : pages) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedIOException("Export cancelled");
                }
                if (item == null) continue;

                List<PageOperation> ops = (pageOperations != null)
                        ? pageOperations.get(item.getId())
                        : null;

                if (sourceDoc != null
                        && item.getSource() == PageItem.Source.PDF
                        && item.getPdfPageIndex() >= 0
                        && item.getPdfPageIndex() < sourceDoc.getNumberOfPages()
                        && supportsVectorExport(ops)) {
                    PDPage imported = document.importPage(sourceDoc.getPage(item.getPdfPageIndex()));
                    if (ops != null && !ops.isEmpty()) {
                        appendVectorSignatures(document, imported, ops);
                    }
                    continue;
                }

                Bitmap pageBitmap = renderPageItemBitmap(context, item, pdfRenderer);
                if (pageBitmap == null) {
                    throw new IOException("Failed to render page for export");
                }

                Bitmap finalBitmap = pageBitmap;
                PageRenderContext renderCtx = null;
                try {
                    if (ops != null && !ops.isEmpty()) {
                        renderCtx = new PageRenderContext(pageBitmap);
                        for (PageOperation op : ops) {
                            if (Thread.currentThread().isInterrupted()) {
                                throw new InterruptedIOException("Export cancelled");
                            }
                            op.apply(renderCtx);
                        }
                        finalBitmap = renderCtx.getBitmap();
                    }

                    int w = Math.max(1, finalBitmap.getWidth());
                    int h = Math.max(1, finalBitmap.getHeight());
                    PDPage pdPage = new PDPage(new PDRectangle(w, h));
                    document.addPage(pdPage);

                    PDImageXObject imageXObject = JPEGFactory.createFromImage(document, finalBitmap, 0.92f);
                    try (PDPageContentStream contentStream = new PDPageContentStream(document, pdPage)) {
                        contentStream.drawImage(imageXObject, 0, 0, w, h);
                    }
                } finally {
                    if (renderCtx != null) {
                        Bitmap current = renderCtx.getBitmap();
                        renderCtx.releaseOwnedIntermediates();
                        if (current != null && current != pageBitmap && current != finalBitmap && !current.isRecycled()) {
                            current.recycle();
                        }
                    }
                    if (finalBitmap != null && finalBitmap != pageBitmap && !finalBitmap.isRecycled()) {
                        finalBitmap.recycle();
                    }
                    if (!pageBitmap.isRecycled()) {
                        pageBitmap.recycle();
                    }
                }
            }

            if (document.getNumberOfPages() == 0) {
                throw new IOException("No valid pages to write");
            }
            document.save(outputFile);
            if (!hasPdfSignature(outputFile)) {
                throw new IOException("Exported file failed PDF signature check");
            }
            success = true;
            return outputFile;
        } finally {
            if (sourceDoc != null) {
                try {
                    sourceDoc.close();
                } catch (IOException ignored) {
                }
            }
            if (!success && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
            }
        }
    }

    @Nullable
    private static PDDocument openSourcePdfQuietly(Context context, @Nullable Uri sourcePdfUri) {
        if (context == null || sourcePdfUri == null) {
            return null;
        }
        try (InputStream is = context.getContentResolver().openInputStream(sourcePdfUri)) {
            if (is == null) return null;
            return PDDocument.load(is, MemoryUsageSetting.setupTempFileOnly());
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static boolean supportsVectorExport(@Nullable List<PageOperation> ops) {
        if (ops == null || ops.isEmpty()) {
            return true;
        }
        for (PageOperation op : ops) {
            if (!(op instanceof SignatureOperation)) {
                return false;
            }
        }
        return true;
    }

    private static void appendVectorSignatures(
            PDDocument document,
            PDPage page,
            List<PageOperation> ops) throws IOException {
        PDRectangle box = page.getCropBox();
        if (box == null) {
            box = page.getMediaBox();
        }
        if (box == null || box.getWidth() <= 0f || box.getHeight() <= 0f) {
            return;
        }

        int rotation = ((page.getRotation() % 360) + 360) % 360;
        float displayW = (rotation == 90 || rotation == 270) ? box.getHeight() : box.getWidth();
        float displayH = (rotation == 90 || rotation == 270) ? box.getWidth() : box.getHeight();
        RectF displayPage = new RectF(0f, 0f, displayW, displayH);

        Matrix displayToPdf;
        switch (rotation) {
            case 90:
                displayToPdf = new Matrix(0f, 1f, 1f, 0f, box.getLowerLeftX(), box.getLowerLeftY());
                break;
            case 180:
                displayToPdf = new Matrix(-1f, 0f, 0f, 1f, box.getUpperRightX(), box.getLowerLeftY());
                break;
            case 270:
                displayToPdf = new Matrix(0f, -1f, -1f, 0f, box.getUpperRightX(), box.getUpperRightY());
                break;
            default:
                displayToPdf = new Matrix(1f, 0f, 0f, -1f, box.getLowerLeftX(), box.getUpperRightY());
                break;
        }

        try (PDPageContentStream cs = new PDPageContentStream(
                document, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
            cs.saveGraphicsState();
            cs.transform(displayToPdf);

            PdfSink sink = new PdfSink(cs);
            for (PageOperation op : ops) {
                if (!(op instanceof SignatureOperation)) continue;
                SignatureOperation sig = (SignatureOperation) op;
                RectF dst = sig.mapTo(displayPage);
                if (dst.width() <= 0f || dst.height() <= 0f) continue;

                int c = sig.getColor();
                cs.setStrokingColor(Color.red(c), Color.green(c), Color.blue(c));
                cs.setLineWidth(Math.max(0.25f, sig.getStrokeWidthRatio() * dst.width()));
                cs.setLineCapStyle(1);
                cs.setLineJoinStyle(1);

                for (List<PointF> stroke : sig.getStrokes()) {
                    SignatureOperation.emit(stroke, dst, sink);
                    cs.stroke();
                }
            }
            cs.restoreGraphicsState();
        }
    }

    private static final class PdfSink implements SignatureOperation.PathSink {
        private final PDPageContentStream cs;

        PdfSink(PDPageContentStream cs) {
            this.cs = cs;
        }

        @Override
        public void moveTo(float x, float y) {
            try {
                cs.moveTo(x, y);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public void cubicTo(float x1, float y1, float x2, float y2, float x, float y) {
            try {
                cs.curveTo(x1, y1, x2, y2, x, y);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static Bitmap renderPageItemBitmap(
            Context context,
            PageItem item,
            PdfRenderer pdfRenderer) throws IOException {
        if (item.getSource() == PageItem.Source.PDF) {
            Object lock = PdfRendererLock.forRenderer(pdfRenderer);
            if (lock == null) {
                throw new IOException("PdfRenderer is unavailable");
            }
            int idx = item.getPdfPageIndex();
            synchronized (lock) {
                if (PdfRendererLock.isClosed(pdfRenderer)) {
                    throw new IOException("PdfRenderer is closed or unavailable");
                }
                try {
                    if (idx < 0 || idx >= pdfRenderer.getPageCount()) {
                        throw new IOException("Invalid PDF page index: " + idx);
                    }
                    try (PdfRenderer.Page page = pdfRenderer.openPage(idx)) {
                        int pageW = Math.max(1, page.getWidth());
                        int pageH = Math.max(1, page.getHeight());
                        float scale = Math.min(2.0f, (float) MAX_RENDER_DIM / Math.max(pageW, pageH));
                        if (scale <= 0f) scale = 1.0f;
                        int targetW = Math.max(1, Math.round(pageW * scale));
                        int targetH = Math.max(1, Math.round(pageH * scale));
                        Bitmap bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
                        bitmap.eraseColor(Color.WHITE);
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        return bitmap;
                    }
                } catch (IllegalStateException e) {
                    throw new IOException("PdfRenderer is closed or unavailable", e);
                }
            }
        } else if (item.getSource() == PageItem.Source.IMAGE) {
            Uri uri = item.getImageUri();
            if (uri == null) {
                throw new IOException("Missing image URI");
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("Unable to open image URI");
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while ((bounds.outWidth / sample) > MAX_RENDER_DIM || (bounds.outHeight / sample) > MAX_RENDER_DIM) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inMutable = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("Unable to open image URI");
                Bitmap decoded = BitmapFactory.decodeStream(in, null, opts);
                if (decoded == null) throw new IOException("Unable to decode image");
                return decoded;
            }
        }
        return null;
    }

    private static boolean hasPdfSignature(File file) {
        if (file == null || !file.exists() || file.length() < 5) return false;
        byte[] header = new byte[5];
        try (InputStream is = new FileInputStream(file)) {
            int read = is.read(header);
            return read == 5
                    && header[0] == '%'
                    && header[1] == 'P'
                    && header[2] == 'D'
                    && header[3] == 'F'
                    && header[4] == '-';
        } catch (IOException e) {
            return false;
        }
    }
}
