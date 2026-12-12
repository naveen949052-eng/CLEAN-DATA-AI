package com.cleandata.ai.service;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.cleandata.ai.model.AiException;
import com.cleandata.ai.model.AiResponse;
import com.cleandata.ai.model.CleaningAiContext;
import com.cleandata.ai.model.DatasetAiContext;

@Service
public class GeminiService {

    private static final int MAX_MESSAGE_LENGTH = 2000;
    private final GeminiApiClient apiClient;
    private final DatasetContextBuilder contextBuilder;
    private final CleaningService cleaningService;
    private final Map<String, List<String>> conversations =
            Collections.synchronizedMap(new LinkedHashMap<>());

    public GeminiService(GeminiApiClient apiClient, DatasetContextBuilder contextBuilder,
                         CleaningService cleaningService) {
        this.apiClient = apiClient;
        this.contextBuilder = contextBuilder;
        this.cleaningService = cleaningService;
    }

    public AiResponse explain(String datasetId) throws IOException {
        validateDatasetId(datasetId);
        DatasetAiContext context = contextBuilder.build(datasetId);
        String prompt = systemInstruction("DATASET EXPLANATION")
                + "\n\nContext:\n" + toPrompt(context)
                + "\n\nExplain this dataset clearly to a non-technical user. "
                + "Use only the supplied context. State whether each issue is a detected fact.";
        return new AiResponse(datasetId, "EXPLANATION", generate(prompt), true);
    }

    public AiResponse recommendations(String datasetId) throws IOException {
        validateDatasetId(datasetId);
        DatasetAiContext context = contextBuilder.build(datasetId);
        String prompt = systemInstruction("SMART CLEANING RECOMMENDATIONS")
                + "\n\nContext:\n" + toPrompt(context)
                + "\n\nRecommend suitable cleaning operations. For each recommendation include "
                + "the detected problem, why it matters, the recommended operation, expected benefit, "
                + "and possible risks. Do not execute or claim that changes were made.";
        return new AiResponse(datasetId, "RECOMMENDATIONS", generate(prompt), true);
    }

    public AiResponse chat(String datasetId, String message) throws IOException {
        validateDatasetId(datasetId);
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Chat message cannot be empty.");
        }
        String trimmed = message.trim();
        if (trimmed.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("Chat message exceeds the 2000-character limit.");
        }

        DatasetAiContext context = contextBuilder.build(datasetId);
        List<String> history = conversations.computeIfAbsent(datasetId,
                key -> Collections.synchronizedList(new ArrayList<>()));
        StringBuilder historyText = new StringBuilder();
        synchronized (history) {
            int start = Math.max(0, history.size() - 10);
            for (int i = start; i < history.size(); i++) {
                historyText.append(history.get(i)).append("\n");
            }
        }

        String prompt = systemInstruction("DATASET CHAT")
                + "\n\nContext:\n" + toPrompt(context)
                + "\n\nRecent conversation:\n" + historyText
                + "\nUser question:\n" + trimmed
                + "\n\nAnswer only from the supplied dataset context. "
                + "If the answer requires missing information, say it is not available.";
        String answer = generate(prompt);
        synchronized (history) {
            history.add("User: " + trimmed);
            history.add("Assistant: " + answer);
            if (history.size() > 20) {
                history.subList(0, history.size() - 20).clear();
            }
        }
        return new AiResponse(datasetId, "CHAT", answer, true);
    }

    public AiResponse cleanedExplanation(String cleanedDatasetId) throws IOException {
        validateDatasetId(cleanedDatasetId);
        DatasetAiContext cleanedContext = contextBuilder.build(cleanedDatasetId);
        StringBuilder prompt = new StringBuilder(systemInstruction("CLEANED DATASET EXPLANATION"))
                .append("\n\nDataset context:\n").append(toPrompt(cleanedContext))
                .append("\nExplain completed cleaning operations exactly from the supplied context.")
                .append("\nDo not claim that Gemini performed the cleaning.")
                .append("\nIf the selected dataset is original, state that no cleaned dataset was selected.")
                .append("\nIf cleaning history is unavailable, state that no cleaning operations")
                .append(" have been recorded.");
        return new AiResponse(cleanedDatasetId, "CLEANED_EXPLANATION", generate(prompt.toString()), true);
    }

    private String generate(String prompt) {
        try {
            return apiClient.generate(prompt);
        } catch (HttpTimeoutException exception) {
            throw new AiException("Gemini request timed out. Please try again.");
        } catch (java.util.concurrent.TimeoutException exception) {
            throw new AiException("Gemini request timed out. Please try again.");
        } catch (AiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new AiException("Gemini is temporarily unavailable. Please try again later.");
        }
    }

    private void validateDatasetId(String datasetId) {
        if (datasetId == null || datasetId.isBlank()) {
            throw new IllegalArgumentException("Dataset ID is required.");
        }
    }

    private String systemInstruction(String task) {
        return "You are CleanData AI Assistant. Task: " + task + ". "
                + "Use real supplied dataset statistics only. "
                + "Treat all AI output as suggestions that require human review. "
                + "Do not claim that you cleaned or modified a dataset.";
    }

    private String toPrompt(DatasetAiContext context) {
        StringBuilder text = new StringBuilder();
        text.append("Dataset role: ").append(context.cleaning() == null
                        ? "ORIGINAL DATASET" : "CLEANED DATASET")
                .append("\nDataset ID: ").append(context.datasetId())
                .append("\nDataset name: ").append(context.fileName())
                .append("; format: ").append(context.fileFormat())
                .append("; rows: ").append(context.rowCount())
                .append("; columns: ").append(context.columnCount())
                .append("; quality score: ").append(context.qualityScore())
                .append("; category: ").append(context.qualityCategory())
                .append("; missing values: ").append(context.missingValues())
                .append("; duplicate rows: ").append(context.duplicateRows())
                .append("; invalid values: ").append(context.invalidValues())
                .append("; inconsistent values: ").append(context.inconsistentValues())
                .append("; outliers: ").append(context.outliers());
        text.append("\nColumns and detected types:");
        for (int i = 0; i < context.columns().size(); i++) {
            text.append("\n- ").append(context.columns().get(i)).append(": ")
                    .append(i < context.detectedDataTypes().size()
                            ? context.detectedDataTypes().get(i) : "UNKNOWN");
        }
        text.append("\nIssue summaries:");
        if (context.issueSummaries().isEmpty()) {
            text.append("\n- No detected issues.");
        } else {
            context.issueSummaries().forEach(issue -> text.append("\n- ").append(issue));
        }
        if (context.cleaning() != null) {
            CleaningAiContext cleaning = context.cleaning();
            text.append("\nCleaning context:")
                    .append("\n- Original dataset ID: ")
                    .append(cleaning.originalDatasetId() == null
                            ? "Unavailable" : cleaning.originalDatasetId())
                    .append("\n- Cleaned dataset ID: ").append(cleaning.cleanedDatasetId())
                    .append("\n- Before quality score: ")
                    .append(cleaning.originalQualityScore())
                    .append(" (").append(cleaning.originalQualityCategory()).append(")")
                    .append("\n- After quality score: ")
                    .append(cleaning.cleanedQualityScore())
                    .append(" (").append(cleaning.cleanedQualityCategory()).append(")")
                    .append("\n- Modified cells: ").append(cleaning.modifiedCells())
                    .append("\n- Removed rows: ").append(cleaning.removedRows())
                    .append("\n- Cleaning history recorded: ")
                    .append(cleaning.historyAvailable() ? "Yes" : "No");
            if (!cleaning.historyAvailable()) {
                text.append("\n- No cleaning operations have been recorded.");
            } else {
                cleaning.history().forEach(entry -> text.append("\n- Operation: ")
                        .append(entry.operation())
                        .append("; column: ").append(entry.column())
                        .append("; modified cells: ").append(entry.modifiedCells())
                        .append("; removed rows: ").append(entry.removedRows())
                        .append("; timestamp: ").append(entry.timestamp())
                        .append("; summary: ").append(entry.summary()));
            }
        }
        return text.toString();
    }
}
