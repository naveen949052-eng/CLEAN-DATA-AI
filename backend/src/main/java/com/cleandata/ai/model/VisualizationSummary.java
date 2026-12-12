package com.cleandata.ai.model;

import java.util.List;

public record VisualizationSummary(
        String datasetId,
        String fileName,
        int totalRows,
        int totalColumns,
        int duplicateRows,
        int uniqueRows,
        int totalMissingValues,
        int totalInvalidValues,
        int totalOutliers,
        int qualityScore,
        String qualityCategory,
        List<ColumnMetric> missingByColumn,
        List<ColumnMetric> invalidByColumn,
        List<ColumnMetric> outliersByColumn
) {
    public record ColumnMetric(String columnName, int value) {}
}
