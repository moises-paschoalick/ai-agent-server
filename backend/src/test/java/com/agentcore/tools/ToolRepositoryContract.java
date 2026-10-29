package com.agentcore.tools;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What every {@link ToolRepository} does, whatever the storage. {@link #reopen()} reads the same
 * data through a new instance, as after a restart.
 */
public abstract class ToolRepositoryContract {

    protected ToolRepository repository;

    /** An empty catalog. */
    protected abstract ToolRepository fresh();

    /** A new instance over the data of the last {@link #fresh()}. */
    protected abstract ToolRepository reopen();

    @BeforeEach
    void open() {
        repository = fresh();
    }

    private static ToolDefinition tool(String name) {
        return new ToolDefinition(name, "d " + name, ToolDefinition.emptyParameters(), false);
    }

    @Test
    void savedAndRemovedToolsSurviveAReopen() {
        repository.save(tool("ping"));
        repository.save(tool("pong"));
        repository.delete("ping");

        assertThat(reopen().findAll()).extracting(ToolDefinition::name).containsExactly("pong");
    }

    @Test
    void theSchemaRoundTripsWithItsKeyOrder() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("zeta", Map.of("type", "string"));
        properties.put("alpha", Map.of("type", "integer", "minimum", 1));
        properties.put("mid", Map.of("type", "string", "enum", List.of("b", "a")));
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("type", "object");
        parameters.put("properties", properties);
        parameters.put("required", List.of("zeta"));
        ToolDefinition schema = new ToolDefinition("lookup", "Looks up", parameters, true);
        repository.save(schema);

        ToolDefinition read = reopen().find("lookup").orElseThrow();
        assertThat(read).isEqualTo(schema);
        assertThat(read.parameters().keySet()).containsExactly("type", "properties", "required");
        assertThat(((Map<?, ?>) read.parameters().get("properties")).keySet().stream().map(String::valueOf).toList()).containsExactly("zeta", "alpha", "mid");
    }

    @Test
    void listIsInCreationOrderAndAReplaceKeepsThePlace() {
        repository.save(tool("c"));
        repository.save(tool("a"));
        repository.save(tool("b"));
        repository.save(new ToolDefinition("c", "changed", ToolDefinition.emptyParameters(), false));

        assertThat(reopen().findAll()).extracting(ToolDefinition::name).containsExactly("c", "a", "b");
        assertThat(repository.find("c")).get().extracting(ToolDefinition::description).isEqualTo("changed");
    }

    @Test
    void deleteReportsWhetherTheToolExisted() {
        repository.save(tool("ping"));

        assertThat(repository.delete("ping")).isTrue();
        assertThat(repository.delete("ping")).isFalse();
        assertThat(repository.find("ping")).isEmpty();
    }
}
