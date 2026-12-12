package com.cleandata.ai.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.cleandata.ai.model.DatasetMetadata;
import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.processor.CsvProcessor;
import com.cleandata.ai.processor.ExcelProcessor;

@Service
public class DatasetService {

    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024;
    private final CsvProcessor csvProcessor;
    private final ExcelProcessor excelProcessor;
    private final FileStorageService fileStorageService;
    private final Map<String, DatasetPreview> previews = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, Path> storedPaths = Collections.synchronizedMap(new LinkedHashMap<>());
    private final java.util.Set<String> cleanedDatasetIds =
            Collections.synchronizedSet(new java.util.HashSet<>());

    public DatasetService(CsvProcessor csvProcessor, ExcelProcessor excelProcessor,
                         FileStorageService fileStorageService) {
        this.csvProcessor = csvProcessor;
        this.excelProcessor = excelProcessor;
        this.fileStorageService = fileStorageService;
    }

    public DatasetPreview upload(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("The uploaded file is empty.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("The file exceeds the maximum allowed size of 10 MB.");
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || originalName.isBlank()) {
            throw new IllegalArgumentException("The file name is missing.");
        }

        String extension = getExtension(originalName);
        if (!List.of(".csv", ".xlsx", ".xls").contains(extension)) {
            throw new IllegalArgumentException("Unsupported file format. Please upload CSV, XLSX or XLS.");
        }

        UUID datasetId = UUID.randomUUID();
        FileStorageService.StoredFile storedFile = fileStorageService.store(file, datasetId, extension);
        DatasetPreview preview;

        try (InputStream input = Files.newInputStream(storedFile.path())) {
            if (".csv".equals(extension)) {
                preview = csvProcessor.process(datasetId.toString(), storedFile.safeName(),
                        file.getSize(), input);
            } else {
                String format = ".xlsx".equals(extension) ? "XLSX" : "XLS";
                preview = excelProcessor.process(datasetId.toString(), storedFile.safeName(),
                        format, file.getSize(), input);
            }
        } catch (IOException | RuntimeException exception) {
            fileStorageService.delete(storedFile.path());
            throw exception;
        }

        previews.put(datasetId.toString(), preview);
        storedPaths.put(datasetId.toString(), storedFile.path());
        return preview;
    }

    public DatasetPreview getPreview(String datasetId) {
        if (datasetId == null || datasetId.isBlank() || datasetId.length() > 128
                || !datasetId.matches("[A-Za-z0-9_-]+")) {
            throw new DatasetNotFoundException(datasetId);
        }
        DatasetPreview preview = previews.get(datasetId);
        if (preview == null) {
            throw new DatasetNotFoundException(datasetId);
        }
        return preview;
    }

    public Path getStoredPath(String datasetId) {
        getPreview(datasetId);
        Path path = storedPaths.get(datasetId);
        if (path == null || !Files.isRegularFile(path)) {
            throw new DatasetNotFoundException(datasetId);
        }
        return path;
    }

    public void registerCleanedDataset(DatasetPreview preview, Path cleanedPath) {
        previews.put(preview.datasetId(), preview);
        storedPaths.put(preview.datasetId(), cleanedPath);
        cleanedDatasetIds.add(preview.datasetId());
    }

    public boolean isCleanedDataset(String datasetId) {
        synchronized (cleanedDatasetIds) {
            return cleanedDatasetIds.contains(datasetId);
        }
    }

    public List<DatasetMetadata> listDatasets() {
        synchronized (previews) {
            List<DatasetMetadata> result = new ArrayList<>();
            for (DatasetPreview preview : previews.values()) {
                result.add(DatasetMetadata.fromPreview(preview,
                        cleanedDatasetIds.contains(preview.datasetId())));
            }
            Collections.reverse(result);
            return result;
        }
    }

    public int totalRowsProcessed() {
        synchronized (previews) {
            return previews.values().stream().mapToInt(DatasetPreview::totalRows).sum();
        }
    }

    public List<DatasetMetadata> listOriginalDatasets() {
        synchronized (previews) {
            List<DatasetMetadata> result = new ArrayList<>();
            for (DatasetPreview preview : previews.values()) {
                if (!cleanedDatasetIds.contains(preview.datasetId())) {
                    result.add(DatasetMetadata.fromPreview(preview, false));
                }
            }
            Collections.reverse(result);
            return result;
        }
    }

    public int totalOriginalRowsProcessed() {
        synchronized (previews) {
            return previews.values().stream()
                    .filter(preview -> !cleanedDatasetIds.contains(preview.datasetId()))
                    .mapToInt(DatasetPreview::totalRows)
                    .sum();
        }
    }

    private String getExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0) return "";
        return fileName.substring(dot).toLowerCase(Locale.ROOT);
    }
}
