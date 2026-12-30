package com.harsh.pdfstudio.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException;
import androidx.credentials.exceptions.GetCredentialUnsupportedException;
import androidx.credentials.exceptions.NoCredentialException;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.databinding.ParentPageBinding;
import com.harsh.pdfstudio.fragments.ForgotPasswordFragment;
import com.harsh.pdfstudio.fragments.LoginFragment;
import com.harsh.pdfstudio.fragments.SignupFragment;

public class AuthActivity extends FontBaseActivity
        implements LoginFragment.loginActionListener, SignupFragment.SignupActionListener, ForgotPasswordFragment.forgotPasswordActionListener {

    @VisibleForTesting
    public interface GoogleCredentialClient {
        void getCredential(
                @NonNull GetCredentialRequest request,
                @NonNull CancellationSignal cancellationSignal,
                @NonNull CredentialManagerCallback<GetCredentialResponse, GetCredentialException> callback
        );
    }

    @VisibleForTesting
    public interface FirebaseGoogleAuthCallback {
        void onComplete(boolean hasAuthenticatedUser, @Nullable Exception exception);
    }

    @VisibleForTesting
    public interface FirebaseGoogleAuthenticator {
        void signInWithGoogleIdToken(
                @NonNull String idToken,
                @NonNull FirebaseGoogleAuthCallback callback
        );
    }

    @VisibleForTesting
    public interface MainNavigator {
        void navigateToMain();
    }

    private ParentPageBinding binding;
    private FirebaseAuth mAuth;
    private CredentialManager credentialManager;
    private CancellationSignal googleSignInCancellationSignal;
    private boolean isGoogleSignInInProgress = false;
    private boolean hasNavigatedToMain = false;

    private GoogleCredentialClient googleCredentialClient;
    private FirebaseGoogleAuthenticator firebaseGoogleAuthenticator;
    private MainNavigator mainNavigator;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ParentPageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);

        mAuth = FirebaseAuth.getInstance();
        credentialManager = CredentialManager.create(this);

        googleCredentialClient = (request, signal, callback) ->
                credentialManager.getCredentialAsync(
                        AuthActivity.this,
                        request,
                        signal,
                        ContextCompat.getMainExecutor(AuthActivity.this),
                        callback
                );

        firebaseGoogleAuthenticator = (idToken, callback) -> {
            AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
            mAuth.signInWithCredential(credential)
                    .addOnCompleteListener(AuthActivity.this, task -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (task.isSuccessful()) {
                            callback.onComplete(mAuth.getCurrentUser() != null, null);
                        } else {
                            callback.onComplete(false, task.getException());
                        }
                    });
        };

        mainNavigator = () -> {
            Intent intent = new Intent(AuthActivity.this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        };

        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(
                            R.id.Fragment_container,
                            new LoginFragment(),
                            "LOGIN"
                    )
                    .commit();
        }
    }

    // --- ForgotPasswordFragment.forgotPasswordActionListener ---
    @Override
    public void logInClicked() {
        showLogin();
    }

    // --- LoginFragment.loginActionListener & SignupFragment.SignupActionListener ---
    @Override
    public void onGoogleClicked() {
        startGoogleSignIn();
    }

    @VisibleForTesting
    public void setGoogleAuthTestHooks(
            @Nullable GoogleCredentialClient credentialClient,
            @Nullable FirebaseGoogleAuthenticator authenticator,
            @Nullable MainNavigator navigator
    ) {
        if (credentialClient != null) {
            this.googleCredentialClient = credentialClient;
        }
        if (authenticator != null) {
            this.firebaseGoogleAuthenticator = authenticator;
        }
        if (navigator != null) {
            this.mainNavigator = navigator;
        }
    }

    @VisibleForTesting
    public boolean isGoogleSignInInProgress() {
        return isGoogleSignInInProgress;
    }

    private void startGoogleSignIn() {
        if (isFinishing() || isDestroyed() || isGoogleSignInInProgress || hasNavigatedToMain) {
            return;
        }

        String serverClientId = getString(R.string.default_web_client_id);
        if (TextUtils.isEmpty(serverClientId)) {
            showGoogleAuthMessage("Google Sign-In is not configured properly.");
            return;
        }

        isGoogleSignInInProgress = true;
        setGoogleAuthLoading(true, "Signing in with Google...");
        // Show all Google accounts on the device when the user explicitly taps Continue with Google.
        launchGoogleCredentialRequest(false, serverClientId);
    }

    private void launchGoogleCredentialRequest(
            boolean filterByAuthorizedAccounts,
            @NonNull String serverClientId
    ) {
        GetGoogleIdOption googleIdOption = new GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(filterByAuthorizedAccounts)
                .setServerClientId(serverClientId)
                .setAutoSelectEnabled(false)
                .build();

        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build();

        executeGoogleCredentialRequest(request, filterByAuthorizedAccounts, false, serverClientId);
    }

    private void launchSignInWithGoogleRequest(@NonNull String serverClientId) {
        GetSignInWithGoogleOption signInWithGoogleOption =
                new GetSignInWithGoogleOption.Builder(serverClientId)
                        .build();

        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(signInWithGoogleOption)
                .build();

        executeGoogleCredentialRequest(request, false, true, serverClientId);
    }

    private void executeGoogleCredentialRequest(
            @NonNull GetCredentialRequest request,
            boolean filterByAuthorizedAccounts,
            boolean usedSignInWithGoogleOption,
            @NonNull String serverClientId
    ) {
        if (isFinishing() || isDestroyed()) {
            resetGoogleSignInState();
            return;
        }

        if (googleSignInCancellationSignal != null && !googleSignInCancellationSignal.isCanceled()) {
            googleSignInCancellationSignal.cancel();
        }
        googleSignInCancellationSignal = new CancellationSignal();

        googleCredentialClient.getCredential(
                request,
                googleSignInCancellationSignal,
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        handleGoogleCredentialResponse(result);
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException e) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        handleGoogleCredentialError(
                                e,
                                filterByAuthorizedAccounts,
                                usedSignInWithGoogleOption,
                                serverClientId);
                    }
                }
        );
    }

    private void handleGoogleCredentialResponse(@Nullable GetCredentialResponse response) {
        if (response == null) {
            resetGoogleSignInState();
            showGoogleAuthMessage("Unable to sign in with Google. Please try again.");
            return;
        }

        Credential credential = response.getCredential();
        if (credential instanceof CustomCredential
                && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
            try {
                GoogleIdTokenCredential googleIdTokenCredential =
                        GoogleIdTokenCredential.createFrom(credential.getData());
                String idToken = googleIdTokenCredential.getIdToken();
                if (TextUtils.isEmpty(idToken)) {
                    resetGoogleSignInState();
                    showGoogleAuthMessage("Unable to verify Google account. Please try again.");
                    return;
                }
                authenticateWithFirebaseGoogleToken(idToken);
            } catch (RuntimeException e) {
                resetGoogleSignInState();
                showGoogleAuthMessage("Unable to read Google account details. Please try again.");
            }
        } else {
            resetGoogleSignInState();
            showGoogleAuthMessage("Unsupported sign-in credential returned. Please try again.");
        }
    }

    private void handleGoogleCredentialError(
            @NonNull GetCredentialException exception,
            boolean wasFilteredByAuthorizedAccounts,
            boolean usedSignInWithGoogleOption,
            @NonNull String serverClientId
    ) {
        if (exception instanceof GetCredentialCancellationException) {
            // User explicitly cancelled the Google account picker; reset without false failure.
            resetGoogleSignInState();
            return;
        }

        if (exception instanceof NoCredentialException) {
            if (wasFilteredByAuthorizedAccounts) {
                launchGoogleCredentialRequest(false, serverClientId);
                return;
            }
            if (!usedSignInWithGoogleOption) {
                // Fallback to the explicit Sign-In with Google picker so all device Google accounts
                // are shown even when One Tap / GetGoogleIdOption is in cooldown or filtered.
                launchSignInWithGoogleRequest(serverClientId);
                return;
            }
            resetGoogleSignInState();
            showGoogleAuthMessage("No Google account found on this device. Add one or sign in with email.");
            return;
        }

        if (exception instanceof GetCredentialProviderConfigurationException
                || exception instanceof GetCredentialUnsupportedException) {
            resetGoogleSignInState();
            showGoogleAuthMessage("Google Sign-In is unavailable on this device. Check Google Play services.");
            return;
        }

        resetGoogleSignInState();
        showGoogleAuthMessage("Unable to sign in with Google right now. Please try again.");
    }

    private void authenticateWithFirebaseGoogleToken(@NonNull String idToken) {
        firebaseGoogleAuthenticator.signInWithGoogleIdToken(idToken, new FirebaseGoogleAuthCallback() {
            @Override
            public void onComplete(boolean hasAuthenticatedUser, @Nullable Exception exception) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (exception == null && hasAuthenticatedUser) {
                    resetGoogleSignInState();
                    if (!hasNavigatedToMain) {
                        hasNavigatedToMain = true;
                        mainNavigator.navigateToMain();
                    }
                    return;
                }
                resetGoogleSignInState();
                if (exception instanceof FirebaseAuthUserCollisionException) {
                    showGoogleAuthMessage(
                            "An account already exists with a different sign-in method. Please sign in with email and password."
                    );
                } else if (exception instanceof FirebaseAuthInvalidCredentialsException) {
                    showGoogleAuthMessage("Google authentication could not be verified. Please try again.");
                } else if (exception == null) {
                    showGoogleAuthMessage("Unable to complete Google sign-in. Please try again.");
                } else {
                    showGoogleAuthMessage("Google sign-in failed. Please try again.");
                }
            }
        });
    }

    private void resetGoogleSignInState() {
        isGoogleSignInInProgress = false;
        setGoogleAuthLoading(false, null);
    }

    private void setGoogleAuthLoading(boolean loading, @Nullable String message) {
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.Fragment_container);
        if (current instanceof LoginFragment) {
            ((LoginFragment) current).setGoogleAuthLoading(loading, message);
        } else if (current instanceof SignupFragment) {
            ((SignupFragment) current).setGoogleAuthLoading(loading, message);
        }
    }

    private void showGoogleAuthMessage(@NonNull String message) {
        if (!isFinishing() && !isDestroyed()) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onSignUpClicked() {
        showSignup();
    }

    @Override
    public void onForgotPasswordClicked() {
        FragmentManager fm = getSupportFragmentManager();

        Fragment current = fm.findFragmentById(R.id.Fragment_container);

        if (current instanceof ForgotPasswordFragment) {
            return;
        }

        fm.beginTransaction()
                .replace(
                        R.id.Fragment_container,
                        new ForgotPasswordFragment(),
                        "FORGOT_PASSWORD"
                )
                .addToBackStack("FORGOT_PASSWORD")
                .commit();
    }

    // --- SignupFragment.SignupActionListener ---
    @Override
    public void onLoginClicked() {
        showLogin();
    }

    private void showSignup() {

        FragmentManager fm = getSupportFragmentManager();

        Fragment current = fm.findFragmentById(R.id.Fragment_container);

        // If Signup is already the current fragment, do nothing
        if (current instanceof SignupFragment) {
            return;
        }

        // Remove any previous Signup entry from the back stack
        for (int i = fm.getBackStackEntryCount() - 1; i >= 0; i--) {

            String name = fm.getBackStackEntryAt(i).getName();

            if ("SIGNUP".equals(name)) {
                fm.popBackStack(
                        name,
                        FragmentManager.POP_BACK_STACK_INCLUSIVE
                );
                break;
            }
        }

        SignupFragment signupFragment = new SignupFragment();

        fm.beginTransaction()
                .replace(
                        R.id.Fragment_container,
                        signupFragment

                )
                .addToBackStack("SIGNUP")
                .commit();
    }

    private void showLogin() {

        FragmentManager fm = getSupportFragmentManager();

        Fragment current = fm.findFragmentById(R.id.Fragment_container);

        if (current instanceof LoginFragment) {
            return;
        }

        if (fm.getBackStackEntryCount() > 0) {
            fm.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }

        current = fm.findFragmentById(R.id.Fragment_container);

        if (!(current instanceof LoginFragment)) {
            fm.beginTransaction()
                    .replace(
                            R.id.Fragment_container,
                            new LoginFragment(),
                            "LOGIN"
                    )
                    .commit();
        }
    }

    @Override
    protected void onDestroy() {
        if (googleSignInCancellationSignal != null && !googleSignInCancellationSignal.isCanceled()) {
            googleSignInCancellationSignal.cancel();
        }
        googleSignInCancellationSignal = null;
        isGoogleSignInInProgress = false;
        super.onDestroy();

        binding = null;
    }
}