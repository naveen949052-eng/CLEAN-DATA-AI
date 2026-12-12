package com.cleandata.ai.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.cleandata.ai.model.DatasetData;
import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.processor.CsvProcessor;
import com.cleandata.ai.processor.ExcelProcessor;

@Service
public class DatasetExportService {

    private final DatasetService datasetService;
    private final CleaningService cleaningService;
    private final CsvProcessor csvProcessor;
    private final ExcelProcessor excelProcessor;

    public DatasetExportService(DatasetService datasetService, CleaningService cleaningService,
                                CsvProcessor csvProcessor, ExcelProcessor excelProcessor) {
        this.datasetService = datasetService;
        this.cleaningService = cleaningService;
        this.csvProcessor = csvProcessor;
        this.excelProcessor = excelProcessor;
    }

    public ExportDescriptor prepare(String datasetId, String requestedFormat) {
        String format = normalizeFormat(requestedFormat);
        String cleanedId = resolveCleanedDatasetId(datasetId);
        DatasetPreview preview = datasetService.getPreview(cleanedId);
        String filename = safeFilename(preview.fileName(), format);
        MediaType mediaType = switch (format) {
            case "csv" -> new MediaType("text", "csv");
            case "xlsx" -> MediaType.parseMediaType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            case "xls" -> MediaType.parseMediaType("application/vnd.ms-excel");
            default -> throw new IllegalArgumentException("Unsupported export format.");
        };
        return new ExportDescriptor(cleanedId, preview, filename, mediaType);
    }

    public StreamingResponseBody stream(ExportDescriptor descriptor) {
        return output -> {
            DatasetPreview preview = descriptor.preview();
            String requestedFormat = extensionFromFilename(descriptor.filename());
            if (preview.fileFormat().equalsIgnoreCase(requestedFormat)) {
                copyStoredFile(descriptor.cleanedDatasetId(), output);
                return;
            }
            DatasetData data = readDataset(descriptor.cleanedDatasetId(), preview);
            writeConverted(data, requestedFormat, output);
        };
    }

    public String resolveCleanedDatasetId(String datasetId) {
        try {
            cleaningService.getCleanedResult(datasetId);
            return datasetId;
        } catch (DatasetNotFoundException exception) {
            var result = cleaningService.findLatestCleanedResult(datasetId);
            if (result == null) throw new CleanedDatasetNotFoundException(datasetId);
            return result.cleanedDatasetId();
        }
    }

    private String normalizeFormat(String requestedFormat) {
        if (requestedFormat == null) {
            throw new IllegalArgumentException("Export format is required.");
        }
        String format = requestedFormat.trim().toLowerCase(Locale.ROOT);
        if (!List.of("csv", "xlsx", "xls").contains(format)) {
            throw new IllegalArgumentException("Unsupported export format. Use csv, xlsx or xls.");
        }
        return format;
    }

    private DatasetData readDataset(String datasetId, DatasetPreview preview) throws IOException {
        Path path = datasetService.getStoredPath(datasetId);
        try (InputStream input = Files.newInputStream(path)) {
            return "CSV".equals(preview.fileFormat())
                    ? csvProcessor.readData(input)
                    : excelProcessor.readData(input);
        }
    }

    private void copyStoredFile(String datasetId, OutputStream output) throws IOException {
        Path path = datasetService.getStoredPath(datasetId);
        try (InputStream input = Files.newInputStream(path)) {
            input.transferTo(output);
        }
        output.flush();
    }

    private void writeConverted(DatasetData data, String format, OutputStream output)
            throws IOException {
        if ("csv".equals(format)) {
            try (CSVPrinter printer = new CSVPrinter(
                    new java.io.OutputStreamWriter(output, StandardCharsets.UTF_8),
                    CSVFormat.DEFAULT)) {
                printer.printRecord(data.headers());
                for (List<String> row : data.rows()) printer.printRecord(row);
            }
            return;
        }

        Workbook workbook = "xls".equals(format) ? new HSSFWorkbook() : new XSSFWorkbook();
        try (workbook) {
            Sheet sheet = workbook.createSheet("Cleaned Data");
            Row headerRow = sheet.createRow(0);
            for (int column = 0; column < data.headers().size(); column++) {
                headerRow.createCell(column).setCellValue(data.headers().get(column));
            }
            for (int rowIndex = 0; rowIndex < data.rows().size(); rowIndex++) {
                Row row = sheet.createRow(rowIndex + 1);
                List<String> values = data.rows().get(rowIndex);
                for (int column = 0; column < data.headers().size(); column++) {
                    String value = column < values.size() ? values.get(column) : "";
                    if (value != null && !value.isBlank()) {
                        row.createCell(column).setCellValue(value);
                    }
                }
            }
            workbook.write(output);
        }
    }

    private String extensionFromFilename(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String safeFilename(String originalName, String format) {
        String base = originalName == null ? "cleaned_dataset" : originalName;
        base = base.replace("\\", "/");
        base = base.substring(base.lastIndexOf('/') + 1);
        int dot = base.lastIndexOf('.');
        if (dot >= 0) base = base.substring(0, dot);
        base = base.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("_+", "_");
        base = base.replaceAll("^[._-]+|[._-]+$", "");
        if (base.isBlank()) base = "cleaned_dataset";
        return base + "." + format;
    }

    public record ExportDescriptor(String cleanedDatasetId, DatasetPreview preview,
                                   String filename, MediaType mediaType) {}
}
