package com.harsh.pdfstudio.ui;

import android.os.Bundle;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.databinding.ParentPageBinding;
import com.harsh.pdfstudio.fragments.ForgotPasswordFragment;
import com.harsh.pdfstudio.fragments.LoginFragment;
import com.harsh.pdfstudio.fragments.SignupFragment;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class AuthActivity extends FontBaseActivity
        implements LoginFragment.loginActionListener, SignupFragment.SignupActionListener, ForgotPasswordFragment.forgotPasswordActionListener {

    private ParentPageBinding binding;
    private FirebaseAuth mAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ParentPageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);

        mAuth = FirebaseAuth.getInstance();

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

    // --- LoginFragment.loginActionListener ---
    @Override
    public void onGoogleClicked() {
        android.widget.Toast.makeText(this, "Google Sign-In is not configured yet", android.widget.Toast.LENGTH_SHORT).show();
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

    @Override
    public void onAppleClicked() {
        android.widget.Toast.makeText(this, "Apple Sign-In is not configured yet", android.widget.Toast.LENGTH_SHORT).show();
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
        super.onDestroy();

        binding = null;
    }
}