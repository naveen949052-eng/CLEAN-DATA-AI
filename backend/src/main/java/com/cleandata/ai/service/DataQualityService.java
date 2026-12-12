package com.cleandata.ai.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.cleandata.ai.model.ColumnAnalysis;
import com.cleandata.ai.model.DataQualityAnalysis;
import com.cleandata.ai.model.DatasetData;
import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.model.OutlierAnalysis;
import com.cleandata.ai.model.QualityIssue;
import com.cleandata.ai.processor.CsvProcessor;
import com.cleandata.ai.processor.ExcelProcessor;

@Service
public class DataQualityService {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+$");
    private static final Pattern NUMBER_PATTERN =
            Pattern.compile("^-?(?:\\d+(?:\\.\\d*)?|\\.\\d+)$");

    private final DatasetService datasetService;
    private final CsvProcessor csvProcessor;
    private final ExcelProcessor excelProcessor;

    public DataQualityService(DatasetService datasetService, CsvProcessor csvProcessor,
                              ExcelProcessor excelProcessor) {
        this.datasetService = datasetService;
        this.csvProcessor = csvProcessor;
        this.excelProcessor = excelProcessor;
    }

    public DataQualityAnalysis analyze(String datasetId) throws IOException {
        DatasetPreview preview = datasetService.getPreview(datasetId);
        Path path = datasetService.getStoredPath(datasetId);
        DatasetData data;

        try (InputStream input = Files.newInputStream(path)) {
            if ("CSV".equals(preview.fileFormat())) {
                data = csvProcessor.readData(input);
            } else {
                data = excelProcessor.readData(input);
            }
        }

        if (data.headers().isEmpty()) {
            throw new IOException("The dataset has no column headers.");
        }
        List<List<String>> rows = data.rows();
        int totalRows = rows.size();
        int totalColumns = data.headers().size();
        int totalCells = Math.max(1, totalRows * totalColumns);

        int totalMissing = 0;
        int totalInvalid = 0;
        int totalInconsistent = 0;
        int totalOutliers = 0;
        List<ColumnAnalysis> columns = new ArrayList<>();
        List<QualityIssue> issues = new ArrayList<>();
        List<String> recommendations = new ArrayList<>();

        for (int columnIndex = 0; columnIndex < totalColumns; columnIndex++) {
            String columnName = data.headers().get(columnIndex);
            int missing = 0;
            int invalid = 0;
            int inconsistent = 0;
            List<String> invalidExamples = new ArrayList<>();
            List<String> inconsistentExamples = new ArrayList<>();

            boolean whitespaceIssue = false;
            boolean capitalizationIssue = false;
            int titleCaseLike = 0;
            int lowerCaseLike = 0;
            int upperCaseLike = 0;
            Map<String, Integer> dateFormats = new LinkedHashMap<>();

            for (List<String> row : rows) {
                String value = columnIndex < row.size() ? row.get(columnIndex) : "";
                if (value == null || value.isBlank()) {
                    missing++;
                    continue;
                }
                String trimmed = value.trim();
                if (!trimmed.equals(value)) {
                    inconsistent++;
                    whitespaceIssue = true;
                    addExample(inconsistentExamples, value);
                }

                if (isCategoricalColumn(columnName) && trimmed.length() > 1) {
                    if (trimmed.equals(trimmed.toUpperCase(Locale.ROOT))) upperCaseLike++;
                    else if (trimmed.equals(trimmed.toLowerCase(Locale.ROOT))) lowerCaseLike++;
                    else titleCaseLike++;
                }

                String invalidRule = detectInvalidValue(columnName, trimmed);
                if (invalidRule != null) {
                    invalid++;
                    addExample(invalidExamples, trimmed + " (" + invalidRule + ")");
                }

                if (isDateColumn(columnName)) {
                    String format = detectDateFormat(trimmed);
                    if (format != null) dateFormats.merge(format, 1, Integer::sum);
                }
            }

            if (!dateFormats.isEmpty() && dateFormats.size() > 1) {
                inconsistent += countValuesInExtraDateFormats(dateFormats);
                inconsistentExamples.add("Mixed date formats: " + dateFormats.keySet());
            }

            if (isCategoricalColumn(columnName) && (upperCaseLike + lowerCaseLike + titleCaseLike) >= 3
                    && ((upperCaseLike > 0 && lowerCaseLike > 0)
                    || (upperCaseLike > 0 && titleCaseLike > 0)
                    || (lowerCaseLike > 0 && titleCaseLike > 0))) {
                capitalizationIssue = true;
                inconsistent += Math.max(upperCaseLike, Math.max(lowerCaseLike, titleCaseLike));
                addExample(inconsistentExamples, "Mixed capitalization in categorical values");
            }

            OutlierAnalysis outlier = detectOutliers(columnName, rows, columnIndex);
            totalOutliers += outlier.count();

            double missingPercentage = totalRows == 0 ? 0
                    : round((missing * 100.0) / totalRows);
            columns.add(new ColumnAnalysis(columnName, columnIndex, missing, missingPercentage,
                    invalid, inconsistent, invalidExamples, inconsistentExamples, outlier));

            totalMissing += missing;
            totalInvalid += invalid;
            totalInconsistent += inconsistent;

            if (missing > 0) {
                issues.add(new QualityIssue("MISSING", "MEDIUM", columnName,
                        missing + " missing value(s) (" + missingPercentage + "%).",
                        "Fill or remove missing values in this column after review."));
                addUnique(recommendations,
                        columnName + " contains missing values. Consider filling or removing them.");
            }
            if (invalid > 0) {
                issues.add(new QualityIssue("INVALID", "HIGH", columnName,
                        invalid + " value(s) failed a reliable column-specific validation rule.",
                        "Review and correct the invalid examples shown for this column."));
                addUnique(recommendations,
                        columnName + " contains suspicious values. Review the listed validation rule.");
            }
            if (inconsistent > 0) {
                String detail = whitespaceIssue ? "Whitespace or representation inconsistency"
                        : capitalizationIssue ? "Mixed capitalization"
                        : "Possible format inconsistency";
                issues.add(new QualityIssue("INCONSISTENT_FORMAT", "MEDIUM", columnName,
                        detail + " detected in " + inconsistent + " value(s).",
                        "Standardize the format or capitalization in this column."));
                addUnique(recommendations,
                        columnName + " has inconsistent formatting. Standardize its values before analysis.");
            }
            if (outlier.count() > 0) {
                issues.add(new QualityIssue("OUTLIER", "MEDIUM", columnName,
                        outlier.count() + " possible IQR outlier(s) detected.",
                        "Review these values; they may be valid exceptional records."));
                addUnique(recommendations,
                        "Possible outliers were detected in " + columnName + ". Review these values.");
            }
        }

        Map<String, Integer> seenRows = new LinkedHashMap<>();
        List<Integer> duplicateRowNumbers = new ArrayList<>();
        int duplicateRows = 0;
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            List<String> row = rows.get(rowIndex);
            List<String> normalized = new ArrayList<>();
            for (int column = 0; column < totalColumns; column++) {
                String value = column < row.size() ? row.get(column) : "";
                normalized.add(value == null ? "" : value.trim());
            }
            String key = String.join("\u001F", normalized);
            int occurrence = seenRows.getOrDefault(key, 0) + 1;
            seenRows.put(key, occurrence);
            if (occurrence > 1) {
                duplicateRows++;
                duplicateRowNumbers.add(rowIndex + 2);
            }
        }
        if (duplicateRows > 0) {
            issues.add(new QualityIssue("DUPLICATE", "HIGH", "All columns",
                    duplicateRows + " completely duplicated record(s) detected.",
                    "Review duplicates before any cleaning action."));
            addUnique(recommendations,
                    "Duplicate records were detected. Review them before cleaning.");
        }

        double missingPercentage = totalRows == 0 ? 0 : round(totalMissing * 100.0 / totalCells);
        double duplicatePercentage = totalRows == 0 ? 0 : round(duplicateRows * 100.0 / totalRows);

        double missingImpact = round(Math.min(35, missingPercentage * 0.35));
        double duplicateImpact = round(Math.min(20, duplicatePercentage * 0.20));
        double invalidPercentage = totalRows == 0 ? 0 : totalInvalid * 100.0 / totalCells;
        double invalidImpact = round(Math.min(25, invalidPercentage * 0.25));
        double inconsistentPercentage = totalRows == 0 ? 0 : totalInconsistent * 100.0 / totalCells;
        double inconsistentImpact = round(Math.min(10, inconsistentPercentage * 0.10));
        double outlierPercentage = totalRows == 0 ? 0 : totalOutliers * 100.0 / totalRows;
        double outlierImpact = round(Math.min(10, outlierPercentage * 0.10));

        double deduction = missingImpact + duplicateImpact + invalidImpact
                + inconsistentImpact + outlierImpact;
        int score = (int) Math.round(Math.max(0, Math.min(100, 100 - deduction)));
        String category;
        if (score >= 90) category = "Excellent";
        else if (score >= 75) category = "Good";
        else if (score >= 50) category = "Fair";
        else category = "Poor";

        DataQualityAnalysis.QualityImpact impact =
                new DataQualityAnalysis.QualityImpact(missingImpact, duplicateImpact,
                        invalidImpact, inconsistentImpact, outlierImpact);

        if (recommendations.isEmpty()) {
            recommendations.add("No significant quality issues were detected. Keep applying consistent data entry rules.");
        }

        return new DataQualityAnalysis(
                datasetId, preview.fileName(), preview.fileFormat(), totalRows, totalColumns,
                totalMissing, missingPercentage, duplicateRows, duplicatePercentage,
                duplicateRowNumbers, totalInvalid, totalInconsistent, totalOutliers,
                score, category, impact, columns, issues, recommendations,
                "Score = 100 minus missing (up to 35%), duplicate (up to 20%), invalid (up to 25%), inconsistent-format (up to 10%), and IQR outlier (up to 10%) impacts.");
    }

    private String detectInvalidValue(String columnName, String value) {
        String normalized = columnName.toLowerCase(Locale.ROOT);
        if (normalized.contains("email")) {
            return EMAIL_PATTERN.matcher(value).matches() ? null : "invalid email format";
        }
        if (normalized.contains("age")) {
            try {
                double age = Double.parseDouble(value);
                if (age < 0) return "negative age";
                if (age > 150) return "age outside expected range";
            } catch (NumberFormatException exception) {
                return "invalid numeric age";
            }
        }
        if (isNumericColumn(columnName) && !NUMBER_PATTERN.matcher(value.replace(",", "").replace("$", "")).matches()) {
            return "invalid numeric value";
        }
        if (isDateColumn(columnName) && detectDateFormat(value) == null) {
            return "invalid or unrecognized date";
        }
        return null;
    }

    private boolean isNumericColumn(String columnName) {
        String name = columnName.toLowerCase(Locale.ROOT);
        return name.contains("age") || name.contains("score") || name.contains("amount")
                || name.contains("price") || name.contains("quantity") || name.contains("count")
                || name.contains("number") || name.contains("total") || name.contains("value")
                || name.contains("rate") || name.contains("salary");
    }

    private boolean isDateColumn(String columnName) {
        String name = columnName.toLowerCase(Locale.ROOT);
        return name.contains("date") || name.contains("time") || name.equals("dob");
    }

    private boolean isCategoricalColumn(String columnName) {
        String name = columnName.toLowerCase(Locale.ROOT);
        return name.contains("status") || name.contains("category") || name.contains("gender")
                || name.contains("city") || name.contains("country") || name.contains("type")
                || name.contains("department") || name.contains("course");
    }

    private String detectDateFormat(String value) {
        String[] patterns = {"yyyy-MM-dd", "dd/MM/yyyy", "MM/dd/yyyy", "dd-MM-yyyy",
                "yyyy/MM/dd", "dd.MM.yyyy"};
        for (String pattern : patterns) {
            try {
                LocalDate.parse(value, DateTimeFormatter.ofPattern(pattern));
                return pattern;
            } catch (DateTimeParseException ignored) {}
        }
        return null;
    }

    private int countValuesInExtraDateFormats(Map<String, Integer> formats) {
        int highest = Collections.max(formats.values());
        int all = formats.values().stream().mapToInt(Integer::intValue).sum();
        return all - highest;
    }

    private OutlierAnalysis detectOutliers(String columnName, List<List<String>> rows, int columnIndex) {
        if (!isNumericColumn(columnName)) return OutlierAnalysis.notApplicable();
        List<Double> numbers = new ArrayList<>();
        for (List<String> row : rows) {
            if (columnIndex >= row.size()) continue;
            String value = row.get(columnIndex).replace(",", "").replace("$", "").trim();
            if (NUMBER_PATTERN.matcher(value).matches()) {
                try {
                    numbers.add(Double.parseDouble(value));
                } catch (NumberFormatException ignored) {}
            }
        }
        Collections.sort(numbers);
        if (numbers.size() < 4) return OutlierAnalysis.notApplicable();

        double q1 = percentile(numbers, 25);
        double q3 = percentile(numbers, 75);
        double iqr = q3 - q1;
        double lower = q1 - 1.5 * iqr;
        double upper = q3 + 1.5 * iqr;
        List<String> examples = new ArrayList<>();
        int count = 0;
        for (Double number : numbers) {
            if (number < lower || number > upper) {
                count++;
                addExample(examples, String.valueOf(number));
            }
        }
        return new OutlierAnalysis(true, round(q1), round(q3), round(iqr),
                round(lower), round(upper), count, examples);
    }

    private double percentile(List<Double> sorted, double percentile) {
        if (sorted.size() == 1) return sorted.get(0);
        double position = (percentile / 100.0) * (sorted.size() - 1);
        int lower = (int) Math.floor(position);
        int upper = (int) Math.ceil(position);
        if (lower == upper) return sorted.get(lower);
        double fraction = position - lower;
        return sorted.get(lower) + fraction * (sorted.get(upper) - sorted.get(lower));
    }

    private void addExample(List<String> examples, String value) {
        if (examples.size() < 5 && !examples.contains(value)) {
            examples.add(value);
        }
    }

    private void addUnique(List<String> recommendations, String recommendation) {
        if (!recommendations.contains(recommendation)) recommendations.add(recommendation);
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
