package ai.agent.persistence;

import ai.agent.flows.Flow;
import ai.agent.flows.FlowConnection;
import ai.agent.flows.InMemoryFlowConnectionStore;
import ai.agent.flows.InMemoryFlowStore;
import ai.agent.assistants.Assistant;
import ai.agent.assistants.FileAssistantRepository;
import ai.agent.llm.keys.InMemoryProviderKeyStore;
import ai.agent.mcp.InMemoryMcpServerStore;
import ai.agent.mcp.McpServer;
import ai.agent.tools.FileToolRepository;
import ai.agent.tools.ToolDefinition;
import ai.agent.tools.ToolRepository;
import lombok.extern.slf4j.Slf4j;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

/**
 * First start on an empty database: brings over {@code assistants.json}, {@code tools.json}, the flows,
 * their connections, the MCP servers and the provider keys saved in the playground ({@code provider-keys.json}) from
 * {@code agent.data-dir} with the same ids, so the assistant_id of existing flows keeps working.
 * Without tools.json the catalog starts with the seed. A table that already has rows is left alone.
 */
@Slf4j
public class FileImporter {

    private final PostgresDatabase database;
    private final Path dataDir;
    private final Clock clock;

    public FileImporter(PostgresDatabase database, String dataDir, Clock clock) {
        this.database = database;
        this.dataDir = Path.of(dataDir);
        this.clock = clock;
    }

    public void importIfEmpty() {
        database.inTransaction(() -> {
            if (isEmpty("assistants")) {
                importAssistants();
            }
            if (isEmpty("tools")) {
                importTools();
            }
            if (isEmpty("flows")) {
                importFlows();
            }
            if (isEmpty("flow_connections")) {
                importFlowConnections();
            }
            if (isEmpty("mcp_servers")) {
                importMcpServers();
            }
            if (isEmpty("provider_keys")) {
                importProviderKeys();
            }
        });
    }

    private void importAssistants() {
        Path file = dataDir.resolve(FileAssistantRepository.FILE_NAME);
        if (!Files.exists(file)) {
            return;
        }
        List<Assistant> assistants = new FileAssistantRepository(true, dataDir.toString(), clock).findAll();
        PostgresAssistantRepository target = new PostgresAssistantRepository(database, clock);
        assistants.forEach(target::save);
        log.info("Imported {} assistant(s) from {}", assistants.size(), file);
    }

    private void importTools() {
        Path file = dataDir.resolve(FileToolRepository.FILE_NAME);
        List<ToolDefinition> tools = Files.exists(file)
                ? new FileToolRepository(dataDir.toString(), clock).findAll()
                : ToolRepository.seed();
        PostgresToolRepository target = new PostgresToolRepository(database, clock);
        tools.forEach(target::save);
        log.info("Imported {} tool(s) from {}", tools.size(), Files.exists(file) ? file : "the seed");
    }

    /** Same ids and versions; executions are not imported (in memory they are lost on restart anyway). */
    private void importFlows() {
        Path file = dataDir.resolve(InMemoryFlowStore.FILE_NAME);
        if (!Files.exists(file)) {
            return;
        }
        List<Flow> flows = new InMemoryFlowStore(dataDir.toString(), clock).list();
        PostgresFlowStore target = new PostgresFlowStore(database);
        flows.forEach(target::save);
        log.info("Imported {} flow(s) from {}", flows.size(), file);
    }

    /** The secrets go as they are: they are bound to the connection id, which does not change. */
    private void importFlowConnections() {
        Path file = dataDir.resolve(InMemoryFlowConnectionStore.FILE_NAME);
        if (!Files.exists(file)) {
            return;
        }
        List<FlowConnection> connections = new InMemoryFlowConnectionStore(dataDir.toString(), clock).list();
        PostgresFlowConnectionStore target = new PostgresFlowConnectionStore(database);
        connections.forEach(target::save);
        log.info("Imported {} flow connection(s) from {}", connections.size(), file);
    }

    /** Without connecting to them; the credentials go as they are, bound to the server id. */
    private void importMcpServers() {
        Path file = dataDir.resolve(InMemoryMcpServerStore.FILE_NAME);
        if (!Files.exists(file)) {
            return;
        }
        List<McpServer> servers = new InMemoryMcpServerStore(dataDir.toString(), clock).list();
        PostgresMcpServerStore target = new PostgresMcpServerStore(database);
        servers.forEach(target::save);
        log.info("Imported {} MCP server(s) from {}", servers.size(), file);
    }

    /**
     * The keys saved in the playground's settings, still encrypted: they are bound to the provider id, and
     * the secrets key is the same while {@code secrets.key} or {@code AGENT_SECRETS_KEY} is kept.
     */
    private void importProviderKeys() {
        Path file = dataDir.resolve(InMemoryProviderKeyStore.FILE_NAME);
        if (!Files.exists(file)) {
            return;
        }
        var entries = new InMemoryProviderKeyStore(dataDir.toString(), clock).entries();
        PostgresProviderKeyStore target = new PostgresProviderKeyStore(database);
        entries.forEach((id, entry) -> target.save(id, entry.encryptedKey(), entry.updatedAt()));
        log.info("Imported {} provider key(s) from {}", entries.size(), file);
    }

    private boolean isEmpty(String table) {
        return database.jdbc().sql("SELECT NOT EXISTS (SELECT 1 FROM " + table + ")").query(Boolean.class).single();
    }
}
