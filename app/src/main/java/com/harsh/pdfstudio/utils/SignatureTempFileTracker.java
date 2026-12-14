package com.harsh.pdfstudio.utils;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.harsh.pdfstudio.model.AddImageObject;
import com.harsh.pdfstudio.operations.AddImageOperation;
import com.harsh.pdfstudio.operations.PageOperation;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Thread-safe, Activity-session-scoped ownership tracker for published signature PNG files.
 * Coordinates staged Add Image ownership, committed {@link AddImageOperation} references
 * (including undo/redo stacks and Activity-scoped operation maps), and atomic per-file
 * export leases so no signature file is deleted while any consumer may still read it.
 */
public final class SignatureTempFileTracker {

    private static final class Entry {
        final File canonicalFile;
        boolean staged;
        int operationRefs;
        int exportLeases;
        int consumerLeases;
        boolean deleting;
        boolean deleted;

        Entry(File canonicalFile) {
            this.canonicalFile = canonicalFile;
        }
    }

    @VisibleForTesting
    public interface FileDeleter {
        boolean delete(@NonNull File file);
    }

    public static final class ExportLease {
        private final SignatureTempFileTracker tracker;
        private final List<String> leasedKeys;
        private final AtomicBoolean released = new AtomicBoolean(false);

        ExportLease(SignatureTempFileTracker tracker, List<String> leasedKeys) {
            this.tracker = tracker;
            this.leasedKeys = leasedKeys;
        }

        public void release() {
            if (!released.compareAndSet(false, true)) {
                return;
            }
            if (tracker != null && !leasedKeys.isEmpty()) {
                tracker.releaseExportLease(leasedKeys);
            }
        }
    }

    public static final class ConsumerLease {
        private final SignatureTempFileTracker tracker;
        private final List<String> leasedKeys;
        private final AtomicBoolean released = new AtomicBoolean(false);

        ConsumerLease(SignatureTempFileTracker tracker, List<String> leasedKeys) {
            this.tracker = tracker;
            this.leasedKeys = leasedKeys;
        }

        public void release() {
            if (!released.compareAndSet(false, true)) {
                return;
            }
            if (tracker != null && !leasedKeys.isEmpty()) {
                tracker.releaseConsumerLease(leasedKeys);
            }
        }
    }

    private final Object lock = new Object();
    @Nullable
    private final File canonicalSignaturesDir;
    private final FileDeleter fileDeleter;
    private final Map<String, Entry> entries = new HashMap<>();
    private boolean sessionEnded = false;

    public SignatureTempFileTracker(@NonNull File signaturesDir) {
        this(signaturesDir, file -> !file.exists() || file.delete());
    }

    @VisibleForTesting
    public SignatureTempFileTracker(@NonNull File signaturesDir, @NonNull FileDeleter fileDeleter) {
        File resolved;
        try {
            resolved = signaturesDir.getCanonicalFile();
        } catch (IOException e) {
            resolved = signaturesDir.getAbsoluteFile();
        }
        this.canonicalSignaturesDir = resolved;
        this.fileDeleter = fileDeleter;
    }

    public boolean registerStagedSignature(@Nullable File file) {
        String key = resolveManagedKey(file);
        if (key == null) {
            return false;
        }
        File canonical = new File(key);
        synchronized (lock) {
            if (sessionEnded) {
                return false;
            }
            Entry entry = entries.get(key);
            if (entry != null && (entry.deleting || entry.deleted)) {
                return false;
            }
            if (entry == null) {
                entry = new Entry(canonical);
                entries.put(key, entry);
            }
            entry.staged = true;
            return true;
        }
    }

    public void releaseStagedSignatures(@Nullable Collection<File> stagedFiles) {
        if (stagedFiles == null || stagedFiles.isEmpty()) {
            return;
        }
        List<File> toDelete = new ArrayList<>();
        synchronized (lock) {
            for (File f : stagedFiles) {
                String key = resolveManagedKey(f);
                if (key == null) continue;
                Entry entry = entries.get(key);
                if (entry == null) continue;
                entry.staged = false;
                collectIfEligibleLocked(entry, toDelete);
            }
        }
        deleteFilesOutsideLock(toDelete);
    }

    /**
     * Reconciles all committed/undo/redo/shared {@link AddImageOperation} references and deletes
     * any tracked signature files that are no longer staged, referenced, or export-leased.
     */
    @SafeVarargs
    public final void reconcileOperationReferences(@Nullable Collection<PageOperation>... opCollections) {
        Map<String, Integer> counts = new HashMap<>();
        if (opCollections != null) {
            for (Collection<PageOperation> col : opCollections) {
                countOperationsInto(col, counts);
            }
        }
        List<File> toDelete = new ArrayList<>();
        synchronized (lock) {
            for (Entry entry : entries.values()) {
                String key = entry.canonicalFile.getPath();
                Integer count = counts.get(key);
                entry.operationRefs = count != null ? count : 0;
                collectIfEligibleLocked(entry, toDelete);
            }
        }
        deleteFilesOutsideLock(toDelete);
    }

    /**
     * Atomically acquires per-file export leases for all managed signature files referenced by
     * {@code opsSnapshot}. Returns {@code null} (without leaving partial leases) if the session
     * has ended or any required signature file is already unavailable.
     */
    @Nullable
    public ExportLease acquireExportLease(@Nullable Map<Long, List<PageOperation>> opsSnapshot) {
        Set<String> requiredKeys = new HashSet<>();
        if (opsSnapshot != null) {
            for (List<PageOperation> list : opsSnapshot.values()) {
                collectKeysFromOperations(list, requiredKeys);
            }
        }
        if (requiredKeys.isEmpty()) {
            return new ExportLease(this, new ArrayList<>());
        }

        List<String> leased = acquireLeasesLocked(requiredKeys, true);
        return leased != null ? new ExportLease(this, leased) : null;
    }

    /**
     * Atomically acquires per-file consumer leases for an asynchronous image load targeting
     * {@code uri}. Returns a no-op lease for non-managed URIs, or {@code null} if a managed
     * signature file is unavailable or the session has ended.
     */
    @Nullable
    public ConsumerLease acquireConsumerLeaseForUri(@Nullable Uri uri) {
        String key = resolveManagedKey(uri);
        if (key == null) {
            return new ConsumerLease(this, new ArrayList<>());
        }
        Set<String> keys = new HashSet<>(1);
        keys.add(key);
        List<String> leased = acquireLeasesLocked(keys, false);
        return leased != null ? new ConsumerLease(this, leased) : null;
    }

    /**
     * Atomically acquires per-file consumer leases for all managed signature files referenced by
     * {@code ops}. Returns {@code null} if the session has ended or any required file is
     * already unavailable.
     */
    @Nullable
    public ConsumerLease acquireConsumerLeaseForOperations(@Nullable Collection<PageOperation> ops) {
        Set<String> requiredKeys = new HashSet<>();
        collectKeysFromOperations(ops, requiredKeys);
        if (requiredKeys.isEmpty()) {
            return new ConsumerLease(this, new ArrayList<>());
        }
        List<String> leased = acquireLeasesLocked(requiredKeys, false);
        return leased != null ? new ConsumerLease(this, leased) : null;
    }

    @Nullable
    private List<String> acquireLeasesLocked(Set<String> requiredKeys, boolean isExport) {
        List<String> leased = new ArrayList<>(requiredKeys.size());
        synchronized (lock) {
            if (sessionEnded) {
                return null;
            }
            for (String key : requiredKeys) {
                Entry entry = entries.get(key);
                if (entry != null) {
                    if (entry.deleting || entry.deleted || !entry.canonicalFile.exists()) {
                        return null;
                    }
                } else {
                    File f = new File(key);
                    if (!f.exists()) {
                        return null;
                    }
                    entry = new Entry(f);
                    entries.put(key, entry);
                }
            }
            for (String key : requiredKeys) {
                Entry entry = entries.get(key);
                if (entry != null) {
                    if (isExport) {
                        entry.exportLeases++;
                    } else {
                        entry.consumerLeases++;
                    }
                    leased.add(key);
                }
            }
        }
        return leased;
    }

    private void releaseExportLease(List<String> leasedKeys) {
        releaseLeases(leasedKeys, true);
    }

    private void releaseConsumerLease(List<String> leasedKeys) {
        releaseLeases(leasedKeys, false);
    }

    private void releaseLeases(List<String> leasedKeys, boolean isExport) {
        List<File> toDelete = new ArrayList<>();
        synchronized (lock) {
            for (String key : leasedKeys) {
                Entry entry = entries.get(key);
                if (entry == null) continue;
                if (isExport) {
                    if (entry.exportLeases > 0) {
                        entry.exportLeases--;
                    }
                } else {
                    if (entry.consumerLeases > 0) {
                        entry.consumerLeases--;
                    }
                }
                if (sessionEnded || (!entry.staged && entry.operationRefs == 0)) {
                    collectIfEligibleLocked(entry, toDelete);
                }
            }
        }
        deleteFilesOutsideLock(toDelete);
    }

    /**
     * Marks the editing session ended and deletes all unleased signature files. Any file still
     * protected by an active {@link ExportLease} is retained until its last lease is released.
     */
    public void onSessionCleared() {
        List<File> toDelete = new ArrayList<>();
        synchronized (lock) {
            sessionEnded = true;
            for (Entry entry : entries.values()) {
                entry.staged = false;
                entry.operationRefs = 0;
                collectIfEligibleLocked(entry, toDelete);
            }
        }
        deleteFilesOutsideLock(toDelete);
    }

    public boolean isTracked(@Nullable File file) {
        String key = resolveManagedKey(file);
        if (key == null) return false;
        synchronized (lock) {
            Entry e = entries.get(key);
            return e != null && !e.deleted;
        }
    }

    public int getExportLeaseCount(@Nullable File file) {
        String key = resolveManagedKey(file);
        if (key == null) return 0;
        synchronized (lock) {
            Entry e = entries.get(key);
            return e != null ? e.exportLeases : 0;
        }
    }

    @VisibleForTesting
    public int getConsumerLeaseCount(@Nullable File file) {
        String key = resolveManagedKey(file);
        if (key == null) return 0;
        synchronized (lock) {
            Entry e = entries.get(key);
            return e != null ? e.consumerLeases : 0;
        }
    }

    private void collectIfEligibleLocked(Entry entry, List<File> out) {
        if (!entry.staged && entry.operationRefs <= 0
                && entry.exportLeases <= 0 && entry.consumerLeases <= 0
                && !entry.deleting && !entry.deleted) {
            entry.deleting = true;
            out.add(entry.canonicalFile);
        }
    }

    private void deleteFilesOutsideLock(List<File> files) {
        if (files.isEmpty()) return;
        for (File f : files) {
            boolean deletedOk = fileDeleter.delete(f);
            synchronized (lock) {
                Entry entry = entries.get(f.getPath());
                if (entry != null) {
                    entry.deleting = false;
                    if (deletedOk) {
                        entry.deleted = true;
                    }
                }
            }
        }
    }

    private void countOperationsInto(@Nullable Collection<PageOperation> ops, Map<String, Integer> counts) {
        if (ops == null) return;
        for (PageOperation op : ops) {
            if (!(op instanceof AddImageOperation)) continue;
            List<AddImageObject> objs = ((AddImageOperation) op).getAddImageObjectList();
            if (objs == null) continue;
            for (AddImageObject obj : objs) {
                if (obj == null || obj.getImageUri() == null) continue;
                String key = resolveManagedKey(obj.getImageUri());
                if (key != null) {
                    Integer prev = counts.get(key);
                    counts.put(key, prev != null ? prev + 1 : 1);
                }
            }
        }
    }

    private void collectKeysFromOperations(@Nullable Collection<PageOperation> ops, Set<String> keys) {
        if (ops == null) return;
        for (PageOperation op : ops) {
            if (!(op instanceof AddImageOperation)) continue;
            List<AddImageObject> objs = ((AddImageOperation) op).getAddImageObjectList();
            if (objs == null) continue;
            for (AddImageObject obj : objs) {
                if (obj == null || obj.getImageUri() == null) continue;
                String key = resolveManagedKey(obj.getImageUri());
                if (key != null) {
                    keys.add(key);
                }
            }
        }
    }

    @Nullable
    private String resolveManagedKey(@Nullable Uri uri) {
        if (uri == null || !"file".equalsIgnoreCase(uri.getScheme())) {
            return null;
        }
        String path = uri.getPath();
        if (path == null || path.isEmpty()) {
            return null;
        }
        return resolveManagedKey(new File(path));
    }

    @Nullable
    private String resolveManagedKey(@Nullable File file) {
        if (file == null || canonicalSignaturesDir == null) {
            return null;
        }
        try {
            File canonical = file.getCanonicalFile();
            File parent = canonical.getParentFile();
            if (parent == null || !parent.equals(canonicalSignaturesDir)) {
                return null;
            }
            return canonical.getPath();
        } catch (IOException e) {
            return null;
        }
    }
}
