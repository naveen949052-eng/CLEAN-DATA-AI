package com.cleandata.ai.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    @GetMapping("/api/health")
    public Map<String, String> health() {
        Map<String, String> response = new LinkedHashMap<>();
        response.put("application", "CleanData AI");
        response.put("status", "UP");
        response.put("backend", "Spring Boot");
        response.put("version", "1.0.0");
        return response;
    }
}
