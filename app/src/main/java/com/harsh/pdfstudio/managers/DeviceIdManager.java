package com.harsh.pdfstudio.managers;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

/**
 * Manages a persistent, randomly generated identifier for this app installation.
 *
 * The identifier is used by PDF Forge to distinguish app installations
 * for backend rate limiting.
 *
 * This identifier is NOT a hardware ID or an authentication credential.
 */
public final class DeviceIdManager {

    private static final String PREFS_NAME = "pdf_forge_identity";
    private static final String KEY_DEVICE_ID = "device_id";

    private static volatile DeviceIdManager INSTANCE;

    private final SharedPreferences preferences;

    private DeviceIdManager(Context context) {
        Context appContext = context.getApplicationContext();

        preferences = appContext.getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
        );
    }

    /**
     * Returns the singleton instance.
     */
    public static DeviceIdManager getInstance(Context context) {

        if (INSTANCE == null) {
            synchronized (DeviceIdManager.class) {
                if (INSTANCE == null) {
                    INSTANCE = new DeviceIdManager(context);
                }
            }
        }

        return INSTANCE;
    }

    /**
     * Returns the existing installation ID or generates one if missing.
     *
     * The same ID is returned across normal application restarts.
     */
    public String getDeviceId() {

        synchronized (this) {

            String deviceId = preferences.getString(KEY_DEVICE_ID, null);

            if (deviceId != null && !deviceId.trim().isEmpty()) {
                return deviceId;
            }

            deviceId = UUID.randomUUID().toString();

            boolean saved = preferences.edit()
                    .putString(KEY_DEVICE_ID, deviceId)
                    .commit();

            if (!saved) {
                throw new IllegalStateException(
                        "Unable to persist installation device ID."
                );
            }

            return deviceId;
        }
    }
}