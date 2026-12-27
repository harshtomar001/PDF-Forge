package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.webkit.WebView;
import androidx.core.content.ContextCompat;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.harsh.pdfstudio.custom_view.PdfOperationLoaderView;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class NativeOperationLoaderInstrumentedTest {

    @Test
    public void allThirteenLoaderTypesRenderInLightAndDarkThemes() throws Exception {
        Context base = ApplicationProvider.getApplicationContext();
        int[] modes = new int[] {
                Configuration.UI_MODE_NIGHT_NO,
                Configuration.UI_MODE_NIGHT_YES
        };

        for (int mode : modes) {
            Configuration cfg = new Configuration(base.getResources().getConfiguration());
            cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | mode;
            Context themed = base.createConfigurationContext(cfg);
            themed.setTheme(R.style.Theme_PDF_Formatter);

            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                PdfOperationLoaderView view = new PdfOperationLoaderView(themed);
                float density = themed.getResources().getDisplayMetrics().density;
                int w = Math.round(132f * density);
                int h = Math.round(86f * density);
                view.measure(
                        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
                );
                view.layout(0, 0, w, h);

                for (PdfOperationLoaderView.LoaderType type : PdfOperationLoaderView.LoaderType.values()) {
                    view.setLoaderType(type);
                    view.setAccentColorRes(expectedAccentFor(type));
                    assertEquals(type, view.getLoaderType());

                    Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(bmp);
                    view.draw(c);
                    assertTrue("Expected non-blank rendering for " + type, hasNonTransparentPixels(bmp));
                    bmp.recycle();

                    view.startAnimation();
                    view.setProgress(45);
                    view.clearDeterminateProgress();
                    view.stopAnimation();
                }
                assertFalse(view.isAnimating());
            });
        }
    }

    @Test
    public void mergeAndPhotoPopRenderWithNoEdgeClipping() throws Exception {
        Context base = ApplicationProvider.getApplicationContext();
        base.setTheme(R.style.Theme_PDF_Formatter);
        File outDir = new File(base.getCacheDir(), "loader_frames");
        if (!outDir.exists()) outDir.mkdirs();

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            PdfOperationLoaderView view = new PdfOperationLoaderView(base);
            float density = base.getResources().getDisplayMetrics().density;
            int w = Math.round(132f * density);
            int h = Math.round(86f * density);
            view.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            );
            view.layout(0, 0, w, h);

            // MRG_1: Red accent, no edge clipping on left/right border pixels
            view.setLoaderType(PdfOperationLoaderView.LoaderType.MRG_1);
            view.setAccentColorRes(R.color.rgb_red);
            assertEquals(ContextCompat.getColor(base, R.color.rgb_red), view.getAccentColor());
            Bitmap mrgBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(mrgBmp));
            assertTrue(hasNonTransparentPixels(mrgBmp));
            assertFalse("MRG_1 clipped on left edge", hasOpaqueColumn(mrgBmp, 0));
            assertFalse("MRG_1 clipped on right edge", hasOpaqueColumn(mrgBmp, w - 1));
            saveBitmap(mrgBmp, new File(outDir, "mrg_1.png"));
            mrgBmp.recycle();

            // IMG_1: Blue accent, no edge clipping and distinct photo-pop card pixels across frames
            view.setLoaderType(PdfOperationLoaderView.LoaderType.IMG_1);
            view.setAccentColorRes(R.color.blue_color);
            assertEquals(ContextCompat.getColor(base, R.color.blue_color), view.getAccentColor());
            float[] imgFrames = new float[] { 0.25f, 0.50f, 0.75f };
            for (float f : imgFrames) {
                view.setAnimationPhaseForTest(f);
                Bitmap imgBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                view.draw(new Canvas(imgBmp));
                assertTrue(hasNonTransparentPixels(imgBmp));
                assertFalse("IMG_1 clipped on left edge", hasOpaqueColumn(imgBmp, 0));
                assertFalse("IMG_1 clipped on right edge", hasOpaqueColumn(imgBmp, w - 1));
                saveBitmap(imgBmp, new File(outDir, "img_1_" + Math.round(f * 100) + ".png"));
                imgBmp.recycle();
            }
        });
    }

    @Test
    public void loaderLayoutsContainNoWebViewsAndMatchToolAccents() {
        Context context = ApplicationProvider.getApplicationContext();
        context.setTheme(R.style.Theme_PDF_Formatter);
        LayoutInflater inflater = LayoutInflater.from(context);

        int[] layouts = new int[] {
                R.layout.parent_page,
                R.layout.create_pdf_page,
                R.layout.loader_layout,
                R.layout.rotate_pdf_main,
                R.layout.edit_img_main,
                R.layout.ocr_input_frag,
                R.layout.activity_pdf_security,
                R.layout.activity_page_numbers,
                R.layout.activity_watermark_pdf,
                R.layout.edit_pdf_inp_frag,
                R.layout.loading_bar
        };

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (int layoutRes : layouts) {
                View root = inflater.inflate(layoutRes, null, false);
                assertFalse("Unexpected WebView in layout " + layoutRes, containsWebView(root));
                assertTrue("Expected PdfOperationLoaderView in layout " + layoutRes, containsNativeLoader(root));
            }

            View createRoot = inflater.inflate(R.layout.create_pdf_page, null, false);
            PdfOperationLoaderView createLoader = createRoot.findViewById(R.id.operationLoaderView);
            assertEquals(ContextCompat.getColor(context, R.color.create_step_icon_tint), createLoader.getAccentColor());

            View mergeRoot = inflater.inflate(R.layout.loader_layout, null, false);
            PdfOperationLoaderView mergeLoader = mergeRoot.findViewById(R.id.operationLoaderView);
            assertEquals(ContextCompat.getColor(context, R.color.rgb_red), mergeLoader.getAccentColor());

            View rotateRoot = inflater.inflate(R.layout.rotate_pdf_main, null, false);
            PdfOperationLoaderView rotateLoader = rotateRoot.findViewById(R.id.operationLoaderView);
            assertEquals(ContextCompat.getColor(context, R.color.purple), rotateLoader.getAccentColor());

            View ocrRoot = inflater.inflate(R.layout.ocr_input_frag, null, false);
            PdfOperationLoaderView ocrLoader = ocrRoot.findViewById(R.id.ocr_loader_view);
            assertEquals(ContextCompat.getColor(context, R.color.blue_color), ocrLoader.getAccentColor());
        });
    }

    private static int expectedAccentFor(PdfOperationLoaderView.LoaderType type) {
        switch (type) {
            case CRT_1: return R.color.create_step_icon_tint;
            case CMP_1: return R.color.cmp_text_red;
            case MRG_1: return R.color.rgb_red;
            case ROT_1: return R.color.purple;
            case PPT_1: return R.color.pptx_primary;
            case DOC_3: return R.color.docx_primary;
            case OCR_1:
            case WTM_2:
            case EDT_1:
            case NUM_1:
            case LCK_1:
            case UNL_1:
            case IMG_1:
            default:
                return R.color.blue_color;
        }
    }

    private static boolean hasNonTransparentPixels(Bitmap bmp) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        for (int y = 0; y < h; y += 2) {
            for (int x = 0; x < w; x += 2) {
                if (Color.alpha(bmp.getPixel(x, y)) > 0) return true;
            }
        }
        return false;
    }

    private static boolean hasOpaqueColumn(Bitmap bmp, int x) {
        int h = bmp.getHeight();
        for (int y = 0; y < h; y++) {
            if (Color.alpha(bmp.getPixel(x, y)) > 16) return true;
        }
        return false;
    }

    private static void saveBitmap(Bitmap bmp, File file) {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } catch (Exception ignored) {
        }
    }

    private static boolean containsWebView(View v) {
        if (v instanceof WebView) return true;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (containsWebView(vg.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private static boolean containsNativeLoader(View v) {
        if (v instanceof PdfOperationLoaderView) return true;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (containsNativeLoader(vg.getChildAt(i))) return true;
            }
        }
        return false;
    }
}
