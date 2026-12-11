package ai.agent.engine;

import ai.agent.errors.LlmRateLimitException;
import ai.agent.errors.LlmTimeoutException;
import ai.agent.errors.LlmUpstreamException;
import ai.agent.security.SecretMasker;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import dev.langchain4j.exception.InvalidRequestException;
import dev.langchain4j.exception.AuthenticationException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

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
    void logsTheModelAndTheProviderReasonWithoutTheKey() {
        SecretMasker.register("sk-llm-failures-test-key");
        Logger logger = (Logger) LoggerFactory.getLogger(LlmFailures.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            RunOutcome.FailedOutcome refused = LlmFailures.classify(new InvalidRequestException(
                    "The model `gpt-x` does not exist or you do not have access to it."), null, "openai:gpt-x");
            RunOutcome.FailedOutcome leaked = LlmFailures.classify(new AuthenticationException(
                    "Incorrect API key provided: sk-llm-failures-test-key"), null, "openai:gpt-x");

            assertThat(appender.list).extracting(ILoggingEvent::getFormattedMessage).containsExactly(
                    "Language model call failed: openai:gpt-x InvalidRequestException: "
                            + "The model `gpt-x` does not exist or you do not have access to it.",
                    "Language model call failed: openai:gpt-x AuthenticationException: Incorrect API key provided: ***");
            assertThat(refused.message()).isEqualTo("The language model call failed.");
            assertThat(leaked.message()).isEqualTo("The language model call failed.");
        } finally {
            logger.detachAppender(appender);
        }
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
