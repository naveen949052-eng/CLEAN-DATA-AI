package com.cleandata.ai.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.cleandata.ai.model.ColumnAnalysis;
import com.cleandata.ai.model.CleaningAiContext;
import com.cleandata.ai.model.CleaningResult;
import com.cleandata.ai.model.DataQualityAnalysis;
import com.cleandata.ai.model.DatasetAiContext;
import com.cleandata.ai.model.DatasetData;
import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.model.QualityIssue;
import com.cleandata.ai.processor.CsvProcessor;
import com.cleandata.ai.processor.ExcelProcessor;

@Component
public class DatasetContextBuilder {

    private static final Pattern NUMBER_PATTERN =
            Pattern.compile("^-?(?:\\d+(?:\\.\\d*)?|\\.\\d+)$");

    private final DatasetService datasetService;
    private final DataQualityService dataQualityService;
    private final CsvProcessor csvProcessor;
    private final ExcelProcessor excelProcessor;
    private final CleaningService cleaningService;

    public DatasetContextBuilder(DatasetService datasetService, DataQualityService dataQualityService,
                                 CsvProcessor csvProcessor, ExcelProcessor excelProcessor,
                                 CleaningService cleaningService) {
        this.datasetService = datasetService;
        this.dataQualityService = dataQualityService;
        this.csvProcessor = csvProcessor;
        this.excelProcessor = excelProcessor;
        this.cleaningService = cleaningService;
    }

    public DatasetAiContext build(String datasetId) throws IOException {
        DatasetPreview preview = datasetService.getPreview(datasetId);
        DataQualityAnalysis analysis = dataQualityService.analyze(datasetId);
        List<String> types = new ArrayList<>();
        Path path = datasetService.getStoredPath(datasetId);

        try (InputStream input = Files.newInputStream(path)) {
            DatasetData data = "CSV".equals(preview.fileFormat())
                    ? csvProcessor.readData(input)
                    : excelProcessor.readData(input);
            for (int column = 0; column < data.headers().size(); column++) {
                types.add(detectType(data.headers().get(column), data.rows(), column));
            }
        }

        List<String> issueSummaries = new ArrayList<>();
        for (QualityIssue issue : analysis.issues()) {
            issueSummaries.add(issue.type() + " in " + issue.columnName()
                    + ": " + issue.description());
        }
        if (issueSummaries.size() > 12) {
            issueSummaries = issueSummaries.subList(0, 12);
        }

        CleaningAiContext cleaning = null;
        if (datasetService.isCleanedDataset(datasetId)) {
            CleaningResult result = cleaningService.findCleanedResult(datasetId);
            if (result == null) {
                cleaning = new CleaningAiContext(
                        null, datasetId, 0, "", analysis.qualityScore(),
                        analysis.qualityCategory(), 0, 0, false, List.of());
            } else {
                DataQualityAnalysis originalAnalysis =
                        dataQualityService.analyze(result.originalDatasetId());
                cleaning = new CleaningAiContext(
                        result.originalDatasetId(), datasetId,
                        originalAnalysis.qualityScore(), originalAnalysis.qualityCategory(),
                        analysis.qualityScore(), analysis.qualityCategory(),
                        result.modifiedCells(), result.removedRows(),
                        !result.history().isEmpty(), List.copyOf(result.history()));
            }
        }

        return new DatasetAiContext(
                datasetId, preview.fileName(), preview.fileFormat(),
                preview.totalRows(), preview.totalColumns(),
                preview.columnHeaders(), types,
                analysis.qualityScore(), analysis.qualityCategory(),
                analysis.totalMissingValues(), analysis.duplicateRows(),
                analysis.invalidValues(), analysis.inconsistentValues(),
                analysis.outliers(), issueSummaries, List.of(), cleaning);
    }

    private String detectType(String columnName, List<List<String>> rows, int columnIndex) {
        int numeric = 0;
        int text = 0;
        int date = 0;
        for (List<String> row : rows) {
            String value = columnIndex < row.size() ? row.get(columnIndex) : "";
            if (value == null || value.isBlank()) continue;
            if (NUMBER_PATTERN.matcher(value.trim().replace(",", "").replace("$", "")).matches()) {
                numeric++;
            } else if (columnName.toLowerCase(Locale.ROOT).contains("date")
                    && value.matches("\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}")) {
                date++;
            } else {
                text++;
            }
        }
        if (numeric > 0 && text == 0) return "NUMERIC";
        if (date > 0 && text == 0) return "DATE";
        if (numeric > 0) return "MIXED_NUMERIC_TEXT";
        return "TEXT_OR_CATEGORICAL";
    }
}
