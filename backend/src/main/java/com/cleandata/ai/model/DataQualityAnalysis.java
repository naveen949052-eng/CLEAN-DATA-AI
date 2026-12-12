package com.cleandata.ai.model;

import java.util.List;

public record DataQualityAnalysis(
        String datasetId,
        String fileName,
        String fileFormat,
        int totalRows,
        int totalColumns,
        int totalMissingValues,
        double missingPercentage,
        int duplicateRows,
        double duplicatePercentage,
        List<Integer> duplicateRowNumbers,
        int invalidValues,
        int inconsistentValues,
        int outliers,
        int qualityScore,
        String qualityCategory,
        QualityImpact impact,
        List<ColumnAnalysis> columnAnalysis,
        List<QualityIssue> issues,
        List<String> recommendations,
        String scoringMethod
) {
    public record QualityImpact(
            double missingImpact,
            double duplicateImpact,
            double invalidImpact,
            double inconsistentImpact,
            double outlierImpact
    ) {}
}
