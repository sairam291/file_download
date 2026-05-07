package com.example.FbilFileDownloader.services;


import com.example.FbilFileDownloader.constants.WebsiteQueries;
import com.example.FbilFileDownloader.dto.BenchmarkFileNameAndLocationDto;
import com.example.FbilFileDownloader.dto.DownloadPreparationResult;
import com.example.FbilFileDownloader.dto.DownloadResponse;
import com.example.FbilFileDownloader.dto.FileStatus;
import com.example.FbilFileDownloader.dto.FileStatusResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.File;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class FileServiceImpl {
    private static final Logger log = LoggerFactory.getLogger(FileServiceImpl.class);
    private static final String REFERENCE_RATE_BENCHMARK = "REFERENCE RATE";
    private static final String MM_SWAP_RATES_BENCHMARK = "MM Swap Rates";
    private static final String SECURED_OVERNIGHT_RUPEE_RATE_BENCHMARK = "Secured Overnight Rupee Rate";
    private static final String MODIFIED_MIFOR_BENCHMARK = "MODIFIEDMIFOR";
    private static final String ADJUSTED_MIFOR_BENCHMARK = "ADJUSTEDMIFOR";
    private static final String MM_SWAP_WORKING_CONFIGURED_NAME = "MM_SWAP_WORKING";
    private static final String MM_SWAP_WORKING_ACTUAL_NAME = "MM_SWAP_WORKING_FILE";
    private static final List<String> SORR_BUCKETS = Arrays.asList("1200", "1215", "1230");
    private static final List<String> MIFOR_TENORS = Arrays.asList("1M", "2M", "3M", "6M", "12M", "ON");
    private static final String MIBOR_OIS_CURVE_BENCHMARK = "MIBOR OIS CURVE";

    private final NamedParameterJdbcTemplate jdbcTemplate;

    private static final List<DatePattern> DATE_PATTERNS = Arrays.asList(
            new DatePattern(Pattern.compile("^\\d{2}-[A-Za-z]{3}-\\d{2}"), DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH)),
            new DatePattern(Pattern.compile("^\\d{2}-[A-Za-z]{3}-\\d{4}"), DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH)),
            new DatePattern(Pattern.compile("^\\d{2}_(0[1-9]|1[0-2])_\\d{4}"), DateTimeFormatter.ofPattern("dd_MM_yyyy"), true),
            new DatePattern(Pattern.compile("^\\d{2}_(0[1-9]|1[0-2])_\\d{2}"), DateTimeFormatter.ofPattern("dd_MM_yy")),
            new DatePattern(Pattern.compile("^\\d{2}[A-Za-z]{3}\\d{2}"), DateTimeFormatter.ofPattern("ddMMMyy", Locale.ENGLISH)),
            new DatePattern(Pattern.compile("^\\d{2}[A-Za-z]{3}\\d{4}"), DateTimeFormatter.ofPattern("ddMMMyyyy", Locale.ENGLISH)),
            new DatePattern(Pattern.compile("^\\d{8}"), DateTimeFormatter.ofPattern("yyyyMMdd")),
            new DatePattern(Pattern.compile("^\\d{8}"), DateTimeFormatter.ofPattern("ddMMyyyy"))
    );

    @Autowired
    public FileServiceImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    FileServiceImpl() {
        this.jdbcTemplate = null;
    }

    public List<BenchmarkFileNameAndLocationDto> fetchConfigurations(String longName) {
        log.info("Fetching file configuration for longName={}", longName);
        List<BenchmarkFileNameAndLocationDto> configurations = jdbcTemplate.query(
                WebsiteQueries.LOCATION_AND_FILE_NAMES,
                new MapSqlParameterSource("longName", longName),
                new BeanPropertyRowMapper<BenchmarkFileNameAndLocationDto>(BenchmarkFileNameAndLocationDto.class)
        );
        log.info("Fetched {} configuration record(s) for longName={}", configurations.size(), longName);
        return configurations;
    }

    public DownloadPreparationResult prepareDownload(List<BenchmarkFileNameAndLocationDto> configurations,
                                                     String longName,
                                                     LocalDate uploadDate) {
        List<FileStatusResponse> fileStatuses = new ArrayList<FileStatusResponse>();
        List<File> filesToDownload = new ArrayList<File>();
        Set<String> processedRequests = new LinkedHashSet<String>();

        for (BenchmarkFileNameAndLocationDto configuration : configurations) {
            List<String> configuredFileNames = splitConfiguredFileNames(configuration.getFileName(), longName);

            if (configuredFileNames.isEmpty()) {
                log.warn("Skipping configuration with empty file name for location={}", configuration.getFileLocation());
                continue;
            }

            for (String configuredFileName : configuredFileNames) {
                String requestKey = buildRequestKey(configuration.getFileLocation(), configuredFileName);
                if (!processedRequests.add(requestKey)) {
                    log.info("Skipping duplicate configuration for configuredFileName={}, location={}",
                            configuredFileName, configuration.getFileLocation());
                    continue;
                }

                FileStatusResponse fileStatusResponse = buildStatus(configuration.getFileLocation(), configuredFileName);
                String lookupFileName = resolveLookupFileName(configuredFileName, longName);
                Optional<File> matchedFile = findLatestFile(configuration.getFileLocation(), lookupFileName, uploadDate, longName);

                if (matchedFile.isPresent()) {
                    File file = matchedFile.get();
                    fileStatusResponse.setStatus(FileStatus.AVAILABLE);
                    fileStatusResponse.setMatchedFileName(file.getName());
                    fileStatusResponse.setLastModified(file.lastModified());
                    fileStatusResponse.setFileSize(file.length());
                    fileStatusResponse.setMessage("Latest modified file selected for requested date");
                    filesToDownload.add(file);
                    log.info("Selected file={} for configuredFileName={}, lookupFileName={}, uploadDate={}",
                            file.getAbsolutePath(), configuredFileName, lookupFileName, uploadDate);
                } else {
                    fileStatusResponse.setStatus(FileStatus.UNAVAILABLE);
                    if (!StringUtils.hasText(configuration.getFileLocation())) {
                        fileStatusResponse.setMessage("File location is not configured");
                    } else {
                        File directory = new File(configuration.getFileLocation());
                        if (!directory.exists() || !directory.isDirectory()) {
                            fileStatusResponse.setMessage("Configured directory does not exist");
                        } else {
                            fileStatusResponse.setMessage("No file available for the requested date");
                        }
                    }
                    log.info("No file available for configuredFileName={}, uploadDate={}, location={}",
                            configuredFileName, uploadDate, configuration.getFileLocation());
                }

                fileStatuses.add(fileStatusResponse);
            }
        }

        int totalAvailable = (int) fileStatuses.stream()
                .filter(status -> FileStatus.AVAILABLE.equals(status.getStatus()))
                .count();

        DownloadResponse downloadResponse = new DownloadResponse(
                longName,
                uploadDate,
                fileStatuses.size(),
                totalAvailable,
                fileStatuses
        );

        return new DownloadPreparationResult(downloadResponse, filesToDownload);
    }

    private String buildRequestKey(String fileLocation, String configuredFileName) {
        String locationKey = StringUtils.hasText(fileLocation) ? fileLocation.trim().toLowerCase(Locale.ENGLISH) : "";
        String fileNameKey = StringUtils.hasText(configuredFileName) ? configuredFileName.trim().toLowerCase(Locale.ENGLISH) : "";
        return locationKey + "|" + fileNameKey;
    }

    public Optional<File> findLatestFile(String directoryPath, String configuredFileName,
                                         LocalDate targetDate) {
        return findLatestFile(directoryPath, configuredFileName, targetDate, null);
    }

    public Optional<File> findLatestFile(String directoryPath, String configuredFileName, LocalDate targetDate, String longName) {
        if (!StringUtils.hasText(directoryPath) || !StringUtils.hasText(configuredFileName)) {
            return Optional.empty();
        }

        File directory = new File(directoryPath);
        if (!directory.exists() || !directory.isDirectory()) {
            return Optional.empty();
        }

        File[] files = directory.listFiles(File::isFile);
        if (files == null || files.length == 0) {
            return Optional.empty();
        }

        return Arrays.stream(files)
                .filter(file -> matchesConfiguredFile(file, configuredFileName, targetDate, longName))
                .max(Comparator.comparingLong(File::lastModified));
    }

    List<String> splitConfiguredFileNames(String configuredValue) {
        return splitConfiguredFileNames(configuredValue, null);
    }

    List<String> splitConfiguredFileNames(String configuredValue, String longName) {
        if (!StringUtils.hasText(configuredValue)) {
            return Collections.emptyList();
        }

        List<String> configuredFileNames = Arrays.stream(configuredValue.split("[\\r\\n,;|]+"))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .collect(Collectors.toList());

        if (configuredFileNames.isEmpty()) {
            return Collections.singletonList(configuredValue.trim());
        }
        if (!isReferenceRateBenchmark(longName)) {
            return expandBenchmarkSpecificConfiguredFileNames(configuredFileNames, longName);
        }

        return configuredFileNames.stream()
                .flatMap(configuredFileName -> Arrays.stream(configuredFileName.split("-")))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .collect(Collectors.toList());
    }

    private List<String> expandBenchmarkSpecificConfiguredFileNames(List<String> configuredFileNames, String longName) {
        if (isSecuredOvernightRupeeRateBenchmark(longName)) {
            return configuredFileNames.stream()
                    .flatMap(configuredFileName -> expandSorrConfiguredFileName(configuredFileName).stream())
                    .collect(Collectors.toList());
        }

        if (isModifiedMiforBenchmark(longName)) {
            return configuredFileNames.stream()
                    .flatMap(configuredFileName -> expandMiforConfiguredFileName(configuredFileName, "AdjSOFR").stream())
                    .collect(Collectors.toList());
        }

        if (isAdjustedMiforBenchmark(longName)) {
            return configuredFileNames.stream()
                    .flatMap(configuredFileName -> expandMiforConfiguredFileName(configuredFileName, "LiborFB").stream())
                    .collect(Collectors.toList());
        }

        return configuredFileNames;
    }

    private List<String> expandSorrConfiguredFileName(String configuredFileName) {
        String configuredBaseName = stripExtension(configuredFileName);
        if (!"SORR_DUMP".equalsIgnoreCase(trimTrailingSeparators(configuredBaseName))) {
            return Collections.singletonList(configuredFileName);
        }

        String extension = getExtension(configuredFileName);
        return SORR_BUCKETS.stream()
                .map(bucket -> appendExtension("SORR_DUMP_" + bucket, extension))
                .collect(Collectors.toList());
    }

    private List<String> expandMiforConfiguredFileName(String configuredFileName, String configuredRoot) {
        String configuredBaseName = stripExtension(configuredFileName);
        if (!configuredRoot.equalsIgnoreCase(trimTrailingSeparators(configuredBaseName))) {
            return Collections.singletonList(configuredFileName);
        }

        String extension = getExtension(configuredFileName);
        return MIFOR_TENORS.stream()
                .map(tenor -> appendExtension(configuredRoot + "_" + tenor, extension))
                .collect(Collectors.toList());
    }

    boolean matchesConfiguredFile(File file, String configuredFileName, LocalDate targetDate) {
        return matchesConfiguredFile(file, configuredFileName, targetDate, null);
    }

    boolean matchesConfiguredFile(File file, String configuredFileName, LocalDate targetDate, String longName) {
        String actualFileName = file.getName();

        String expectedExtension = getExtension(configuredFileName);
        String actualExtension = getExtension(actualFileName);
        if (StringUtils.hasText(expectedExtension) && !expectedExtension.equalsIgnoreCase(actualExtension)) {
            return false;
        }

        String configuredBaseName = stripExtension(configuredFileName);
        String actualBaseName = stripExtension(actualFileName);
        Optional<String> remainingName = remainingNameAfterConfiguredPrefix(actualBaseName, configuredBaseName);
        if (!remainingName.isPresent()) {
            return false;
        }

        boolean preferTwoDigitYear = isMiborOisCurveBenchmark(longName);
        Optional<LocalDate> dateInFileName = extractLeadingDate(remainingName.get(), preferTwoDigitYear);
        return dateInFileName.isPresent() && targetDate.equals(dateInFileName.get());
    }

    private Optional<String> remainingNameAfterConfiguredPrefix(String actualBaseName, String configuredBaseName) {
        if (actualBaseName.startsWith(configuredBaseName)) {
            return Optional.of(actualBaseName.substring(configuredBaseName.length()));
        }

        String configuredBaseNameWithoutTrailingSeparators = trimTrailingSeparators(configuredBaseName);
        if (!configuredBaseNameWithoutTrailingSeparators.equals(configuredBaseName)
                && actualBaseName.startsWith(configuredBaseNameWithoutTrailingSeparators)) {
            return Optional.of(actualBaseName.substring(configuredBaseNameWithoutTrailingSeparators.length()));
        }

        return Optional.empty();
    }

    Optional<LocalDate> extractLeadingDate(String value) {
        return extractLeadingDate(value, false);
    }

    Optional<LocalDate> extractLeadingDate(String value, boolean preferTwoDigitYear) {

        if (!StringUtils.hasText(value)) {
            return Optional.empty();
        }

        String candidate = trimLeadingSeparators(value);
        Optional<LocalDate> date = parseLeadingDate(candidate, value, preferTwoDigitYear);
        if (date.isPresent()) {
            return date;
        }

        String candidateAfterIntradayToken = trimLeadingIntradayToken(candidate);
        if (candidateAfterIntradayToken.equals(candidate)) {
            return Optional.empty();
        }
        return parseLeadingDate(candidateAfterIntradayToken, value, preferTwoDigitYear);
    }

    private Optional<LocalDate> parseLeadingDate(String candidate, String originalValue, boolean preferTwoDigitYear) {

        for (DatePattern datePattern : DATE_PATTERNS) {
            if (preferTwoDigitYear && datePattern.isSkipWhenPreferTwoDigitYear()) {
                continue;
            }

            Matcher matcher = datePattern.getPattern().matcher(candidate);
            if (!matcher.find()) {
                continue;
            }

            String rawDate = matcher.group();
            try {
                return Optional.of(LocalDate.parse(rawDate, datePattern.getFormatter()));
            } catch (DateTimeParseException exception) {
                log.debug("Unable to parse date token={} using formatter={} in value={}",
                        rawDate, datePattern.getFormatter(), originalValue);
            }
        }
        return Optional.empty();
    }

    private FileStatusResponse buildStatus(String fileLocation, String configuredFileName) {
        FileStatusResponse response = new FileStatusResponse();
        response.setConfiguredFileName(configuredFileName);
        response.setFileLocation(fileLocation);
        return response;
    }

    private String trimLeadingSeparators(String value) {
        int index = 0;
        while (index < value.length()) {
            char current = value.charAt(index);
            if (current == '_' || current == '-' || current == ' ') {
                index++;
                continue;
            }
            break;
        }
        return value.substring(index);
    }

    private String trimTrailingSeparators(String value) {
        int index = value.length();
        while (index > 0) {
            char current = value.charAt(index - 1);
            if (current == '_' || current == '-' || current == ' ') {
                index--;
                continue;
            }
            break;
        }
        return value.substring(0, index);
    }

    private String trimLeadingIntradayToken(String value) {
        Matcher matcher = Pattern.compile("^\\d{3,4}[_\\- ]+(.+)$").matcher(value);
        if (!matcher.matches()) {
            return value;
        }
        return trimLeadingSeparators(matcher.group(1));
    }

    private String stripExtension(String fileName) {
        int extensionIndex = fileName.lastIndexOf('.');
        if (extensionIndex < 0) {
            return fileName;
        }
        return fileName.substring(0, extensionIndex);
    }

    private String getExtension(String fileName) {
        int extensionIndex = fileName.lastIndexOf('.');
        if (extensionIndex < 0 || extensionIndex == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(extensionIndex + 1);
    }

    private String appendExtension(String baseName, String extension) {
        if (!StringUtils.hasText(extension)) {
            return baseName;
        }
        return baseName + "." + extension;
    }

    String resolveLookupFileName(String configuredFileName, String longName) {
        if (isSecuredOvernightRupeeRateBenchmark(longName)) {
            return removeTrailingIntradayToken(configuredFileName, "SORR_DUMP_", true);
        }

        if (isModifiedMiforBenchmark(longName)) {
            return removeTrailingIntradayToken(configuredFileName, "AdjSOFR_", false);
        }

        if (isAdjustedMiforBenchmark(longName)) {
            return removeTrailingIntradayToken(configuredFileName, "LiborFB_", false);
        }

        if (!isMmSwapRatesBenchmark(longName)) {
            return configuredFileName;
        }

        String configuredBaseName = stripExtension(configuredFileName);
        if (!MM_SWAP_WORKING_CONFIGURED_NAME.equalsIgnoreCase(configuredBaseName)) {
            return configuredFileName;
        }

        String extension = getExtension(configuredFileName);
        if (!StringUtils.hasText(extension)) {
            return MM_SWAP_WORKING_ACTUAL_NAME;
        }
        return MM_SWAP_WORKING_ACTUAL_NAME + "." + extension;
    }

    private String removeTrailingIntradayToken(String configuredFileName,
                                              String requiredPrefix,
                                              boolean requireTrailingSeparator) {
        String configuredBaseName = stripExtension(configuredFileName);
        if (!configuredBaseName.toUpperCase(Locale.ENGLISH).startsWith(requiredPrefix.toUpperCase(Locale.ENGLISH))) {
            return configuredFileName;
        }

        String tokenPattern = requireTrailingSeparator
                ? "(?i)([_\\- ]\\d{3,4})[_\\- ]+$"
                : "(?i)([_\\- ]\\d{3,4})[_\\- ]*$";
        String normalizedBaseName = configuredBaseName.replaceFirst(tokenPattern, "_");
        if (normalizedBaseName.equals(configuredBaseName)) {
            return configuredFileName;
        }

        String extension = getExtension(configuredFileName);
        if (!StringUtils.hasText(extension)) {
            return normalizedBaseName;
        }
        return normalizedBaseName + "." + extension;
    }

    private boolean isReferenceRateBenchmark(String longName) {
        return StringUtils.hasText(longName) && REFERENCE_RATE_BENCHMARK.equalsIgnoreCase(longName.trim());
    }

    private boolean isMmSwapRatesBenchmark(String longName) {
        return StringUtils.hasText(longName) && MM_SWAP_RATES_BENCHMARK.equalsIgnoreCase(longName.trim());
    }

    private boolean isSecuredOvernightRupeeRateBenchmark(String longName) {
        return StringUtils.hasText(longName) && SECURED_OVERNIGHT_RUPEE_RATE_BENCHMARK.equalsIgnoreCase(longName.trim());
    }

    private boolean isModifiedMiforBenchmark(String longName) {
        return StringUtils.hasText(longName) && MODIFIED_MIFOR_BENCHMARK.equalsIgnoreCase(longName.trim());
    }

    private boolean isAdjustedMiforBenchmark(String longName) {
        return StringUtils.hasText(longName) && ADJUSTED_MIFOR_BENCHMARK.equalsIgnoreCase(longName.trim());
    }

    private boolean isMiborOisCurveBenchmark(String longName) {
        return StringUtils.hasText(longName)
                && MIBOR_OIS_CURVE_BENCHMARK.equalsIgnoreCase(longName.trim());
    }

    private static class DatePattern {
        private final Pattern pattern;
        private final DateTimeFormatter formatter;
        private final boolean skipWhenPreferTwoDigitYear;

        private DatePattern(Pattern pattern, DateTimeFormatter formatter) {
            this.pattern = pattern;
            this.formatter = formatter;
            this.skipWhenPreferTwoDigitYear = false;
        }

        private DatePattern(Pattern pattern, DateTimeFormatter formatter,
                            boolean skipWhenPreferTwoDigitYear) {       // ← NEW ctor
            this.pattern = pattern;
            this.formatter = formatter;
            this.skipWhenPreferTwoDigitYear = skipWhenPreferTwoDigitYear;
        }

        private Pattern getPattern() {
            return pattern;
        }

        private DateTimeFormatter getFormatter() {
            return formatter;
        }

        private boolean isSkipWhenPreferTwoDigitYear() { return skipWhenPreferTwoDigitYear; }
    }
}
