package com.harsh.pdfstudio;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.harsh.pdfstudio.custom_view.PdfOperationLoaderView;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class LoaderScreenshotCaptureInstrumentedTest {

    @Test
    public void captureBoxedLoaderScreenshots() {
        Context base = ApplicationProvider.getApplicationContext();
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_YES;
        Context themed = base.createConfigurationContext(cfg);
        themed.setTheme(R.style.Theme_PDF_Formatter);
        LayoutInflater inflater = LayoutInflater.from(themed);

        File outDir = new File("/sdcard/Download/loader_shots");
        if (!outDir.exists()) outDir.mkdirs();

        int w = 1080;
        int h = 1920;

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            // 1. Compress PDF (parent_page)
            View compress = inflater.inflate(R.layout.parent_page, null, false);
            compress.findViewById(R.id.frame_layout_progressBar).setVisibility(View.VISIBLE);
            ((TextView) compress.findViewById(R.id.loadingBar_textview)).setText("Compressing PDF...");
            PdfOperationLoaderView cmpLoader = compress.findViewById(R.id.operationLoaderView);
            cmpLoader.setAnimationPhaseForTest(0.35f);
            renderAndSave(compress, w, h, new File(outDir, "shot_compress.png"));

            // 2. Merge PDF (loader_layout)
            View merge = inflater.inflate(R.layout.loader_layout, null, false);
            merge.setVisibility(View.VISIBLE);
            ((TextView) merge.findViewById(R.id.loaderText)).setText("Merging PDFs...");
            TextView mergeCount = merge.findViewById(R.id.loaderPageCount);
            mergeCount.setText("248 / 902 pages processed");
            mergeCount.setVisibility(View.VISIBLE);
            PdfOperationLoaderView mrgLoader = merge.findViewById(R.id.operationLoaderView);
            mrgLoader.setAnimationPhaseForTest(0.45f);
            renderAndSave(merge, w, h, new File(outDir, "shot_merge.png"));

            // 3. Extract Images (rotate_pdf_main with IMG_1 + blue)
            View extract = inflater.inflate(R.layout.rotate_pdf_main, null, false);
            extract.findViewById(R.id.loader_layout).setVisibility(View.VISIBLE);
            ((TextView) extract.findViewById(R.id.extract_progress_text)).setText("Extracting Images...");
            ((TextView) extract.findViewById(R.id.extract_count_text)).setText("12 / 45 pages processed");
            PdfOperationLoaderView imgLoader = extract.findViewById(R.id.operationLoaderView);
            imgLoader.setLoaderType(PdfOperationLoaderView.LoaderType.IMG_1);
            imgLoader.setAccentColorRes(R.color.blue_color);
            imgLoader.setAnimationPhaseForTest(0.72f);
            renderAndSave(extract, w, h, new File(outDir, "shot_extract_images.png"));

            // 4. Rotate PDF (rotate_pdf_main with ROT_1 + purple)
            View rotate = inflater.inflate(R.layout.rotate_pdf_main, null, false);
            rotate.findViewById(R.id.loader_layout).setVisibility(View.VISIBLE);
            ((TextView) rotate.findViewById(R.id.extract_progress_text)).setText("Rotating PDF...");
            ((TextView) rotate.findViewById(R.id.extract_count_text)).setText("8 / 24 pages processed");
            PdfOperationLoaderView rotLoader = rotate.findViewById(R.id.operationLoaderView);
            rotLoader.setLoaderType(PdfOperationLoaderView.LoaderType.ROT_1);
            rotLoader.setAccentColorRes(R.color.purple);
            rotLoader.setAnimationPhaseForTest(0.28f);
            renderAndSave(rotate, w, h, new File(outDir, "shot_rotate.png"));

            // 5. Create PDF (create_pdf_page)
            View create = inflater.inflate(R.layout.create_pdf_page, null, false);
            create.findViewById(R.id.loader_layout).setVisibility(View.VISIBLE);
            ((TextView) create.findViewById(R.id.loaderText)).setText("Processing PDF...");
            TextView createCount = create.findViewById(R.id.loaderPageCount);
            createCount.setText("52 / 70 pages processed");
            createCount.setVisibility(View.VISIBLE);
            PdfOperationLoaderView crtLoader = create.findViewById(R.id.operationLoaderView);
            crtLoader.setAnimationPhaseForTest(0.55f);
            renderAndSave(create, w, h, new File(outDir, "shot_create.png"));

            // 6. OCR (ocr_input_frag)
            View ocr = inflater.inflate(R.layout.ocr_input_frag, null, false);
            ocr.findViewById(R.id.ocr_loader_overlay).setVisibility(View.VISIBLE);
            ((TextView) ocr.findViewById(R.id.ocr_tv_loader_progress)).setText("3 / 10 pages processed");
            PdfOperationLoaderView ocrLoader = ocr.findViewById(R.id.ocr_loader_view);
            ocrLoader.setAnimationPhaseForTest(0.45f);
            renderAndSave(ocr, w, h, new File(outDir, "shot_ocr.png"));
        });
    }

    private static void renderAndSave(View view, int w, int h, File outFile) {
        view.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        );
        view.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        view.draw(c);
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 95, fos);
        } catch (Exception ignored) {
        } finally {
            bmp.recycle();
        }
    }
}
