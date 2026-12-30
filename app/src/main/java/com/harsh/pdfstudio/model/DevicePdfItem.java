package com.harsh.pdfstudio.model;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Represents a PDF document in the Home Screen Device PDF Library,
 * originating from MediaStore, user-selected SAF folders, individually picked PDFs,
 * or app-generated/saved storage.
 */
public class DevicePdfItem {

    public enum SourceType {
        MEDIA_STORE,
        SAF_TREE,
        PICKED_PDF,
        APP_GENERATED,
        HISTORY_SAVED
    }

    @NonNull
    private final Uri uri;
    @NonNull
    private final String name;
    private final long sizeBytes;
    private final long lastModifiedMs;
    private final int pageCount;
    @NonNull
    private final String sourceLabel;
    @NonNull
    private final SourceType sourceType;
    @NonNull
    private final EnumSet<SourceType> allSources;
    @Nullable
    private final String relativePath;
    private final boolean canRename;
    private final boolean canDelete;
    @Nullable
    private final Uri treeUri;

    public DevicePdfItem(
            @NonNull Uri uri,
            @NonNull String name,
            long sizeBytes,
            long lastModifiedMs,
            int pageCount,
            @NonNull String sourceLabel,
            @NonNull SourceType sourceType,
            boolean canRename,
            boolean canDelete,
            @Nullable Uri treeUri
    ) {
        this(uri, name, sizeBytes, lastModifiedMs, pageCount, sourceLabel, sourceType,
                EnumSet.of(sourceType), null, canRename, canDelete, treeUri);
    }

    public DevicePdfItem(
            @NonNull Uri uri,
            @NonNull String name,
            long sizeBytes,
            long lastModifiedMs,
            int pageCount,
            @NonNull String sourceLabel,
            @NonNull SourceType sourceType,
            @NonNull EnumSet<SourceType> allSources,
            @Nullable String relativePath,
            boolean canRename,
            boolean canDelete,
            @Nullable Uri treeUri
    ) {
        this.uri = uri;
        this.name = name;
        this.sizeBytes = Math.max(0L, sizeBytes);
        this.lastModifiedMs = Math.max(0L, lastModifiedMs);
        this.pageCount = pageCount;
        this.sourceLabel = sourceLabel;
        this.sourceType = sourceType;
        this.allSources = allSources.isEmpty() ? EnumSet.of(sourceType) : EnumSet.copyOf(allSources);
        this.relativePath = relativePath;
        this.canRename = canRename;
        this.canDelete = canDelete;
        this.treeUri = treeUri;
    }

    @NonNull
    public Uri getUri() {
        return uri;
    }

    @NonNull
    public String getName() {
        return name;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public long getLastModifiedMs() {
        return lastModifiedMs;
    }

    public int getPageCount() {
        return pageCount;
    }

    @NonNull
    public String getSourceLabel() {
        return sourceLabel;
    }

    @NonNull
    public SourceType getSourceType() {
        return sourceType;
    }

    public boolean isCanRename() {
        return canRename;
    }

    public boolean isCanDelete() {
        return canDelete;
    }

    @Nullable
    public Uri getTreeUri() {
        return treeUri;
    }

    @NonNull
    public Set<SourceType> getAllSources() {
        return Collections.unmodifiableSet(allSources);
    }

    @Nullable
    public String getRelativePath() {
        return relativePath;
    }

    @NonNull
    public String getConciseSourceTag() {
        switch (sourceType) {
            case MEDIA_STORE:
                return "Device";
            case SAF_TREE:
                return "Folder";
            case PICKED_PDF:
                return "Added";
            case APP_GENERATED:
            case HISTORY_SAVED:
            default:
                return "PDF Forge";
        }
    }

    @NonNull
    public DevicePdfItem withMergedSource(
            @NonNull DevicePdfItem duplicate,
            boolean preferDuplicateUri
    ) {
        EnumSet<SourceType> merged = EnumSet.copyOf(this.allSources);
        merged.addAll(duplicate.allSources);

        DevicePdfItem primary = preferDuplicateUri ? duplicate : this;
        String mergedPath = (primary.relativePath != null && !primary.relativePath.isEmpty())
                ? primary.relativePath
                : this.relativePath;
        return new DevicePdfItem(
                primary.uri,
                primary.name,
                Math.max(this.sizeBytes, duplicate.sizeBytes),
                Math.max(this.lastModifiedMs, duplicate.lastModifiedMs),
                Math.max(this.pageCount, duplicate.pageCount),
                primary.sourceLabel,
                primary.sourceType,
                merged,
                mergedPath,
                this.canRename || duplicate.canRename,
                this.canDelete || duplicate.canDelete,
                primary.treeUri != null ? primary.treeUri : this.treeUri
        );
    }
}
