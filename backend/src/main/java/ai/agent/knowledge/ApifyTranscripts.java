package ai.agent.knowledge;

import ai.agent.engine.LlmFailures;
import ai.agent.security.SecretMasker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The captions of YouTube videos, by a paid service of Apify. The request is asynchronous: its id lets the text be read
 * later, even after a restart. The service was chosen among three, on real videos (change youtube-documents, D2).
 */
@Component
class ApifyTranscripts {

    static final String ACTOR = "tidydata~youtube-transcript-scraper";
    /** The most one request may cost, in US$. */
    static final String MAX_COST = "0.05";
    static final Duration LIMIT = Duration.ofMinutes(5);

    private static final Set<String> FINISHED = Set.of("SUCCEEDED", "FAILED", "TIMED-OUT", "ABORTED");
    /** Limits of the plan that another run ending solves; they come as 402, like the lack of credit. */
    private static final Set<String> BUSY = Set.of("concurrent-runs-limit-exceeded", "actor-memory-limit-exceeded");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9]{1,64}");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** {@code finishedAt} is null until the end. {@code cost} is zero for some seconds after the end, even when the text was charged. */
    record Run(String id, String status, String datasetId, Instant startedAt, Instant finishedAt, BigDecimal cost) {

        boolean finished() {
            return FINISHED.contains(status);
        }
    }

    /** {@code status} is the video's: the run succeeds even when there is no text. */
    record Transcript(String status, String title, String text) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String apiUrl;
    private final String token;
    private final Duration timeout;

    @Autowired
    ApifyTranscripts(@Value("${agent.apify.api-url:https://api.apify.com}") String apiUrl, @Value("${agent.apify.token:}") String token) {
        this(apiUrl, token, Duration.ofSeconds(30));
    }

    ApifyTranscripts(String apiUrl, String token, Duration timeout) {
        this.apiUrl = apiUrl.strip().replaceAll("/+$", "");
        this.token = token.strip();
        this.timeout = timeout;
        SecretMasker.register(this.token);
    }

    boolean available() {
        return !token.isEmpty();
    }

    /** Asks for the text. A null language is the video's own. */
    Run start(String videoId, String language) {
        Map<String, Object> input = Map.of("sources", List.of(YoutubeVideo.url(videoId)), "maxVideosPerSource", 1,
                "languages", language == null ? List.of() : List.of(language), "textFormat", "paragraphs",
                "includeSegments", false, "includeChapters", false, "includeDescription", false);
        return run(call(request("/v2/acts/" + ACTOR + "/runs?maxTotalChargeUsd=" + MAX_COST + "&timeout=" + LIMIT.toSeconds())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(input))), false));
    }

    Run run(String id) {
        return run(call(request("/v2/actor-runs/" + id), true));
    }

    Transcript transcript(Run run) {
        JsonNode items = call(request("/v2/datasets/" + run.datasetId() + "/items?limit=1&fields=status,title,transcript"), true);
        JsonNode item = items.path(0);
        String status = item.path("status").asString("");
        if (status.isEmpty()) {
            throw unexpected();
        }
        return new Transcript(status, item.path("title").asString(""), item.path("transcript").asString(""));
    }

    void abort(String id) {
        call(request("/v2/actor-runs/" + id + "/abort").POST(HttpRequest.BodyPublishers.noBody()), false);
    }

    private static Run run(JsonNode answer) {
        JsonNode run = answer.path("data");
        String id = run.path("id").asString("");
        String dataset = run.path("defaultDatasetId").asString("");
        String status = run.path("status").asString("");
        if (!ID.matcher(id).matches() || !ID.matcher(dataset).matches() || status.isEmpty()) {
            throw unexpected();
        }
        return new Run(id, status, dataset, instant(run.path("startedAt").asString(""), Instant.now()),
                instant(run.path("finishedAt").asString(""), null),
                run.path("usageTotalUsd").isNumber() ? run.path("usageTotalUsd").decimalValue() : BigDecimal.ZERO);
    }

    private static Instant instant(String value, Instant missing) {
        try {
            return Instant.parse(value);
        } catch (RuntimeException e) {
            return missing;
        }
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(apiUrl + path)).timeout(timeout);
    }

    /** {@code repeatable}: a call that got no answer can be made again without paying twice. */
    private JsonNode call(HttpRequest.Builder request, boolean repeatable) {
        HttpResponse<String> response;
        try {
            response = http.send(request.header("Authorization", "Bearer " + token).build(), HttpResponse.BodyHandlers.ofString());
        } catch (IllegalArgumentException e) {
            throw refused(); // the token has characters no header takes; the exception would show it
        } catch (IOException e) {
            throw new TranscriptException(LlmFailures.SERVER_ERROR, "Could not reach Apify. Try again.", repeatable);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TranscriptException(LlmFailures.SERVER_ERROR, "The request was interrupted.");
        }
        int status = response.statusCode();
        if (status / 100 == 2) {
            try {
                return JSON.readTree(response.body());
            } catch (RuntimeException e) {
                throw unexpected();
            }
        }
        throw switch (status) {
            case 401, 403 -> refused();
            case 402 -> BUSY.contains(errorType(response.body())) ? limited()
                    : new TranscriptException(TranscriptException.NO_CREDIT, "The Apify account has no credit left for this request.");
            case 404 -> new TranscriptException(TranscriptException.GONE, "Apify no longer has this request. Try again.");
            case 429 -> limited();
            default -> new TranscriptException(LlmFailures.SERVER_ERROR, "Apify answered with an error (HTTP " + status + "). Try again.",
                    repeatable && status >= 500);
        };
    }

    private static String errorType(String body) {
        try {
            return JSON.readTree(body).path("error").path("type").asString("");
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static TranscriptException refused() {
        return new TranscriptException(TranscriptException.TOKEN_REFUSED, "Apify refused the token: check APIFY_TOKEN.");
    }

    private static TranscriptException limited() {
        return new TranscriptException(LlmFailures.RATE_LIMIT, "The Apify account is at the limit of its plan. Try again in a few minutes.", true);
    }

    private static TranscriptException unexpected() {
        return new TranscriptException(LlmFailures.SERVER_ERROR, "The transcript service sent an unexpected answer.");
    }
}
