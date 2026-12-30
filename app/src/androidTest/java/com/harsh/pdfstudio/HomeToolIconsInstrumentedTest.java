package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.view.View;
import android.widget.ImageView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.ui.MainActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

@RunWith(AndroidJUnit4.class)
public class HomeToolIconsInstrumentedTest {

    @Test
    public void homeScreen_toolIconsAreEnlargedAndHaveNoColoredBackground_lightAndDark() throws Exception {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO));
        verifyAndCapture("home_tools_light.png");

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES));
        verifyAndCapture("home_tools_dark.png");

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
    }

    private void verifyAndCapture(String filename) throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(800L);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {
                RecyclerView rv = activity.findViewById(R.id.recycler_view_card);
                assertNotNull(rv);
                assertNotNull(rv.getAdapter());
                assertEquals(6, rv.getAdapter().getItemCount());

                float density = activity.getResources().getDisplayMetrics().density;
                int expectedPx = Math.round(46f * density);

                for (int i = 0; i < rv.getChildCount(); i++) {
                    View card = rv.getChildAt(i);
                    assertNull(
                            "Colored iconCard_item background container must be removed",
                            card.findViewById(
                                    activity.getResources().getIdentifier("iconCard_item", "id", activity.getPackageName())
                            )
                    );
                    ImageView iv = card.findViewById(R.id.imageView_card_item);
                    assertNotNull(iv);
                    assertNotNull(iv.getDrawable());
                    assertTrue(
                            "Expected enlarged icon >= 48dp, got " + iv.getWidth(),
                            Math.abs(iv.getWidth() - expectedPx) <= 2 && Math.abs(iv.getHeight() - expectedPx) <= 2
                    );
                }

                Bitmap screenshot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
                if (screenshot != null) {
                    File outDir = activity.getExternalFilesDir(null);
                    if (outDir != null) {
                        File outFile = new File(outDir, filename);
                        try (FileOutputStream fos = new FileOutputStream(outFile)) {
                            screenshot.compress(Bitmap.CompressFormat.PNG, 100, fos);
                        } catch (Exception ignored) {
                        }
                    }
                    screenshot.recycle();
                }
            });
        }
    }
}
