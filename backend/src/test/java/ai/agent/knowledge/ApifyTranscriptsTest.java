package ai.agent.knowledge;

import ai.agent.knowledge.ApifyTranscripts.Run;
import ai.agent.security.SecretMasker;
import ai.agent.support.FakeApify;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class ApifyTranscriptsTest {

    private final FakeApify server = new FakeApify();
    private final ApifyTranscripts client = client(server.url(), FakeApify.TOKEN);

    @AfterEach
    void close() {
        server.close();
    }

    @Test
    void asksForOneVideoWithACeilingAndReadsTheText() {
        Run run = client.start("n1nBkfJDyZA", null);

        assertThat(run.finished()).isFalse();
        assertThat(server.paths.getFirst()).contains("/runs?maxTotalChargeUsd=0.05&timeout=300").doesNotContain(FakeApify.TOKEN);
        assertThat(server.requests.getFirst()).contains("\"sources\":[\"https://www.youtube.com/watch?v=n1nBkfJDyZA\"]")
                .contains("\"languages\":[]").contains("\"maxVideosPerSource\":1");
        run = client.run(run.id());
        assertThat(run.finished()).isTrue();
        assertThat(client.transcript(run)).extracting("status", "title", "text").containsExactly("ok", server.title, server.text);
        client.start("n1nBkfJDyZA", "pt-BR");
        assertThat(server.requests.getLast()).contains("\"languages\":[\"pt-BR\"]");
    }

    @ParameterizedTest
    @CsvSource({"401, user-or-token-not-found, apify_token_refused, false", "403, insufficient-permissions, apify_token_refused, false",
            "402, not-enough-usage-to-run-paid-actor, apify_no_credit, false", "402, concurrent-runs-limit-exceeded, rate_limit_exceeded, true",
            "402, actor-memory-limit-exceeded, rate_limit_exceeded, true", "429, rate-limit-exceeded, rate_limit_exceeded, true",
            // It may have created the request: asking again could pay twice
            "500, internal, server_error, false"})
    void eachRefusalHasItsReasonWithoutTheAnswerOfTheService(int status, String type, String code, boolean passing) {
        server.failures.add(status + " " + FakeApify.error(type));

        TranscriptException e = catchThrowableOfType(TranscriptException.class, () -> client.start("n1nBkfJDyZA", null));

        assertThat(e.getCode()).isEqualTo(code);
        assertThat(e.isPassing()).isEqualTo(passing);
        assertThat(e.getMessage()).doesNotContain("resposta do serviço").doesNotContain(FakeApify.TOKEN);
    }

    @Test
    void readingAgainIsSafeWhenTheServiceIsDown() {
        server.readFailure = 503;
        assertThat(catchThrowableOfType(TranscriptException.class, () -> client.run("run1")).isPassing()).isTrue();
        server.readFailure = 404;
        assertThat(catchThrowableOfType(TranscriptException.class, () -> client.run("run1")).getCode()).isEqualTo("apify_run_gone");
        ApifyTranscripts offline = client("http://127.0.0.1:1", FakeApify.TOKEN);
        assertThat(catchThrowableOfType(TranscriptException.class, () -> offline.run("run1")).isPassing()).isTrue();
        assertThat(catchThrowableOfType(TranscriptException.class, () -> offline.start("n1nBkfJDyZA", null)).isPassing()).isFalse();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"[]", "{}", "[{}]", "não é json"})
    void anUnexpectedAnswerIsAnError(String items) {
        server.rawItems = items;
        Run run = client.start("n1nBkfJDyZA", null);
        assertThatThrownBy(() -> client.transcript(run)).isInstanceOf(TranscriptException.class).hasMessageContaining("unexpected answer");
        server.failures.add("201 {\"data\":{\"id\":\"../x\",\"defaultDatasetId\":\"d\",\"status\":\"READY\"}}");
        assertThatThrownBy(() -> client.start("n1nBkfJDyZA", null)).hasMessageContaining("unexpected answer");
    }

    @Test
    void theTokenNeverShows() {
        assertThat(SecretMasker.mask("erro com " + FakeApify.TOKEN)).doesNotContain(FakeApify.TOKEN);
        ApifyTranscripts broken = client(server.url(), "apify_api_com\nquebra");
        assertThatThrownBy(() -> broken.start("n1nBkfJDyZA", null)).hasMessageContaining("check APIFY_TOKEN").hasMessageNotContaining("quebra")
                .hasNoCause();
        assertThat(client(server.url(), "  ").available()).isFalse();
    }

    private static ApifyTranscripts client(String url, String token) {
        return new ApifyTranscripts(url, token, Duration.ofSeconds(5));
    }
}
