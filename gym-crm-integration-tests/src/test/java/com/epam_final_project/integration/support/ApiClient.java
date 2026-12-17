package com.epam_final_project.integration.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/** A plain HTTP client for the services' REST APIs (JSON in and out), as an outside caller would use them. */
public final class ApiClient {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    /** Status, headers and body of one response. */
    public record ApiResponse(int status, HttpResponse<String> raw) {
        public JsonNode json() {
            try {
                return OBJECT_MAPPER.readTree(raw.body());
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Not JSON (status " + status + "): " + raw.body(), e);
            }
        }

        public String header(String name) {
            return raw.headers().firstValue(name).orElse(null);
        }

        public String body() {
            return raw.body();
        }
    }

    private ApiClient() {
    }

    public static ApiResponse get(String url, String bearerToken) {
        return send(request(url, bearerToken).GET());
    }

    public static ApiResponse getWithBasicAuth(String url, String username, String password) {
        String credentials = Base64.getEncoder()
                .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
        return send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json").header("Authorization", "Basic " + credentials).GET());
    }

    public static ApiResponse post(String url, Object body, String bearerToken) {
        return send(request(url, bearerToken).POST(HttpRequest.BodyPublishers.ofString(json(body))));
    }

    public static ApiResponse put(String url, Object body, String bearerToken) {
        return send(request(url, bearerToken).PUT(HttpRequest.BodyPublishers.ofString(json(body))));
    }

    public static ApiResponse patch(String url, Object body, String bearerToken) {
        return send(request(url, bearerToken).method("PATCH", HttpRequest.BodyPublishers.ofString(json(body))));
    }

    public static ApiResponse delete(String url, String bearerToken) {
        return send(request(url, bearerToken).DELETE());
    }

    private static HttpRequest.Builder request(String url, String bearerToken) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json");
        if (bearerToken != null) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        return builder;
    }

    private static ApiResponse send(HttpRequest.Builder request) {
        try {
            HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new ApiResponse(response.statusCode(), response);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String json(Object body) {
        try {
            return OBJECT_MAPPER.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
