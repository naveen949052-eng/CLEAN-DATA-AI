package com.cleandata.ai.model;

public record QualityIssue(
        String type,
        String severity,
        String columnName,
        String description,
        String recommendation
) {}
