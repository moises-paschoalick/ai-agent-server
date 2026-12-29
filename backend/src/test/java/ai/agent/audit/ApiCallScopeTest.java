package ai.agent.audit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;

class ApiCallScopeTest {

    @AfterEach
    void reset() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void outsideARequestItKeepsNothing() {
        ApiCallScope.run("thread_a", "run_a");

        assertThat(ApiCallScope.thread()).isNull();
        assertThat(ApiCallScope.run()).isNull();
    }

    @Test
    void inARequestItKeepsTheThreadAndTheRun() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        ApiCallScope.thread("thread_a");
        assertThat(ApiCallScope.thread()).isEqualTo("thread_a");
        assertThat(ApiCallScope.run()).isNull();

        ApiCallScope.run("thread_a", "run_a");
        assertThat(ApiCallScope.run()).isEqualTo("run_a");
        assertThat(request.getAttribute(ApiCallScope.RUN)).isEqualTo("run_a");
    }
}
