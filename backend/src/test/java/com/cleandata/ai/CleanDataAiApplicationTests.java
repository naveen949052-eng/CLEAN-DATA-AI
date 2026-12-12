package com.cleandata.ai;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.junit.jupiter.api.BeforeEach;
import com.cleandata.ai.config.GeminiProperties;
import com.cleandata.ai.model.AiException;
import com.cleandata.ai.model.DatasetAiContext;
import com.cleandata.ai.model.DatasetPreview;
import com.cleandata.ai.service.DatasetContextBuilder;
import com.cleandata.ai.service.DatasetService;
import com.cleandata.ai.service.GeminiApiClient;
import com.cleandata.ai.service.HttpGeminiApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureMockMvc
class CleanDataAiApplicationTests {

    @MockBean
    private GeminiApiClient geminiApiClient;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DatasetContextBuilder contextBuilder;

    @Autowired
    private DatasetService datasetService;

    @Autowired
    private GeminiProperties geminiProperties;

    @BeforeEach
    void configureGeminiMock() throws Exception {
        when(geminiApiClient.generate(anyString()))
                .thenReturn("This dataset analysis is based on the supplied actual statistics. "
                        + "Suggestions require human review.");
    }

    @Test
    void healthEndpointRemainsAvailable() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("CleanData AI"))
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void uploadsCsvWithQuotedCommaAndMissingCell() throws Exception {
        String csv = "Name,Age,City\n\"Singh, Neha\",23,\nAarav,21,Pune\n";
        MockMultipartFile file = new MockMultipartFile("file", "students.csv", "text/csv",
                csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/datasets/upload").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.fileFormat").value("CSV"))
                .andExpect(jsonPath("$.data.totalRows").value(2))
                .andExpect(jsonPath("$.data.totalColumns").value(3))
                .andExpect(jsonPath("$.data.records[0][0]").value("Singh, Neha"));
    }

    @Test
    void uploadsXlsxAndReadsFirstWorksheet() throws Exception {
        byte[] workbookBytes = createXlsx();
        MockMultipartFile file = new MockMultipartFile("file", "sales.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                workbookBytes);

        String response = mockMvc.perform(multipart("/api/datasets/upload").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fileFormat").value("XLSX"))
                .andExpect(jsonPath("$.data.totalRows").value(2))
                .andExpect(jsonPath("$.data.totalColumns").value(3))
                .andReturn().getResponse().getContentAsString();

        JsonNode json = objectMapper.readTree(response);
        String datasetId = json.path("data").path("datasetId").asText();
        mockMvc.perform(get("/api/datasets/" + datasetId + "/preview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records.length()").value(2));
    }

    @Test
    void uploadsXls() throws Exception {
        byte[] workbookBytes = createXls();
        MockMultipartFile file = new MockMultipartFile("file", "legacy.xls",
                "application/vnd.ms-excel", workbookBytes);

        mockMvc.perform(multipart("/api/datasets/upload").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fileFormat").value("XLS"))
                .andExpect(jsonPath("$.data.totalRows").value(1));
    }

    @Test
    void rejectsEmptyAndUnsupportedFiles() throws Exception {
        MockMultipartFile empty = new MockMultipartFile("file", "empty.csv", "text/csv", new byte[0]);
        mockMvc.perform(multipart("/api/datasets/upload").file(empty))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        MockMultipartFile text = new MockMultipartFile("file", "notes.txt", "text/plain",
                "not a supported dataset".getBytes());
        mockMvc.perform(multipart("/api/datasets/upload").file(text))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void rejectsOversizedFiles() throws Exception {
        byte[] oversized = new byte[10 * 1024 * 1024 + 1];
        MockMultipartFile file = new MockMultipartFile("file", "oversized.csv", "text/csv",
                oversized);

        mockMvc.perform(multipart("/api/datasets/upload").file(file))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void unknownDatasetPreviewReturns404() throws Exception {
        mockMvc.perform(get("/api/datasets/not-a-real-id/preview"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void analyzesCsvQualityRules() throws Exception {
        String csv = "Name,Age,Email,Join Date,City,Score\n"
                + "Alice,-3,bad-email,2024/01/01,pune,10\n"
                + "Alice,-3,bad-email,2024/01/01,pune,10\n"
                + "Bob,25,bob@example.com,01-05-2024,PUNE,12\n"
                + "Carol,28,carol@example.com,2024/02/10,London,13\n"
                + "Dan,30,dan@example.com,2024/02/11,London,100\n";
        MockMultipartFile file = new MockMultipartFile("file", "quality.csv", "text/csv",
                csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        String response = mockMvc.perform(multipart("/api/datasets/upload").file(file))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode json = objectMapper.readTree(response);
        String datasetId = json.path("data").path("datasetId").asText();

        mockMvc.perform(get("/api/datasets/" + datasetId + "/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.datasetId").value(datasetId))
                .andExpect(jsonPath("$.data.totalRows").value(5))
                .andExpect(jsonPath("$.data.duplicateRows").value(1))
                .andExpect(jsonPath("$.data.invalidValues").value(4))
                .andExpect(jsonPath("$.data.qualityScore").isNumber())
                .andExpect(jsonPath("$.data.columnAnalysis").isArray())
                .andExpect(jsonPath("$.data.recommendations").isArray())
                .andExpect(jsonPath("$.data.scoringMethod").exists());
    }

    @Test
    void detectsMissingValuesAndOutliers() throws Exception {
        String csv = "Age,Value\n10,10\n20,20\n ,30\n30,100\n";
        MockMultipartFile file = new MockMultipartFile("file", "missing-outlier.csv", "text/csv",
                csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        String response = mockMvc.perform(multipart("/api/datasets/upload").file(file))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String datasetId = objectMapper.readTree(response).path("data").path("datasetId").asText();

        mockMvc.perform(get("/api/datasets/" + datasetId + "/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalMissingValues").value(1))
                .andExpect(jsonPath("$.data.columnAnalysis[0].missingCount").value(1))
                .andExpect(jsonPath("$.data.columnAnalysis[1].outlier.applicable").value(true))
                .andExpect(jsonPath("$.data.columnAnalysis[1].outlier.count").isNumber());
    }

    @Test
    void analyzesValidXlsx() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "sales.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                createXlsx());

        String response = mockMvc.perform(multipart("/api/datasets/upload").file(file))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String datasetId = objectMapper.readTree(response).path("data").path("datasetId").asText();

        mockMvc.perform(get("/api/datasets/" + datasetId + "/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileFormat").value("XLSX"))
                .andExpect(jsonPath("$.data.totalRows").value(2))
                .andExpect(jsonPath("$.data.totalColumns").value(3));
    }

    @Test
    void unknownDatasetAnalysisReturns404() throws Exception {
        mockMvc.perform(get("/api/datasets/unknown-id/analysis"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void cleansMissingValuesAndPreservesOriginal() throws Exception {
        String csv = "Name,Age,City\nAlice,10,Pune\nBob,,Mumbai\nCarol,30,Pune\n";
        String datasetId = uploadCsv(datasetIdString(csv, "missing.csv"));

        mockMvc.perform(post("/api/datasets/" + datasetId + "/clean")
                .contentType("application/json")
                .content("{\"operations\":["
                        + "{\"column\":\"Age\",\"operation\":\"fill_mean\",\"value\":\"\"},"
                        + "{\"column\":\"City\",\"operation\":\"fill_mode\",\"value\":\"\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.originalRowCount").value(3))
                .andExpect(jsonPath("$.data.cleanedRowCount").value(3))
                .andExpect(jsonPath("$.data.modifiedCells").value(1))
                .andExpect(jsonPath("$.data.cleanedPreview.records[1][1]").value("20"));

        mockMvc.perform(get("/api/datasets/" + datasetId + "/preview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[1][1]").value(""));
    }

    @Test
    void cleansMedianCustomTrimAndNumericConversion() throws Exception {
        String csv = "Name,Age,Code\nAlice,10, 12 \nBob,, 13 \nCarol,30, nope \n";
        String datasetId = uploadCsv(datasetIdString(csv, "formats.csv"));

        mockMvc.perform(post("/api/datasets/" + datasetId + "/clean")
                .contentType("application/json")
                .content("{\"operations\":["
                        + "{\"column\":\"Age\",\"operation\":\"fill_median\",\"value\":\"\"},"
                        + "{\"column\":\"Code\",\"operation\":\"trim_whitespace\",\"value\":\"\"},"
                        + "{\"column\":\"Code\",\"operation\":\"numeric_convert\",\"value\":\"\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modifiedCells").value(4))
                .andExpect(jsonPath("$.data.cleanedPreview.records[1][1]").value("20"));
    }

    @Test
    void removesDuplicatesAndMissingRows() throws Exception {
        String csv = "Name,Age\nAlice,20\nAlice,20\nBob,\n";
        String datasetId = uploadCsv(datasetIdString(csv, "duplicates.csv"));

        mockMvc.perform(post("/api/datasets/" + datasetId + "/clean")
                .contentType("application/json")
                .content("{\"operations\":["
                        + "{\"column\":\"Age\",\"operation\":\"remove_missing_rows\",\"value\":\"\"},"
                        + "{\"column\":\"All columns\",\"operation\":\"remove_duplicates\",\"value\":\"\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.originalRowCount").value(3))
                .andExpect(jsonPath("$.data.cleanedRowCount").value(1))
                .andExpect(jsonPath("$.data.removedRows").value(2));
    }

    @Test
    void replacesInvalidValuesAndCapsOutliers() throws Exception {
        String csv = "Name,Age,Score\nAlice,-3,10\nBob,20,20\nCarol,25,30\nDan,30,100\n";
        String datasetId = uploadCsv(datasetIdString(csv, "invalid-outliers.csv"));

        mockMvc.perform(post("/api/datasets/" + datasetId + "/clean")
                .contentType("application/json")
                .content("{\"operations\":["
                        + "{\"column\":\"Age\",\"operation\":\"replace_invalid_custom\",\"value\":\"25\"},"
                        + "{\"column\":\"Score\",\"operation\":\"cap_outliers\",\"value\":\"\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modifiedCells").value(2))
                .andExpect(jsonPath("$.data.cleanedPreview.records").isArray());
    }

    @Test
    void rejectsInvalidCleaningRequestAndUnknownDataset() throws Exception {
        mockMvc.perform(post("/api/datasets/unknown-id/clean")
                .contentType("application/json")
                .content("{\"operations\":[{\"column\":\"Age\",\"operation\":\"fill_mean\",\"value\":\"\"}]}"))
                .andExpect(status().isNotFound());

        String datasetId = uploadCsv(datasetIdString("Name,Age\nAlice,20\n", "invalid-request.csv"));
        mockMvc.perform(post("/api/datasets/" + datasetId + "/clean")
                .contentType("application/json")
                .content("{\"operations\":[]}"))
                .andExpect(status().isBadRequest());
    }

    private String datasetIdString(String csv, String fileName) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName, "text/csv",
                csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String response = mockMvc.perform(multipart("/api/datasets/upload").file(file))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("datasetId").asText();
    }

    private String uploadCsv(String datasetId) {
        return datasetId;
    }

    @Test
    void geminiExplainChatAndRecommendationsEndpoints() throws Exception {
        String datasetId = datasetIdString("Name,Age,Email\nAlice,20,a@example.com\nBob,,bad\n",
                "ai-context.csv");

        mockMvc.perform(post("/api/ai/datasets/" + datasetId + "/explain"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.responseType").value("EXPLANATION"))
                .andExpect(jsonPath("$.data.suggestionsOnly").value(true));

        mockMvc.perform(post("/api/ai/datasets/" + datasetId + "/chat")
                .contentType("application/json")
                .content("{\"message\":\"Which column has missing values?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.responseType").value("CHAT"))
                .andExpect(jsonPath("$.message").exists());

        mockMvc.perform(post("/api/ai/datasets/" + datasetId + "/recommendations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.responseType").value("RECOMMENDATIONS"));
    }

    @Test
    void rejectsEmptyAndOversizedChatMessages() throws Exception {
        String datasetId = datasetIdString("Name,Age\nAlice,20\n", "chat.csv");

        mockMvc.perform(post("/api/ai/datasets/" + datasetId + "/chat")
                .contentType("application/json")
                .content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest());

        String oversized = "x".repeat(2001);
        mockMvc.perform(post("/api/ai/datasets/" + datasetId + "/chat")
                .contentType("application/json")
                .content(objectMapper.writeValueAsString(new AiChatRequestJson(oversized))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aiUnknownDatasetAndMissingKeyAreHandled() throws Exception {
        mockMvc.perform(post("/api/ai/datasets/unknown-id/explain"))
                .andExpect(status().isNotFound());

        GeminiProperties missingProperties = new GeminiProperties();
        missingProperties.setApiKey("");
        HttpGeminiApiClient missingKeyClient =
                new HttpGeminiApiClient(missingProperties, objectMapper);
        assertThrows(AiException.class, () -> missingKeyClient.generate("test prompt"));
    }

    @Test
    void geminiApiErrorsAndTimeoutsReturnUsefulFailure() throws Exception {
        when(geminiApiClient.generate(anyString()))
                .thenThrow(new AiException("Gemini rate limit reached. Please wait and try again."));
        String datasetId = datasetIdString("Name,Age\nAlice,20\n", "gemini-error.csv");

        mockMvc.perform(post("/api/ai/datasets/" + datasetId + "/explain"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Gemini rate limit reached. Please wait and try again."));
    }

    @Test
    void geminiTimeoutReturnsUsefulFailure() throws Exception {
        when(geminiApiClient.generate(anyString()))
                .thenThrow(new java.net.http.HttpTimeoutException("timeout"));
        String datasetId = datasetIdString("Name,Age\nAlice,20\n", "gemini-timeout.csv");

        mockMvc.perform(post("/api/ai/datasets/" + datasetId + "/recommendations"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Gemini request timed out. Please try again."));
    }

    @Test
    void contextUsesActualAnalysisAndDoesNotSendExamples() throws Exception {
        String datasetId = datasetIdString("Name,Age,Email\nAlice,20,a@example.com\nBob,,bad\n",
                "context.csv");
        DatasetAiContext context = contextBuilder.build(datasetId);
        org.junit.jupiter.api.Assertions.assertEquals(2, context.rowCount());
        org.junit.jupiter.api.Assertions.assertEquals(3, context.columnCount());
        org.junit.jupiter.api.Assertions.assertEquals(1, context.missingValues());
        org.junit.jupiter.api.Assertions.assertTrue(context.issueSummaries().size() > 0);
        org.junit.jupiter.api.Assertions.assertTrue(context.limitedExamples().isEmpty());
    }

    @Test
    void visualizationSummaryUsesActualDatasetValues() throws Exception {
        String datasetId = datasetIdString(
                "Name,Age,City\nAlice,20,Pune\nBob,,Pune\nAlice,20,Mumbai\n",
                "visualization.csv");

        mockMvc.perform(get("/api/datasets/" + datasetId + "/visualization"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.datasetId").value(datasetId))
                .andExpect(jsonPath("$.data.totalRows").value(3))
                .andExpect(jsonPath("$.data.totalColumns").value(3))
                .andExpect(jsonPath("$.data.totalMissingValues").value(1))
                .andExpect(jsonPath("$.data.duplicateRows").value(0))
                .andExpect(jsonPath("$.data.missingByColumn").isArray())
                .andExpect(jsonPath("$.data.invalidByColumn").isArray())
                .andExpect(jsonPath("$.data.outliersByColumn").isArray());
    }

    @Test
    void numericAndCategoricalColumnStatisticsAreCalculated() throws Exception {
        String datasetId = datasetIdString(
                "Name,Age,City\nAlice,10,Pune\nBob,20,Pune\nCarol,30,Mumbai\nDan,,Delhi\n",
                "columns.csv");

        mockMvc.perform(get("/api/datasets/" + datasetId + "/columns/Age/statistics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.columnName").value("Age"))
                .andExpect(jsonPath("$.data.dataType").value("NUMERIC"))
                .andExpect(jsonPath("$.data.missingValues").value(1))
                .andExpect(jsonPath("$.data.minimum").value(10.0))
                .andExpect(jsonPath("$.data.maximum").value(30.0))
                .andExpect(jsonPath("$.data.average").value(20.0))
                .andExpect(jsonPath("$.data.median").value(20.0));

        mockMvc.perform(get("/api/datasets/" + datasetId + "/columns/City/statistics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.columnName").value("City"))
                .andExpect(jsonPath("$.data.dataType").value("TEXT_OR_CATEGORICAL"))
                .andExpect(jsonPath("$.data.uniqueValues").value(3))
                .andExpect(jsonPath("$.data.frequentValues").isArray());
    }

    @Test
    void beforeAndAfterComparisonUsesCleanedAnalysis() throws Exception {
        String originalId = datasetIdString(
                "Name,Age\nAlice,20\nBob,\nAlice,20\n",
                "comparison.csv");

        String cleanResponse = mockMvc.perform(post("/api/datasets/" + originalId + "/clean")
                .contentType("application/json")
                .content("{\"operations\":["
                        + "{\"column\":\"Age\",\"operation\":\"fill_median\",\"value\":\"\"},"
                        + "{\"column\":\"All columns\",\"operation\":\"remove_duplicates\",\"value\":\"\"}]}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String cleanedId = objectMapper.readTree(cleanResponse)
                .path("data").path("cleanedDatasetId").asText();

        mockMvc.perform(get("/api/datasets/" + originalId
                        + "/comparison/" + cleanedId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.originalDatasetId").value(originalId))
                .andExpect(jsonPath("$.data.cleanedDatasetId").value(cleanedId))
                .andExpect(jsonPath("$.data.modifiedCells").value(1))
                .andExpect(jsonPath("$.data.removedRows").value(1))
                .andExpect(jsonPath("$.data.qualityScore").isMap());
    }

    @Test
    void aiContextDistinguishesOriginalAndCleanedDatasets() throws Exception {
        String originalId = datasetIdString(
                "Name,Age\nAlice,20\nBob,\nAlice,20\n",
                "ai-cleaning-context.csv");
        DatasetAiContext originalContext = contextBuilder.build(originalId);
        assertNull(originalContext.cleaning());

        String cleanResponse = mockMvc.perform(post("/api/datasets/" + originalId + "/clean")
                .contentType("application/json")
                .content("{\"operations\":["
                        + "{\"column\":\"Age\",\"operation\":\"fill_median\",\"value\":\"\"},"
                        + "{\"column\":\"All columns\",\"operation\":\"remove_duplicates\",\"value\":\"\"}]}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String cleanedId = objectMapper.readTree(cleanResponse)
                .path("data").path("cleanedDatasetId").asText();

        DatasetAiContext cleanedContext = contextBuilder.build(cleanedId);
        assertNotNull(cleanedContext.cleaning());
        assertEquals(originalId, cleanedContext.cleaning().originalDatasetId());
        assertEquals(cleanedId, cleanedContext.cleaning().cleanedDatasetId());
        assertEquals(1, cleanedContext.cleaning().modifiedCells());
        assertEquals(1, cleanedContext.cleaning().removedRows());
        assertTrue(cleanedContext.cleaning().historyAvailable());
        assertEquals(2, cleanedContext.cleaning().history().size());
        assertTrue(cleanedContext.cleaning().history().stream()
                .allMatch(entry -> entry.timestamp() != null));
        assertTrue(cleanedContext.cleaning().history().stream()
                .anyMatch(entry -> entry.operation().equals("fill_median")));
        assertTrue(cleanedContext.cleaning().history().stream()
                .anyMatch(entry -> entry.operation().equals("remove_duplicates")));
        assertTrue(cleanedContext.cleaning().originalQualityScore() >= 0);
        assertTrue(cleanedContext.cleaning().cleanedQualityScore() >= 0);
    }

    @Test
    void aiContextMarksCleanedDatasetWithoutRecordedHistory() throws Exception {
        String originalId = datasetIdString(
                "Name,Age\nAlice,20\nBob,\n",
                "missing-cleaning-history.csv");
        DatasetPreview original = datasetService.getPreview(originalId);
        DatasetPreview cleaned = new DatasetPreview(
                "cleaned-without-history", "cleaned_missing_history.csv",
                original.fileFormat(), original.totalRows(), original.totalColumns(),
                original.fileSize(), original.fileSizeDisplay(), original.columnHeaders(),
                original.records(), "CLEANED");
        datasetService.registerCleanedDataset(
                cleaned, datasetService.getStoredPath(originalId));

        DatasetAiContext context = contextBuilder.build("cleaned-without-history");
        assertNotNull(context.cleaning());
        assertNull(context.cleaning().originalDatasetId());
        assertEquals("cleaned-without-history",
                context.cleaning().cleanedDatasetId());
        assertTrue(!context.cleaning().historyAvailable());
    }

    @Test
    void visualizationEndpointsRejectUnknownAndInvalidColumns() throws Exception {
        mockMvc.perform(get("/api/datasets/unknown-id/visualization"))
                .andExpect(status().isNotFound());

        String datasetId = datasetIdString("Name,Age\nAlice,20\n", "invalid-column.csv");
        mockMvc.perform(get("/api/datasets/" + datasetId + "/columns/Unknown/statistics"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/datasets/" + datasetId + "/comparison/missing-cleaned-id"))
                .andExpect(status().isNotFound());
    }

    @Test
    void emptyDatasetVisualizationIsSafe() throws Exception {
        String datasetId = datasetIdString("Name,Age\n", "empty-data.csv");
        mockMvc.perform(get("/api/datasets/" + datasetId + "/visualization"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalRows").value(0))
                .andExpect(jsonPath("$.data.totalColumns").value(2));
    }

    private record AiChatRequestJson(String message) {}

    private byte[] createXlsx() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Primary");
            workbook.createSheet("Ignored");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("Name");
            header.createCell(1).setCellValue("Score");
            header.createCell(2).setCellValue("Formula");
            Row first = sheet.createRow(1);
            first.createCell(0).setCellValue("Maya");
            first.createCell(1).setCellValue(95);
            first.createCell(2).setCellFormula("B2/10");
            Row second = sheet.createRow(2);
            second.createCell(0).setCellValue("Aarav");
            second.createCell(1).setCellValue(88);
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private byte[] createXls() throws Exception {
        try (HSSFWorkbook workbook = new HSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Legacy");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("Item");
            header.createCell(1).setCellValue("Quantity");
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("Notebook");
            row.createCell(1).setCellValue(12);
            workbook.write(output);
            return output.toByteArray();
        }
    }
}
