package com.cleandata.ai.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.springframework.stereotype.Service;

import com.cleandata.ai.model.CleaningHistoryEntry;
import com.cleandata.ai.model.CleaningOperation;
import com.cleandata.ai.model.CleaningRequest;
import com.cleandata.ai.model.CleaningResult;
import com.cleandata.ai.model.DataQualityAnalysis;
import com.cleandata.ai.model.DatasetData;
import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.processor.CsvProcessor;
import com.cleandata.ai.processor.ExcelProcessor;

@Service
public class CleaningService {

    private static final Pattern NUMBER_PATTERN =
            Pattern.compile("^-?(?:\\d+(?:\\.\\d*)?|\\.\\d+)$");
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+$");

    private final DatasetService datasetService;
    private final DataQualityService dataQualityService;
    private final CsvProcessor csvProcessor;
    private final ExcelProcessor excelProcessor;
    private final FileStorageService fileStorageService;
    private final Map<String, List<CleaningHistoryEntry>> history =
            Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, CleaningResult> cleanedResults =
            Collections.synchronizedMap(new LinkedHashMap<>());

    public CleaningService(DatasetService datasetService, DataQualityService dataQualityService,
                           CsvProcessor csvProcessor, ExcelProcessor excelProcessor,
                           FileStorageService fileStorageService) {
        this.datasetService = datasetService;
        this.dataQualityService = dataQualityService;
        this.csvProcessor = csvProcessor;
        this.excelProcessor = excelProcessor;
        this.fileStorageService = fileStorageService;
    }

    public CleaningResult clean(String datasetId, CleaningRequest request) throws IOException {
        DatasetPreview originalPreview = datasetService.getPreview(datasetId);
        if (request == null || request.operations() == null || request.operations().isEmpty()) {
            throw new IllegalArgumentException("At least one cleaning operation is required.");
        }

        DatasetData data;
        Path originalPath = datasetService.getStoredPath(datasetId);
        try (InputStream input = Files.newInputStream(originalPath)) {
            data = "CSV".equals(originalPreview.fileFormat())
                    ? csvProcessor.readData(input)
                    : excelProcessor.readData(input);
        }
        if (data.headers().isEmpty()) {
            throw new IllegalArgumentException("The dataset has no column headers.");
        }

        List<String> headers = new ArrayList<>(data.headers());
        List<List<String>> rows = copyRows(data.rows());
        int originalRows = rows.size();
        int modifiedCells = 0;
        int removedRows = 0;
        List<CleaningHistoryEntry> entries = new ArrayList<>();

        for (CleaningOperation operation : request.operations()) {
            if (operation == null || operation.operation() == null || operation.operation().isBlank()) {
                throw new IllegalArgumentException("Each cleaning operation must include an operation name.");
            }
            String type = operation.operation().trim().toLowerCase(Locale.ROOT).replace('-', '_');
            if (isMissingOperation(type)) {
                CleaningOperationResult result = handleMissing(headers, rows, operation, type);
                modifiedCells += result.modifiedCells();
                removedRows += result.removedRows();
                entries.add(entry(operation, result));
            } else if (isDuplicateOperation(type)) {
                CleaningOperationResult result = removeDuplicates(rows, headers);
                removedRows += result.removedRows();
                entries.add(entry(operation, result));
            } else if (isInvalidOperation(type)) {
                CleaningOperationResult result = handleInvalid(headers, rows, operation, type);
                modifiedCells += result.modifiedCells();
                entries.add(entry(operation, result));
            } else if (isFormatOperation(type)) {
                CleaningOperationResult result = handleFormat(headers, rows, operation, type);
                modifiedCells += result.modifiedCells();
                entries.add(entry(operation, result));
            } else if (isOutlierOperation(type)) {
                CleaningOperationResult result = handleOutliers(headers, rows, operation, type);
                modifiedCells += result.modifiedCells();
                removedRows += result.removedRows();
                entries.add(entry(operation, result));
            } else {
                throw new IllegalArgumentException("Unsupported cleaning operation: " + operation.operation());
            }
        }

        UUID cleanedId = UUID.randomUUID();
        String extension = "." + originalPreview.fileFormat().toLowerCase(Locale.ROOT);
        if ("CSV".equals(originalPreview.fileFormat())) extension = ".csv";
        if ("XLSX".equals(originalPreview.fileFormat())) extension = ".xlsx";
        if ("XLS".equals(originalPreview.fileFormat())) extension = ".xls";

        Path cleanedPath = fileStorageService.createCleanedPath(cleanedId, extension);
        writeCleanedFile(cleanedPath, originalPreview.fileFormat(), headers, rows);

        String cleanedName = "cleaned_" + originalPreview.fileName();
        long cleanedSize = Files.size(cleanedPath);
        DatasetPreview cleanedPreview;
        try (InputStream input = Files.newInputStream(cleanedPath)) {
            cleanedPreview = "CSV".equals(originalPreview.fileFormat())
                    ? csvProcessor.process(cleanedId.toString(), cleanedName, cleanedSize, input)
                    : excelProcessor.process(cleanedId.toString(), cleanedName,
                    originalPreview.fileFormat(), cleanedSize, input);
        }
        datasetService.registerCleanedDataset(cleanedPreview, cleanedPath);

        int cleanedRows = rows.size();
        history.put(cleanedId.toString(), entries);
        DataQualityAnalysis remaining = dataQualityService.analyze(cleanedId.toString());

        CleaningResult result = new CleaningResult(
                datasetId, cleanedId.toString(), cleanedName, originalPreview.fileFormat(),
                originalPreview, cleanedPreview, originalRows, cleanedRows,
                originalRows - cleanedRows, modifiedCells, entries, remaining);
        cleanedResults.put(cleanedId.toString(), result);
        return result;
    }

    public List<CleaningHistoryEntry> getHistory(String cleanedDatasetId) {
        if (!history.containsKey(cleanedDatasetId)) {
            throw new DatasetNotFoundException(cleanedDatasetId);
        }
        return List.copyOf(history.get(cleanedDatasetId));
    }

    public CleaningResult getCleanedResult(String cleanedDatasetId) {
        CleaningResult result = findCleanedResult(cleanedDatasetId);
        if (result == null) throw new DatasetNotFoundException(cleanedDatasetId);
        return result;
    }

    public CleaningResult findCleanedResult(String cleanedDatasetId) {
        return cleanedResults.get(cleanedDatasetId);
    }

    public CleaningResult findLatestCleanedResult(String originalDatasetId) {
        synchronized (cleanedResults) {
            CleaningResult latest = null;
            for (CleaningResult result : cleanedResults.values()) {
                if (result.originalDatasetId().equals(originalDatasetId)) {
                    latest = result;
                }
            }
            return latest;
        }
    }

    private CleaningOperationResult handleMissing(List<String> headers, List<List<String>> rows,
                                                   CleaningOperation operation, String type) {
        int columnIndex = findColumn(headers, operation.column());
        int modified = 0;
        int removed = 0;
        if ("remove_missing_rows".equals(type)) {
            List<List<String>> retained = new ArrayList<>();
            for (List<String> row : rows) {
                String value = columnIndex < row.size() ? row.get(columnIndex) : "";
                if (isBlank(value)) removed++;
                else retained.add(row);
            }
            rows.clear();
            rows.addAll(retained);
            return new CleaningOperationResult(modified, removed,
                    "Removed " + removed + " rows with missing values in " + operation.column());
        }
        if ("fill_custom".equals(type) && (operation.value() == null || operation.value().isBlank())) {
            throw new IllegalArgumentException("A custom replacement value is required.");
        }
        for (List<String> row : rows) {
            String value = columnIndex < row.size() ? row.get(columnIndex) : "";
            if (!isBlank(value)) continue;
            String replacement = switch (type) {
                case "fill_mean" -> mean(headers.get(columnIndex), rows, columnIndex);
                case "fill_median" -> median(headers.get(columnIndex), rows, columnIndex);
                case "fill_mode" -> mode(headers.get(columnIndex), rows, columnIndex);
                case "fill_custom" -> operation.value();
                default -> throw new IllegalArgumentException("Unsupported missing-value operation: " + type);
            };
            if (replacement == null) continue;
            while (row.size() <= columnIndex) row.add("");
            row.set(columnIndex, replacement);
            modified++;
        }
        return new CleaningOperationResult(modified, 0,
                "Filled " + modified + " missing cells in " + operation.column());
    }

    private CleaningOperationResult removeDuplicates(List<List<String>> rows, List<String> headers) {
        List<List<String>> unique = new ArrayList<>();
        Map<String, Boolean> seen = new LinkedHashMap<>();
        int removed = 0;
        for (List<String> row : rows) {
            List<String> normalized = new ArrayList<>();
            for (int i = 0; i < headers.size(); i++) {
                String value = i < row.size() ? row.get(i) : "";
                normalized.add(value == null ? "" : value.trim());
            }
            String key = String.join("\u001F", normalized);
            if (seen.putIfAbsent(key, true) == null) unique.add(row);
            else removed++;
        }
        rows.clear();
        rows.addAll(unique);
        return new CleaningOperationResult(0, removed,
                "Removed " + removed + " duplicate rows");
    }

    private CleaningOperationResult handleInvalid(List<String> headers, List<List<String>> rows,
                                                  CleaningOperation operation, String type) {
        int columnIndex = findColumn(headers, operation.column());
        int modified = 0;
        for (List<String> row : rows) {
            String value = columnIndex < row.size() ? row.get(columnIndex) : "";
            if (isBlank(value) || isValidForColumn(headers.get(columnIndex), value)) continue;
            String replacement = null;
            if ("replace_invalid_custom".equals(type)) {
                if (operation.value() == null || operation.value().isBlank()) {
                    throw new IllegalArgumentException("A custom invalid-value replacement is required.");
                }
                replacement = operation.value();
            } else if ("replace_invalid_median".equals(type)) {
                replacement = median(headers.get(columnIndex), rows, columnIndex);
            }
            if (replacement != null && !replacement.isBlank()) {
                row.set(columnIndex, replacement);
                modified++;
            }
        }
        String summary = "flag_invalid".equals(type)
                ? "Flagged invalid values in " + operation.column() + "; no values changed"
                : "Replaced " + modified + " invalid values in " + operation.column();
        return new CleaningOperationResult(modified, 0, summary);
    }

    private CleaningOperationResult handleFormat(List<String> headers, List<List<String>> rows,
                                                 CleaningOperation operation, String type) {
        int columnIndex = findColumn(headers, operation.column());
        int modified = 0;
        for (List<String> row : rows) {
            String value = columnIndex < row.size() ? row.get(columnIndex) : "";
            if (value == null) value = "";
            String newValue = value;
            switch (type) {
                case "trim_whitespace" -> newValue = value.trim();
                case "text_title_case" -> newValue = toTitleCase(value.trim());
                case "text_uppercase" -> newValue = value.trim().toUpperCase(Locale.ROOT);
                case "text_lowercase" -> newValue = value.trim().toLowerCase(Locale.ROOT);
                case "categorical_standardize" -> newValue = toTitleCase(value.trim());
                case "normalize_date" -> newValue = normalizeDate(value);
                case "numeric_convert" -> newValue = convertNumeric(value);
                default -> throw new IllegalArgumentException("Unsupported format operation: " + type);
            }
            if (!newValue.equals(value)) {
                while (row.size() <= columnIndex) row.add("");
                row.set(columnIndex, newValue);
                modified++;
            }
        }
        return new CleaningOperationResult(modified, 0,
                "Formatted " + modified + " values in " + operation.column());
    }

    private CleaningOperationResult handleOutliers(List<String> headers, List<List<String>> rows,
                                                   CleaningOperation operation, String type) {
        int columnIndex = findColumn(headers, operation.column());
        OutlierBounds bounds = calculateBounds(rows, columnIndex);
        if (!bounds.applicable()) {
            return new CleaningOperationResult(0, 0,
                    "No outlier operation applied; insufficient numeric data in " + operation.column());
        }
        int modified = 0;
        int removed = 0;
        if ("remove_outliers".equals(type) || "remove_outlier_rows".equals(type)) {
            List<List<String>> retained = new ArrayList<>();
            for (List<String> row : rows) {
                String value = columnIndex < row.size() ? row.get(columnIndex) : "";
                Double number = parseNumber(value);
                if (number != null && (number < bounds.lower() || number > bounds.upper())) removed++;
                else retained.add(row);
            }
            rows.clear();
            rows.addAll(retained);
        } else if ("keep_outliers".equals(type)) {
            return new CleaningOperationResult(0, 0,
                    "Outliers kept unchanged in " + operation.column());
        } else if ("cap_outliers".equals(type)) {
            for (List<String> row : rows) {
                String value = columnIndex < row.size() ? row.get(columnIndex) : "";
                Double number = parseNumber(value);
                if (number == null) continue;
                if (number < bounds.lower()) {
                    row.set(columnIndex, formatNumber(bounds.lower()));
                    modified++;
                } else if (number > bounds.upper()) {
                    row.set(columnIndex, formatNumber(bounds.upper()));
                    modified++;
                }
            }
        } else {
            throw new IllegalArgumentException("Unsupported outlier operation: " + type);
        }
        return new CleaningOperationResult(modified, removed,
                "Outlier operation on " + operation.column()
                        + " modified " + modified + " values and removed " + removed + " rows");
    }

    private void writeCleanedFile(Path path, String format, List<String> headers,
                                  List<List<String>> rows) throws IOException {
        if ("CSV".equals(format)) {
            try (OutputStream output = Files.newOutputStream(path);
                 CSVPrinter printer = new CSVPrinter(
                         new java.io.OutputStreamWriter(output, StandardCharsets.UTF_8),
                         CSVFormat.DEFAULT)) {
                printer.printRecord(headers);
                for (List<String> row : rows) printer.printRecord(row);
            }
        } else {
            Workbook workbook = "XLS".equals(format) ? new HSSFWorkbook() : new XSSFWorkbook();
            try (workbook; OutputStream output = Files.newOutputStream(path)) {
                Sheet sheet = workbook.createSheet("Cleaned Data");
                Row headerRow = sheet.createRow(0);
                for (int i = 0; i < headers.size(); i++) {
                    headerRow.createCell(i).setCellValue(headers.get(i));
                }
                for (int r = 0; r < rows.size(); r++) {
                    Row row = sheet.createRow(r + 1);
                    List<String> values = rows.get(r);
                    for (int c = 0; c < headers.size(); c++) {
                        String value = c < values.size() ? values.get(c) : "";
                        if (!value.isBlank()) {
                            Double number = parseNumber(value);
                            if (number != null && isNumericHeader(headers.get(c))) {
                                row.createCell(c).setCellValue(number);
                            } else {
                                row.createCell(c).setCellValue(value);
                            }
                        }
                    }
                }
                workbook.write(output);
            }
        }
    }

    private String mean(String column, List<List<String>> rows, int columnIndex) {
        if (!isNumericHeader(column)) return null;
        List<Double> values = numericValues(rows, columnIndex);
        if (values.isEmpty()) return null;
        return formatNumber(values.stream().mapToDouble(Double::doubleValue).average().orElse(0));
    }

    private String median(String column, List<List<String>> rows, int columnIndex) {
        if (!isNumericHeader(column)) return null;
        List<Double> values = numericValues(rows, columnIndex);
        if (values.isEmpty()) return null;
        Collections.sort(values);
        int middle = values.size() / 2;
        double median = values.size() % 2 == 0
                ? (values.get(middle - 1) + values.get(middle)) / 2.0
                : values.get(middle);
        return formatNumber(median);
    }

    private String mode(String column, List<List<String>> rows, int columnIndex) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (List<String> row : rows) {
            String value = columnIndex < row.size() ? row.get(columnIndex) : "";
            if (!isBlank(value)) counts.merge(value.trim(), 1, Integer::sum);
        }
        return counts.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse(null);
    }

    private List<Double> numericValues(List<List<String>> rows, int columnIndex) {
        List<Double> values = new ArrayList<>();
        for (List<String> row : rows) {
            String value = columnIndex < row.size() ? row.get(columnIndex) : "";
            Double number = parseNumber(value);
            if (number != null) values.add(number);
        }
        return values;
    }

    private OutlierBounds calculateBounds(List<List<String>> rows, int columnIndex) {
        List<Double> values = new ArrayList<>();
        for (List<String> row : rows) {
            Double number = parseNumber(columnIndex < row.size() ? row.get(columnIndex) : "");
            if (number != null) values.add(number);
        }
        Collections.sort(values);
        if (values.size() < 4) return new OutlierBounds(false, 0, 0);
        double q1 = percentile(values, 25);
        double q3 = percentile(values, 75);
        double iqr = q3 - q1;
        return new OutlierBounds(true, q1 - 1.5 * iqr, q3 + 1.5 * iqr);
    }

    private double percentile(List<Double> sorted, double percentile) {
        double position = percentile / 100.0 * (sorted.size() - 1);
        int lower = (int) Math.floor(position);
        int upper = (int) Math.ceil(position);
        if (lower == upper) return sorted.get(lower);
        return sorted.get(lower) + (position - lower) * (sorted.get(upper) - sorted.get(lower));
    }

    private int findColumn(List<String> headers, String column) {
        if (column == null || column.isBlank()) {
            throw new IllegalArgumentException("A target column is required.");
        }
        for (int i = 0; i < headers.size(); i++) {
            if (headers.get(i).equalsIgnoreCase(column.trim())) return i;
        }
        throw new IllegalArgumentException("Unknown column: " + column);
    }

    private boolean isValidForColumn(String column, String value) {
        String name = column.toLowerCase(Locale.ROOT);
        if (name.contains("email")) return EMAIL_PATTERN.matcher(value.trim()).matches();
        if (name.contains("age")) {
            try {
                double age = Double.parseDouble(value);
                return age >= 0 && age <= 150;
            } catch (NumberFormatException exception) {
                return false;
            }
        }
        if (isNumericHeader(column)) return parseNumber(value) != null;
        if (name.contains("date")) return isRecognizedDate(value);
        return true;
    }

    private boolean isRecognizedDate(String value) {
        if (isBlank(value)) return false;
        String[] patterns = {"yyyy-MM-dd", "dd/MM/yyyy", "MM/dd/yyyy", "dd-MM-yyyy",
                "yyyy/MM/dd", "dd.MM.yyyy"};
        for (String pattern : patterns) {
            try {
                LocalDate.parse(value.trim(), DateTimeFormatter.ofPattern(pattern));
                return true;
            } catch (DateTimeParseException ignored) {}
        }
        return false;
    }

    private String normalizeDate(String value) {
        if (isBlank(value)) return value;
        String[] patterns = {"yyyy-MM-dd", "dd/MM/yyyy", "MM/dd/yyyy", "dd-MM-yyyy",
                "yyyy/MM/dd", "dd.MM.yyyy"};
        for (String pattern : patterns) {
            try {
                LocalDate date = LocalDate.parse(value.trim(), DateTimeFormatter.ofPattern(pattern));
                return date.format(DateTimeFormatter.ISO_LOCAL_DATE);
            } catch (DateTimeParseException ignored) {}
        }
        return value;
    }

    private String convertNumeric(String value) {
        Double number = parseNumber(value);
        return number == null ? value : formatNumber(number);
    }

    private String toTitleCase(String value) {
        if (isBlank(value)) return value;
        String[] words = value.toLowerCase(Locale.ROOT).split("\\s+");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (!word.isEmpty()) {
                if (result.length() > 0) result.append(' ');
                result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return result.toString();
    }

    private Double parseNumber(String value) {
        if (isBlank(value)) return null;
        String normalized = value.replace(",", "").replace("$", "").trim();
        if (!NUMBER_PATTERN.matcher(normalized).matches()) return null;
        try {
            return Double.parseDouble(normalized);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private boolean isNumericHeader(String column) {
        String name = column.toLowerCase(Locale.ROOT);
        return name.contains("age") || name.contains("score") || name.contains("amount")
                || name.contains("price") || name.contains("quantity") || name.contains("count")
                || name.contains("number") || name.contains("total") || name.contains("value")
                || name.contains("rate") || name.contains("salary");
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String formatNumber(double number) {
        if (number == Math.rint(number)) return String.valueOf((long) number);
        return String.valueOf(Math.round(number * 100.0) / 100.0);
    }

    private List<List<String>> copyRows(List<List<String>> source) {
        List<List<String>> copy = new ArrayList<>();
        for (List<String> row : source) copy.add(new ArrayList<>(row));
        return copy;
    }

    private CleaningHistoryEntry entry(CleaningOperation operation, CleaningOperationResult result) {
        return new CleaningHistoryEntry(
                operation.operation(), operation.column(),
                result.modifiedCells(), result.removedRows(), Instant.now(), result.summary());
    }

    private boolean isMissingOperation(String operation) {
        return List.of("fill_mean", "fill_median", "fill_mode", "fill_custom",
                "remove_missing_rows").contains(operation);
    }
    private boolean isDuplicateOperation(String operation) {
        return "remove_duplicates".equals(operation);
    }
    private boolean isInvalidOperation(String operation) {
        return List.of("replace_invalid_custom", "replace_invalid_median", "flag_invalid")
                .contains(operation);
    }
    private boolean isFormatOperation(String operation) {
        return List.of("trim_whitespace", "text_title_case", "text_uppercase", "text_lowercase",
                "categorical_standardize", "normalize_date", "numeric_convert").contains(operation);
    }
    private boolean isOutlierOperation(String operation) {
        return List.of("keep_outliers", "cap_outliers", "remove_outliers", "remove_outlier_rows")
                .contains(operation);
    }

    private record CleaningOperationResult(int modifiedCells, int removedRows, String summary) {}
    private record OutlierBounds(boolean applicable, double lower, double upper) {}
}
