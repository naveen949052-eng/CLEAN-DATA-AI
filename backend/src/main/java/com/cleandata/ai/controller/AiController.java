package com.cleandata.ai.controller;

import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.cleandata.ai.model.AiChatRequest;
import com.cleandata.ai.model.AiException;
import com.cleandata.ai.model.AiResponse;
import com.cleandata.ai.model.ApiResponse;
import com.cleandata.ai.service.DatasetNotFoundException;
import com.cleandata.ai.service.GeminiService;

@RestController
@RequestMapping("/api/ai/datasets")
public class AiController {

    private final GeminiService geminiService;

    public AiController(GeminiService geminiService) {
        this.geminiService = geminiService;
    }

    @PostMapping("/{datasetId}/explain")
    public ApiResponse<AiResponse> explain(@PathVariable String datasetId) throws IOException {
        return ApiResponse.success("Dataset explanation generated.",
                geminiService.explain(datasetId));
    }

    @PostMapping("/{datasetId}/chat")
    public ApiResponse<AiResponse> chat(@PathVariable String datasetId,
                                        @RequestBody(required = false) AiChatRequest request)
            throws IOException {
        String message = request == null ? null : request.message();
        return ApiResponse.success("Chat response generated.",
                geminiService.chat(datasetId, message));
    }

    @PostMapping("/{datasetId}/recommendations")
    public ApiResponse<AiResponse> recommendations(@PathVariable String datasetId) throws IOException {
        return ApiResponse.success("Cleaning recommendations generated.",
                geminiService.recommendations(datasetId));
    }

    @PostMapping("/{datasetId}/cleaned-explanation")
    public ApiResponse<AiResponse> cleanedExplanation(@PathVariable String datasetId) throws IOException {
        return ApiResponse.success("Cleaned dataset explanation generated.",
                geminiService.cleanedExplanation(datasetId));
    }

    @ExceptionHandler(DatasetNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(DatasetNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(exception.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(ApiResponse.error(exception.getMessage()));
    }

    @ExceptionHandler(AiException.class)
    public ResponseEntity<ApiResponse<Void>> handleAiUnavailable(AiException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.error(exception.getMessage()));
    }
}
