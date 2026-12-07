package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Streams a PDF Uri to Android's system PrintManager.
 */
public class PdfPrintDocumentAdapter extends PrintDocumentAdapter {

    private final Context appContext;
    private final Uri pdfUri;
    private final String documentName;
    private final int pageCount;

    public PdfPrintDocumentAdapter(Context context, Uri pdfUri, String documentName, int pageCount) {
        this.appContext = context.getApplicationContext();
        this.pdfUri = pdfUri;
        this.documentName = (documentName != null && !documentName.trim().isEmpty())
                ? documentName
                : "Document.pdf";
        this.pageCount = pageCount;
    }

    @Override
    public void onLayout(
            PrintAttributes oldAttributes,
            PrintAttributes newAttributes,
            CancellationSignal cancellationSignal,
            LayoutResultCallback callback,
            Bundle extras) {
        if (cancellationSignal.isCanceled()) {
            callback.onLayoutCancelled();
            return;
        }
        PrintDocumentInfo.Builder builder = new PrintDocumentInfo.Builder(documentName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT);
        if (pageCount > 0) {
            builder.setPageCount(pageCount);
        } else {
            builder.setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN);
        }
        callback.onLayoutFinished(builder.build(), !newAttributes.equals(oldAttributes));
    }

    @Override
    public void onWrite(
            PageRange[] pages,
            ParcelFileDescriptor destination,
            CancellationSignal cancellationSignal,
            WriteResultCallback callback) {
        try (InputStream input = appContext.getContentResolver().openInputStream(pdfUri);
             OutputStream output = new FileOutputStream(destination.getFileDescriptor())) {
            if (input == null) {
                callback.onWriteFailed("Unable to open PDF for printing");
                return;
            }
            byte[] buffer = new byte[32 * 1024];
            int bytesRead;
            while ((bytesRead = input.read(buffer)) != -1) {
                if (cancellationSignal.isCanceled()) {
                    callback.onWriteCancelled();
                    return;
                }
                output.write(buffer, 0, bytesRead);
            }
            output.flush();
            callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
        } catch (Exception e) {
            callback.onWriteFailed(e.getMessage() != null ? e.getMessage() : "Print failed");
        }
    }
}
