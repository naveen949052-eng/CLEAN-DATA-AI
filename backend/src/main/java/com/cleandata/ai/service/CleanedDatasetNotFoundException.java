package com.cleandata.ai.service;

public class CleanedDatasetNotFoundException extends RuntimeException {
    public CleanedDatasetNotFoundException(String datasetId) {
        super("No cleaned dataset exists for dataset: " + datasetId);
    }
}
