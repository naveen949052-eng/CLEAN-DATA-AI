package com.cleandata.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.cleandata.ai.config.GeminiProperties;
import com.cleandata.ai.model.AiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class HttpGeminiApiClientTests {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void usesCorrectDefaultGeminiModel() {
        assertEquals("gemini-3.5-flash-lite", new GeminiProperties().getModel());
    }

    @Test
    void sendsExpectedGeminiRequestAndParsesResponse() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> apiKeyHeader = new AtomicReference<>();
        AtomicReference<String> requestPath = new AtomicReference<>();
        server = startServer(exchange -> {
            requestPath.set(exchange.getRequestURI().getPath());
            apiKeyHeader.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8));
            respond(exchange, 200, "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"ok\"}]}}]}");
        });

        HttpGeminiApiClient client = clientForServer("test-key");
        assertEquals("ok", client.generate("test prompt"));
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent",
                requestPath.get());
        assertEquals("test-key", apiKeyHeader.get());
        assertTrue(requestBody.get().contains("\"text\":\"test prompt\""));
    }

    @ParameterizedTest
    @CsvSource({
            "400, Gemini rejected the request. Verify the configured model and request settings.",
            "401, Gemini authentication failed. Verify the GEMINI_API_KEY configuration.",
            "403, Gemini authentication failed. Verify the GEMINI_API_KEY configuration.",
            "404, Gemini model or endpoint was not found. Verify GEMINI_MODEL and GEMINI_ENDPOINT.",
            "429, Gemini rate limit reached. Please wait and try again.",
            "500, Gemini service is temporarily unavailable. Please try again later.",
            "503, Gemini service is temporarily unavailable. Please try again later."
    })
    void mapsGeminiHttpFailures(int status, String expectedMessage) throws Exception {
        server = startServer(exchange -> respond(exchange, status,
                "{\"error\":{\"message\":\"request failed\"}}"));

        AiException exception = assertThrows(AiException.class,
                () -> clientForServer("test-key").generate("test prompt"));
        assertEquals(expectedMessage, exception.getMessage());
    }

    @Test
    void diagnosticLogSanitizesApiKeyAndAuthorization() throws Exception {
        String apiKey = "test-api-key";
        server = startServer(exchange -> respond(exchange, 404,
                "{\"error\":{\"message\":\"" + apiKey
                        + "\",\"authorization\":\"Bearer secret-token\"}}"));
        Logger logger = (Logger) org.slf4j.LoggerFactory.getLogger(HttpGeminiApiClient.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            assertThrows(AiException.class,
                    () -> clientForServer(apiKey).generate("test prompt"));
            String logs = appender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .reduce("", (left, right) -> left + right);
            assertTrue(logs.contains("status=404"));
            assertFalse(logs.contains(apiKey));
            assertFalse(logs.contains("Bearer secret-token"));
            assertFalse(logs.contains("authorization"));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    private HttpGeminiApiClient clientForServer(String apiKey) {
        GeminiProperties properties = new GeminiProperties();
        properties.setApiKey(apiKey);
        properties.setEndpoint("http://127.0.0.1:" + server.getAddress().getPort()
                + "/v1beta/models");
        properties.setModel("gemini-3.5-flash-lite");
        return new HttpGeminiApiClient(properties, new ObjectMapper());
    }

    private HttpServer startServer(HttpExchangeHandler handler) throws IOException {
        HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/", exchange -> {
            try {
                handler.handle(exchange);
            } finally {
                exchange.close();
            }
        });
        httpServer.start();
        return httpServer;
    }

    private static void respond(HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @FunctionalInterface
    private interface HttpExchangeHandler {
        void handle(HttpExchange exchange) throws IOException;
    }
}
