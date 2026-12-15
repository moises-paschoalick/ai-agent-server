package ai.agent.flows;

import ai.agent.common.AtomicJsonFile;
import tools.jackson.core.type.TypeReference;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Connections in {@code <agent.data-dir>/flow-connections.json}, secrets encrypted. */
public class InMemoryFlowConnectionStore implements FlowConnectionStore {

    public static final String FILE_NAME = "flow-connections.json";
    private static final TypeReference<List<FlowConnection>> LIST = new TypeReference<>() {};

    private final Map<String, FlowConnection> connections = new LinkedHashMap<>();
    private final AtomicJsonFile file;

    public InMemoryFlowConnectionStore(String dataDir, Clock clock) {
        this.file = new AtomicJsonFile(Path.of(dataDir).resolve(FILE_NAME), clock);
        file.read(LIST).ifPresent(list -> list.forEach(c -> connections.put(c.id(), c)));
    }

    @Override
    public synchronized List<FlowConnection> list() {
        return List.copyOf(connections.values());
    }

    @Override
    public synchronized Optional<FlowConnection> find(String id) {
        return Optional.ofNullable(connections.get(id));
    }

    @Override
    public synchronized void save(FlowConnection connection) {
        connections.put(connection.id(), connection);
        file.write(new ArrayList<>(connections.values()));
    }

    @Override
    public synchronized boolean delete(String id) {
        if (connections.remove(id) == null) {
            return false;
        }
        file.write(new ArrayList<>(connections.values()));
        return true;
    }
}
