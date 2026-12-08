package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;

import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.PageOperation;
import com.harsh.pdfstudio.operations.PageRenderContext;
import com.harsh.pdfstudio.utils.PdfRendererLock;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;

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
        if (context == null) {
            throw new IOException("Context is null");
        }
        if (pages == null || pages.isEmpty()) {
            throw new IOException("No pages selected for export");
        }
        if (outputFile == null) {
            throw new IOException("Output file is null");
        }

        File parent = outputFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Unable to create output directory");
        }

        boolean success = false;
        try (PDDocument document = new PDDocument(MemoryUsageSetting.setupTempFileOnly())) {
            for (PageItem item : pages) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedIOException("Export cancelled");
                }
                if (item == null) continue;

                Bitmap pageBitmap = renderPageItemBitmap(context, item, pdfRenderer);
                if (pageBitmap == null) {
                    throw new IOException("Failed to render page for export");
                }

                Bitmap finalBitmap = pageBitmap;
                PageRenderContext renderCtx = null;
                try {
                    List<PageOperation> ops = (pageOperations != null)
                            ? pageOperations.get(item.getId())
                            : null;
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
            if (!success && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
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
