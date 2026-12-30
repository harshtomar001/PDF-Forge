package com.harsh.pdfstudio.ocr;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.ocr.ipc.IPaddleOcrService;
import com.harsh.pdfstudio.ocr.ipc.OcrCompanionCapabilities;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;
import com.harsh.pdfstudio.ocr.ipc.SigningIdentityVerifier;
import com.harsh.pdfstudio.utils.AppExecutors;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Non-blocking handshake client for discovering, authenticating, binding to, and
 * negotiating protocol compatibility with {@code com.harsh.pdfstudio.paddleocr}.
 */
public final class CompanionHandshakeClient {

    public enum HandshakeState {
        MISSING,
        UNAUTHORIZED_SIGNATURE,
        COMPATIBLE,
        INCOMPATIBLE,
        DISCONNECTED,
        ERROR
    }

    public static final class HandshakeResult {
        @NonNull
        public final HandshakeState state;
        @Nullable
        public final OcrCompanionCapabilities capabilities;
        @Nullable
        public final String message;

        public HandshakeResult(
                @NonNull HandshakeState state,
                @Nullable OcrCompanionCapabilities capabilities,
                @Nullable String message) {
            this.state = state;
            this.capabilities = capabilities;
            this.message = message;
        }
    }

    public interface HandshakeCallback {
        void onResult(@NonNull HandshakeResult result);
    }

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private CompanionHandshakeClient() {
    }

    public static boolean isCompanionInstalled(@NonNull Context context) {
        try {
            context.getPackageManager().getPackageInfo(OcrIpcConstants.COMPANION_PACKAGE_NAME, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static void checkHandshakeAsync(
            @NonNull Context context,
            @NonNull HandshakeCallback callback) {
        final Context appCtx = context.getApplicationContext();
        AppExecutors.diskIo().execute(() -> {
            if (!isCompanionInstalled(appCtx)) {
                deliver(callback, new HandshakeResult(
                        HandshakeState.MISSING, null, "PaddleOCR companion is not installed"));
                return;
            }
            if (!SigningIdentityVerifier.verifyPackageMatchesSelf(
                    appCtx, OcrIpcConstants.COMPANION_PACKAGE_NAME)) {
                deliver(callback, new HandshakeResult(
                        HandshakeState.UNAUTHORIZED_SIGNATURE,
                        null,
                        "Companion signing certificate does not match PDF Forge"));
                return;
            }

            final AtomicBoolean completed = new AtomicBoolean(false);
            final ServiceConnection connection = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    final ServiceConnection self = this;
                    AppExecutors.diskIo().execute(() -> {
                        try {
                            IPaddleOcrService ipc = IPaddleOcrService.Stub.asInterface(service);
                            if (ipc == null) {
                                if (completed.compareAndSet(false, true)) {
                                    deliver(callback, new HandshakeResult(
                                            HandshakeState.ERROR, null, "Null IPC binder"));
                                }
                                return;
                            }
                            OcrCompanionCapabilities caps =
                                    ipc.getCapabilities(OcrIpcConstants.PROTOCOL_VERSION);
                            if (caps == null) {
                                if (completed.compareAndSet(false, true)) {
                                    deliver(callback, new HandshakeResult(
                                            HandshakeState.ERROR, null, "Null capabilities response"));
                                }
                                return;
                            }
                            HandshakeState state = caps.isCompatibleWithClient(OcrIpcConstants.PROTOCOL_VERSION)
                                    ? HandshakeState.COMPATIBLE
                                    : HandshakeState.INCOMPATIBLE;
                            if (completed.compareAndSet(false, true)) {
                                deliver(callback, new HandshakeResult(state, caps, null));
                            }
                        } catch (RemoteException | SecurityException e) {
                            if (completed.compareAndSet(false, true)) {
                                deliver(callback, new HandshakeResult(
                                        HandshakeState.ERROR, null, e.getMessage()));
                            }
                        } finally {
                            safeUnbind(appCtx, self);
                        }
                    });
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    if (completed.compareAndSet(false, true)) {
                        deliver(callback, new HandshakeResult(
                                HandshakeState.DISCONNECTED, null, "Companion service disconnected"));
                    }
                    safeUnbind(appCtx, this);
                }

                @Override
                public void onBindingDied(ComponentName name) {
                    if (completed.compareAndSet(false, true)) {
                        deliver(callback, new HandshakeResult(
                                HandshakeState.DISCONNECTED, null, "Companion binding died"));
                    }
                    safeUnbind(appCtx, this);
                }

                @Override
                public void onNullBinding(ComponentName name) {
                    if (completed.compareAndSet(false, true)) {
                        deliver(callback, new HandshakeResult(
                                HandshakeState.ERROR, null, "Companion returned null binding"));
                    }
                    safeUnbind(appCtx, this);
                }
            };

            Intent intent = new Intent(OcrIpcConstants.SERVICE_ACTION);
            intent.setPackage(OcrIpcConstants.COMPANION_PACKAGE_NAME);
            try {
                boolean bound = appCtx.bindService(intent, connection, Context.BIND_AUTO_CREATE);
                if (!bound && completed.compareAndSet(false, true)) {
                    safeUnbind(appCtx, connection);
                    deliver(callback, new HandshakeResult(
                            HandshakeState.ERROR, null, "Failed to bind to companion service"));
                }
            } catch (SecurityException e) {
                if (completed.compareAndSet(false, true)) {
                    deliver(callback, new HandshakeResult(
                            HandshakeState.UNAUTHORIZED_SIGNATURE, null, e.getMessage()));
                }
            }
        });
    }

    private static void safeUnbind(@NonNull Context context, @NonNull ServiceConnection conn) {
        try {
            context.unbindService(conn);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static void deliver(@NonNull HandshakeCallback callback, @NonNull HandshakeResult result) {
        MAIN_HANDLER.post(() -> callback.onResult(result));
    }
}
