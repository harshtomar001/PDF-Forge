package com.harsh.pdfstudio.operations;

import android.graphics.Bitmap;

public class EraseOperation implements PageOperation {

    private final Bitmap erasedBitmap;

    public EraseOperation(Bitmap erasedBitmap) {
        this.erasedBitmap = erasedBitmap != null
                ? erasedBitmap.copy(Bitmap.Config.ARGB_8888, false)
                : null;
    }

    @Override
    public void apply(PageRenderContext renderContext) {
        if (erasedBitmap == null || erasedBitmap.isRecycled()) {
            return;
        }
        Bitmap copy = erasedBitmap.copy(Bitmap.Config.ARGB_8888, true);
        if (copy != null) {
            renderContext.replaceBitmap(copy);
        }
    }
}
