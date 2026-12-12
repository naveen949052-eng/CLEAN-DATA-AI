package com.cleandata.ai.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.cleandata.ai.model.CleaningAiContext;
import com.cleandata.ai.model.DatasetAiContext;

class GeminiServiceCleaningContextTests {

    @Test
    void cleanedExplanationStatesWhenNoCleaningHistoryWasRecorded() throws Exception {
        GeminiApiClient apiClient = mock(GeminiApiClient.class);
        DatasetContextBuilder contextBuilder = mock(DatasetContextBuilder.class);
        CleaningService cleaningService = mock(CleaningService.class);
        when(apiClient.generate(anyString())).thenReturn("No cleaning operations recorded.");
        when(contextBuilder.build("cleaned-id")).thenReturn(cleanedContextWithoutHistory());

        GeminiService service = new GeminiService(apiClient, contextBuilder, cleaningService);
        service.cleanedExplanation("cleaned-id");

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(apiClient).generate(promptCaptor.capture());
        String prompt = promptCaptor.getValue();
        assertTrue(prompt.contains("Dataset role: CLEANED DATASET"));
        assertTrue(prompt.contains("Original dataset ID: original-id"));
        assertTrue(prompt.contains("Cleaned dataset ID: cleaned-id"));
        assertTrue(prompt.contains("Cleaning history recorded: No"));
        assertTrue(prompt.contains("No cleaning operations have been recorded."));
    }

    private DatasetAiContext cleanedContextWithoutHistory() {
        CleaningAiContext cleaning = new CleaningAiContext(
                "original-id", "cleaned-id", 80, "Fair",
                95, "Excellent", 0, 0, false, List.of());
        return new DatasetAiContext(
                "cleaned-id", "cleaned_students.csv", "CSV", 4, 4,
                List.of("Name", "Age"), List.of("TEXT_OR_CATEGORICAL", "NUMERIC"),
                95, "Excellent", 0, 0, 0, 0, 0,
                List.of("No detected issues."), List.of(), cleaning);
    }
}
