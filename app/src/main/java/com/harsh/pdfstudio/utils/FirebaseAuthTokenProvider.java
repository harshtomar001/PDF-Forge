package com.harsh.pdfstudio.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GetTokenResult;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Provides Firebase ID tokens for backend API calls, transparently establishing
 * and reusing an anonymous Firebase session when no user is signed in.
 * Never logs or persists raw tokens.
 */
public final class FirebaseAuthTokenProvider {

    /**
     * Bounded Azure legacy migration cutoff: 2027-01-13T18:19:01Z.
     */
    public static final long LEGACY_MIGRATION_CUTOFF_UTC_MS = 1799864341000L;
    private static final long TOKEN_TIMEOUT_SECONDS = 15L;

    public interface TokenSource {
        @NonNull
        String getIdToken(boolean forceRefresh) throws AuthException, InterruptedException;
    }

    public static final class AuthException extends Exception {
        public final boolean allowLegacyFallback;

        public AuthException(@NonNull String message, boolean allowLegacyFallback) {
            super(message);
            this.allowLegacyFallback = allowLegacyFallback;
        }
    }

    private static final Object AUTH_LOCK = new Object();
    private static final TokenSource DEFAULT_SOURCE = new FirebaseSdkTokenSource();
    private static volatile TokenSource activeSource = DEFAULT_SOURCE;

    private FirebaseAuthTokenProvider() {
    }

    @NonNull
    public static String getIdToken(boolean forceRefresh) throws AuthException, InterruptedException {
        return activeSource.getIdToken(forceRefresh);
    }

    public static boolean isWithinLegacyMigrationWindow(long nowUtcMs) {
        return nowUtcMs < LEGACY_MIGRATION_CUTOFF_UTC_MS;
    }

    @VisibleForTesting
    public static void setTokenSourceForTesting(@Nullable TokenSource source) {
        activeSource = (source != null) ? source : DEFAULT_SOURCE;
    }

    private static final class FirebaseSdkTokenSource implements TokenSource {
        @NonNull
        @Override
        public String getIdToken(boolean forceRefresh) throws AuthException, InterruptedException {
            synchronized (AUTH_LOCK) {
                final FirebaseAuth auth;
                try {
                    auth = FirebaseAuth.getInstance();
                } catch (IllegalStateException e) {
                    throw new AuthException(
                            "Authentication service is not initialized. Please restart the app.",
                            true
                    );
                }

                FirebaseUser user = auth.getCurrentUser();
                if (user == null) {
                    try {
                        Tasks.await(auth.signInAnonymously(), TOKEN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw e;
                    } catch (ExecutionException e) {
                        Throwable cause = e.getCause();
                        boolean opNotAllowed = cause instanceof FirebaseAuthException
                                && "ERROR_OPERATION_NOT_ALLOWED".equals(
                                ((FirebaseAuthException) cause).getErrorCode());
                        throw new AuthException(
                                opNotAllowed
                                        ? "Anonymous authentication is disabled on the project."
                                        : "Unable to sign in for cloud conversion. Please check your connection.",
                                true
                        );
                    } catch (TimeoutException e) {
                        throw new AuthException(
                                "Authentication timed out. Please check your internet connection.",
                                true
                        );
                    }
                    user = auth.getCurrentUser();
                    if (user == null) {
                        throw new AuthException("Unable to establish authentication session.", true);
                    }
                }

                try {
                    GetTokenResult result = Tasks.await(
                            user.getIdToken(forceRefresh),
                            TOKEN_TIMEOUT_SECONDS,
                            TimeUnit.SECONDS
                    );
                    String token = result != null ? result.getToken() : null;
                    if (token == null || token.trim().isEmpty()) {
                        throw new AuthException("Unable to obtain authentication token.", false);
                    }
                    return token;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw e;
                } catch (ExecutionException | TimeoutException e) {
                    throw new AuthException(
                            "Unable to refresh authentication token. Please try again.",
                            false
                    );
                }
            }
        }
    }
}
