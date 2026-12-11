package ai.agent.costs;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UsageCostsControllerTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AuditLog audit;

    private void call(String thread, Instant at, String model, String cost) {
        AuditEvent event = AuditEvent.of(AuditEvent.LLM_CALL).withAt(at).withScope(thread, null, "asst_costs")
                .withCall(model, 100L, 1000, 200, 1200).withOutcome("message", null);
        audit.record(cost == null ? event
                : event.withCost(new BigDecimal(cost), new BigDecimal(cost).divide(BigDecimal.TWO),
                new BigDecimal(cost).divide(BigDecimal.TWO)));
    }

    @Test
    void threadTotalsCoverTheWholeThread() throws Exception {
        Instant now = Instant.now();
        call("thread_costs_a", now.minus(60, ChronoUnit.DAYS), "openrouter:a/cheap", "0.002");
        call("thread_costs_a", now.minusSeconds(60), "openrouter:a/cheap", "0.001");
        call("thread_costs_a", now.minusSeconds(30), "anthropic:unpriced", null);
        call("thread_costs_other", now.minusSeconds(10), "openrouter:a/cheap", "0.5");

        mvc.perform(get("/usage/costs").param("thread_id", "thread_costs_a"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total.cost_usd").value(0.003))
                .andExpect(jsonPath("$.total.calls").value(3))
                .andExpect(jsonPath("$.total.unpriced_calls").value(1))
                .andExpect(jsonPath("$.by_model", hasSize(2)))
                .andExpect(jsonPath("$.by_model[0].id").value("openrouter:a/cheap"))
                .andExpect(jsonPath("$.by_thread[0].id").value("thread_costs_a"))
                .andExpect(jsonPath("$.store").value("memory"));
    }

    @Test
    void periodDefaultsToTheLast30Days() throws Exception {
        Instant now = Instant.now();
        call("thread_costs_period", now.minus(40, ChronoUnit.DAYS), "openrouter:a/cheap", "7");

        mvc.perform(get("/usage/costs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.by_thread[?(@.id == 'thread_costs_period')]", hasSize(0)));
        mvc.perform(get("/usage/costs").param("since", now.minus(41, ChronoUnit.DAYS).toString()))
                .andExpect(jsonPath("$.by_thread[?(@.id == 'thread_costs_period')]", hasSize(1)));
    }

    @Test
    void invalidPeriodIs400() throws Exception {
        mvc.perform(get("/usage/costs").param("since", "2026-12-02T00:00:00Z").param("until", "2026-12-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
        mvc.perform(get("/usage/costs").param("until", "ontem"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
    }

    @Test
    void needsTheApiKey() throws Exception {
        mvc.perform(get("/usage/costs").header(HttpHeaders.AUTHORIZATION, "Bearer wrong"))
                .andExpect(status().isUnauthorized());
    }
}
