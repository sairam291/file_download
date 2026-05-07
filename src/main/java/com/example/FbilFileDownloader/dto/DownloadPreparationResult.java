package com.example.FbilFileDownloader.dto;

import java.io.File;
import java.util.List;

public class DownloadPreparationResult {

    private DownloadResponse downloadResponse;
    private List<File> filesToDownload;

    public DownloadPreparationResult(DownloadResponse downloadResponse, List<File> filesToDownload) {
        this.downloadResponse = downloadResponse;
        this.filesToDownload = filesToDownload;
    }

    public DownloadResponse getDownloadResponse() {
        return downloadResponse;
    }

    public List<File> getFilesToDownload() {
        return filesToDownload;
    }
}
