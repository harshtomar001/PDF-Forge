package com.harsh.pdfstudio.operations;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.RectF;

import com.harsh.pdfstudio.model.AddImageObject;
import com.harsh.pdfstudio.renderer.AddImageRenderer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class AddImageOperation implements PageOperation {


    private final List<AddImageObject> addImageObjectList;

    private final Context context;

    public AddImageOperation(Context context, List<AddImageObject> list) {
        this.context = context;
        if (list == null || list.isEmpty()) {
            this.addImageObjectList = Collections.emptyList();
        } else {
            List<AddImageObject> snapshot = new ArrayList<>(list.size());
            for (AddImageObject src : list) {
                if (src == null) continue;
                RectF boundsCopy = src.getBounds() != null ? new RectF(src.getBounds()) : null;
                snapshot.add(new AddImageObject(
                        src.getPageIndex(),
                        src.getImageUri(),
                        boundsCopy,
                        src.getRotation(),
                        src.isFlipHorizontal(),
                        src.isFlipVertical()
                ));
            }
            this.addImageObjectList = Collections.unmodifiableList(snapshot);
        }
    }

    public List<AddImageObject> getAddImageObjectList() {
        return addImageObjectList;
    }




    @Override
    public void apply(PageRenderContext renderContext) throws IOException {

        Bitmap bitmap =  renderContext.getBitmap();


        AddImageRenderer renderer  = new AddImageRenderer(this.context,
                                                          renderContext.getCanvas() ,
                                                          this.addImageObjectList ,
                                                          bitmap
        );



        bitmap = renderer.renderImagesOnPages();



        renderContext.replaceBitmap(bitmap);




    }

}
