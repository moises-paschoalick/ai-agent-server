package com.agentcore.errors;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

class ApiExceptionTest {

    @Test
    void subclassesExposeStatusAndCode() {
        assertError(new ValidationException("m"), HttpStatus.BAD_REQUEST, "invalid_request");
        assertError(new NotFoundException("m"), HttpStatus.NOT_FOUND, "not_found");
        assertError(new ConflictException("m"), HttpStatus.CONFLICT, "conflict");
        assertError(new LlmRateLimitException("m"), HttpStatus.TOO_MANY_REQUESTS, "rate_limit_exceeded");
        assertError(new LlmUpstreamException("m"), HttpStatus.BAD_GATEWAY, "server_error");
        assertError(new LlmTimeoutException("m"), HttpStatus.GATEWAY_TIMEOUT, "timeout");
    }

    private static void assertError(ApiException ex, HttpStatus status, String code) {
        assertThat(ex.getStatus()).isEqualTo(status);
        assertThat(ex.getCode()).isEqualTo(code);
        assertThat(ex.getMessage()).isEqualTo("m");
    }
}
