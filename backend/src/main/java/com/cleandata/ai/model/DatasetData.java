package com.cleandata.ai.model;

import java.util.List;

public record DatasetData(List<String> headers, List<List<String>> rows) {}
