package com.agentcore.api.v1;

import com.jayway.jsonpath.JsonPath;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Small /v1 client for run tests (polling like a real client). */
record RunsApi(MockMvc mvc) {

    static final String ORDER_TOOL = """
            {"type":"function","function":{"name":"get_order_status","description":"Order status",
             "parameters":{"type":"object","properties":{"order_id":{"type":"string"}},"required":["order_id"]}}}""";

    ResultActions postJson(String path, String json, Object... vars) throws Exception {
        return mvc.perform(post(path, vars).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    String assistant(String extraJson) throws Exception {
        String json = "{\"model\":\"stub:stub-model\",\"instructions\":\"Ajude com pedidos.\",\"tools\":[" + ORDER_TOOL + "]"
                + (extraJson.isEmpty() ? "" : "," + extraJson) + "}";
        return JsonPath.read(body(postJson("/v1/assistants", json).andExpect(status().isOk())), "$.id");
    }

    String thread() throws Exception {
        return JsonPath.read(body(postJson("/v1/threads", "{\"messages\":[{\"role\":\"user\",\"content\":\"status do pedido A-1001?\"}]}")
                .andExpect(status().isOk())), "$.id");
    }

    ResultActions createRun(String threadId, String json) throws Exception {
        return postJson("/v1/threads/{t}/runs", json, threadId);
    }

    String run(String threadId, String assistantId) throws Exception {
        return JsonPath.read(body(createRun(threadId, "{\"assistant_id\":\"" + assistantId + "\"}").andExpect(status().isOk())), "$.id");
    }

    String getRun(String threadId, String runId) throws Exception {
        return body(mvc.perform(get("/v1/threads/{t}/runs/{r}", threadId, runId)).andExpect(status().isOk()));
    }

    String runStatus(String threadId, String runId) throws Exception {
        return JsonPath.read(getRun(threadId, runId), "$.status");
    }

    /** Polls until the run reaches {@code expected}; returns the run JSON. */
    String awaitStatus(String threadId, String runId, String expected) {
        await().atMost(Duration.ofSeconds(5)).pollInterval(Duration.ofMillis(20))
                .until(() -> runStatus(threadId, runId).equals(expected));
        try {
            return getRun(threadId, runId);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
