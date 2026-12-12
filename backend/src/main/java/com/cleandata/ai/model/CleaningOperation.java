package com.cleandata.ai.model;

public record CleaningOperation(
        String column,
        String operation,
        String value
) {}
