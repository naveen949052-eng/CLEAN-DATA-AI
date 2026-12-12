package com.cleandata.ai.model;

import java.util.List;

public record ColumnStatistics(
        String columnName,
        String dataType,
        int totalValues,
        int missingValues,
        int uniqueValues,
        int duplicateValues,
        Double minimum,
        Double maximum,
        Double average,
        Double median,
        List<CategoryCount> frequentValues
) {
    public record CategoryCount(String value, int count) {}
}
