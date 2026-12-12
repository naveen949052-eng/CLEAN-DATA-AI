package com.cleandata.ai.model;

import java.time.Instant;

public record DataQualityReportData(
        String originalDatasetId,
        String originalFileName,
        String fileFormat,
        Instant generatedAt,
        DatasetPreview originalPreview,
        DataQualityAnalysis originalAnalysis,
        CleaningResult cleaningResult,
        DataQualityAnalysis cleanedAnalysis,
        DatasetComparison comparison
) {}
