package com.cleandata.ai.model;

import java.util.List;

public record OutlierAnalysis(
        boolean applicable,
        double q1,
        double q3,
        double iqr,
        double lowerBound,
        double upperBound,
        int count,
        List<String> examples
) {
    public static OutlierAnalysis notApplicable() {
        return new OutlierAnalysis(false, 0, 0, 0, 0, 0, 0, List.of());
    }
}
