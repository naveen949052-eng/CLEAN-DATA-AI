package com.cleandata.ai;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.ByteArrayInputStream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.cleandata.ai.service.DatasetService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class Step7DownloadAndReportTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DatasetService datasetService;

    @Test
    void downloadsCleanedCsvAndPreservesOriginalFile() throws Exception {
        String csv = "Name,Age,City\nAlice,20,Pune\nBob,,Mumbai\n";
        String datasetId = uploadCsv(csv, "download.csv");
        byte[] originalBytes = Files.readAllBytes(datasetService.getStoredPath(datasetId));
        cleanDataset(datasetId);

        MvcResult initial = mockMvc.perform(get("/api/datasets/" + datasetId
                        + "/cleaned/download").param("format", "csv"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult result = mockMvc.perform(asyncDispatch(initial))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType("text/csv")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("cleaned_download.csv")))
                .andReturn();

        String downloaded = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(downloaded.contains("Alice,20,Pune"));
        assertTrue(downloaded.contains("Bob,20,Mumbai"));
        assertArrayEquals(originalBytes, Files.readAllBytes(datasetService.getStoredPath(datasetId)));
    }

    @Test
    void downloadsCleanedDataAsXlsxAndXls() throws Exception {
        String datasetId = uploadCsv("Name,Age\nAlice,20\nBob,\n", "conversion.csv");
        cleanDataset(datasetId);

        MvcResult xlsxInitial = mockMvc.perform(get("/api/datasets/" + datasetId
                        + "/cleaned/download").param("format", "xlsx"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult xlsxResult = mockMvc.perform(asyncDispatch(xlsxInitial))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("cleaned_conversion.xlsx")))
                .andReturn();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(
                xlsxResult.getResponse().getContentAsByteArray()))) {
            assertEquals("Cleaned Data", workbook.getSheetAt(0).getSheetName());
            assertEquals("Alice", workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
        }

        MvcResult xlsInitial = mockMvc.perform(get("/api/datasets/" + datasetId
                        + "/cleaned/download").param("format", "xls"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult xlsResult = mockMvc.perform(asyncDispatch(xlsInitial))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(
                        MediaType.parseMediaType("application/vnd.ms-excel")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("cleaned_conversion.xls")))
                .andReturn();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(
                xlsResult.getResponse().getContentAsByteArray()))) {
            assertEquals("Cleaned Data", workbook.getSheetAt(0).getSheetName());
        }
    }

    @Test
    void generatesPdfForUncleanedAndCleanedDatasets() throws Exception {
        String uncleanedId = uploadCsv("Name,Age\nAlice,20\nBob,\n", "uncleaned.pdf.csv");
        MvcResult uncleanedInitial = mockMvc.perform(
                        get("/api/datasets/" + uncleanedId + "/report/pdf"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult uncleaned = mockMvc.perform(asyncDispatch(uncleanedInitial))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("uncleaned.pdf-quality-report.pdf")))
                .andReturn();
        try (PDDocument document = PDDocument.load(
                uncleaned.getResponse().getContentAsByteArray())) {
            assertTrue(document.getNumberOfPages() >= 3);
        }

        String cleanedId = cleanDataset(uncleanedId);
        MvcResult cleanedInitial = mockMvc.perform(
                        get("/api/datasets/" + cleanedId + "/report/pdf"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult cleaned = mockMvc.perform(asyncDispatch(cleanedInitial))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("cleaned_uncleaned.pdf-quality-report.pdf")))
                .andReturn();
        try (PDDocument document = PDDocument.load(
                cleaned.getResponse().getContentAsByteArray())) {
            assertTrue(document.getNumberOfPages() >= 4);
        }
    }

    @Test
    void rejectsMissingCleanedDatasetInvalidFormatAndInvalidDatasetId() throws Exception {
        String datasetId = uploadCsv("Name,Age\nAlice,20\n", "missing.csv");

        mockMvc.perform(get("/api/datasets/" + datasetId + "/cleaned/download")
                        .param("format", "csv"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE,
                        containsString("application/json")));

        mockMvc.perform(get("/api/datasets/" + datasetId + "/cleaned/download")
                        .param("format", "json"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/datasets/not-a-real-id/cleaned/download")
                        .param("format", "csv"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/datasets/bad.id/cleaned/download")
                        .param("format", "csv"))
                .andExpect(status().isNotFound());
    }

    @Test
    void summaryCountsOnlyOriginalUploadedDatasets() throws Exception {
        JsonNode before = readSummary();
        int datasetCountBefore = before.path("data").path("totalDatasets").asInt();
        int rowsBefore = before.path("data").path("totalRowsProcessed").asInt();

        String datasetId = uploadCsv("Name,Age\nAlice,20\nBob,\n", "summary.csv");
        cleanDataset(datasetId);

        JsonNode after = readSummary();
        assertEquals(datasetCountBefore + 1,
                after.path("data").path("totalDatasets").asInt());
        assertEquals(rowsBefore + 2,
                after.path("data").path("totalRowsProcessed").asInt());
    }

    private String uploadCsv(String csv, String fileName) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName, "text/csv",
                csv.getBytes(StandardCharsets.UTF_8));
        String response = mockMvc.perform(multipart("/api/datasets/upload").file(file))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("datasetId").asText();
    }

    private String cleanDataset(String datasetId) throws Exception {
        String response = mockMvc.perform(post("/api/datasets/" + datasetId + "/clean")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"operations\":["
                                + "{\"column\":\"Age\",\"operation\":\"fill_mean\",\"value\":\"\"}]}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode json = objectMapper.readTree(response);
        return json.path("data").path("cleanedDatasetId").asText();
    }

    private JsonNode readSummary() throws Exception {
        String response = mockMvc.perform(get("/api/datasets/summary"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }
}
