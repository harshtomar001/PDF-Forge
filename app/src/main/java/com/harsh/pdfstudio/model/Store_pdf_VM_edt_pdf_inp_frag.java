package com.harsh.pdfstudio.model;

import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;

import com.harsh.pdfstudio.adapter.EditPDF_adap;
import com.harsh.pdfstudio.utils.PdfRendererLock;

public class Store_pdf_VM_edt_pdf_inp_frag extends ViewModel {

    public PdfRenderer pdfRenderer;
    public ParcelFileDescriptor pdfFileDescriptor;
    public EditPDF_adap adapter;
    public FileItem currentPdf;
    public int pdfSize;
    public boolean hasPdfLoaded = false;

    private boolean ownsRendererResources = false;

    /**
     * Transfers ownership of the editor's active {@link PdfRenderer} and its backing
     * {@link ParcelFileDescriptor} to this ViewModel, safely closing any previously owned pair.
     */
    public void setPdfResources(
            @Nullable PdfRenderer newRenderer,
            @Nullable ParcelFileDescriptor newPfd) {
        PdfRenderer oldRenderer = null;
        ParcelFileDescriptor oldPfd = null;
        boolean closeOld = false;
        EditPDF_adap oldAdapter = null;

        synchronized (this) {
            boolean rendererChanged = newRenderer != this.pdfRenderer;
            boolean pfdChanged = newPfd != this.pdfFileDescriptor;
            if (this.ownsRendererResources && (rendererChanged || pfdChanged)) {
                oldRenderer = this.pdfRenderer;
                oldPfd = this.pdfFileDescriptor;
                oldAdapter = this.adapter;
                closeOld = true;
            }
            this.pdfRenderer = newRenderer;
            this.pdfFileDescriptor = newPfd;
            this.ownsRendererResources = (newRenderer != null || newPfd != null);
        }

        if (closeOld) {
            if (oldAdapter != null) {
                oldAdapter.clearRenderer();
            }
            PdfRendererLock.closeSafely(oldRenderer, oldPfd);
        }
    }

    /**
     * Returns the current {@link PdfRenderer} only if it has not started closing.
     */
    @Nullable
    public synchronized PdfRenderer getActivePdfRenderer() {
        if (pdfRenderer == null || PdfRendererLock.isClosed(pdfRenderer)) {
            return null;
        }
        return pdfRenderer;
    }

    /**
     * Releases any ViewModel-owned {@link PdfRenderer} and {@link ParcelFileDescriptor} under
     * {@link PdfRendererLock}, closing the renderer before its PFD. Externally injected test
     * renderers whose ownership was not transferred via {@link #setPdfResources} are cleared
     * without closing so caller {@code try-with-resources} owners do not double-close.
     */
    public void releaseOwnedPdfResources() {
        PdfRenderer rendererToClose;
        ParcelFileDescriptor pfdToClose;
        boolean shouldClose;
        EditPDF_adap adapterToClear;

        synchronized (this) {
            rendererToClose = this.pdfRenderer;
            pfdToClose = this.pdfFileDescriptor;
            shouldClose = this.ownsRendererResources;
            adapterToClear = this.adapter;

            this.pdfRenderer = null;
            this.pdfFileDescriptor = null;
            this.ownsRendererResources = false;
        }

        if (adapterToClear != null) {
            adapterToClear.clearRenderer();
        }
        if (shouldClose) {
            PdfRendererLock.closeSafely(rendererToClose, pfdToClose);
        }
    }

    @Override
    protected void onCleared() {
        releaseOwnedPdfResources();
        if (adapter != null) {
            adapter.shutdown();
            adapter = null;
        }
        currentPdf = null;
        pdfSize = 0;
        hasPdfLoaded = false;
        super.onCleared();
    }
}
