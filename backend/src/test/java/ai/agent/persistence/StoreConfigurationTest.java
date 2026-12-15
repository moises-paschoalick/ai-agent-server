package ai.agent.persistence;

import ai.agent.flows.FlowConnectionStore;
import ai.agent.flows.FlowExecutionStore;
import ai.agent.flows.FlowStore;
import ai.agent.flows.InMemoryFlowConnectionStore;
import ai.agent.flows.InMemoryFlowExecutionStore;
import ai.agent.flows.InMemoryFlowStore;
import ai.agent.assistants.AssistantRepository;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditingAssistantRepository;
import ai.agent.audit.AuditingConversationStore;
import ai.agent.audit.AuditingRunStore;
import ai.agent.audit.AuditingToolRepository;
import ai.agent.audit.InMemoryAuditLog;
import ai.agent.media.InMemoryMediaStore;
import ai.agent.media.MediaStore;
import ai.agent.memory.ConversationStore;
import ai.agent.runs.RunStore;
import ai.agent.tools.ToolRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.nio.file.Path;
import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

class StoreConfigurationTest {

    @TempDir
    Path dir;

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(StoreConfiguration.class)
                .withBean(Clock.class, Clock::systemUTC)
                .withPropertyValues("agent.data-dir=" + dir);
    }

    @Test
    void memoryIsTheDefaultAndNeedsNoDatabase() {
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(AuditLog.class)).isInstanceOf(InMemoryAuditLog.class);
            assertThat(context.getBean(ConversationStore.class)).isInstanceOf(AuditingConversationStore.class);
            assertThat(context.getBean(RunStore.class)).isInstanceOf(AuditingRunStore.class);
            assertThat(context.getBean(MediaStore.class)).isInstanceOf(InMemoryMediaStore.class);
            assertThat(context.getBean(AssistantRepository.class)).isInstanceOf(AuditingAssistantRepository.class);
            assertThat(context.getBean(ToolRepository.class)).isInstanceOf(AuditingToolRepository.class);
            assertThat(dir.resolve("tools.json")).exists();
            assertThat(context.getBean(FlowStore.class)).isInstanceOf(InMemoryFlowStore.class);
            assertThat(context.getBean(FlowConnectionStore.class)).isInstanceOf(InMemoryFlowConnectionStore.class);
            assertThat(context.getBean(FlowExecutionStore.class)).isInstanceOf(InMemoryFlowExecutionStore.class);
            assertThat(context).doesNotHaveBean(PostgresDatabase.class);
        });
    }

    @Test
    void unknownTypeStopsTheStartup() {
        runner().withPropertyValues("agent.store.type=mongo").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasMessageContaining("AGENT_STORE").hasMessageContaining("mongo");
        });
    }

    @Test
    void postgresWithoutUrlStopsTheStartup() {
        runner().withPropertyValues("agent.store.type=postgres").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasMessageContaining("DATABASE_URL");
        });
    }

    @Test
    void unreachableDatabaseStopsTheStartupWithoutThePassword() {
        runner().withPropertyValues("agent.store.type=postgres",
                        "agent.store.database-url=postgresql://app:segredo@localhost:1/agent")
                .run(context -> {
                    assertThat(context).hasFailed();
                    Throwable root = context.getStartupFailure();
                    while (root.getCause() != null) {
                        root = root.getCause();
                    }
                    assertThat(root).hasMessageContaining("DATABASE_URL").hasMessageContaining("localhost:1")
                            .hasMessageNotContaining("segredo");
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("DATABASE_URL")
                            .satisfies(e -> assertThat(stackTrace(e)).doesNotContain("segredo"));
                });
    }

    private static String stackTrace(Throwable e) {
        java.io.StringWriter out = new java.io.StringWriter();
        e.printStackTrace(new java.io.PrintWriter(out));
        return out.toString();
    }
}
