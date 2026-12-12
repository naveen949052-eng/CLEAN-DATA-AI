package com.cleandata.ai.model;

import java.util.List;

public record ColumnAnalysis(
        String columnName,
        int columnIndex,
        int missingCount,
        double missingPercentage,
        int invalidCount,
        int inconsistentCount,
        List<String> invalidExamples,
        List<String> inconsistentExamples,
        OutlierAnalysis outlier
) {}
