package com.harsh.pdfstudio.repository;

import com.harsh.pdfstudio.BuildConfig;

/**
 * Centralized gate for Google Play Billing availability.
 * Release builds never expose placeholder pricing, nonfunctional purchase CTAs,
 * or mock subscription state while Play Billing is unconfigured.
 */
public final class BillingAvailability {

    private BillingAvailability() {
    }

    public static boolean isBillingConfigured() {
        return false;
    }

    public static boolean isPurchaseFlowAvailable() {
        return isPurchaseFlowAvailable(BuildConfig.DEBUG);
    }

    public static boolean isPurchaseFlowAvailable(boolean isDebugBuild) {
        return isBillingConfigured() || isDebugBuild;
    }
}
