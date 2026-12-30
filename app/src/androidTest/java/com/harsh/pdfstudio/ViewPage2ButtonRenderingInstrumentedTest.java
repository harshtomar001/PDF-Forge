package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager2.widget.ViewPager2;

import com.harsh.pdfstudio.ui.MainActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class ViewPage2ButtonRenderingInstrumentedTest {

    @Test
    public void viewPager2CtaButton_rendersCleanTextAndVectorChevronAcrossAllSlides() throws Exception {
        String[] expectedLabels = {"Create Now", "Merge Now", "Scan Now", "Compress Now"};

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(500L);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            for (int i = 0; i < expectedLabels.length; i++) {
                final int pageIndex = i;
                scenario.onActivity(activity -> {
                    ViewPager2 pager = activity.findViewById(R.id.viewPager);
                    assertNotNull(pager);
                    pager.setCurrentItem(pageIndex, false);
                });
                Thread.sleep(200L);
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();

                scenario.onActivity(activity -> {
                    TextView cta = activity.findViewById(R.id.createNowBtnViewPager);
                    assertNotNull(cta);
                    String text = cta.getText().toString();
                    assertEquals(expectedLabels[pageIndex], text);
                    assertFalse("CTA text must not contain mojibake", text.contains("â€º"));
                    assertNotNull(
                            "Expected vector chevron compound drawable at end",
                            cta.getCompoundDrawablesRelative()[2]
                    );
                    assertTrue(cta.getWidth() > 0 && cta.getHeight() > 0);
                    if (cta.getLayout() != null) {
                        assertEquals(0, cta.getLayout().getEllipsisCount(0));
                    }
                });
            }
        }
    }
}
