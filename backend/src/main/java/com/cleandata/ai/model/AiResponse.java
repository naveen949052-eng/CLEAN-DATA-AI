package com.cleandata.ai.model;

public record AiResponse(
        String datasetId,
        String responseType,
        String message,
        boolean suggestionsOnly
) {}
