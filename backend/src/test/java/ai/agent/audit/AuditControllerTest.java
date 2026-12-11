package ai.agent.audit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuditControllerTest {

    private static final Instant T0 = Instant.parse("2026-11-01T12:00:00Z");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AuditLog audit;

    @Test
    void filtersNewestFirstInSnakeCase() throws Exception {
        audit.record(AuditEvent.of(AuditEvent.LLM_CALL).withAt(T0).withScope("thread_audit_ctl", null, "asst_ctl")
                .withCall("stub:stub-model", 812L, 10, 4, 14).withOutcome("message", null)
                .withCost(new java.math.BigDecimal("0.0011"), new java.math.BigDecimal("0.0005"), new java.math.BigDecimal("0.0006")));
        audit.record(AuditEvent.of(AuditEvent.TOOL_CALL).withAt(T0.plusSeconds(1)).withScope("thread_audit_ctl", null, "asst_ctl")
                .withTool("calculate", 2L).withOutcome("system", null));
        audit.record(AuditEvent.of(AuditEvent.LLM_CALL).withAt(T0.plusSeconds(2)).withScope("thread_other_ctl", null, null));

        mvc.perform(get("/audit/events").param("thread_id", "thread_audit_ctl"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].type").value("tool_call"))
                .andExpect(jsonPath("$[0].tool_name").value("calculate"))
                .andExpect(jsonPath("$[1].type").value("llm_call"))
                .andExpect(jsonPath("$[1].thread_id").value("thread_audit_ctl"))
                .andExpect(jsonPath("$[1].assistant_id").value("asst_ctl"))
                .andExpect(jsonPath("$[1].latency_ms").value(812))
                .andExpect(jsonPath("$[1].total_tokens").value(14))
                .andExpect(jsonPath("$[1].cost_usd").value(0.0011))
                .andExpect(jsonPath("$[1].output_cost_usd").value(0.0006))
                .andExpect(jsonPath("$[0]", org.hamcrest.Matchers.hasKey("cost_usd")))
                .andExpect(jsonPath("$[0].cost_usd").isEmpty())
                .andExpect(jsonPath("$[1].at").value("2026-11-01T12:00:00Z"));

        mvc.perform(get("/audit/events").param("thread_id", "thread_audit_ctl").param("type", "llm_call"))
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/audit/events").param("thread_id", "thread_audit_ctl").param("since", "2026-11-01T12:00:01Z"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("tool_call"));
        mvc.perform(get("/audit/events").param("thread_id", "thread_audit_ctl").param("limit", "1"))
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void invalidLimitOrSinceIs400() throws Exception {
        mvc.perform(get("/audit/events").param("limit", "1000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
        mvc.perform(get("/audit/events").param("limit", "abc")).andExpect(status().isBadRequest());
        mvc.perform(get("/audit/events").param("limit", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/audit/events").param("since", "ontem"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
    }

    @Test
    void needsTheApiKey() throws Exception {
        mvc.perform(get("/audit/events").header(HttpHeaders.AUTHORIZATION, "Bearer wrong"))
                .andExpect(status().isUnauthorized());
    }
}
