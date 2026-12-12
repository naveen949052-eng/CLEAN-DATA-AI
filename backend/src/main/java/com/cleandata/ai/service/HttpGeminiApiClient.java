package com.cleandata.ai.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.cleandata.ai.config.GeminiProperties;
import com.cleandata.ai.model.AiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

@Component
public class HttpGeminiApiClient implements GeminiApiClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(HttpGeminiApiClient.class);
    private static final int MAX_ERROR_DETAIL_LENGTH = 512;
    private static final Pattern SENSITIVE_FIELD_PATTERN = Pattern.compile(
            "(?i)[\"']?(authorization|x-goog-api-key|api[_-]?key)[\"']?\\s*[:=]\\s*[\"']?"
                    + "[^\",}]+");
    private static final Pattern BEARER_TOKEN_PATTERN = Pattern.compile(
            "(?i)Bearer\\s+[A-Za-z0-9._~+/=-]+");
    private static final Pattern GOOGLE_API_KEY_PATTERN = Pattern.compile(
            "(?i)AIza[0-9A-Za-z_-]{20,}");

    private final GeminiProperties properties;
    private final ObjectMapper objectMapper;

    public HttpGeminiApiClient(GeminiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public String generate(String prompt) throws Exception {
        String apiKey = properties.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new AiException("Gemini is not configured. Set the GEMINI_API_KEY environment variable before using the AI assistant.");
        }
        apiKey = apiKey.trim();
        if (prompt == null || prompt.isBlank()) {
            throw new AiException("The AI prompt is empty.");
        }

        ObjectNode root = objectMapper.createObjectNode();
        ArrayNode contents = root.putArray("contents");
        ObjectNode content = contents.addObject();
        ArrayNode parts = content.putArray("parts");
        parts.addObject().put("text", prompt);

        String endpoint = properties.getEndpoint().replaceAll("/+$", "")
                + "/" + properties.getModel() + ":generateContent";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(Math.max(5, properties.getTimeoutSeconds())))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(root)))
                .build();

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(5, properties.getTimeoutSeconds())))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            logApiFailure(status, response.body(), apiKey);
            throw apiFailure(status);
        }

        JsonNode body = objectMapper.readTree(response.body());
        JsonNode text = body.at("/candidates/0/content/parts/0/text");
        if (!text.isTextual() || text.asText().isBlank()) {
            throw new AiException("Gemini returned an invalid or empty response.");
        }
        return text.asText().trim();
    }

    private AiException apiFailure(int status) {
        if (status == 400) {
            return new AiException("Gemini rejected the request. Verify the configured model and request settings.");
        }
        if (status == 401 || status == 403) {
            return new AiException("Gemini authentication failed. Verify the GEMINI_API_KEY configuration.");
        }
        if (status == 404) {
            return new AiException("Gemini model or endpoint was not found. Verify GEMINI_MODEL and GEMINI_ENDPOINT.");
        }
        if (status == 429) {
            return new AiException("Gemini rate limit reached. Please wait and try again.");
        }
        if (status >= 500 && status <= 599) {
            return new AiException("Gemini service is temporarily unavailable. Please try again later.");
        }
        return new AiException("Gemini request failed with HTTP status " + status + ".");
    }

    private void logApiFailure(int status, String responseBody, String apiKey) {
        LOGGER.warn("Gemini API request failed: status={}, error={}",
                status, sanitizeErrorDetails(responseBody, apiKey));
    }

    private String sanitizeErrorDetails(String responseBody, String apiKey) {
        if (responseBody == null || responseBody.isBlank()) {
            return "<empty>";
        }
        String sanitized = responseBody.replace(apiKey, "[REDACTED]");
        sanitized = SENSITIVE_FIELD_PATTERN.matcher(sanitized)
                .replaceAll("[REDACTED]");
        sanitized = BEARER_TOKEN_PATTERN.matcher(sanitized)
                .replaceAll("Bearer [REDACTED]");
        sanitized = GOOGLE_API_KEY_PATTERN.matcher(sanitized)
                .replaceAll("[REDACTED]");
        sanitized = sanitized.replaceAll("\\s+", " ").trim();
        if (sanitized.length() > MAX_ERROR_DETAIL_LENGTH) {
            sanitized = sanitized.substring(0, MAX_ERROR_DETAIL_LENGTH) + "...";
        }
        return sanitized;
    }
}
