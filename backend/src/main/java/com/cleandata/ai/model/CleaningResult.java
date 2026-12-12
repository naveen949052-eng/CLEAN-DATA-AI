package com.cleandata.ai.model;

import java.util.List;

public record CleaningResult(
        String originalDatasetId,
        String cleanedDatasetId,
        String cleanedFileName,
        String fileFormat,
        DatasetPreview originalPreview,
        DatasetPreview cleanedPreview,
        int originalRowCount,
        int cleanedRowCount,
        int removedRows,
        int modifiedCells,
        List<CleaningHistoryEntry> history,
        DataQualityAnalysis remainingAnalysis
) {}
