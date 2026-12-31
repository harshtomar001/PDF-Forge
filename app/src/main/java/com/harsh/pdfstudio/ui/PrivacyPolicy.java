package com.harsh.pdfstudio.ui;

import android.os.Build;
import android.os.Bundle;
import android.text.Html;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.harsh.pdfstudio.R;

public class PrivacyPolicy extends FontBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.privacy_policy);

        com.google.android.material.appbar.MaterialToolbar toolbar = findViewById(R.id.toolbarPrivacyPolicy);
        if (toolbar != null) {
            toolbar.setNavigationOnClickListener(v -> finish());
        }
        com.harsh.pdfstudio.utils.WindowInsetsHelper.applyEdgeToEdge(
                findViewById(R.id.rootPrivacyPolicy),
                toolbar,
                findViewById(R.id.scrollPrivacyPolicy)
        );

        TextView privacyPolicy=findViewById(R.id.privacyPolicy_textView);

        String html = loadPrivacyPolicyHtml();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            privacyPolicy.setText(Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT));
        } else {
            privacyPolicy.setText(Html.fromHtml(html));
        }
        android.text.util.Linkify.addLinks(privacyPolicy, android.text.util.Linkify.EMAIL_ADDRESSES | android.text.util.Linkify.WEB_URLS);
        privacyPolicy.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
    }

    private String loadPrivacyPolicyHtml() {
        try (java.io.InputStream is = getAssets().open("privacy_policy.html");
             java.io.BufferedReader reader = new java.io.BufferedReader(
                     new java.io.InputStreamReader(is, java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        } catch (java.io.IOException e) {
            return getString(R.string.privacy_policy_html);
        }
    }
}