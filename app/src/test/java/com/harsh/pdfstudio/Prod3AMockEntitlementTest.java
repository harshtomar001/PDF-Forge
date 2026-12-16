package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.harsh.pdfstudio.repository.SubscriptionData;
import com.harsh.pdfstudio.repository.SubscriptionRepository;
import com.harsh.pdfstudio.ui.BillingPaymentsActivity;

import org.junit.Test;

public class Prod3AMockEntitlementTest {

    @Test
    public void debugBuild_retainsMockPremiumForUiTesting() {
        SubscriptionData debugData = SubscriptionRepository.getSubscriptionData(true);
        assertTrue(debugData.isPremium);
        assertEquals("Premium", debugData.planName);

        BillingPaymentsActivity.BillingState debugState =
                BillingPaymentsActivity.resolveBillingState(true, false);
        assertTrue(debugState.hasActiveSubscription);
    }

    @Test
    public void releaseBuild_neverGrantsMockPremiumOrFakePurchaseToken() {
        SubscriptionData releaseData = SubscriptionRepository.getSubscriptionData(false);
        assertFalse(releaseData.isPremium);
        assertEquals("Free", releaseData.planName);
        assertNull(releaseData.subscriptionId);
        assertNull(releaseData.purchaseToken);
        assertNull(releaseData.paymentProvider);
        assertFalse(releaseData.autoRenewing);
        assertEquals(0L, releaseData.purchaseDateMillis);
        assertEquals(0L, releaseData.expiryDateMillis);

        BillingPaymentsActivity.BillingState releaseState =
                BillingPaymentsActivity.resolveBillingState(false, false);
        assertFalse(releaseState.hasActiveSubscription);
    }

    @Test
    public void debugForceNoSubscription_disablesSampleSubscription() {
        BillingPaymentsActivity.BillingState forcedFree =
                BillingPaymentsActivity.resolveBillingState(true, true);
        assertFalse(forcedFree.hasActiveSubscription);
    }
}
