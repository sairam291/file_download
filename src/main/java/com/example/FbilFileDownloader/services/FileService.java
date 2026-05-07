package com.example.FbilFileDownloader.services;

import com.example.FbilFileDownloader.dto.BenchmarkFileNameAndLocationDto;
import com.example.FbilFileDownloader.dto.DownloadPreparationResult;

import java.io.File;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface FileService {
    List<BenchmarkFileNameAndLocationDto> fetchConfigurations(String longName);
    DownloadPreparationResult prepareDownload(List<BenchmarkFileNameAndLocationDto> configurations, String longName, LocalDate uploadDate);
    Optional<File> findLatestFile(String directoryPath, String configuredFileName, LocalDate targetDate);
}
