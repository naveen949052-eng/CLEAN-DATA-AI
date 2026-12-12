package com.cleandata.ai.processor;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.model.DatasetData;

@Component
public class ExcelProcessor {

    public DatasetData readData(InputStream inputStream) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(inputStream)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new IOException("The Excel workbook contains no worksheets.");
            }
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet.getPhysicalNumberOfRows() == 0) {
                throw new IOException("The first worksheet is empty.");
            }
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            DataFormatter formatter = new DataFormatter();
            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null) {
                throw new IOException("The first worksheet has no header row.");
            }
            int columnCount = 0;
            for (Row row : sheet) {
                if (row != null && row.getLastCellNum() > columnCount) {
                    columnCount = row.getLastCellNum();
                }
            }
            if (columnCount == 0) {
                throw new IOException("The Excel worksheet has no columns.");
            }
            List<String> headers = new ArrayList<>();
            for (int column = 0; column < columnCount; column++) {
                String value = headerRow.getCell(column) == null
                        ? "" : formatter.formatCellValue(headerRow.getCell(column), evaluator);
                headers.add(value == null || value.isBlank() ? "Column " + (column + 1) : value.trim());
            }
            List<List<String>> rows = new ArrayList<>();
            for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row == null) continue;
                List<String> values = new ArrayList<>(columnCount);
                boolean hasValue = false;
                for (int column = 0; column < columnCount; column++) {
                    String value = row.getCell(column) == null
                            ? "" : formatter.formatCellValue(row.getCell(column), evaluator);
                    if (value == null) value = "";
                    if (!value.isBlank()) hasValue = true;
                    values.add(value);
                }
                if (hasValue) rows.add(values);
            }
            return new DatasetData(headers, rows);
        }
    }

    public DatasetPreview process(String datasetId, String fileName, String fileFormat,
                                  long fileSize, InputStream inputStream) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(inputStream)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new IOException("The Excel workbook contains no worksheets.");
            }

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet.getPhysicalNumberOfRows() == 0) {
                throw new IOException("The first worksheet is empty.");
            }

            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            DataFormatter formatter = new DataFormatter();
            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null) {
                throw new IOException("The first worksheet has no header row.");
            }

            int firstDataRow = sheet.getFirstRowNum() + 1;
            int lastDataRow = sheet.getLastRowNum();
            int columnCount = 0;
            for (Row row : sheet) {
                if (row != null && row.getLastCellNum() > columnCount) {
                    columnCount = row.getLastCellNum();
                }
            }
            if (columnCount == 0) {
                throw new IOException("The Excel worksheet has no columns.");
            }

            List<String> headers = new ArrayList<>();
            for (int column = 0; column < columnCount; column++) {
                String value = headerRow.getCell(column) == null
                        ? ""
                        : formatter.formatCellValue(headerRow.getCell(column), evaluator);
                headers.add(value == null || value.isBlank() ? "Column " + (column + 1) : value.trim());
            }

            List<List<String>> previewRecords = new ArrayList<>();
            int totalRows = 0;
            for (int rowIndex = firstDataRow; rowIndex <= lastDataRow; rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row == null) {
                    continue;
                }
                List<String> values = new ArrayList<>(columnCount);
                boolean hasValue = false;
                for (int column = 0; column < columnCount; column++) {
                    String value = row.getCell(column) == null
                            ? ""
                            : formatter.formatCellValue(row.getCell(column), evaluator);
                    if (value == null) value = "";
                    if (!value.isBlank()) hasValue = true;
                    values.add(value);
                }
                if (!hasValue) {
                    continue;
                }
                totalRows++;
                if (previewRecords.size() < 20) {
                    previewRecords.add(values);
                }
            }

            return new DatasetPreview(datasetId, fileName, fileFormat, totalRows, columnCount,
                    fileSize, fileSizeDisplay(fileSize), headers, previewRecords, "UPLOADED");
        }
    }

    private String fileSizeDisplay(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
