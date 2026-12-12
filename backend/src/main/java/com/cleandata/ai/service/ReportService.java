package com.cleandata.ai.service;

import java.io.IOException;
import java.io.OutputStream;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.cleandata.ai.model.DataQualityAnalysis;
import com.cleandata.ai.model.DataQualityReportData;
import com.cleandata.ai.model.DatasetComparison;
import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.model.CleaningResult;

@Service
public class ReportService {

    private final DatasetService datasetService;
    private final DataQualityService dataQualityService;
    private final CleaningService cleaningService;
    private final VisualizationService visualizationService;
    private final PdfReportGenerator pdfReportGenerator;

    public ReportService(DatasetService datasetService, DataQualityService dataQualityService,
                         CleaningService cleaningService, VisualizationService visualizationService,
                         PdfReportGenerator pdfReportGenerator) {
        this.datasetService = datasetService;
        this.dataQualityService = dataQualityService;
        this.cleaningService = cleaningService;
        this.visualizationService = visualizationService;
        this.pdfReportGenerator = pdfReportGenerator;
    }

    public void writePdf(String datasetId, OutputStream output) throws IOException {
        CleaningResult cleaningResult = null;
        String originalDatasetId = datasetId;
        try {
            cleaningResult = cleaningService.getCleanedResult(datasetId);
            originalDatasetId = cleaningResult.originalDatasetId();
        } catch (DatasetNotFoundException exception) {
            datasetService.getPreview(datasetId);
            cleaningResult = cleaningService.findLatestCleanedResult(datasetId);
        }

        DatasetPreview originalPreview = datasetService.getPreview(originalDatasetId);
        DataQualityAnalysis originalAnalysis = dataQualityService.analyze(originalDatasetId);
        DataQualityAnalysis cleanedAnalysis = null;
        DatasetComparison comparison = null;
        if (cleaningResult != null) {
            cleanedAnalysis = dataQualityService.analyze(cleaningResult.cleanedDatasetId());
            comparison = visualizationService.compare(originalDatasetId,
                    cleaningResult.cleanedDatasetId());
        }

        DataQualityReportData reportData = new DataQualityReportData(
                originalDatasetId, originalPreview.fileName(), originalPreview.fileFormat(),
                Instant.now(), originalPreview, originalAnalysis, cleaningResult,
                cleanedAnalysis, comparison);
        pdfReportGenerator.generate(reportData, output);
    }

    public String reportFilename(String datasetId) {
        DatasetPreview preview = datasetService.getPreview(datasetId);
        String name = preview.fileName();
        int dot = name.lastIndexOf('.');
        String base = dot >= 0 ? name.substring(0, dot) : name;
        base = base.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("_+", "_");
        base = base.replaceAll("^[._-]+|[._-]+$", "");
        if (base.isBlank()) base = "dataset";
        return base + "-quality-report.pdf";
    }
}
