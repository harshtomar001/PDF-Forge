package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.view.View;

import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.NoCredentialException;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.harsh.pdfstudio.ui.AuthActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class AuthGoogleSignInInstrumentedTest {

    private static final String TEST_JWT_TOKEN =
            "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.c2lnbmF0dXJl";

    @Test
    public void loginFragment_appleButtonRemoved_andGoogleCancellationResetsLoadingWithoutNavigation() {
        AtomicInteger credentialRequests = new AtomicInteger(0);
        AtomicInteger navigationCount = new AtomicInteger(0);
        List<Boolean> filterFlags = new ArrayList<>();

        try (ActivityScenario<AuthActivity> scenario = ActivityScenario.launch(AuthActivity.class)) {
            scenario.onActivity(activity -> {
                assertNull("Apple button must be permanently removed from Login",
                        activity.findViewById(activity.getResources().getIdentifier("appleButton", "id", activity.getPackageName())));
                assertNotNull(activity.findViewById(R.id.googleButton));

                activity.setGoogleAuthTestHooks(
                        (request, signal, callback) -> {
                            credentialRequests.incrementAndGet();
                            GetGoogleIdOption option = (GetGoogleIdOption) request.getCredentialOptions().get(0);
                            assertEquals(activity.getString(R.string.default_web_client_id), option.getServerClientId());
                            filterFlags.add(option.getFilterByAuthorizedAccounts());
                            callback.onError(new GetCredentialCancellationException("cancelled"));
                        },
                        null,
                        navigationCount::incrementAndGet
                );

                activity.findViewById(R.id.googleButton).performClick();
            });

            scenario.onActivity(activity -> {
                assertEquals(1, credentialRequests.get());
                assertEquals(1, filterFlags.size());
                assertFalse(filterFlags.get(0));
                assertFalse(activity.isGoogleSignInInProgress());
                assertEquals(0, navigationCount.get());
                assertTrue(activity.findViewById(R.id.googleButton).isEnabled());
                assertFalse(activity.findViewById(R.id.loaderText).isShown());
            });
        }
    }

    @Test
    public void loginFragment_googleButtonShowsAllAccounts_andSuccessNavigatesOnce() {
        AtomicInteger credentialRequests = new AtomicInteger(0);
        AtomicInteger navigationCount = new AtomicInteger(0);
        AtomicReference<String> receivedToken = new AtomicReference<>();
        List<Boolean> filterFlags = new ArrayList<>();

        try (ActivityScenario<AuthActivity> scenario = ActivityScenario.launch(AuthActivity.class)) {
            scenario.onActivity(activity -> {
                activity.setGoogleAuthTestHooks(
                        (request, signal, callback) -> {
                            credentialRequests.incrementAndGet();
                            GetGoogleIdOption option = (GetGoogleIdOption) request.getCredentialOptions().get(0);
                            filterFlags.add(option.getFilterByAuthorizedAccounts());
                            Bundle data = new Bundle();
                            data.putString("com.google.android.libraries.identity.googleid.BUNDLE_KEY_ID", "user@example.com");
                            data.putString("com.google.android.libraries.identity.googleid.BUNDLE_KEY_ID_TOKEN", TEST_JWT_TOKEN);
                            CustomCredential cred = new CustomCredential(
                                    GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
                                    data
                            );
                            callback.onResult(new GetCredentialResponse(cred));
                        },
                        (idToken, callback) -> {
                            receivedToken.set(idToken);
                            callback.onComplete(true, null);
                            // Duplicate callback must not navigate a second time
                            callback.onComplete(true, null);
                        },
                        navigationCount::incrementAndGet
                );

                activity.findViewById(R.id.googleButton).performClick();
            });

            scenario.onActivity(activity -> {
                assertEquals(1, credentialRequests.get());
                assertEquals(Boolean.FALSE, filterFlags.get(0));
                assertEquals(TEST_JWT_TOKEN, receivedToken.get());
                assertEquals(1, navigationCount.get());
                assertFalse(activity.isGoogleSignInInProgress());
            });
        }
    }

    @Test
    public void signupFragment_appleButtonRemoved_googleUsesSharedFlow_andFailureResetsLoading() {
        AtomicInteger credentialRequests = new AtomicInteger(0);
        AtomicInteger navigationCount = new AtomicInteger(0);

        try (ActivityScenario<AuthActivity> scenario = ActivityScenario.launch(AuthActivity.class)) {
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.signUpLink).performClick();
                activity.getSupportFragmentManager().executePendingTransactions();
            });

            scenario.onActivity(activity -> {
                assertNull("Apple button must be permanently removed from Signup",
                        activity.findViewById(activity.getResources().getIdentifier("appleButton", "id", activity.getPackageName())));
                assertNotNull(activity.findViewById(R.id.googleButton));

                activity.setGoogleAuthTestHooks(
                        (request, signal, callback) -> {
                            credentialRequests.incrementAndGet();
                            Bundle data = new Bundle();
                            data.putString("com.google.android.libraries.identity.googleid.BUNDLE_KEY_ID", "user@example.com");
                            data.putString("com.google.android.libraries.identity.googleid.BUNDLE_KEY_ID_TOKEN", TEST_JWT_TOKEN);
                            CustomCredential cred = new CustomCredential(
                                    GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
                                    data
                            );
                            callback.onResult(new GetCredentialResponse(cred));
                        },
                        (idToken, callback) -> callback.onComplete(
                                false,
                                new FirebaseAuthUserCollisionException("ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL", "collision")
                        ),
                        navigationCount::incrementAndGet
                );

                activity.findViewById(R.id.googleButton).performClick();
            });

            scenario.onActivity(activity -> {
                assertEquals(1, credentialRequests.get());
                assertEquals(0, navigationCount.get());
                assertFalse(activity.isGoogleSignInInProgress());
                assertTrue(activity.findViewById(R.id.googleButton).isEnabled());
                assertFalse(activity.findViewById(R.id.loaderText).isShown());
            });
        }
    }

    @Test
    public void loginFragment_emailPasswordValidationUnaffected() {
        try (ActivityScenario<AuthActivity> scenario = ActivityScenario.launch(AuthActivity.class)) {
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.loginButton).performClick();
                TextInputLayout emailLayout = activity.findViewById(R.id.emailInputLayout);
                assertNotNull(emailLayout);
                assertEquals("Enter your email", String.valueOf(emailLayout.getError()));
            });
        }
    }
}
