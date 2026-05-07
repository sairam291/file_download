package com.example.FbilFileDownloader.controller;

import com.example.FbilFileDownloader.dto.BenchmarkFileNameAndLocationDto;
import com.example.FbilFileDownloader.dto.DownloadPreparationResult;
import com.example.FbilFileDownloader.dto.DownloadResponse;
import com.example.FbilFileDownloader.services.FileServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.annotations.ApiParam;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/genericUtils")
public class GenericUtilsController {

    private static final Logger log = LoggerFactory.getLogger(GenericUtilsController.class);

    private final FileServiceImpl fileService;
    private final ObjectMapper objectMapper;

    public GenericUtilsController(FileServiceImpl fileService,
                                  ObjectMapper objectMapper) {
        this.fileService = fileService;
        this.objectMapper = objectMapper;
    }

    @GetMapping(value = "/getFiles", produces = "multipart/mixed")
    public ResponseEntity<StreamingResponseBody> getFiles(
            @ApiParam(
                    value = "Benchmark name",
                    allowableValues = "ADJUSTEDMIFOR, CD CURVE, FC RUPEE, FORWARD PREMIA CURVE, GSEC, MARKET REPO OVERNIGHT RATE, MIBOR OIS CURVE, MIFOR, MM Swap Rates, MODIFIEDMIFOR, Net Overnight Open Position, OVERNIGHT MIBOR, REFERENCE RATE, SDL, Secured Overnight Rupee Rate, STRIPS, T-BILL CURVE, TERM MIBOR, Trade Files"
            )
            @RequestParam String longName,
            @RequestParam String uploadDate
    ) {
        log.info("Received file download request for longName={}, uploadDate={}", longName, uploadDate);

        LocalDate parsedUploadDate;
        try {
            parsedUploadDate = LocalDate.parse(uploadDate);
        } catch (DateTimeParseException exception) {
            log.warn("Invalid uploadDate={} for longName={}", uploadDate, longName, exception);
            return buildErrorResponse(HttpStatus.BAD_REQUEST, "uploadDate must be in yyyy-MM-dd format");
        }

        DownloadPreparationResult preparationResult;
        try {
            List<BenchmarkFileNameAndLocationDto> configurations = fileService.fetchConfigurations(longName);
            preparationResult = fileService.prepareDownload(configurations, longName, parsedUploadDate);
        } catch (IllegalArgumentException exception) {
            log.warn("Invalid download request for longName={}, uploadDate={}", longName, uploadDate, exception);
            return buildErrorResponse(HttpStatus.BAD_REQUEST, exception.getMessage());
        } catch (Exception exception) {
            log.error("Unable to prepare download for longName={}, uploadDate={}", longName, uploadDate, exception);
            return buildErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error occurred while processing the download request");
        }

        String boundary = "files-" + UUID.randomUUID().toString();

        StreamingResponseBody stream = outputStream -> {
            writeJsonPart(outputStream, boundary, preparationResult.getDownloadResponse());
            for (File file : preparationResult.getFilesToDownload()) {
                writeFilePart(outputStream, boundary, file);
            }
            closeMultipart(outputStream, boundary);
            log.info("Completed multipart response for longName={}, uploadDate={}, filesReturned={}",
                    longName, parsedUploadDate, preparationResult.getFilesToDownload().size());
        };

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "multipart/mixed; boundary=" + boundary)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .body(stream);
    }

    private ResponseEntity<StreamingResponseBody> buildErrorResponse(HttpStatus status, String message) {
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("timestamp", LocalDateTime.now().toString());
        response.put("status", status.value());
        response.put("error", status.getReasonPhrase());
        response.put("message", message);

        StreamingResponseBody stream = outputStream -> objectMapper.writeValue(outputStream, response);
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(stream);
    }

    private void writeJsonPart(OutputStream outputStream,
                               String boundary,
                               DownloadResponse downloadResponse) throws IOException {
        writePartHeader(outputStream, boundary);
        outputStream.write(("Content-Type: " + MediaType.APPLICATION_JSON_VALUE + "\r\n").getBytes("UTF-8"));
        outputStream.write("Content-Disposition: inline; name=\"status\"\r\n\r\n".getBytes("UTF-8"));
        outputStream.write(objectMapper.writeValueAsBytes(downloadResponse));
        outputStream.write("\r\n".getBytes("UTF-8"));
    }

    private void writeFilePart(OutputStream outputStream, String boundary, File file) throws IOException {
        writePartHeader(outputStream, boundary);
        String contentType = Files.probeContentType(file.toPath());
        if (contentType == null) {
            contentType = MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }

        outputStream.write(("Content-Type: " + contentType + "\r\n").getBytes("UTF-8"));
        outputStream.write(("Content-Disposition: attachment; filename=\"" + file.getName() + "\"\r\n\r\n").getBytes("UTF-8"));

        byte[] buffer = new byte[8192];
        try (BufferedInputStream inputStream = new BufferedInputStream(Files.newInputStream(file.toPath()))) {
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }
        }
        outputStream.write("\r\n".getBytes("UTF-8"));
    }

    private void writePartHeader(OutputStream outputStream, String boundary) throws IOException {
        outputStream.write(("--" + boundary + "\r\n").getBytes("UTF-8"));
    }

    private void closeMultipart(OutputStream outputStream, String boundary) throws IOException {
        outputStream.write(("--" + boundary + "--").getBytes("UTF-8"));
        outputStream.flush();
    }

}
