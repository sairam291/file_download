package com.example.FbilFileDownloader.services;

import com.example.FbilFileDownloader.dto.BenchmarkFileNameAndLocationDto;
import com.example.FbilFileDownloader.dto.DownloadPreparationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDate;
import java.time.Month;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileServiceTest {

    private final FileServiceImpl fileService = new FileServiceImpl();

    @TempDir
    Path tempDir;

    @Test
    void shouldMatchDateFromOriginalFileNameAndIgnoreTimestampSuffix() throws IOException {
        Path olderFile = createFile("CD_WORKING_FILE_18-Feb-2620260218182946731.xlsx", 1_000L);
        Path latestFile = createFile("CD_WORKING_FILE_18-Feb-2620260218184101758.xlsx", 2_000L);

        Optional<File> matchedFile = fileService.findLatestFile(
                tempDir.toString(),
                "CD_WORKING_FILE_",
                LocalDate.of(2026, Month.FEBRUARY, 18)
        );

        assertTrue(matchedFile.isPresent());
        assertEquals(latestFile.toFile().getName(), matchedFile.get().getName());
        assertFalse(olderFile.toFile().getName().equals(matchedFile.get().getName()));
    }

    @Test
    void shouldSupportUnderscoreSeparatedDates() throws IOException {
        Path matchedFile = createFile("NOOP_REUTERS_INPUT_24_03_202620260402162919221.xlsx", 3_000L);

        Optional<File> resolvedFile = fileService.findLatestFile(
                tempDir.toString(),
                "NOOP_REUTERS_INPUT_",
                LocalDate.of(2026, Month.MARCH, 24)
        );

        assertTrue(resolvedFile.isPresent());
        assertEquals(matchedFile.toFile().getName(), resolvedFile.get().getName());
    }

    @Test
    void shouldSupportUnderscoreSeparatedDatesForDoubleDigitMonth() throws IOException {
        Path matchedFile = createFile("WORKING_FILE_NEW_OIS_27_11_20202011271606224492020112812151421620201128121725365.xlsx", 3_000L);

        Optional<File> resolvedFile = fileService.findLatestFile(
                tempDir.toString(),
                "WORKING_FILE_NEW_OIS",
                LocalDate.of(2020, Month.NOVEMBER, 27)
        );

        assertTrue(resolvedFile.isPresent());
        assertEquals(matchedFile.toFile().getName(), resolvedFile.get().getName());
    }

    @Test
    void shouldMatchSorrDumpWhenIntradayTokenAppearsBeforeDate() throws IOException {
        Path matchedFile = createFile("SORR_DUMP_1230_30Apr2620260430123628706.xlsx", 3_000L);

        Optional<File> resolvedFile = fileService.findLatestFile(
                tempDir.toString(),
                "SORR_DUMP_",
                LocalDate.of(2026, Month.APRIL, 30)
        );

        assertTrue(resolvedFile.isPresent());
        assertEquals(matchedFile.toFile().getName(), resolvedFile.get().getName());
    }

    @Test
    void shouldPrepareSorrDownloadWhenConfiguredBucketDiffersFromActualBucket() throws IOException {
        Path matchedFile = createFile("SORR_DUMP_1215_30Apr2620260430122128839.xlsx", 3_000L);

        BenchmarkFileNameAndLocationDto configuration = new BenchmarkFileNameAndLocationDto();
        configuration.setFileLocation(tempDir.toString());
        configuration.setFileName("SORR_DUMP_1230_");

        DownloadPreparationResult result = fileService.prepareDownload(
                Arrays.asList(configuration),
                "Secured Overnight Rupee Rate",
                LocalDate.of(2026, Month.APRIL, 30)
        );

        assertEquals(1, result.getDownloadResponse().getTotalRequested());
        assertEquals(1, result.getDownloadResponse().getTotalAvailable());
        assertEquals(matchedFile.toFile().getName(), result.getDownloadResponse().getFiles().get(0).getMatchedFileName());
    }

    @Test
    void shouldPrepareAllSorrBucketsWhenConfiguredNameIsRoot() throws IOException {
        Path firstFile = createFile("SORR_DUMP_1200_30Apr2620260430120629415.xlsx", 1_000L);
        Path secondFile = createFile("SORR_DUMP_1215_30Apr2620260430122128839.xlsx", 2_000L);
        Path thirdFile = createFile("SORR_DUMP_1230_30Apr2620260430123628706.xlsx", 3_000L);

        BenchmarkFileNameAndLocationDto configuration = new BenchmarkFileNameAndLocationDto();
        configuration.setFileLocation(tempDir.toString());
        configuration.setFileName("SORR_DUMP");

        DownloadPreparationResult result = fileService.prepareDownload(
                Arrays.asList(configuration),
                "Secured Overnight Rupee Rate",
                LocalDate.of(2026, Month.APRIL, 30)
        );

        assertEquals(3, result.getDownloadResponse().getTotalRequested());
        assertEquals(3, result.getDownloadResponse().getTotalAvailable());
        assertEquals(3, result.getFilesToDownload().size());
        assertTrue(result.getFilesToDownload().contains(firstFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(secondFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(thirdFile.toFile()));
    }

    @Test
    void shouldMatchModifiedMiforWhenConfiguredNameHasTrailingSeparatorBeforeDate() throws IOException {
        Path matchedFile = createFile("AdjSOFR_1M20260430073546799.out", 3_000L);

        Optional<File> resolvedFile = fileService.findLatestFile(
                tempDir.toString(),
                "AdjSOFR_1M_",
                LocalDate.of(2026, Month.APRIL, 30)
        );

        assertTrue(resolvedFile.isPresent());
        assertEquals(matchedFile.toFile().getName(), resolvedFile.get().getName());
    }

    @Test
    void shouldPrepareModifiedMiforDownloadWhenConfiguredNameHasIntradayToken() throws IOException {
        Path matchedFile = createFile("AdjSOFR_1M20260430073546799.out", 3_000L);

        BenchmarkFileNameAndLocationDto configuration = new BenchmarkFileNameAndLocationDto();
        configuration.setFileLocation(tempDir.toString());
        configuration.setFileName("AdjSOFR_1M_2200");

        DownloadPreparationResult result = fileService.prepareDownload(
                Arrays.asList(configuration),
                "MODIFIEDMIFOR",
                LocalDate.of(2026, Month.APRIL, 30)
        );

        assertEquals(1, result.getDownloadResponse().getTotalRequested());
        assertEquals(1, result.getDownloadResponse().getTotalAvailable());
        assertEquals(matchedFile.toFile().getName(), result.getDownloadResponse().getFiles().get(0).getMatchedFileName());
    }

    @Test
    void shouldPrepareAllModifiedMiforTenorsWhenConfiguredNameIsRoot() throws IOException {
        Path oneMonthFile = createFile("AdjSOFR_1M20260430073546799.out", 1_000L);
        Path twoMonthFile = createFile("AdjSOFR_2M20260430073546799.out", 2_000L);
        Path threeMonthFile = createFile("AdjSOFR_3M20260430073546799.out", 3_000L);
        Path sixMonthFile = createFile("AdjSOFR_6M20260430073546799.out", 4_000L);
        Path twelveMonthFile = createFile("AdjSOFR_12M20260430073546799.out", 5_000L);
        Path overnightFile = createFile("AdjSOFR_ON20260430073546799.out", 6_000L);

        BenchmarkFileNameAndLocationDto configuration = new BenchmarkFileNameAndLocationDto();
        configuration.setFileLocation(tempDir.toString());
        configuration.setFileName("AdjSOFR");

        DownloadPreparationResult result = fileService.prepareDownload(
                Arrays.asList(configuration),
                "MODIFIEDMIFOR",
                LocalDate.of(2026, Month.APRIL, 30)
        );

        assertEquals(6, result.getDownloadResponse().getTotalRequested());
        assertEquals(6, result.getDownloadResponse().getTotalAvailable());
        assertEquals(6, result.getFilesToDownload().size());
        assertTrue(result.getFilesToDownload().contains(oneMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(twoMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(threeMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(sixMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(twelveMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(overnightFile.toFile()));
    }

    @Test
    void shouldMatchAdjustedMiforWhenConfiguredNameHasTrailingSeparatorBeforeDate() throws IOException {
        Path matchedFile = createFile("LiborFB_ON202107132113548.out", 3_000L);

        Optional<File> resolvedFile = fileService.findLatestFile(
                tempDir.toString(),
                "LiborFB_ON_",
                LocalDate.of(2021, Month.JULY, 13)
        );

        assertTrue(resolvedFile.isPresent());
        assertEquals(matchedFile.toFile().getName(), resolvedFile.get().getName());
    }

    @Test
    void shouldPrepareAdjustedMiforDownloadWhenConfiguredNameHasIntradayToken() throws IOException {
        Path matchedFile = createFile("LiborFB_6M202107132113548.out", 3_000L);

        BenchmarkFileNameAndLocationDto configuration = new BenchmarkFileNameAndLocationDto();
        configuration.setFileLocation(tempDir.toString());
        configuration.setFileName("LiborFB_6M_2300");

        DownloadPreparationResult result = fileService.prepareDownload(
                Arrays.asList(configuration),
                "ADJUSTEDMIFOR",
                LocalDate.of(2021, Month.JULY, 13)
        );

        assertEquals(1, result.getDownloadResponse().getTotalRequested());
        assertEquals(1, result.getDownloadResponse().getTotalAvailable());
        assertEquals(matchedFile.toFile().getName(), result.getDownloadResponse().getFiles().get(0).getMatchedFileName());
    }

    @Test
    void shouldPrepareAllAdjustedMiforTenorsWhenConfiguredNameIsRoot() throws IOException {
        Path oneMonthFile = createFile("LiborFB_1M202107132113548.out", 1_000L);
        Path twoMonthFile = createFile("LiborFB_2M202107132113548.out", 2_000L);
        Path threeMonthFile = createFile("LiborFB_3M202107132113548.out", 3_000L);
        Path sixMonthFile = createFile("LiborFB_6M202107132113548.out", 4_000L);
        Path twelveMonthFile = createFile("LiborFB_12M202107132113548.out", 5_000L);
        Path overnightFile = createFile("LiborFB_ON202107132113548.out", 6_000L);

        BenchmarkFileNameAndLocationDto configuration = new BenchmarkFileNameAndLocationDto();
        configuration.setFileLocation(tempDir.toString());
        configuration.setFileName("LiborFB");

        DownloadPreparationResult result = fileService.prepareDownload(
                Arrays.asList(configuration),
                "ADJUSTEDMIFOR",
                LocalDate.of(2021, Month.JULY, 13)
        );

        assertEquals(6, result.getDownloadResponse().getTotalRequested());
        assertEquals(6, result.getDownloadResponse().getTotalAvailable());
        assertEquals(6, result.getFilesToDownload().size());
        assertTrue(result.getFilesToDownload().contains(oneMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(twoMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(threeMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(sixMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(twelveMonthFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(overnightFile.toFile()));
    }

    @Test
    void shouldRejectFileWhenOnlyTimestampMatchesRequestedDate() throws IOException {
        createFile("TERM_WORKING_FOR_FIMMDA_01-Nov-232026110118324960.xls", 4_000L);

        Optional<File> resolvedFile = fileService.findLatestFile(
                tempDir.toString(),
                "TERM_WORKING_FOR_FIMMDA_",
                LocalDate.of(2026, Month.NOVEMBER, 1)
        );

        assertFalse(resolvedFile.isPresent());
    }

    @Test
    void shouldSplitReferenceRateHyphenConcatenatedFileNames() {
        List<String> configuredFileNames = fileService.splitConfiguredFileNames(
                "BGN_USDAED_INPUT-BGN_USDIDR_INPUT",
                "REFERENCE RATE"
        );

        assertEquals(Arrays.asList("BGN_USDAED_INPUT", "BGN_USDIDR_INPUT"), configuredFileNames);
    }

    @Test
    void shouldNotSplitHyphenatedFileNamesForOtherBenchmarks() {
        List<String> configuredFileNames = fileService.splitConfiguredFileNames(
                "ABC-DEF_INPUT",
                "TERM RATE"
        );

        assertEquals(Arrays.asList("ABC-DEF_INPUT"), configuredFileNames);
    }

    @Test
    void shouldPrepareReferenceRateDownloadForHyphenConcatenatedFileNames() throws IOException {
        Path firstFile = createFile("BGN_USDAED_INPUT_24_03_202620260324133709802.csv", 1_000L);
        Path secondFile = createFile("BGN_USDIDR_INPUT_24_03_202620260324133732162.csv", 2_000L);

        BenchmarkFileNameAndLocationDto configuration = new BenchmarkFileNameAndLocationDto();
        configuration.setFileLocation(tempDir.toString());
        configuration.setFileName("BGN_USDAED_INPUT-BGN_USDIDR_INPUT");

        DownloadPreparationResult result = fileService.prepareDownload(
                Arrays.asList(configuration),
                "REFERENCE RATE",
                LocalDate.of(2026, Month.MARCH, 24)
        );

        assertEquals(2, result.getDownloadResponse().getTotalRequested());
        assertEquals(2, result.getDownloadResponse().getTotalAvailable());
        assertEquals(2, result.getFilesToDownload().size());
        assertTrue(result.getFilesToDownload().contains(firstFile.toFile()));
        assertTrue(result.getFilesToDownload().contains(secondFile.toFile()));
    }

    @Test
    void shouldUseWorkingFilePrefixForMmSwapRatesLookup() {
        String lookupFileName = fileService.resolveLookupFileName(
                "MM_SWAP_WORKING",
                "MM Swap Rates"
        );

        assertEquals("MM_SWAP_WORKING_FILE", lookupFileName);
    }

    @Test
    void shouldKeepMmSwapConfiguredFileNameForOtherBenchmarks() {
        String lookupFileName = fileService.resolveLookupFileName(
                "MM_SWAP_WORKING",
                "REFERENCE RATE"
        );

        assertEquals("MM_SWAP_WORKING", lookupFileName);
    }

    @Test
    void shouldPrepareMmSwapRatesDownloadWhenActualFileNameHasFileSuffix() throws IOException {
        Path matchedFile = createFile("MM_SWAP_WORKING_FILE_24_03_202620260324133709802.xlsx", 1_000L);

        BenchmarkFileNameAndLocationDto configuration = new BenchmarkFileNameAndLocationDto();
        configuration.setFileLocation(tempDir.toString());
        configuration.setFileName("MM_SWAP_WORKING");

        DownloadPreparationResult result = fileService.prepareDownload(
                Arrays.asList(configuration),
                "MM Swap Rates",
                LocalDate.of(2026, Month.MARCH, 24)
        );

        assertEquals(1, result.getDownloadResponse().getTotalRequested());
        assertEquals(1, result.getDownloadResponse().getTotalAvailable());
        assertEquals("MM_SWAP_WORKING", result.getDownloadResponse().getFiles().get(0).getConfiguredFileName());
        assertEquals(matchedFile.toFile().getName(), result.getDownloadResponse().getFiles().get(0).getMatchedFileName());
        assertEquals(1, result.getFilesToDownload().size());
        assertTrue(result.getFilesToDownload().contains(matchedFile.toFile()));
    }

    @Test
    void shouldSkipDuplicateMmSwapRateConfigurationsForSameLocation() throws IOException {
        Path matchedFile = createFile("MM_SWAP_WORKING_FILE_27-Feb-26_177219562345620260310143213512.xlsx", 1_000L);

        BenchmarkFileNameAndLocationDto firstConfiguration = new BenchmarkFileNameAndLocationDto();
        firstConfiguration.setFileLocation(tempDir.toString());
        firstConfiguration.setFileName("MM_SWAP_WORKING");

        BenchmarkFileNameAndLocationDto duplicateConfiguration = new BenchmarkFileNameAndLocationDto();
        duplicateConfiguration.setFileLocation(tempDir.toString());
        duplicateConfiguration.setFileName("MM_SWAP_WORKING");

        DownloadPreparationResult result = fileService.prepareDownload(
                Arrays.asList(firstConfiguration, duplicateConfiguration),
                "MM Swap Rates",
                LocalDate.of(2026, Month.FEBRUARY, 27)
        );

        assertEquals(1, result.getDownloadResponse().getTotalRequested());
        assertEquals(1, result.getDownloadResponse().getTotalAvailable());
        assertEquals(1, result.getDownloadResponse().getFiles().size());
        assertEquals(matchedFile.toFile().getName(), result.getDownloadResponse().getFiles().get(0).getMatchedFileName());
        assertEquals(1, result.getFilesToDownload().size());
        assertTrue(result.getFilesToDownload().contains(matchedFile.toFile()));
    }

    private Path createFile(String fileName, long lastModified) throws IOException {
        Path file = Files.createFile(tempDir.resolve(fileName));
        Files.setLastModifiedTime(file, FileTime.fromMillis(lastModified));
        return file;
    }
}
