package com.cleandata.ai.controller;

import java.io.IOException;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import com.cleandata.ai.model.ApiResponse;
import com.cleandata.ai.model.DatasetMetadata;
import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.service.DatasetNotFoundException;
import com.cleandata.ai.service.DatasetService;
import com.cleandata.ai.service.DataQualityService;
import com.cleandata.ai.model.DataQualityAnalysis;
import com.cleandata.ai.model.CleaningRequest;
import com.cleandata.ai.model.CleaningResult;
import com.cleandata.ai.model.CleaningHistoryEntry;
import com.cleandata.ai.service.CleaningService;
import org.springframework.web.bind.annotation.RequestBody;
import com.cleandata.ai.model.ColumnStatistics;
import com.cleandata.ai.model.DatasetComparison;
import com.cleandata.ai.model.VisualizationSummary;
import com.cleandata.ai.service.VisualizationService;

@RestController
@RequestMapping("/api/datasets")
public class DatasetController {

    private final DatasetService datasetService;
    private final DataQualityService dataQualityService;
    private final CleaningService cleaningService;
    private final VisualizationService visualizationService;

    public DatasetController(DatasetService datasetService, DataQualityService dataQualityService,
                             CleaningService cleaningService, VisualizationService visualizationService) {
        this.datasetService = datasetService;
        this.dataQualityService = dataQualityService;
        this.cleaningService = cleaningService;
        this.visualizationService = visualizationService;
    }

    @PostMapping("/upload")
    public ResponseEntity<ApiResponse<DatasetPreview>> upload(
            @RequestParam("file") MultipartFile file) throws IOException {
        DatasetPreview preview = datasetService.upload(file);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Dataset uploaded and processed successfully.", preview));
    }

    @GetMapping("/{datasetId}/preview")
    public ApiResponse<DatasetPreview> preview(@PathVariable String datasetId) {
        return ApiResponse.success("Dataset preview retrieved successfully.",
                datasetService.getPreview(datasetId));
    }

    @GetMapping("/{datasetId}/analysis")
    public ApiResponse<DataQualityAnalysis> analysis(@PathVariable String datasetId) throws IOException {
        return ApiResponse.success("Data quality analysis completed.",
                dataQualityService.analyze(datasetId));
    }

    @GetMapping("/{datasetId}/visualization")
    public ApiResponse<VisualizationSummary> visualization(@PathVariable String datasetId) throws IOException {
        return ApiResponse.success("Dataset visualization summary retrieved.",
                visualizationService.visualize(datasetId));
    }

    @GetMapping("/{datasetId}/columns/{columnName}/statistics")
    public ApiResponse<ColumnStatistics> columnStatistics(@PathVariable String datasetId,
                                                           @PathVariable String columnName) throws IOException {
        return ApiResponse.success("Column statistics retrieved.",
                visualizationService.columnStatistics(datasetId, columnName));
    }

    @GetMapping("/{datasetId}/comparison/{cleanedDatasetId}")
    public ApiResponse<DatasetComparison> comparison(@PathVariable String datasetId,
                                                      @PathVariable String cleanedDatasetId) throws IOException {
        return ApiResponse.success("Before-and-after dataset comparison retrieved.",
                visualizationService.compare(datasetId, cleanedDatasetId));
    }

    @PostMapping("/{datasetId}/clean")
    public ApiResponse<CleaningResult> clean(@PathVariable String datasetId,
                                             @RequestBody CleaningRequest request) throws IOException {
        return ApiResponse.success("Cleaning operations completed.",
                cleaningService.clean(datasetId, request));
    }

    @GetMapping("/{datasetId}/cleaned/preview")
    public ApiResponse<DatasetPreview> cleanedPreview(@PathVariable String datasetId) {
        return ApiResponse.success("Cleaned dataset preview retrieved successfully.",
                datasetService.getPreview(datasetId));
    }

    @GetMapping("/{datasetId}/cleaned")
    public ApiResponse<DatasetPreview> cleanedDataset(@PathVariable String datasetId) {
        return ApiResponse.success("Cleaned dataset retrieved successfully.",
                datasetService.getPreview(datasetId));
    }

    @GetMapping("/{datasetId}/cleaned/history")
    public ApiResponse<List<CleaningHistoryEntry>> cleaningHistory(@PathVariable String datasetId) {
        return ApiResponse.success("Cleaning history retrieved successfully.",
                cleaningService.getHistory(datasetId));
    }

    @GetMapping
    public ApiResponse<List<DatasetMetadata>> listDatasets() {
        return ApiResponse.success("Uploaded datasets retrieved successfully.",
                datasetService.listDatasets());
    }

    @GetMapping("/summary")
    public ApiResponse<DatasetSummary> summary() {
        List<DatasetMetadata> datasets = datasetService.listOriginalDatasets();
        int totalRows = datasetService.totalOriginalRowsProcessed();
        return ApiResponse.success("Dataset summary retrieved successfully.",
                new DatasetSummary(datasets.size(), totalRows, datasets));
    }

    public record DatasetSummary(int totalDatasets, int totalRowsProcessed,
                                 List<DatasetMetadata> recentDatasets) {}

    @ExceptionHandler(DatasetNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(DatasetNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(exception.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(ApiResponse.error(exception.getMessage()));
    }

    @ExceptionHandler({IOException.class, MultipartException.class,
            MaxUploadSizeExceededException.class})
    public ResponseEntity<ApiResponse<Void>> handleProcessingError(Exception exception) {
        String message = exception instanceof IOException
                ? "The uploaded file could not be processed."
                : "The uploaded file could not be processed.";
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(message));
    }
}
