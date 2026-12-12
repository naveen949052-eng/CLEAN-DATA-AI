package com.cleandata.ai.model;

import java.util.List;

public record DatasetAiContext(
        String datasetId,
        String fileName,
        String fileFormat,
        int rowCount,
        int columnCount,
        List<String> columns,
        List<String> detectedDataTypes,
        int qualityScore,
        String qualityCategory,
        int missingValues,
        int duplicateRows,
        int invalidValues,
        int inconsistentValues,
        int outliers,
        List<String> issueSummaries,
        List<String> limitedExamples,
        CleaningAiContext cleaning
) {}
