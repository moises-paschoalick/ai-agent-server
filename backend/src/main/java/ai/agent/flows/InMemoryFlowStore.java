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

/** Flows in {@code <agent.data-dir>/flows.json}. */
public class InMemoryFlowStore implements FlowStore {

    public static final String FILE_NAME = "flows.json";
    private static final TypeReference<List<Flow>> LIST = new TypeReference<>() {};

    private final Map<String, Flow> flows = new LinkedHashMap<>();
    private final AtomicJsonFile file;

    public InMemoryFlowStore(String dataDir, Clock clock) {
        this.file = new AtomicJsonFile(Path.of(dataDir).resolve(FILE_NAME), clock);
        file.read(LIST).ifPresent(list -> list.forEach(f -> flows.put(f.id(), f)));
    }

    @Override
    public synchronized List<Flow> list() {
        return List.copyOf(flows.values());
    }

    @Override
    public synchronized Optional<Flow> find(String id) {
        return Optional.ofNullable(flows.get(id));
    }

    @Override
    public synchronized void save(Flow flow) {
        flows.put(flow.id(), flow);
        file.write(new ArrayList<>(flows.values()));
    }

    @Override
    public synchronized boolean delete(String id) {
        if (flows.remove(id) == null) {
            return false;
        }
        file.write(new ArrayList<>(flows.values()));
        return true;
    }
}
