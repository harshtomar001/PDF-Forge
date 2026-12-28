package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.view.ContextThemeWrapper;
import android.view.View;

import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.adapter.HistoryAdapter;
import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;
import com.harsh.pdfstudio.ui.History;
import com.harsh.pdfstudio.utils.File_Picker;
import com.harsh.pdfstudio.utils.Image_picker;
import com.harsh.pdfstudio.utils.PDF_Picker;
import com.harsh.pdfstudio.utils.SafUriPermissionHelper;
import com.harsh.pdfstudio.utils.SaveFile;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class SafUriPermissionInstrumentedTest {

    private Context context;
    private File testDir;

    private PdfForgeDatabase testDatabase;

    private Uri createdMediaStoreUri;

    @Before
    public void setUp() throws Exception {

        context = InstrumentationRegistry.getInstrumentation().getTargetContext();

        testDatabase = PdfForgeDatabase.createInMemoryForTest(context);

        HistoryRepository.initializeForTests(context, testDatabase);

        testDir = new File(
                com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context),
                "batch2f_saf_test_" + System.currentTimeMillis()
        );

        assertTrue(testDir.mkdirs());
    }

    @After
    public void tearDown() {

        if (createdMediaStoreUri != null) {

            try {

                context.getContentResolver().delete(
                        createdMediaStoreUri,
                        null,
                        null
                );

            } catch (Exception ignored) {
            }
        }

        HistoryRepository.resetForTests();

        HistoryAdapter.clearCache();

        deleteRecursive(testDir);
    }

    @Test
    public void pickerIntents_includeReadAndPersistableFlags() {

        Intent[] intents = new Intent[]{
                PDF_Picker.pick_pdf(),
                Image_picker.openImageFiles(),
                File_Picker.file_picker(),
                File_Picker.doc_picker(),
                File_Picker.ppt_picker()
        };

        for (Intent intent : intents) {

            assertNotNull(intent);

            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.getAction());

            int flags = intent.getFlags();

            assertTrue(
                    (flags & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
            );

            assertTrue(
                    (flags & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0
            );
        }
    }

    @Test
    public void safHelper_handlesNullIntentClipDataAndNonPersistableUrisSafely()
            throws Exception {

        assertEquals(
                0,
                SafUriPermissionHelper.persistReadPermission(
                        context,
                        (Intent) null
                )
        );

        assertFalse(
                SafUriPermissionHelper.hasPersistedReadPermission(
                        context,
                        null
                )
        );

        assertFalse(
                SafUriPermissionHelper.isUriReadable(context, null)
        );

        File samplePdf = new File(testDir, "temp_sample.pdf");

        createSamplePdf(samplePdf);

        Uri fpUri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".provider",
                samplePdf
        );

        Uri fileUri = Uri.fromFile(samplePdf);

        assertTrue(
                SafUriPermissionHelper.isUriReadable(context, fpUri)
        );

        assertTrue(
                SafUriPermissionHelper.isUriReadable(context, fileUri)
        );

        assertFalse(
                SafUriPermissionHelper.persistReadPermission(
                        context,
                        fpUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
        );

        Intent result = new Intent();

        result.setData(fpUri);

        result.setClipData(
                ClipData.newRawUri("file", fileUri)
        );

        result.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        );

        assertEquals(
                0,
                SafUriPermissionHelper.persistReadPermission(
                        context,
                        result
                )
        );

        assertFalse(
                SafUriPermissionHelper.hasPersistedReadPermission(
                        context,
                        fpUri
                )
        );

        assertTrue(samplePdf.delete());

        assertFalse(
                SafUriPermissionHelper.isUriReadable(context, fpUri)
        );

        assertFalse(
                SafUriPermissionHelper.isUriReadable(context, fileUri)
        );
    }

    @Test
    public void saveFile_storesPersistedMediaStoreUri_survivesTempInputDeletionAndHistoryReload()
            throws Exception {

        File tempInput = new File(
                testDir,
                "ephemeral_input.pdf"
        );

        createSamplePdf(tempInput);

        Uri tempFpUri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".provider",
                tempInput
        );

        String savedName =
                "batch2f_saved_" + System.currentTimeMillis() + ".pdf";

        SaveFile.savePDF(
                context,
                tempFpUri,
                savedName,
                1,
                "1 KB",
                false
        );

        assertTrue(tempInput.delete());

        assertFalse(
                SafUriPermissionHelper.isUriReadable(context, tempFpUri)
        );

        /*
         * SaveFile inserts into Room asynchronously.
         * getRecentFiles() is queued after that insertion on the
         * repository's single-thread executor, so its callback
         * observes the completed save operation.
         */
        ArrayList<RecentFileItem> recent = awaitRecentFiles();

        assertNotNull(recent);

        assertFalse(recent.isEmpty());

        RecentFileItem savedItem = null;

        for (RecentFileItem item : recent) {

            if (savedName.equals(item.getPdfName())) {

                savedItem = item;

                break;
            }
        }

        assertNotNull(
                "Saved PDF should exist in Room history",
                savedItem
        );

        assertEquals(savedName, savedItem.getPdfName());

        assertNotEquals(
                tempFpUri.toString(),
                savedItem.getPdfUri()
        );

        createdMediaStoreUri = Uri.parse(savedItem.getPdfUri());

        assertTrue(
                SafUriPermissionHelper.isUriReadable(
                        context,
                        createdMediaStoreUri
                )
        );

        try (ActivityScenario<History> scenario =
                     ActivityScenario.launch(History.class)) {

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.recreate();

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {

                RecyclerView rv = activity.findViewById(
                        R.id.recycler_view_recent_files
                );

                assertNotNull(rv);

                assertTrue(
                        rv.getAdapter().getItemCount() >= 1
                );
            });
        }
    }

    @Test
    public void historyAdapter_inaccessibleEntry_doesNotCrashOnClick() {

        Uri missingUri = Uri.fromFile(
                new File(testDir, "does_not_exist.pdf")
        );

        RecentFileItem missingItem = new RecentFileItem(
                "missing.pdf",
                "1 KB",
                "2026-12-08",
                1,
                missingUri.toString()
        );

        ArrayList<RecentFileItem> list = new ArrayList<>();

        list.add(missingItem);

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {

            Context themed = new ContextThemeWrapper(
                    context,
                    com.google.android.material.R.style.Theme_MaterialComponents_DayNight_NoActionBar
            );

            RecyclerView rv = new RecyclerView(themed);

            rv.setLayoutManager(new LinearLayoutManager(themed));

            HistoryAdapter adapter = new HistoryAdapter(list, themed);

            rv.setAdapter(adapter);

            rv.measure(
                    View.MeasureSpec.makeMeasureSpec(
                            1080,
                            View.MeasureSpec.EXACTLY
                    ),
                    View.MeasureSpec.makeMeasureSpec(
                            1920,
                            View.MeasureSpec.EXACTLY
                    )
            );

            rv.layout(0, 0, 1080, 1920);

            RecyclerView.ViewHolder vh =
                    rv.findViewHolderForAdapterPosition(0);

            assertNotNull(vh);

            View viewBtn = vh.itemView.findViewById(R.id.viewPDF);

            assertNotNull(viewBtn);

            viewBtn.performClick();

            adapter.shutdown();
        });
    }

    private ArrayList<RecentFileItem> awaitRecentFiles()
            throws InterruptedException {

        CountDownLatch latch = new CountDownLatch(1);

        AtomicReference<ArrayList<RecentFileItem>> result =
                new AtomicReference<>();

        AtomicReference<Exception> error =
                new AtomicReference<>();

        HistoryRepository.getInstance(context).getRecentFiles(
                new HistoryRepository.ResultCallback<ArrayList<RecentFileItem>>() {

                    @Override
                    public void onSuccess(ArrayList<RecentFileItem> items) {

                        result.set(items);

                        latch.countDown();
                    }

                    @Override
                    public void onError(Exception exception) {

                        error.set(exception);

                        latch.countDown();
                    }
                }
        );

        assertTrue(
                "Timed out waiting for Room history",
                latch.await(15, TimeUnit.SECONDS)
        );

        if (error.get() != null) {

            throw new AssertionError(
                    "Failed to read Room history",
                    error.get()
            );
        }

        return result.get();
    }

    private void createSamplePdf(File file) throws IOException {

        PdfDocument doc = new PdfDocument();

        PdfDocument.PageInfo info =
                new PdfDocument.PageInfo.Builder(200, 300, 1).create();

        PdfDocument.Page page = doc.startPage(info);

        page.getCanvas().drawColor(Color.WHITE);

        doc.finishPage(page);

        try (FileOutputStream fos = new FileOutputStream(file)) {

            doc.writeTo(fos);

        } finally {

            doc.close();

        }
    }

    private void deleteRecursive(File file) {

        if (file == null || !file.exists()) {
            return;
        }

        File[] children = file.listFiles();

        if (children != null) {

            for (File child : children) {
                deleteRecursive(child);
            }
        }

        file.delete();
    }
}