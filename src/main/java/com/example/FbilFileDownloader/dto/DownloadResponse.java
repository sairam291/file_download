package com.example.FbilFileDownloader.dto;

import java.time.LocalDate;
import java.util.List;

public class DownloadResponse {

    private String longName;
    private LocalDate uploadDate;
    private int totalRequested;
    private int totalAvailable;
    private List<FileStatusResponse> files;

    public DownloadResponse(String longName,
                            LocalDate uploadDate,
                            int totalRequested,
                            int totalAvailable,
                            List<FileStatusResponse> files) {
        this.longName = longName;
        this.uploadDate = uploadDate;
        this.totalRequested = totalRequested;
        this.totalAvailable = totalAvailable;
        this.files = files;
    }

    public String getLongName() {
        return longName;
    }

    public LocalDate getUploadDate() {
        return uploadDate;
    }

    public int getTotalRequested() {
        return totalRequested;
    }

    public int getTotalAvailable() {
        return totalAvailable;
    }

    public List<FileStatusResponse> getFiles() {
        return files;
    }
}
