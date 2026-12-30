package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.adapter.HomePdfLibraryAdapter;
import com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository;
import com.harsh.pdfstudio.model.DevicePdfItem;
import com.harsh.pdfstudio.storage.LibraryHiddenStore;
import com.harsh.pdfstudio.ui.MainActivity;
import com.harsh.pdfstudio.utils.ShareFiles;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class HomeLibraryMultiSelectionInstrumentedTest {

    private Context context;
    private File pdfDir;
    private File pdfA;
    private File pdfB;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        LibraryHiddenStore.clearAll(context);
        pdfDir = new File(context.getFilesDir(), "pdfs");
        if (!pdfDir.exists()) {
            assertTrue(pdfDir.mkdirs());
        }
        pdfA = new File(pdfDir, "multi_select_a.pdf");
        pdfB = new File(pdfDir, "multi_select_b.pdf");
        try (FileOutputStream fos = new FileOutputStream(pdfA)) {
            fos.write("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));
        }
        try (FileOutputStream fos = new FileOutputStream(pdfB)) {
            fos.write("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));
        }
    }

    @After
    public void tearDown() {
        LibraryHiddenStore.clearAll(context);
        if (pdfA != null && pdfA.exists()) //noinspection ResultOfMethodCallIgnored
            pdfA.delete();
        if (pdfB != null && pdfB.exists()) //noinspection ResultOfMethodCallIgnored
            pdfB.delete();
    }

    @Test
    public void adapter_longPressSelects_tapToggles_lastDeselectExits_andNormalTapOpens() {
        Uri uriA = Uri.fromFile(pdfA);
        Uri uriB = Uri.fromFile(pdfB);
        DevicePdfItem itemA = new DevicePdfItem(uriA, pdfA.getName(), pdfA.length(), System.currentTimeMillis(),
                1, "App PDF", DevicePdfItem.SourceType.APP_GENERATED, true, true, null);
        DevicePdfItem itemB = new DevicePdfItem(uriB, pdfB.getName(), pdfB.length(), System.currentTimeMillis(),
                1, "App PDF", DevicePdfItem.SourceType.APP_GENERATED, true, true, null);

        AtomicReference<DevicePdfItem> openedRef = new AtomicReference<>();
        AtomicInteger selectionCountRef = new AtomicInteger(-1);

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Context themed = new ContextThemeWrapper(context, R.style.Theme_PDF_Formatter);
            RecyclerView rv = new RecyclerView(themed);
            rv.setLayoutManager(new LinearLayoutManager(themed));
            HomePdfLibraryAdapter adapter = new HomePdfLibraryAdapter(new HomePdfLibraryAdapter.ItemActionListener() {
                @Override public void onOpen(@NonNull DevicePdfItem item) { openedRef.set(item); }
                @Override public void onShare(@NonNull DevicePdfItem item) {}
                @Override public void onRename(@NonNull DevicePdfItem item) {}
                @Override public void onDelete(@NonNull DevicePdfItem item) {}
                @Override public void onSelectionChanged(int selectedCount, boolean selectionMode) {
                    selectionCountRef.set(selectedCount);
                }
            });
            rv.setAdapter(adapter);
            adapter.submitList(Arrays.asList(itemA, itemB));
            rv.measure(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rv.layout(0, 0, 1080, 1200);

            RecyclerView.ViewHolder vh0 = rv.findViewHolderForAdapterPosition(0);
            RecyclerView.ViewHolder vh1 = rv.findViewHolderForAdapterPosition(1);
            assertNotNull(vh0);
            assertNotNull(vh1);

            // 1. Normal tap opens itemA when not in selection mode
            vh0.itemView.performClick();
            assertEquals(itemA, openedRef.get());
            assertFalse(adapter.isSelectionMode());

            // 2. Long-press enters selection mode and selects itemA
            assertTrue(vh0.itemView.performLongClick());
            assertTrue(adapter.isSelectionMode());
            assertEquals(1, adapter.getSelectedCount());
            assertEquals(1, selectionCountRef.get());
            rv.measure(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rv.layout(0, 0, 1080, 1200);
            RecyclerView.ViewHolder selectedVh0 = rv.findViewHolderForAdapterPosition(0);
            assertNotNull(selectedVh0);
            CheckBox cb0 = selectedVh0.itemView.findViewById(R.id.cbLibrarySelect);
            assertEquals(View.VISIBLE, cb0.getVisibility());
            assertTrue(cb0.isChecked());

            // 3. Tapping itemB selects it too
            vh1.itemView.performClick();
            assertEquals(2, adapter.getSelectedCount());

            // 4. Reordering list preserves stable URI selection
            adapter.submitList(Arrays.asList(itemB, itemA));
            rv.measure(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rv.layout(0, 0, 1080, 1200);
            assertEquals(2, adapter.getSelectedCount());

            // 5. Deselecting both exits selection mode
            RecyclerView.ViewHolder reordered0 = rv.findViewHolderForAdapterPosition(0);
            RecyclerView.ViewHolder reordered1 = rv.findViewHolderForAdapterPosition(1);
            assertNotNull(reordered0);
            assertNotNull(reordered1);
            reordered0.itemView.performClick();
            assertEquals(1, adapter.getSelectedCount());
            assertTrue(adapter.isSelectionMode());
            reordered1.itemView.performClick();
            assertEquals(0, adapter.getSelectedCount());
            assertFalse(adapter.isSelectionMode());

            // 6. selectAll selects all items and areAllSelected becomes true
            adapter.selectAll();
            assertTrue(adapter.areAllSelected());
            assertEquals(2, adapter.getSelectedCount());
            adapter.clearSelection();
            assertFalse(adapter.areAllSelected());
            assertFalse(adapter.isSelectionMode());
        });
    }

    @Test
    public void repository_removeFromLibraryPreservesOriginalFile_whileDeleteSyncRemovesIt() {
        Uri uriA = Uri.fromFile(pdfA);
        DevicePdfItem itemA = new DevicePdfItem(uriA, pdfA.getName(), pdfA.length(), System.currentTimeMillis(),
                1, "App PDF", DevicePdfItem.SourceType.APP_GENERATED, true, true, null);

        DevicePdfLibraryRepository.removeFromLibrary(context, Collections.singletonList(itemA));
        assertTrue("Remove from library must keep original file", pdfA.exists());
        assertTrue(LibraryHiddenStore.isHidden(context, uriA));

        boolean deleted = DevicePdfLibraryRepository.deleteDocumentSync(context, itemA);
        assertTrue(deleted);
        assertFalse("Delete from device must remove original file", pdfA.exists());
    }

    @Test
    public void libraryHiddenStore_unhideForTree_restoresRemovedFolderPdfs() {
        Uri treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments");
        Uri childUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments/document/primary%3ADocuments%2Fsample.pdf");
        Uri otherTreeChild = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADownloads/document/primary%3ADownloads%2Fother.pdf");

        LibraryHiddenStore.hideUri(context, childUri);
        LibraryHiddenStore.hideUri(context, otherTreeChild);
        assertTrue(LibraryHiddenStore.isHidden(context, childUri));
        assertTrue(LibraryHiddenStore.isHidden(context, otherTreeChild));

        LibraryHiddenStore.unhideForTree(context, treeUri);
        assertFalse("Reselected folder PDF must be unhidden", LibraryHiddenStore.isHidden(context, childUri));
        assertTrue("Unrelated folder PDF must remain hidden", LibraryHiddenStore.isHidden(context, otherTreeChild));
    }

    @Test
    public void shareMultiples_attachesAllUrisWithReadPermission() {
        Uri uriA = Uri.fromFile(pdfA);
        Uri uriB = Uri.fromFile(pdfB);
        ArrayList<Uri> uris = new ArrayList<>(Arrays.asList(uriA, uriB));

        Intent share = ShareFiles.shareMultiplesPDFs();
        share.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        ShareFiles.attachClipData(share, uris);

        assertEquals(Intent.ACTION_SEND_MULTIPLE, share.getAction());
        assertEquals("application/pdf", share.getType());
        assertTrue((share.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        assertNotNull(share.getClipData());
        assertEquals(2, share.getClipData().getItemCount());
    }

    @Test
    public void homeFragment_historyButtonRemoved_refreshRemains_andPdfBadgeExists() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(500L);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                assertNull(
                        "History button (seeAllRecent) must be removed from Home Fragment",
                        activity.findViewById(
                                activity.getResources().getIdentifier("seeAllRecent", "id", activity.getPackageName())
                        )
                );
                View refresh = activity.findViewById(R.id.btnRefreshLibrary);
                assertNotNull(refresh);
                assertEquals(View.VISIBLE, refresh.getVisibility());
                assertNotNull(androidx.core.content.ContextCompat.getDrawable(activity, R.drawable.ic_pdf_file_badge));
            });
        }
    }
}
