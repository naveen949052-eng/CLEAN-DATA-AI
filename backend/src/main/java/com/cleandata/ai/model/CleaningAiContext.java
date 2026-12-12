package com.cleandata.ai.model;

import java.util.List;

public record CleaningAiContext(
        String originalDatasetId,
        String cleanedDatasetId,
        int originalQualityScore,
        String originalQualityCategory,
        int cleanedQualityScore,
        String cleanedQualityCategory,
        int modifiedCells,
        int removedRows,
        boolean historyAvailable,
        List<CleaningHistoryEntry> history
) {}
