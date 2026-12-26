package ai.agent.assistants;

import ai.agent.tools.ToolDefinition;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantFlowSyncTest {

    private final FileAssistantRepository repository = new FileAssistantRepository(false, "unused", Clock.systemUTC());
    private final AssistantFlowSync sync = new AssistantFlowSync(repository);

    private static AssistantTool fn(String name, String description) {
        return AssistantTool.function(name, description, Map.of("type", "object", "properties", Map.of()), null);
    }

    private Assistant save(String id, AssistantTool... tools) {
        Assistant a = new Assistant(id, 1, id, null, "stub:m", null, List.of(tools), Map.of(), null, null, null);
        repository.save(a);
        return a;
    }

    private List<String> names(String id) {
        return repository.find(id).orElseThrow().tools().stream().map(t -> t.function().name() + ":" + t.function().description()).toList();
    }

    private static ToolDefinition def(String name, String description) {
        return new ToolDefinition(name, description, Map.of("type", "object", "properties", Map.of("id", Map.of("type", "string"))), false);
    }

    @Test
    void aNewDefinitionReplacesTheCopyInPlace() {
        save("asst_1", fn("now", "clock"), fn("consultar_pedido", "old"), fn("abrir_chamado", "client"));
        save("asst_2", fn("abrir_chamado", "client"));

        sync.toolChanged("consultar_pedido", def("consultar_pedido", "new"));

        assertThat(names("asst_1")).containsExactly("now:clock", "consultar_pedido:new", "abrir_chamado:client");
        assertThat(repository.find("asst_1").orElseThrow().tools().get(1).function().parameters()).containsKey("properties");
        assertThat(names("asst_2")).containsExactly("abrir_chamado:client");
    }

    @Test
    void aRenameKeepsThePlaceAndLeavesNoDuplicate() {
        save("asst_1", fn("buscar_pedido", "old"), fn("now", "clock"), fn("consultar_pedido", "both declared"));

        sync.toolChanged("buscar_pedido", def("consultar_pedido", "renamed"));

        assertThat(names("asst_1")).containsExactly("consultar_pedido:renamed", "now:clock");
    }

    @Test
    void aRemovedFlowLeavesTheAssistants() {
        save("asst_1", fn("now", "clock"), fn("consultar_pedido", "x"));

        sync.toolRemoved("consultar_pedido");

        assertThat(names("asst_1")).containsExactly("now:clock");
    }
}
