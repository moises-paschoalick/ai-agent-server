package ai.agent.mcp;

import ai.agent.common.AtomicJsonFile;
import tools.jackson.core.type.TypeReference;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** MCP servers in {@code <agent.data-dir>/mcp-servers.json}, credentials encrypted. */
public class InMemoryMcpServerStore implements McpServerStore {

    public static final String FILE_NAME = "mcp-servers.json";
    private static final TypeReference<List<McpServer>> LIST = new TypeReference<>() {};

    private final Map<String, McpServer> servers = new LinkedHashMap<>();
    private final AtomicJsonFile file;

    public InMemoryMcpServerStore(String dataDir, Clock clock) {
        this.file = new AtomicJsonFile(Path.of(dataDir).resolve(FILE_NAME), clock);
        file.read(LIST).ifPresent(list -> list.forEach(c -> servers.put(c.id(), c)));
    }

    @Override
    public synchronized List<McpServer> list() {
        return List.copyOf(servers.values());
    }

    @Override
    public synchronized Optional<McpServer> find(String id) {
        return Optional.ofNullable(servers.get(id));
    }

    @Override
    public synchronized void save(McpServer server) {
        servers.put(server.id(), server);
        file.write(new ArrayList<>(servers.values()));
    }

    @Override
    public synchronized boolean delete(String id) {
        if (servers.remove(id) == null) {
            return false;
        }
        file.write(new ArrayList<>(servers.values()));
        return true;
    }
}
