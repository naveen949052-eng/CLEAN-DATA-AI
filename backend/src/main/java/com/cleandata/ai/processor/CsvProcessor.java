package com.cleandata.ai.processor;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.model.DatasetData;

@Component
public class CsvProcessor {

    public DatasetData readData(InputStream inputStream) throws IOException {
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setIgnoreEmptyLines(true)
                .setTrim(false)
                .build();
        try (CSVParser parser = format.parse(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            List<CSVRecord> parsedRecords = parser.stream().toList();
            if (parsedRecords.isEmpty()) {
                throw new IOException("The CSV file is empty or has no header row.");
            }
            CSVRecord headerRecord = parsedRecords.get(0);
            int columnCount = headerRecord.size();
            List<String> headers = new ArrayList<>();
            for (int i = 0; i < columnCount; i++) {
                String value = headerRecord.get(i);
                headers.add(value == null || value.isBlank() ? "Column " + (i + 1) : value.trim());
            }
            List<CSVRecord> dataRecords = parsedRecords.subList(1, parsedRecords.size());
            for (CSVRecord record : dataRecords) {
                columnCount = Math.max(columnCount, record.size());
            }
            if (headers.size() < columnCount) {
                for (int i = headers.size(); i < columnCount; i++) {
                    headers.add("Column " + (i + 1));
                }
            }
            List<List<String>> rows = new ArrayList<>();
            for (CSVRecord record : dataRecords) {
                List<String> row = new ArrayList<>();
                for (int column = 0; column < columnCount; column++) {
                    row.add(column < record.size() && record.get(column) != null ? record.get(column) : "");
                }
                rows.add(row);
            }
            return new DatasetData(headers, rows);
        }
    }

    public DatasetPreview process(String datasetId, String fileName, long fileSize, InputStream inputStream) throws IOException {
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setIgnoreEmptyLines(true)
                .setTrim(false)
                .build();

        try (CSVParser parser = format.parse(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            List<CSVRecord> parsedRecords = parser.stream().toList();
            if (parsedRecords.isEmpty()) {
                throw new IOException("The CSV file is empty or has no header row.");
            }

            CSVRecord headerRecord = parsedRecords.get(0);
            int columnCount = headerRecord.size();
            List<String> headers = new ArrayList<>();
            for (int i = 0; i < columnCount; i++) {
                String value = headerRecord.get(i);
                headers.add(value == null || value.isBlank() ? "Column " + (i + 1) : value.trim());
            }

            List<CSVRecord> dataRecords = parsedRecords.subList(1, parsedRecords.size());
            List<List<String>> previewRecords = new ArrayList<>();
            int previewCount = Math.min(20, dataRecords.size());

            for (int i = 0; i < previewCount; i++) {
                CSVRecord record = dataRecords.get(i);
                List<String> row = new ArrayList<>();
                for (int column = 0; column < columnCount; column++) {
                    row.add(column < record.size() && record.get(column) != null ? record.get(column) : "");
                }
                previewRecords.add(row);
            }

            for (CSVRecord record : dataRecords) {
                columnCount = Math.max(columnCount, record.size());
            }
            if (headers.size() < columnCount) {
                for (int i = headers.size(); i < columnCount; i++) {
                    headers.add("Column " + (i + 1));
                }
            }

            return new DatasetPreview(datasetId, fileName, "CSV", dataRecords.size(),
                    columnCount, fileSize, fileSizeDisplay(fileSize), headers, previewRecords, "UPLOADED");
        }
    }

    private String fileSizeDisplay(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
