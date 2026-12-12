package com.cleandata.ai.model;

import java.util.List;

public record CleaningRequest(List<CleaningOperation> operations) {}
