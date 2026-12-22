package ai.agent.persistence;

import ai.agent.assistants.Assistant;
import ai.agent.assistants.FileAssistantRepository;
import ai.agent.llm.keys.InMemoryProviderKeyStore;
import ai.agent.support.PostgresTestDatabase;
import ai.agent.tools.FileToolRepository;
import ai.agent.tools.ToolDefinition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class FileImporterTest {

    private static final Clock CLOCK = Clock.systemUTC();

    @TempDir
    Path dir;

    private PostgresDatabase database;

    @BeforeEach
    void emptyDatabase() {
        database = PostgresTestDatabase.fresh();
    }

    private static Assistant assistant(String id) {
        return new Assistant(id, 1, "n " + id, null, "stub:m", "i", List.of(), Map.of(), null, null, null);
    }

    @Test
    void firstStartImportsBothFilesWithTheSameIds() {
        FileAssistantRepository files = new FileAssistantRepository(true, dir.toString(), CLOCK);
        files.save(assistant("asst_abc"));
        files.save(assistant("asst_def"));
        FileToolRepository tools = new FileToolRepository(dir.toString(), CLOCK);
        tools.save(new ToolDefinition("ping", "p", ToolDefinition.emptyParameters(), false));

        new FileImporter(database, dir.toString(), CLOCK).importIfEmpty();

        assertThat(new PostgresAssistantRepository(database, CLOCK).findAll()).extracting(Assistant::id)
                .containsExactly("asst_abc", "asst_def");
        assertThat(new PostgresAssistantRepository(database, CLOCK).find("asst_abc")).contains(assistant("asst_abc"));
        assertThat(new PostgresToolRepository(database, CLOCK).findAll()).extracting(ToolDefinition::name)
                .containsExactly("get_weather", "get_order_status", "list_orders", "ping");
    }

    @Test
    void withoutFilesTheCatalogStartsWithTheSeed() {
        new FileImporter(database, dir.toString(), CLOCK).importIfEmpty();

        assertThat(new PostgresAssistantRepository(database, CLOCK).findAll()).isEmpty();
        assertThat(new PostgresToolRepository(database, CLOCK).findAll()).extracting(ToolDefinition::name)
                .containsExactly("get_weather", "get_order_status", "list_orders");
        assertThat(dir.resolve("tools.json")).doesNotExist();
    }

    @Test
    void providerKeysComeOverStillEncrypted() {
        InMemoryProviderKeyStore files = new InMemoryProviderKeyStore(dir.toString(), CLOCK);
        files.save("openai", "ciphertext-openai", 1_700_000_000L);
        files.save("anthropic", "ciphertext-anthropic", 1_700_000_100L);

        new FileImporter(database, dir.toString(), CLOCK).importIfEmpty();

        assertThat(new PostgresProviderKeyStore(database).all())
                .containsExactlyInAnyOrderEntriesOf(Map.of("openai", "ciphertext-openai", "anthropic", "ciphertext-anthropic"));
        assertThat(database.jdbc().sql("SELECT updated_at FROM provider_keys WHERE provider_id = 'anthropic'")
                .query(Long.class).single()).isEqualTo(1_700_000_100L);
    }

    @Test
    void savedProviderKeysAreNotReplacedByTheFile() {
        new PostgresProviderKeyStore(database).save("openai", "from-database", 1L);
        new InMemoryProviderKeyStore(dir.toString(), CLOCK).save("openai", "from-file", 2L);

        new FileImporter(database, dir.toString(), CLOCK).importIfEmpty();

        assertThat(new PostgresProviderKeyStore(database).all()).containsExactlyEntriesOf(Map.of("openai", "from-database"));
    }

    @Test
    void aPopulatedTableIsLeftAlone() {
        new PostgresAssistantRepository(database, CLOCK).save(assistant("asst_db"));
        new PostgresToolRepository(database, CLOCK).save(new ToolDefinition("only", "o", ToolDefinition.emptyParameters(), false));
        new FileAssistantRepository(true, dir.toString(), CLOCK).save(assistant("asst_file"));

        new FileImporter(database, dir.toString(), CLOCK).importIfEmpty();

        assertThat(new PostgresAssistantRepository(database, CLOCK).findAll()).extracting(Assistant::id).containsExactly("asst_db");
        assertThat(new PostgresToolRepository(database, CLOCK).findAll()).extracting(ToolDefinition::name).containsExactly("only");
    }
}
