package com.harsh.pdfstudio.model;

public class RecentFileItem {
    String pdfName;
    String pdfSize;
    String pdfDate;
    int pdfPages;
    String pdfUri;

    private long id = -1L;

    public  RecentFileItem(String pdfName, String pdfSize, String pdfDate, int pdfPages, String pdfUri){
        this.pdfName=pdfName;
        this.pdfSize=pdfSize;
        this.pdfDate=pdfDate;
        this.pdfPages=pdfPages;
        this.pdfUri=pdfUri;
    }

    public RecentFileItem(
            long id,
            String pdfName,
            String pdfSize,
            String pdfDate,
            int pdfPages,
            String pdfUri
    ) {
        this.id = id;
        this.pdfName = pdfName;
        this.pdfSize = pdfSize;
        this.pdfDate = pdfDate;
        this.pdfPages = pdfPages;
        this.pdfUri = pdfUri;
    }

    public String getPdfName() {
        return pdfName;
    }
    public String getPdfSize() {
        return pdfSize;
    }
    public String getPdfDate() {
        return pdfDate;
    }
    public int getPdfPages() {
        return pdfPages;
    }
    public String getPdfUri() {
        return pdfUri;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

}