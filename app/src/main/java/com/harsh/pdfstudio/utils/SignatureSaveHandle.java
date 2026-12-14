package com.harsh.pdfstudio.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * Coordinates the asynchronous save lifecycle of a single signature PNG request:
 * {@code ACTIVE -> CANCELLED | PUBLISHED -> HANDED_OFF}, with terminal {@code CLEANED}
 * on cancelled/rejected saves. Once {@code HANDED_OFF} succeeds, ownership transfers
 * to the staged Add Image workflow / {@link SignatureTempFileTracker} and this handle
 * will no longer delete the file.
 */
public final class SignatureSaveHandle {

    public enum State {
        ACTIVE,
        CANCELLED,
        PUBLISHED,
        HANDED_OFF,
        CLEANED
    }

    private State state = State.ACTIVE;
    @Nullable
    private File publishedFile;

    public synchronized State getState() {
        return state;
    }

    public synchronized boolean isCancelled() {
        return state == State.CANCELLED || state == State.CLEANED;
    }

    /**
     * Atomically marks {@code finalFile} as published if this request is still {@code ACTIVE}.
     * If the request was already cancelled/cleaned, returns {@code false} and the caller must
     * not expose the file (this method deletes {@code finalFile} outside the lock).
     */
    public boolean tryMarkPublished(@NonNull File finalFile) {
        boolean shouldDelete = false;
        synchronized (this) {
            if (state == State.ACTIVE) {
                this.publishedFile = finalFile;
                this.state = State.PUBLISHED;
                return true;
            }
            if (state == State.CANCELLED) {
                this.state = State.CLEANED;
            }
            shouldDelete = true;
        }
        if (shouldDelete) {
            deleteQuietly(finalFile);
        }
        return false;
    }

    /**
     * Atomically claims the published file for UI handoff ({@code PUBLISHED -> HANDED_OFF}).
     * Returns {@code null} if the request was cancelled, cleaned, or not yet published.
     */
    @Nullable
    public synchronized File tryClaimForUiHandoff() {
        if (state == State.PUBLISHED && publishedFile != null) {
            File claimed = publishedFile;
            publishedFile = null;
            state = State.HANDED_OFF;
            return claimed;
        }
        return null;
    }

    /**
     * Cancels this request idempotently. Deletes any published file that has not yet been
     * handed off, but never deletes a file after {@code HANDED_OFF}.
     */
    public boolean cancel() {
        File toDelete = null;
        boolean changed = false;
        synchronized (this) {
            if (state == State.ACTIVE) {
                state = State.CANCELLED;
                changed = true;
            } else if (state == State.PUBLISHED) {
                toDelete = publishedFile;
                publishedFile = null;
                state = State.CLEANED;
                changed = true;
            }
        }
        if (toDelete != null) {
            deleteQuietly(toDelete);
        }
        return changed;
    }

    /**
     * Fallback cleanup if UI handoff succeeded on this handle but downstream tracker registration
     * failed before Add Image could take ownership.
     */
    public static void releaseRejectedHandoff(@Nullable File file) {
        deleteQuietly(file);
    }

    private static void deleteQuietly(@Nullable File file) {
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
