package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.adapter.HomePdfLibraryAdapter;
import com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository;
import com.harsh.pdfstudio.model.DevicePdfItem;
import com.harsh.pdfstudio.storage.PickedPdfStore;
import com.harsh.pdfstudio.storage.SafFolderStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class HomeDevicePdfLibraryInstrumentedTest {

    private Context context;
    private File testDir;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        DevicePdfLibraryRepository.invalidateCache();
        testDir = new File(context.getFilesDir(), "generated_pdfs/LibraryTest");
        if (!testDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            testDir.mkdirs();
        }
    }

    @After
    public void tearDown() {
        if (testDir != null && testDir.exists()) {
            File[] files = testDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
            //noinspection ResultOfMethodCallIgnored
            testDir.delete();
        }
    }

    @Test
    public void loadLibrary_enumeratesAppGeneratedPdfsAndDeduplicates() throws Exception {
        File pdf1 = new File(testDir, "library_sample_1.pdf");
        try (FileOutputStream fos = new FileOutputStream(pdf1)) {
            fos.write("%PDF-1.4\n%test\n".getBytes());
        }

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<DevicePdfLibraryRepository.LibrarySnapshot> ref = new AtomicReference<>();
        DevicePdfLibraryRepository.loadLibrary(context, snapshot -> {
            ref.set(snapshot);
            latch.countDown();
        });
        assertTrue(latch.await(10, TimeUnit.SECONDS));

        DevicePdfLibraryRepository.LibrarySnapshot snapshot = ref.get();
        int matchCount = 0;
        DevicePdfItem found = null;
        for (DevicePdfItem item : snapshot.items) {
            if ("library_sample_1.pdf".equals(item.getName())) {
                matchCount++;
                found = item;
            }
        }
        assertEquals(1, matchCount);
        assertTrue(found != null && found.isCanRename() && found.isCanDelete());
    }

    @Test
    public void renameAndDeleteDocument_updateAppGeneratedPdf() throws Exception {
        File pdf = new File(testDir, "rename_target.pdf");
        try (FileOutputStream fos = new FileOutputStream(pdf)) {
            fos.write("%PDF-1.4\n%rename\n".getBytes());
        }

        CountDownLatch loadLatch = new CountDownLatch(1);
        AtomicReference<DevicePdfItem> targetRef = new AtomicReference<>();
        DevicePdfLibraryRepository.loadLibrary(context, snapshot -> {
            for (DevicePdfItem item : snapshot.items) {
                if ("rename_target.pdf".equals(item.getName())) {
                    targetRef.set(item);
                    break;
                }
            }
            loadLatch.countDown();
        });
        assertTrue(loadLatch.await(10, TimeUnit.SECONDS));
        DevicePdfItem target = targetRef.get();
        assertTrue(target != null);

        CountDownLatch renameLatch = new CountDownLatch(1);
        AtomicBoolean renamedOk = new AtomicBoolean(false);
        DevicePdfLibraryRepository.renameDocument(context, target, "renamed_doc.pdf", (ok, msg) -> {
            renamedOk.set(ok);
            renameLatch.countDown();
        });
        assertTrue(renameLatch.await(10, TimeUnit.SECONDS));
        assertTrue(renamedOk.get());
        assertFalse(pdf.exists());
        File renamedFile = new File(testDir, "renamed_doc.pdf");
        assertTrue(renamedFile.exists());

        CountDownLatch reloadLatch = new CountDownLatch(1);
        AtomicReference<DevicePdfItem> renamedRef = new AtomicReference<>();
        DevicePdfLibraryRepository.loadLibrary(context, snapshot -> {
            for (DevicePdfItem item : snapshot.items) {
                if ("renamed_doc.pdf".equals(item.getName())) {
                    renamedRef.set(item);
                    break;
                }
            }
            reloadLatch.countDown();
        });
        assertTrue(reloadLatch.await(10, TimeUnit.SECONDS));

        CountDownLatch deleteLatch = new CountDownLatch(1);
        AtomicBoolean deletedOk = new AtomicBoolean(false);
        DevicePdfLibraryRepository.deleteDocument(context, renamedRef.get(), (ok, msg) -> {
            deletedOk.set(ok);
            deleteLatch.countDown();
        });
        assertTrue(deleteLatch.await(10, TimeUnit.SECONDS));
        assertTrue(deletedOk.get());
        assertFalse(renamedFile.exists());
    }

    @Test
    public void safFolderStore_reportsEmptyWhenNoFoldersSaved() {
        for (Uri uri : SafFolderStore.getSavedFolders(context)) {
            SafFolderStore.removeFolder(context, uri);
        }
        assertTrue(SafFolderStore.getSavedFolders(context).isEmpty());
        assertTrue(SafFolderStore.getFolderStatuses(context).isEmpty());
    }

    @Test
    public void adapter_submitsItemsSafely() {
        HomePdfLibraryAdapter adapter = new HomePdfLibraryAdapter(new HomePdfLibraryAdapter.ItemActionListener() {
            @Override public void onOpen(@NonNull DevicePdfItem item) {}
            @Override public void onShare(@NonNull DevicePdfItem item) {}
            @Override public void onRename(@NonNull DevicePdfItem item) {}
            @Override public void onDelete(@NonNull DevicePdfItem item) {}
        });
        DevicePdfItem item = new DevicePdfItem(
                Uri.parse("content://test/doc.pdf"),
                "doc.pdf",
                1024L,
                System.currentTimeMillis(),
                -1,
                "PDF Forge",
                DevicePdfItem.SourceType.APP_GENERATED,
                true,
                true,
                null
        );
        adapter.submitList(Collections.singletonList(item));
        assertEquals(1, adapter.getItemCount());
    }

    @Test
    public void pickedPdfStore_persistsRemovesWithoutDeletingOriginalAndDetectsInaccessible() throws Exception {
        for (Uri u : PickedPdfStore.getSavedPdfs(context)) {
            PickedPdfStore.removePdf(context, u);
        }

        File localPdf = new File(testDir, "picked_sample.pdf");
        try (FileOutputStream fos = new FileOutputStream(localPdf)) {
            fos.write("%PDF-1.4\n%picked\n".getBytes());
        }
        Uri missingUri = Uri.parse("content://com.harsh.pdfstudio.nonexistent/document/999");
        Uri fileUri = Uri.fromFile(localPdf);

        int added = PickedPdfStore.addPdfs(context, Arrays.asList(fileUri, missingUri));
        assertEquals(2, added);
        assertEquals(2, PickedPdfStore.getSavedPdfs(context).size());

        java.util.List<PickedPdfStore.PickedPdfStatus> statuses = PickedPdfStore.getPdfStatuses(context);
        assertEquals(2, statuses.size());
        boolean foundMissingInaccessible = false;
        for (PickedPdfStore.PickedPdfStatus st : statuses) {
            if (missingUri.equals(st.uri) && !st.accessible) {
                foundMissingInaccessible = true;
            }
        }
        assertTrue(foundMissingInaccessible);

        PickedPdfStore.removePdf(context, fileUri);
        PickedPdfStore.removePdf(context, missingUri);
        assertTrue(PickedPdfStore.getSavedPdfs(context).isEmpty());
        // Removing from PickedPdfStore must never delete the underlying file
        assertTrue(localPdf.exists());
    }

    @Test
    public void loadLibrary_combinesSourcesGracefullyWithForceRefresh() throws Exception {
        DevicePdfLibraryRepository.invalidateCache();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<DevicePdfLibraryRepository.LibrarySnapshot> ref = new AtomicReference<>();
        DevicePdfLibraryRepository.loadLibrary(context, true, snapshot -> {
            ref.set(snapshot);
            latch.countDown();
        });
        assertTrue(latch.await(15, TimeUnit.SECONDS));
        assertTrue(ref.get() != null);
        assertTrue(ref.get().items != null);
    }

    @Test
    public void deduplicateItems_mergesDuplicateAcrossMediaStoreAndSafWithoutMergingDifferentFolders() {
        DevicePdfItem mediaStoreCopy = new DevicePdfItem(
                Uri.parse("content://media/external/file/101"),
                "invoice.pdf",
                4096L,
                1700000000000L,
                -1,
                "Download",
                DevicePdfItem.SourceType.MEDIA_STORE,
                EnumSet.of(DevicePdfItem.SourceType.MEDIA_STORE),
                "Download",
                false,
                false,
                null
        );
        DevicePdfItem safCopy = new DevicePdfItem(
                Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADownload/document/primary%3ADownload%2Finvoice.pdf"),
                "invoice.pdf",
                4096L,
                1700000000000L,
                -1,
                "Download",
                DevicePdfItem.SourceType.SAF_TREE,
                EnumSet.of(DevicePdfItem.SourceType.SAF_TREE),
                "Download",
                true,
                true,
                Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADownload")
        );
        DevicePdfItem sameNameDifferentFolder = new DevicePdfItem(
                Uri.parse("content://media/external/file/202"),
                "invoice.pdf",
                4096L,
                1700000000000L,
                -1,
                "Documents",
                DevicePdfItem.SourceType.MEDIA_STORE,
                EnumSet.of(DevicePdfItem.SourceType.MEDIA_STORE),
                "Documents",
                false,
                false,
                null
        );
        DevicePdfItem pickedItem = new DevicePdfItem(
                Uri.parse("content://com.android.providers.downloads.documents/document/55"),
                "manual.pdf",
                8192L,
                1700000001000L,
                -1,
                "Added",
                DevicePdfItem.SourceType.PICKED_PDF,
                EnumSet.of(DevicePdfItem.SourceType.PICKED_PDF),
                null,
                false,
                false,
                null
        );

        java.util.List<DevicePdfItem> unified = DevicePdfLibraryRepository.deduplicateItems(
                Arrays.asList(mediaStoreCopy, safCopy, sameNameDifferentFolder, pickedItem)
        );

        assertEquals(3, unified.size());

        DevicePdfItem mergedInvoice = unified.get(0);
        assertEquals("invoice.pdf", mergedInvoice.getName());
        assertTrue(mergedInvoice.getAllSources().contains(DevicePdfItem.SourceType.MEDIA_STORE));
        assertTrue(mergedInvoice.getAllSources().contains(DevicePdfItem.SourceType.SAF_TREE));
        assertTrue(mergedInvoice.isCanRename());
        assertTrue(mergedInvoice.isCanDelete());
        assertEquals("Folder", mergedInvoice.getConciseSourceTag());

        DevicePdfItem secondInvoice = unified.get(1);
        assertEquals("Documents", secondInvoice.getRelativePath());
        assertEquals("Device", secondInvoice.getConciseSourceTag());
        assertFalse(secondInvoice.isCanDelete());

        DevicePdfItem addedManual = unified.get(2);
        assertEquals("Added", addedManual.getConciseSourceTag());
    }
}
