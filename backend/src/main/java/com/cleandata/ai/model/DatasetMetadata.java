package com.cleandata.ai.model;

import java.util.List;

public record DatasetMetadata(
        String datasetId,
        String fileName,
        String fileType,
        int totalRows,
        int totalColumns,
        long fileSize,
        String fileSizeDisplay,
        int previewLimit,
        String status,
        boolean cleaned
) {
    public static DatasetMetadata fromPreview(DatasetPreview preview, boolean cleaned) {
        return new DatasetMetadata(
                preview.datasetId(),
                preview.fileName(),
                preview.fileFormat(),
                preview.totalRows(),
                preview.totalColumns(),
                preview.fileSize(),
                preview.fileSizeDisplay(),
                20,
                cleaned ? "CLEANED" : preview.status(),
                cleaned);
    }

    public static String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
