package ai.agent.flows;

import ai.agent.errors.ValidationException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static ai.agent.flows.TestFlows.*;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FlowGraphValidatorTest {

    private final FlowGraphValidator validator = new FlowGraphValidator(registry(), expressions());

    private static final FlowGraph.Node OUT = node("out", "tool-output", "{}");

    @Test
    void validGraphPasses() {
        FlowGraph g = graph("get_order", List.of(node("s", "set", "{\"operations\":[{\"op\":\"set\",\"path\":\"msg.payload.ok\",\"value\":true}]}"), OUT),
                List.of(edge("trigger", "0", "s"), edge("s", "0", "out")));
        assertThatCode(() -> validator.validateForPublish(g)).doesNotThrowAnyException();
    }

    @Test
    void unknownTypeRepeatedIdAndReservedId() {
        FlowGraph g = graph("t", List.of(node("a", "teleport", "{}"), node("b", "tool-output", "{}"), node("b", "tool-output", "{}"),
                node("trigger", "tool-output", "{}")), List.of());
        assertThatThrownBy(() -> validator.validate(g)).isInstanceOf(ValidationException.class)
                .hasMessageContaining("Node 'a' has an unknown type 'teleport'")
                .hasMessageContaining("Node id 'b' is repeated")
                .hasMessageContaining("reserved for the trigger");
    }

    @Test
    void edgeToAMissingPortNamesTheEdgeAndTheNode() {
        FlowGraph g = graph("t", List.of(node("s1", "set", "{\"operations\":[]}"), OUT),
                List.of(edge("trigger", "0", "s1"), edge("s1", "3", "out")));
        assertThatThrownBy(() -> validator.validate(g)).hasMessageContaining("Edge 's1':3 -> 'out'")
                .hasMessageContaining("node 's1' (set) has no output 3");
    }

    @Test
    void edgesToMissingNodesErrorPortsAndTheTrigger() {
        FlowGraph g = graph("t", List.of(node("s1", "set", "{\"operations\":[]}"), OUT),
                List.of(edge("trigger", "0", "ghost"), edge("s1", "error", "out"), edge("out", "0", "trigger"), edge("trigger", "1", "s1")));
        assertThatThrownBy(() -> validator.validate(g))
                .hasMessageContaining("target node 'ghost' does not exist")
                .hasMessageContaining("node 's1' (set) has no error port")
                .hasMessageContaining("the trigger cannot receive edges")
                .hasMessageContaining("the trigger has only the output 0");
    }

    @Test
    void toolOutputCannotHaveAnErrorPort() {
        FlowGraph g = graph("t", List.of(nodeWithErrorPort("out", "tool-output", "{}")), List.of(edge("trigger", "0", "out")));
        assertThatThrownBy(() -> validator.validate(g)).hasMessageContaining("cannot have an error port");
    }

    @Test
    void invalidConfigurationAndForbiddenVariable() {
        FlowGraph g = graph("t", List.of(node("s1", "set", "{\"operations\":[{\"op\":\"set\",\"path\":\"msg.a\",\"value\":\"{{env.DATABASE_URL}}\"},{\"op\":\"move\"}]}"), OUT),
                List.of(edge("trigger", "0", "s1")));
        assertThatThrownBy(() -> validator.validate(g))
                .hasMessageContaining("Node 's1' (set): environment variable DATABASE_URL is not in AGENT_FLOWS_ENV")
                .hasMessageContaining("operations[1].op must be");
    }

    @Test
    void triggerSchemaFailsWithTheCatalogMessage() {
        FlowGraph g = new FlowGraph(new FlowGraph.Trigger("t", "d", Map.of("type", "array"), null), List.of(OUT), List.of());
        assertThatThrownBy(() -> validator.validate(g)).isInstanceOf(ValidationException.class)
                .hasMessage("Invalid tool schema at parameters: root type must be \"object\"");
        FlowGraph badName = new FlowGraph(new FlowGraph.Trigger("bad name", "d", null, null), List.of(OUT), List.of());
        assertThatThrownBy(() -> validator.validate(badName)).hasMessageContaining("Tool name must have");
    }

    @Test
    void publishNeedsAReachableToolOutput() {
        FlowGraph g = graph("t", List.of(node("s1", "set", "{\"operations\":[]}"), OUT), List.of(edge("trigger", "0", "s1")));
        assertThatCode(() -> validator.validate(g)).doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.validateForPublish(g)).hasMessageContaining("no path from the trigger to a Tool output");
    }
}
