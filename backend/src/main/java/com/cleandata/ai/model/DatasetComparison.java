package com.cleandata.ai.model;

public record DatasetComparison(
        String originalDatasetId,
        String cleanedDatasetId,
        ComparisonMetric originalRowCount,
        ComparisonMetric cleanedRowCount,
        ComparisonMetric originalColumnCount,
        ComparisonMetric cleanedColumnCount,
        ComparisonMetric missingValues,
        ComparisonMetric duplicateRows,
        ComparisonMetric invalidValues,
        ComparisonMetric outliers,
        ComparisonMetric qualityScore,
        int modifiedCells,
        int removedRows,
        int issuesResolved,
        int issuesRemaining,
        int scoreDifference
) {
    public record ComparisonMetric(int originalValue, int cleanedValue) {}
}
