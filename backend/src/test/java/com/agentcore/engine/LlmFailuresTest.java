package com.agentcore.engine;

import com.agentcore.errors.LlmRateLimitException;
import com.agentcore.errors.LlmTimeoutException;
import com.agentcore.errors.LlmUpstreamException;
import dev.langchain4j.exception.AuthenticationException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LlmFailuresTest {

    @Test
    void classifiesWithoutLeakingTheProviderMessage() {
        RunOutcome.FailedOutcome rate = LlmFailures.classify(new RateLimitException("sk-secret-1 slow down"), null);
        RunOutcome.FailedOutcome timeout = LlmFailures.classify(new TimeoutException("sk-secret-2 slow"), null);
        RunOutcome.FailedOutcome other = LlmFailures.classify(new AuthenticationException("Incorrect API key sk-secret-3"), null);

        assertThat(rate.code()).isEqualTo("rate_limit_exceeded");
        assertThat(timeout.code()).isEqualTo("timeout");
        assertThat(other.code()).isEqualTo("server_error");
        assertThat(rate.message() + timeout.message() + other.message()).doesNotContain("sk-secret");
    }

    @Test
    void mapsToHttpErrors() {
        assertThat(LlmFailures.toApiException(LlmFailures.classify(new RateLimitException("x"), null)))
                .isInstanceOf(LlmRateLimitException.class);
        assertThat(LlmFailures.toApiException(LlmFailures.classify(new TimeoutException("x"), null)))
                .isInstanceOf(LlmTimeoutException.class);
        assertThat(LlmFailures.toApiException(LlmFailures.classify(new IllegalStateException("x"), null)))
                .isInstanceOf(LlmUpstreamException.class);
    }
}
