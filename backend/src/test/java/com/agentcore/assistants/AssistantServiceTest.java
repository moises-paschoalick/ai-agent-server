package com.agentcore.assistants;

import com.agentcore.common.ListQuery;
import com.agentcore.errors.NotFoundException;
import com.agentcore.errors.ValidationException;
import com.agentcore.llm.ModelRouter;
import com.agentcore.tools.SystemToolExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class AssistantServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private ModelRouter router;

    private AssistantService service;

    @BeforeEach
    void setUp() {
        service = new AssistantService(new FileAssistantRepository(false, "unused", Clock.systemUTC()), router,
                new SystemToolExecutor(Clock.systemUTC(), "UTC"));
    }

    private static JsonNode json(String value) {
        return MAPPER.readTree(value);
    }

    private void assertRejected(String body, String param, String messagePart) {
        assertThatThrownBy(() -> service.create(json(body)))
                .isInstanceOfSatisfying(ValidationException.class, e -> {
                    assertThat(e.getParam()).isEqualTo(param);
                    assertThat(e.getMessage()).contains(messagePart);
                });
    }

    @Test
    void exportIsAcceptedWithANewIdAndUnknownFieldsIgnored() {
        Assistant assistant = service.create(json("""
                {"id":"asst_original","object":"assistant","created_at":1700000000,
                 "name":"Pedidos","instructions":"Ajude com pedidos.","model":"stub:stub-model",
                 "tools":[{"type":"function","function":{"name":"get_order_status","description":"d",
                   "parameters":{"type":"object","properties":{"order_id":{"type":"string"},
                   "status":{"type":["string","null"],"enum":["a",null]}},"required":["order_id"]}}}],
                 "metadata":{"team":"x"},"temperature":0.2,"top_p":1,"tool_resources":{},"reasoning_effort":null}"""));

        assertThat(assistant.id()).matches("^asst_[A-Za-z0-9]{24}$").isNotEqualTo("asst_original");
        assertThat(assistant.createdAt()).isGreaterThan(1700000000L);
        assertThat(assistant.name()).isEqualTo("Pedidos");
        assertThat(assistant.tools()).singleElement().satisfies(t -> {
            assertThat(t.function().name()).isEqualTo("get_order_status");
            assertThat(t.function().parameters()).containsKey("required");
        });
        assertThat(assistant.metadata()).containsEntry("team", "x");
        assertThat(assistant.temperature()).isEqualTo(0.2);
    }

    @Test
    void modelIsRequiredAndValidated() {
        assertRejected("{}", "model", "model is required");
        assertRejected("{\"model\":\"offline:x\"}", "model", "Provider 'offline' is not configured.");
    }

    @Test
    void unsupportedToolTypesAreRejected() {
        assertRejected("{\"model\":\"stub:m\",\"tools\":[{\"type\":\"code_interpreter\"}]}", "tools[0].type",
                "Tool type 'code_interpreter' is not supported.");
        assertRejected("{\"model\":\"stub:m\",\"tools\":[{\"type\":\"file_search\"}]}", "tools[0].type",
                "Tool type 'file_search' is not supported.");
        assertRejected("{\"model\":\"stub:m\",\"tools\":[{\"type\":\"browser\"}]}", "tools[0].type", "not supported");
    }

    @Test
    void retrievalIsDropped() {
        Assistant assistant = service.create(json("""
                {"model":"stub:m","tools":[{"type":"retrieval"},{"type":"function","function":{"name":"ping"}}]}"""));
        assertThat(assistant.tools()).extracting(t -> t.function().name()).containsExactly("ping");
        assertThat(assistant.tools().getFirst().function().parameters()).containsEntry("type", "object");
    }

    @Test
    void invalidToolSchemaCitesTheProperty() {
        assertRejected("""
                {"model":"stub:m","tools":[{"type":"function","function":{"name":"x",
                 "parameters":{"type":"object","properties":{"d":{"type":"date"}}}}}]}""",
                "tools[0].function", "properties.d");
        assertRejected("{\"model\":\"stub:m\",\"tools\":[{\"type\":\"function\",\"function\":{\"name\":\"bad name\"}}]}",
                "tools[0].function", "Tool name");
    }

    @Test
    void rangesAndMetadataLimits() {
        assertRejected("{\"model\":\"stub:m\",\"temperature\":3}", "temperature", "between 0 and 2");
        assertRejected("{\"model\":\"stub:m\",\"top_p\":1.5}", "top_p", "between 0 and 1");
        assertRejected("{\"model\":\"stub:m\",\"metadata\":{\"k\":\"" + "v".repeat(513) + "\"}}", "metadata", "512");
    }

    @Test
    void responseFormatIsKeptAsSent() {
        Assistant assistant = service.create(json("{\"model\":\"stub:m\",\"response_format\":{\"type\":\"json_object\"}}"));
        assertThat(assistant.responseFormat()).isEqualTo(json("{\"type\":\"json_object\"}"));
    }

    @Test
    void partialUpdateChangesOnlyPresentFields() {
        Assistant created = service.create(json("{\"model\":\"stub:m\",\"name\":\"A\",\"temperature\":0.5}"));

        Assistant updated = service.update(created.id(), json("{\"instructions\":\"Seja breve.\",\"id\":\"asst_hack\"}"));

        assertThat(updated.id()).isEqualTo(created.id());
        assertThat(updated.createdAt()).isEqualTo(created.createdAt());
        assertThat(updated.instructions()).isEqualTo("Seja breve.");
        assertThat(updated.name()).isEqualTo("A");
        assertThat(updated.temperature()).isEqualTo(0.5);
        assertThatThrownBy(() -> service.update(created.id(), json("{\"temperature\":9}"))).isInstanceOf(ValidationException.class);
    }

    @Test
    void getListAndDelete() {
        Assistant first = service.create(json("{\"model\":\"stub:m\"}"));
        Assistant second = service.create(json("{\"model\":\"stub:m\"}"));

        assertThat(service.list(ListQuery.of(null, null, null, null)).data())
                .extracting(Assistant::id).containsExactly(second.id(), first.id());

        service.delete(first.id());
        assertThatThrownBy(() -> service.get(first.id()))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("No assistant found with id '" + first.id() + "'.");
        assertThatThrownBy(() -> service.delete(first.id())).isInstanceOf(NotFoundException.class);
    }
}
