package com.harsh.pdfstudio.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "recent_files",
        indices = {
                @Index(value = {"pdfUri"}, unique = true),
                @Index(value = {"createdAt"})
        }
)
public class RecentFileEntity {

    @PrimaryKey(autoGenerate = true)
    private long id;

    @NonNull
    private String pdfUri;

    @NonNull
    private String pdfName;

    @NonNull
    private String pdfSize;

    @NonNull
    private String pdfDate;

    private int pdfPages;

    private long createdAt;

    public RecentFileEntity(
            @NonNull String pdfUri,
            @NonNull String pdfName,
            @NonNull String pdfSize,
            @NonNull String pdfDate,
            int pdfPages,
            long createdAt
    ) {
        this.pdfUri = pdfUri;
        this.pdfName = pdfName;
        this.pdfSize = pdfSize;
        this.pdfDate = pdfDate;
        this.pdfPages = pdfPages;
        this.createdAt = createdAt;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    @NonNull
    public String getPdfUri() {
        return pdfUri;
    }

    public void setPdfUri(@NonNull String pdfUri) {
        this.pdfUri = pdfUri;
    }

    @NonNull
    public String getPdfName() {
        return pdfName;
    }

    public void setPdfName(@NonNull String pdfName) {
        this.pdfName = pdfName;
    }

    @NonNull
    public String getPdfSize() {
        return pdfSize;
    }

    public void setPdfSize(@NonNull String pdfSize) {
        this.pdfSize = pdfSize;
    }

    @NonNull
    public String getPdfDate() {
        return pdfDate;
    }

    public void setPdfDate(@NonNull String pdfDate) {
        this.pdfDate = pdfDate;
    }

    public int getPdfPages() {
        return pdfPages;
    }

    public void setPdfPages(int pdfPages) {
        this.pdfPages = pdfPages;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}