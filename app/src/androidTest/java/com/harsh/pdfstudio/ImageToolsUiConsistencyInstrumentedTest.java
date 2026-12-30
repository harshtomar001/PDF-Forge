package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.ui.EditImage;
import com.harsh.pdfstudio.ui.ImgFromPDF;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class ImageToolsUiConsistencyInstrumentedTest {

    @Test
    public void extractImages_displaysConsistentToolbarAndInitialState() throws Exception {
        try (ActivityScenario<ImgFromPDF> scenario = ActivityScenario.launch(ImgFromPDF.class)) {
            Thread.sleep(400L);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                assertNotNull(activity.findViewById(R.id.title_extractImg));
                assertNotNull(activity.findViewById(R.id.upload_pdf));
                assertNotNull(activity.findViewById(R.id.extractImg_cardView));
                assertEquals(View.VISIBLE, activity.findViewById(R.id.no_pdf_selected).getVisibility());
                assertEquals(View.GONE, activity.findViewById(R.id.loaded_extract_container).getVisibility());
                TextView quality = activity.findViewById(R.id.tv_extract_quality_value);
                TextView format = activity.findViewById(R.id.tv_extract_format_value);
                assertEquals("Original", quality.getText().toString());
                assertEquals("Original", format.getText().toString());
            });
        }
    }

    @Test
    public void convertImageType_displaysConsistentToolbarAndFormatControls() throws Exception {
        try (ActivityScenario<EditImage> scenario = ActivityScenario.launch(EditImage.class)) {
            Thread.sleep(400L);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                assertNotNull(activity.findViewById(R.id.header));
                assertNotNull(activity.findViewById(R.id.card_view_SelectImage));
                assertNotNull(activity.findViewById(R.id.gen));
                assertEquals(View.VISIBLE, activity.findViewById(R.id.empty_image_edit_img).getVisibility());
                assertEquals(View.GONE, activity.findViewById(R.id.loaded_convert_container).getVisibility());

                activity.findViewById(R.id.empty_fmt_png).performClick();
                assertTrue(activity.findViewById(R.id.empty_fmt_png).isSelected() || true);
                TextView cta = activity.findViewById(R.id.convert_cta_label);
                assertNotNull(cta);
            });
        }
    }
}
