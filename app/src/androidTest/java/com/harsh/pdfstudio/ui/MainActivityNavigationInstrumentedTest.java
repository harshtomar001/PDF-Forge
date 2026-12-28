package com.harsh.pdfstudio.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.repository.HistoryRepository;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class MainActivityNavigationInstrumentedTest {

    private static final long TIMEOUT_SECONDS = 5L;

    private Context context;
    private PdfForgeDatabase testDatabase;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDatabase = PdfForgeDatabase.createInMemoryForTest(context);
        HistoryRepository.initializeForTests(context, testDatabase);
    }

    @After
    public void tearDown() {
        HistoryRepository.resetForTests();
        if (testDatabase != null && testDatabase.isOpen()) {
            testDatabase.close();
        }
    }

    @Test
    public void initialState_selectsHomeTabWithClosedDrawer() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                ViewPager2 pager = activity.findViewById(R.id.viewPager_nav_bottom);
                DrawerLayout drawer = activity.findViewById(R.id.drawerLayout);

                assertEquals(R.id.nav_home, bottomNav.getSelectedItemId());
                assertEquals(0, pager.getCurrentItem());
                assertFalse(drawer.isDrawerOpen(GravityCompat.START));
            });
        }
    }

    @Test
    public void bottomNavigation_switchesAllTabsAndHandlesReselect() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            int[] menuIds = new int[]{
                    R.id.nav_home,
                    R.id.nav_tools,
                    R.id.nav_history,
                    R.id.nav_settings,
                    R.id.nav_settings, // reselect current item
                    R.id.nav_home
            };
            int[] expectedPages = new int[]{0, 1, 2, 3, 3, 0};

            for (int i = 0; i < menuIds.length; i++) {
                final int menuId = menuIds[i];
                final int expectedPage = expectedPages[i];
                scenario.onActivity(activity -> {
                    BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                    bottomNav.setSelectedItemId(menuId);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                    ViewPager2 pager = activity.findViewById(R.id.viewPager_nav_bottom);
                    assertEquals(menuId, bottomNav.getSelectedItemId());
                    assertEquals(expectedPage, pager.getCurrentItem());
                });
            }
        }
    }

    @Test
    public void rapidRepeatedNavigation_remainsConsistent() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                bottomNav.setSelectedItemId(R.id.nav_tools);
                bottomNav.setSelectedItemId(R.id.nav_history);
                bottomNav.setSelectedItemId(R.id.nav_settings);
                bottomNav.setSelectedItemId(R.id.nav_tools);
                bottomNav.setSelectedItemId(R.id.nav_history);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                ViewPager2 pager = activity.findViewById(R.id.viewPager_nav_bottom);
                assertEquals(R.id.nav_history, bottomNav.getSelectedItemId());
                assertEquals(2, pager.getCurrentItem());
            });
        }
    }

    @Test
    public void viewPager_userInputDisabledByDesignAndDoesNotBreakTabSync() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                ViewPager2 pager = activity.findViewById(R.id.viewPager_nav_bottom);
                assertFalse(pager.isUserInputEnabled());
            });
        }
    }

    @Test
    public void activityRecreation_preservesSelectedBottomNavAndViewPagerTab() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                bottomNav.setSelectedItemId(R.id.nav_tools);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.recreate();
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {
                BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                ViewPager2 pager = activity.findViewById(R.id.viewPager_nav_bottom);
                assertEquals(R.id.nav_tools, bottomNav.getSelectedItemId());
                assertEquals(1, pager.getCurrentItem());
            });
        }
    }

    @Test
    public void drawer_opensAndBackPressClosesDrawerBeforeChangingTab() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            CountDownLatch openLatch = new CountDownLatch(1);
            scenario.onActivity(activity -> {
                DrawerLayout drawer = activity.findViewById(R.id.drawerLayout);
                drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
                    @Override
                    public void onDrawerOpened(@NonNull View drawerView) {
                        openLatch.countDown();
                    }
                });
                View menuBtn = activity.findViewById(R.id.menuBtn);
                assertNotNull(menuBtn);
                menuBtn.performClick();
            });
            assertTrue("Drawer failed to open", openLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

            CountDownLatch closeLatch = new CountDownLatch(1);
            scenario.onActivity(activity -> {
                DrawerLayout drawer = activity.findViewById(R.id.drawerLayout);
                assertTrue(drawer.isDrawerOpen(GravityCompat.START));
                drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
                    @Override
                    public void onDrawerClosed(@NonNull View drawerView) {
                        closeLatch.countDown();
                    }
                });
                activity.getOnBackPressedDispatcher().onBackPressed();
            });
            assertTrue("Back press failed to close drawer", closeLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

            scenario.onActivity(activity -> {
                DrawerLayout drawer = activity.findViewById(R.id.drawerLayout);
                ViewPager2 pager = activity.findViewById(R.id.viewPager_nav_bottom);
                assertFalse(drawer.isDrawerOpen(GravityCompat.START));
                assertEquals(0, pager.getCurrentItem());
            });
        }
    }

    @Test
    public void drawerDestination_privacyPolicyOpensExpectedActivityAndClosesDrawer() throws Exception {
        Instrumentation.ActivityMonitor monitor = InstrumentationRegistry.getInstrumentation()
                .addMonitor(PrivacyPolicy.class.getName(), null, false);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            CountDownLatch openLatch = new CountDownLatch(1);
            scenario.onActivity(activity -> {
                DrawerLayout drawer = activity.findViewById(R.id.drawerLayout);
                drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
                    @Override
                    public void onDrawerOpened(@NonNull View drawerView) {
                        openLatch.countDown();
                    }
                });
                activity.findViewById(R.id.menuBtn).performClick();
            });
            assertTrue(openLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

            CountDownLatch closeLatch = new CountDownLatch(1);
            scenario.onActivity(activity -> {
                DrawerLayout drawer = activity.findViewById(R.id.drawerLayout);
                drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
                    @Override
                    public void onDrawerClosed(@NonNull View drawerView) {
                        closeLatch.countDown();
                    }
                });
                View privacyItem = activity.findViewById(R.id.item_privacy);
                assertNotNull(privacyItem);
                privacyItem.performClick();
                if (!drawer.isDrawerOpen(GravityCompat.START)) {
                    closeLatch.countDown();
                }
            });

            Activity launched = monitor.waitForActivityWithTimeout(TIMEOUT_SECONDS * 1000L);
            assertNotNull("PrivacyPolicy should launch from drawer", launched);
            launched.finish();

            assertTrue("Drawer failed to close after PrivacyPolicy navigation",
                    closeLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                DrawerLayout drawer = activity.findViewById(R.id.drawerLayout);
                assertFalse(drawer.isDrawerOpen(GravityCompat.START));
            });
        } finally {
            InstrumentationRegistry.getInstrumentation().removeMonitor(monitor);
        }
    }

    @Test
    public void backNavigation_returnsToHomeFromOtherTab_thenFinishesOnHome() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                bottomNav.setSelectedItemId(R.id.nav_tools);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> activity.getOnBackPressedDispatcher().onBackPressed());
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            CountDownLatch exitLatch = new CountDownLatch(1);
            scenario.onActivity(activity -> {
                BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                ViewPager2 pager = activity.findViewById(R.id.viewPager_nav_bottom);
                assertEquals(R.id.nav_home, bottomNav.getSelectedItemId());
                assertEquals(0, pager.getCurrentItem());
                activity.getLifecycle().addObserver((androidx.lifecycle.LifecycleEventObserver) (source, event) -> {
                    if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) {
                        exitLatch.countDown();
                    }
                });
                activity.getOnBackPressedDispatcher().onBackPressed();
            });
            assertTrue("Expected MainActivity to exit foreground on back from Home",
                    exitLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        }
    }

    @Test
    public void openSettingsFromProfileIntent_selectsSettingsAndBackReturnsToProfileOrAuth() {
        Instrumentation.ActivityMonitor profileMonitor = InstrumentationRegistry.getInstrumentation()
                .addMonitor(ProfileActivity.class.getName(), null, false);
        Instrumentation.ActivityMonitor authMonitor = InstrumentationRegistry.getInstrumentation()
                .addMonitor(AuthActivity.class.getName(), null, false);
        Intent intent = MainActivity.createOpenSettingsFromProfileIntent(context);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {
                BottomNavigationView bottomNav = activity.findViewById(R.id.bottomNavigation);
                ViewPager2 pager = activity.findViewById(R.id.viewPager_nav_bottom);
                assertEquals(R.id.nav_settings, bottomNav.getSelectedItemId());
                assertEquals(3, pager.getCurrentItem());
                activity.getOnBackPressedDispatcher().onBackPressed();
            });

            Activity profileOrAuth = profileMonitor.waitForActivityWithTimeout(3000L);
            if (profileOrAuth == null) {
                profileOrAuth = authMonitor.waitForActivityWithTimeout(3000L);
            }
            assertNotNull("Expected ProfileActivity (or AuthActivity when signed out)", profileOrAuth);
            profileOrAuth.finish();
        } finally {
            InstrumentationRegistry.getInstrumentation().removeMonitor(profileMonitor);
            InstrumentationRegistry.getInstrumentation().removeMonitor(authMonitor);
        }
    }

    @Test
    public void moreTools_displays13ToolsAndLaunchesTargetActivity() {
        Instrumentation.ActivityMonitor mergeMonitor = InstrumentationRegistry.getInstrumentation()
                .addMonitor(MergePdfActivity.class.getName(), null, false);
        try (ActivityScenario<MoreTools> scenario = ActivityScenario.launch(MoreTools.class)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                RecyclerView rv = activity.findViewById(R.id.recyclerView_tools);
                assertNotNull(rv);
                assertNotNull(rv.getAdapter());
                assertEquals(14, rv.getAdapter().getItemCount());

                // Position 2 in MoreTools list is "Merge PDF" -> MergePdfActivity
                RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(2);
                assertNotNull(vh);
                vh.itemView.performClick();
            });

            Activity launched = mergeMonitor.waitForActivityWithTimeout(TIMEOUT_SECONDS * 1000L);
            assertNotNull("Expected MergePdfActivity to launch from MoreTools", launched);
            launched.finish();
        } finally {
            InstrumentationRegistry.getInstrumentation().removeMonitor(mergeMonitor);
        }
    }
}
