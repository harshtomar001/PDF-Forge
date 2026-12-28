package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.net.Uri;

import androidx.core.content.FileProvider;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Encrypts (Lock PDF) and decrypts (Unlock PDF) PDF documents locally via PdfBox-Android.
 */
public class PdfSecurityHelper {

    public interface StatusCallback {
        void onStageChanged(String stageText);
    }

    public static boolean isPdfEncrypted(Context context, Uri uri) {
        if (context == null || uri == null) {
            return false;
        }
        PDFBoxResourceLoader.init(context.getApplicationContext());
        File temp = null;
        try {
            temp = copyUriToCache(context, uri, "sec_chk_");
            try (PDDocument doc = PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly())) {
                return doc.isEncrypted();
            }
        } catch (InvalidPasswordException e) {
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (temp != null && temp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
            }
        }
    }

    public static Uri lockPdf(
            Context context,
            Uri uri,
            String userPassword,
            String ownerPassword,
            boolean allowPrinting,
            boolean allowCopying,
            StatusCallback callback
    ) throws IOException {
        if (context == null || uri == null) {
            throw new IOException("Invalid PDF input");
        }
        if (userPassword == null || userPassword.isEmpty()) {
            throw new IOException("Password cannot be empty");
        }

        PDFBoxResourceLoader.init(context.getApplicationContext());
        if (callback != null) {
            callback.onStageChanged("Reading PDF...");
        }

        File inputFile = copyUriToCache(context, uri, "lock_src_");
        File outputFile = new File(
                context.getCacheDir(),
                com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("locked_")
        );

        boolean success = false;
        try (PDDocument document = PDDocument.load(inputFile, MemoryUsageSetting.setupTempFileOnly())) {
            if (document.isEncrypted()) {
                throw new IOException("This PDF is already password-protected. Unlock it first.");
            }

            if (callback != null) {
                callback.onStageChanged("Applying 128-bit encryption...");
            }

            AccessPermission ap = new AccessPermission();
            ap.setCanPrint(allowPrinting);
            ap.setCanPrintDegraded(allowPrinting);
            ap.setCanExtractContent(allowCopying);
            ap.setCanExtractForAccessibility(true);
            ap.setCanModify(false);
            ap.setCanModifyAnnotations(false);
            ap.setCanFillInForm(true);

            String effectiveOwner = (ownerPassword != null && !ownerPassword.isEmpty())
                    ? ownerPassword
                    : userPassword;

            StandardProtectionPolicy policy = new StandardProtectionPolicy(
                    effectiveOwner,
                    userPassword,
                    ap
            );
            policy.setEncryptionKeyLength(128);
            document.protect(policy);

            if (callback != null) {
                callback.onStageChanged("Saving protected PDF...");
            }

            document.save(outputFile);
            success = true;
            return FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".provider",
                    outputFile
            );
        } catch (InvalidPasswordException e) {
            throw new IOException("This PDF is already password-protected. Unlock it first.", e);
        } finally {
            if (inputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                inputFile.delete();
            }
            if (!success && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
            }
        }
    }

    public static Uri unlockPdf(
            Context context,
            Uri uri,
            String password,
            StatusCallback callback
    ) throws IOException {
        if (context == null || uri == null) {
            throw new IOException("Invalid PDF input");
        }

        PDFBoxResourceLoader.init(context.getApplicationContext());
        if (callback != null) {
            callback.onStageChanged("Verifying password...");
        }

        File inputFile = copyUriToCache(context, uri, "unlock_src_");
        File outputFile = new File(
                context.getCacheDir(),
                com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("unlocked_")
        );

        boolean success = false;
        String safePassword = password != null ? password : "";
        try (PDDocument document = PDDocument.load(
                inputFile,
                safePassword,
                MemoryUsageSetting.setupTempFileOnly()
        )) {
            if (!document.isEncrypted()) {
                throw new IOException("This PDF is not password-protected.");
            }

            if (callback != null) {
                callback.onStageChanged("Removing encryption...");
            }

            document.setAllSecurityToBeRemoved(true);

            if (callback != null) {
                callback.onStageChanged("Saving unlocked PDF...");
            }

            document.save(outputFile);
            success = true;
            return FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".provider",
                    outputFile
            );
        } catch (InvalidPasswordException e) {
            throw new IOException("Incorrect password. Please try again.", e);
        } finally {
            if (inputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                inputFile.delete();
            }
            if (!success && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
            }
        }
    }

    private static File copyUriToCache(Context context, Uri uri, String prefix) throws IOException {
        File temp = new File(context.getCacheDir(), com.harsh.pdfstudio.utils.GenerateName.generateUniqueName(prefix));
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(temp)) {
            if (is == null) {
                throw new IOException("Unable to open selected PDF");
            }
            byte[] buf = new byte[64 * 1024];
            int len;
            while ((len = is.read(buf)) > 0) {
                fos.write(buf, 0, len);
            }
            fos.flush();
        }
        return temp;
    }
}
