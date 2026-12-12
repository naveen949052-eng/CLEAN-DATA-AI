package com.cleandata.ai.service;

public interface GeminiApiClient {
    String generate(String prompt) throws Exception;
}
