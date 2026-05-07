package com.example.FbilFileDownloader.dto;

public class FileStatusResponse {
    private String configuredFileName;
    private String fileLocation;
    private FileStatus status;
    private String matchedFileName;
    private Long lastModified;
    private Long fileSize;
    private String message;

    public String getConfiguredFileName() {
        return configuredFileName;
    }

    public void setConfiguredFileName(String configuredFileName) {
        this.configuredFileName = configuredFileName;
    }

    public String getFileLocation() {
        return fileLocation;
    }

    public void setFileLocation(String fileLocation) {
        this.fileLocation = fileLocation;
    }

    public FileStatus getStatus() {
        return status;
    }

    public void setStatus(FileStatus status) {
        this.status = status;
    }

    public String getMatchedFileName() {
        return matchedFileName;
    }

    public void setMatchedFileName(String matchedFileName) {
        this.matchedFileName = matchedFileName;
    }

    public Long getLastModified() {
        return lastModified;
    }

    public void setLastModified(Long lastModified) {
        this.lastModified = lastModified;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public void setFileSize(Long fileSize) {
        this.fileSize = fileSize;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
