package com.example.checkout.acceptance;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HTTP-клиент приёмочных шагов для запросов к поднятому сервису.
 */
final class AcceptanceClient {

    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final int port;

    AcceptanceClient(int port) {
        this.port = port;
    }

    Reply postJson(String path, Map<String, Object> body) {
        return postRaw(path, JSON.writeValueAsString(body));
    }

    Reply postRaw(String path, String rawBody) {
        HttpRequest request = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(rawBody))
                .build();
        return send(request);
    }

    Reply get(String path) {
        HttpRequest request = HttpRequest.newBuilder(uri(path)).GET().build();
        return send(request);
    }

    Reply delete(String path) {
        HttpRequest request = HttpRequest.newBuilder(uri(path)).DELETE().build();
        return send(request);
    }

    static String encodeSegment(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8).replace("+", "%20");
    }

    static boolean parseStrictBoolean(String raw) {
        if ("true".equals(raw)) {
            return true;
        }
        if ("false".equals(raw)) {
            return false;
        }
        throw new IllegalArgumentException("Expected true or false, got: " + raw);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static Reply send(HttpRequest request) {
        try {
            HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            return new Reply(response.statusCode(), response.body());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException("HTTP request failed: " + request.uri(), e);
        }
    }

    record Reply(int status, String body) {

        JsonNode json() {
            return JSON.readTree(body);
        }
    }
}
