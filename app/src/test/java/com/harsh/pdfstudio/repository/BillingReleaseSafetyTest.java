package com.harsh.pdfstudio.repository;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import com.harsh.pdfstudio.ui.BillingPaymentsActivity;

import org.junit.Test;

public class BillingReleaseSafetyTest {

    @Test
    public void billingAvailability_isDisabledForRelease() {
        assertFalse(BillingAvailability.isBillingConfigured());
        assertFalse(BillingAvailability.isPurchaseFlowAvailable(false));
    }

    @Test
    public void subscriptionRepository_releaseBuildIsNeverPremium() {
        SubscriptionData data = SubscriptionRepository.getSubscriptionData(false);
        assertFalse(data.isPremium);
        assertNull(data.subscriptionId);
        assertNull(data.purchaseToken);
    }

    @Test
    public void billingPaymentsActivity_releaseBuildHasNoActiveSubscription() {
        BillingPaymentsActivity.BillingState state =
                BillingPaymentsActivity.resolveBillingState(false, false);
        assertFalse(state.hasActiveSubscription);
    }
}
