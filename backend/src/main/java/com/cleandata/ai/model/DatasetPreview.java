package com.cleandata.ai.model;

import java.util.List;

public record DatasetPreview(
        String datasetId,
        String fileName,
        String fileFormat,
        int totalRows,
        int totalColumns,
        long fileSize,
        String fileSizeDisplay,
        List<String> columnHeaders,
        List<List<String>> records,
        String status
) {}
