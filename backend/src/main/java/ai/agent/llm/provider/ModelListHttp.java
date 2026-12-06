package ai.agent.llm.provider;

import ai.agent.llm.ModelListException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.time.Instant;
import java.util.Map;

/**
 * GET of a provider's JSON model list. Failures become {@link ModelListException} with only the
 * status or the error type, so neither the api-key nor the provider's answer reach logs.
 */
final class ModelListHttp {

    /** Input modalities of a model that reads text and images. */
    static final List<String> TEXT_IMAGE = List.of("text", "image");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private ModelListHttp() {
    }

    static JsonNode get(String url, Map<String, String> headers, Duration timeout) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout == null ? Duration.ofSeconds(60) : timeout)
                .header("Accept", "application/json")
                .GET();
        headers.forEach(request::header);
        HttpResponse<String> response;
        try {
            response = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ModelListException(e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelListException("interrupted");
        }
        if (response.statusCode() / 100 != 2) {
            throw new ModelListException("HTTP " + response.statusCode());
        }
        try {
            return JSON.readTree(response.body());
        } catch (RuntimeException e) {
            throw new ModelListException("invalid JSON");
        }
    }

    /** Base URL without trailing slashes, plus "/models". */
    static String modelsUrl(String baseUrl, String fallback) {
        String base = baseUrl == null || baseUrl.isBlank() ? fallback : baseUrl.strip();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/models";
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isString() && !value.stringValue().isBlank() ? value.stringValue() : null;
    }

    static Integer integer(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isNumber() ? value.intValue() : null;
    }

    static long epochSeconds(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return 0;
        }
        if (value.isNumber()) {
            return value.longValue();
        }
        try {
            return Instant.parse(value.stringValue()).getEpochSecond();
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
