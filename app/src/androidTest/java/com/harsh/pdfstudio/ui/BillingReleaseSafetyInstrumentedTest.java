package com.harsh.pdfstudio.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.repository.BillingAvailability;
import com.harsh.pdfstudio.repository.SubscriptionData;
import com.harsh.pdfstudio.repository.SubscriptionRepository;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class BillingReleaseSafetyInstrumentedTest {

    @Test
    public void releaseEntitlementChecks_failClosed() {
        assertFalse(BillingAvailability.isBillingConfigured());
        assertFalse(BillingAvailability.isPurchaseFlowAvailable(false));

        SubscriptionData data = SubscriptionRepository.getSubscriptionData(false);
        assertFalse(data.isPremium);
        assertNull(data.subscriptionId);

        BillingPaymentsActivity.BillingState state =
                BillingPaymentsActivity.resolveBillingState(false, false);
        assertFalse(state.hasActiveSubscription);
    }

    @Test
    public void directLaunch_upgradeSubscriptionAndBillingActivities_doNotCrash() {
        try (ActivityScenario<UpgradeActivity> upgrade = ActivityScenario.launch(UpgradeActivity.class)) {
            upgrade.onActivity(activity -> {
                assertNotNull(activity.findViewById(R.id.upgradeNowButton));
                assertNotNull(activity.findViewById(R.id.billingUnavailableMessage));
            });
        }
        try (ActivityScenario<SubscriptionActivity> sub = ActivityScenario.launch(SubscriptionActivity.class)) {
            sub.onActivity(activity ->
                    assertNotNull(activity.findViewById(R.id.tvPlanTitle)));
        }
        try (ActivityScenario<BillingPaymentsActivity> billing = ActivityScenario.launch(BillingPaymentsActivity.class)) {
            billing.onActivity(activity ->
                    assertNotNull(activity.findViewById(R.id.txtSubscriptionStatus)));
        }
    }

    @Test
    public void freeTierHome_remainsAccessible() {
        try (ActivityScenario<MainActivity> main = ActivityScenario.launch(MainActivity.class)) {
            main.onActivity(activity -> {
                View bottomNav = activity.findViewById(R.id.bottomNavigation);
                assertNotNull(bottomNav);
                assertTrue(bottomNav.getVisibility() == View.VISIBLE);
            });
        }
    }
}
