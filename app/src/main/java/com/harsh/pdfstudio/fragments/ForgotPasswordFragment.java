package com.harsh.pdfstudio.fragments;

import android.content.Context;
import android.os.Bundle;
import android.util.Patterns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.harsh.pdfstudio.databinding.FragmentForgotPasswordBinding;

public class ForgotPasswordFragment extends Fragment {

    public interface forgotPasswordActionListener {
        void logInClicked();
    }

    private forgotPasswordActionListener listener;
    private FragmentForgotPasswordBinding binding;
    private FirebaseAuth auth;

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof forgotPasswordActionListener) {
            listener = (forgotPasswordActionListener) context;
        }
    }

    @Override
    public void onDetach() {
        super.onDetach();
        listener = null;
    }

    public void setForgotPasswordActionListener(forgotPasswordActionListener listener) {
        this.listener = listener;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentForgotPasswordBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        auth = FirebaseAuth.getInstance();

        final int baseHeaderTop = binding.headerContainer.getPaddingTop();
        final int baseScrollBottom = binding.getRoot().getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.headerContainer.setPadding(
                    binding.headerContainer.getPaddingLeft(),
                    baseHeaderTop + bars.top,
                    binding.headerContainer.getPaddingRight(),
                    binding.headerContainer.getPaddingBottom()
            );
            binding.getRoot().setPadding(
                    binding.getRoot().getPaddingLeft(),
                    binding.getRoot().getPaddingTop(),
                    binding.getRoot().getPaddingRight(),
                    baseScrollBottom + bars.bottom
            );
            return insets;
        });
        ViewCompat.requestApplyInsets(view);

        // Back button navigation
        binding.btnBack.setOnClickListener(this::navigateBack);

        // Send Reset Link button click listener
        binding.btnSendReset.setOnClickListener(v -> sendPasswordResetEmail());

        // Log In text click listener
        binding.tvLogin.setOnClickListener(v -> navigateToLogin());
    }

    private void sendPasswordResetEmail() {
        String email = binding.etEmail.getText() != null
                ? binding.etEmail.getText().toString().trim()
                : "";

        // ---------- VALIDATION ----------
        if (email.isEmpty()) {
            binding.tilEmail.setError("Enter your email");
            return;
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.tilEmail.setError("Enter a valid email address");
            return;
        }

        binding.tilEmail.setError(null);

        binding.btnSendReset.setEnabled(false);

        // ---------- FIREBASE PASSWORD RESET ----------
        auth.sendPasswordResetEmail(email)
                .addOnCompleteListener(task -> {
                    if (!isAdded() || binding == null) return;
                    binding.btnSendReset.setEnabled(true);
                    if (task.isSuccessful()) {
                        Toast.makeText(
                                requireContext(),
                                "Password reset link sent to " + email,
                                Toast.LENGTH_LONG
                        ).show();

                        navigateToLogin();
                    } else {
                        Exception exception = task.getException();
                        if (exception != null) {
                            showResetError(exception);
                        }
                    }
                });
    }

    private void showResetError(Exception exception) {
        String message = "Failed to send reset email";

        if (exception instanceof FirebaseAuthInvalidUserException) {
            message = "No account found with this email";
        } else if (exception instanceof FirebaseAuthInvalidCredentialsException) {
            message = "Invalid email format";
        } else if (exception.getMessage() != null) {
            message = exception.getMessage();
        }

        Toast.makeText(
                requireContext(),
                message,
                Toast.LENGTH_LONG
        ).show();
    }

    private void navigateBack(View view) {
        if (getParentFragmentManager().getBackStackEntryCount() > 0) {
            getParentFragmentManager().popBackStack();
        } else {
            requireActivity().getOnBackPressedDispatcher().onBackPressed();
        }
    }

    private void navigateToLogin() {

        if (listener != null) {

            listener.logInClicked();

        }
        else if (getActivity() instanceof forgotPasswordActionListener) {

            ((forgotPasswordActionListener) getActivity()).logInClicked();

        } else {

            navigateBack(requireView());

        }
    }

    @Override
    public void onDestroyView() {

        super.onDestroyView();
        binding = null;

    }
}
