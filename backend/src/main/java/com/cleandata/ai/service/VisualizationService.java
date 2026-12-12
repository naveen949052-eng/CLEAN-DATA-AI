package com.cleandata.ai.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.cleandata.ai.model.ColumnAnalysis;
import com.cleandata.ai.model.ColumnStatistics;
import com.cleandata.ai.model.CleaningResult;
import com.cleandata.ai.model.DataQualityAnalysis;
import com.cleandata.ai.model.DatasetComparison;
import com.cleandata.ai.model.DatasetData;
import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.model.VisualizationSummary;
import com.cleandata.ai.processor.CsvProcessor;
import com.cleandata.ai.processor.ExcelProcessor;

@Service
public class VisualizationService {

    private static final Pattern NUMBER_PATTERN =
            Pattern.compile("^-?(?:\\d+(?:\\.\\d*)?|\\.\\d+)$");

    private final DatasetService datasetService;
    private final DataQualityService dataQualityService;
    private final CleaningService cleaningService;
    private final CsvProcessor csvProcessor;
    private final ExcelProcessor excelProcessor;

    public VisualizationService(DatasetService datasetService, DataQualityService dataQualityService,
                                CleaningService cleaningService, CsvProcessor csvProcessor,
                                ExcelProcessor excelProcessor) {
        this.datasetService = datasetService;
        this.dataQualityService = dataQualityService;
        this.cleaningService = cleaningService;
        this.csvProcessor = csvProcessor;
        this.excelProcessor = excelProcessor;
    }

    public VisualizationSummary visualize(String datasetId) throws IOException {
        DatasetPreview preview = datasetService.getPreview(datasetId);
        DataQualityAnalysis analysis = dataQualityService.analyze(datasetId);

        List<VisualizationSummary.ColumnMetric> missing = new ArrayList<>();
        List<VisualizationSummary.ColumnMetric> invalid = new ArrayList<>();
        List<VisualizationSummary.ColumnMetric> outliers = new ArrayList<>();
        for (ColumnAnalysis column : analysis.columnAnalysis()) {
            missing.add(new VisualizationSummary.ColumnMetric(column.columnName(), column.missingCount()));
            invalid.add(new VisualizationSummary.ColumnMetric(column.columnName(), column.invalidCount()));
            outliers.add(new VisualizationSummary.ColumnMetric(column.columnName(),
                    column.outlier().applicable() ? column.outlier().count() : 0));
        }

        int duplicateRows = analysis.duplicateRows();
        int uniqueRows = Math.max(0, analysis.totalRows() - duplicateRows);
        return new VisualizationSummary(
                datasetId, preview.fileName(), analysis.totalRows(), analysis.totalColumns(),
                duplicateRows, uniqueRows, analysis.totalMissingValues(),
                analysis.invalidValues(), analysis.outliers(), analysis.qualityScore(),
                analysis.qualityCategory(), missing, invalid, outliers);
    }

    public ColumnStatistics columnStatistics(String datasetId, String columnName) throws IOException {
        DatasetPreview preview = datasetService.getPreview(datasetId);
        int columnIndex = findColumn(preview.columnHeaders(), columnName);
        DatasetData data = readData(preview, datasetId);

        List<String> values = new ArrayList<>();
        List<Double> numericValues = new ArrayList<>();
        int missing = 0;
        for (List<String> row : data.rows()) {
            String value = columnIndex < row.size() ? row.get(columnIndex) : "";
            if (value == null || value.isBlank()) {
                missing++;
                continue;
            }
            String trimmed = value.trim();
            values.add(trimmed);
            Double number = parseNumber(trimmed);
            if (number != null) numericValues.add(number);
        }

        Map<String, Integer> frequencies = new LinkedHashMap<>();
        for (String value : values) {
            frequencies.merge(value, 1, Integer::sum);
        }
        int unique = frequencies.size();
        int duplicateValues = Math.max(0, values.size() - unique);
        boolean numeric = !numericValues.isEmpty()
                && numericValues.size() >= Math.max(1, values.size() / 2);

        Double minimum = null;
        Double maximum = null;
        Double average = null;
        Double median = null;
        if (numeric) {
            Collections.sort(numericValues);
            minimum = numericValues.get(0);
            maximum = numericValues.get(numericValues.size() - 1);
            average = numericValues.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            int middle = numericValues.size() / 2;
            median = numericValues.size() % 2 == 0
                    ? (numericValues.get(middle - 1) + numericValues.get(middle)) / 2.0
                    : numericValues.get(middle);
        }

        List<ColumnStatistics.CategoryCount> frequent = new ArrayList<>();
        if (!numeric) {
            List<Map.Entry<String, Integer>> ordered = new ArrayList<>(frequencies.entrySet());
            ordered.sort((left, right) -> Integer.compare(right.getValue(), left.getValue()));
            int categoryLimit = Math.min(8, ordered.size());
            int otherCount = 0;
            for (int i = 0; i < ordered.size(); i++) {
                if (i < categoryLimit) {
                    frequent.add(new ColumnStatistics.CategoryCount(
                            ordered.get(i).getKey(), ordered.get(i).getValue()));
                } else {
                    otherCount += ordered.get(i).getValue();
                }
            }
            if (otherCount > 0) {
                frequent.add(new ColumnStatistics.CategoryCount("Other", otherCount));
            }
        }

        String dataType = numeric ? "NUMERIC"
                : looksDate(preview.columnHeaders().get(columnIndex), values) ? "DATE"
                : "TEXT_OR_CATEGORICAL";
        return new ColumnStatistics(
                preview.columnHeaders().get(columnIndex), dataType,
                values.size() + missing, missing, unique, duplicateValues,
                roundIfNeeded(minimum), roundIfNeeded(maximum),
                roundIfNeeded(average), roundIfNeeded(median), frequent);
    }

    public DatasetComparison compare(String originalDatasetId, String cleanedDatasetId)
            throws IOException {
        CleaningResult result;
        try {
            result = cleaningService.getCleanedResult(cleanedDatasetId);
        } catch (DatasetNotFoundException exception) {
            throw exception;
        }
        if (!result.originalDatasetId().equals(originalDatasetId)) {
            throw new IllegalArgumentException("The cleaned dataset does not belong to the original dataset.");
        }

        DataQualityAnalysis original = dataQualityService.analyze(originalDatasetId);
        DataQualityAnalysis cleaned = dataQualityService.analyze(cleanedDatasetId);

        int issuesOriginal = countIssueTypes(original);
        int issuesRemaining = countIssueTypes(cleaned);
        int issuesResolved = Math.max(0, issuesOriginal - issuesRemaining);
        int scoreDifference = cleaned.qualityScore() - original.qualityScore();

        return new DatasetComparison(
                originalDatasetId, cleanedDatasetId,
                new DatasetComparison.ComparisonMetric(original.totalRows(), original.totalRows()),
                new DatasetComparison.ComparisonMetric(result.originalRowCount(), result.cleanedRowCount()),
                new DatasetComparison.ComparisonMetric(original.totalColumns(), original.totalColumns()),
                new DatasetComparison.ComparisonMetric(original.totalColumns(), cleaned.totalColumns()),
                new DatasetComparison.ComparisonMetric(original.totalMissingValues(), cleaned.totalMissingValues()),
                new DatasetComparison.ComparisonMetric(original.duplicateRows(), cleaned.duplicateRows()),
                new DatasetComparison.ComparisonMetric(original.invalidValues(), cleaned.invalidValues()),
                new DatasetComparison.ComparisonMetric(original.outliers(), cleaned.outliers()),
                new DatasetComparison.ComparisonMetric(original.qualityScore(), cleaned.qualityScore()),
                result.modifiedCells(), result.removedRows(),
                issuesResolved, issuesRemaining, scoreDifference);
    }

    private int countIssueTypes(DataQualityAnalysis analysis) {
        return analysis.issues().size();
    }

    private DatasetData readData(DatasetPreview preview, String datasetId) throws IOException {
        Path path = datasetService.getStoredPath(datasetId);
        try (InputStream input = Files.newInputStream(path)) {
            return "CSV".equals(preview.fileFormat())
                    ? csvProcessor.readData(input)
                    : excelProcessor.readData(input);
        }
    }

    private int findColumn(List<String> headers, String columnName) {
        if (columnName == null || columnName.isBlank()) {
            throw new IllegalArgumentException("Column name is required.");
        }
        for (int i = 0; i < headers.size(); i++) {
            if (headers.get(i).equalsIgnoreCase(columnName.trim())) return i;
        }
        throw new IllegalArgumentException("Unknown column: " + columnName);
    }

    private Double parseNumber(String value) {
        String normalized = value.replace(",", "").replace("$", "").trim();
        if (!NUMBER_PATTERN.matcher(normalized).matches()) return null;
        try {
            return Double.parseDouble(normalized);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private boolean looksDate(String columnName, List<String> values) {
        if (!columnName.toLowerCase(Locale.ROOT).contains("date")) return false;
        int dateLike = 0;
        for (String value : values) {
            if (value.matches("\\d{4}-\\d{1,2}-\\d{1,2}")
                    || value.matches("\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}")) {
                dateLike++;
            }
        }
        return dateLike > 0 && dateLike * 2 >= values.size();
    }

    private Double roundIfNeeded(Double value) {
        return value == null ? null : Math.round(value * 100.0) / 100.0;
    }
}
