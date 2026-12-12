package com.cleandata.ai.model;

import java.time.Instant;

public record CleaningHistoryEntry(
        String operation,
        String column,
        int modifiedCells,
        int removedRows,
        Instant timestamp,
        String summary
) {}
