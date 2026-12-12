package com.cleandata.ai.controller;

import java.io.IOException;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.cleandata.ai.model.ApiResponse;
import com.cleandata.ai.service.CleanedDatasetNotFoundException;
import com.cleandata.ai.service.DatasetExportService;
import com.cleandata.ai.service.DatasetNotFoundException;
import com.cleandata.ai.service.ReportService;

@RestController
@RequestMapping("/api/datasets")
public class DatasetDownloadController {

    private final DatasetExportService exportService;
    private final ReportService reportService;

    public DatasetDownloadController(DatasetExportService exportService, ReportService reportService) {
        this.exportService = exportService;
        this.reportService = reportService;
    }

    @GetMapping("/{datasetId}/cleaned/download")
    public ResponseEntity<StreamingResponseBody> downloadCleaned(
            @PathVariable String datasetId, @RequestParam String format) {
        DatasetExportService.ExportDescriptor descriptor =
                exportService.prepare(datasetId, format);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(descriptor.mediaType());
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(descriptor.filename()).build());
        return ResponseEntity.ok().headers(headers).body(exportService.stream(descriptor));
    }

    @GetMapping("/{datasetId}/report/pdf")
    public ResponseEntity<StreamingResponseBody> downloadReport(@PathVariable String datasetId) {
        String filename = reportService.reportFilename(datasetId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        StreamingResponseBody body = output -> reportService.writePdf(datasetId, output);
        return ResponseEntity.ok().headers(headers).body(body);
    }

    @ExceptionHandler(CleanedDatasetNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingCleaned(
            CleanedDatasetNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(exception.getMessage()));
    }

    @ExceptionHandler(DatasetNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(DatasetNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(exception.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(ApiResponse.error(exception.getMessage()));
    }

    @ExceptionHandler(IOException.class)
    public ResponseEntity<ApiResponse<Void>> handleProcessingError(IOException exception) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("The requested file could not be generated."));
    }
}
