package com.agentcore.runs;

import com.agentcore.assistants.AssistantService;
import com.agentcore.errors.ActiveRunException;
import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.StoredMessage;
import com.agentcore.support.StubChatModel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.agentcore.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
class RunConcurrencyTest {

    @Autowired
    private RunService runs;
    @Autowired
    private RunStore store;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private AssistantService assistants;
    @Autowired
    private StubChatModel model;

    @Test
    void onlyOneOfManySimultaneousRunsIsAcceptedAndNoneStaysActive() throws Exception {
        model.reset();
        String assistantId = assistants.create(new ObjectMapper().readTree("""
                {"model":"stub:stub-model","tools":[{"type":"function","function":{"name":"get_order_status"}}]}""")).id();
        String threadId = conversations.create();
        conversations.append(threadId, StoredMessage.user(threadId, "status?"));
        model.enqueueToolCalls(call("call_1", "get_order_status", "{}"));
        RunRequest request = new RunRequest(assistantId, null, null, null, null, null, null, null, null, Map.of(), List.of(), false);

        ExecutorService pool = Executors.newFixedThreadPool(10);
        List<Callable<String>> attempts = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            attempts.add(() -> {
                try {
                    return runs.create(threadId, request).id();
                } catch (ActiveRunException e) {
                    return null;
                }
            });
        }
        List<String> created = new ArrayList<>();
        for (Future<String> f : pool.invokeAll(attempts)) {
            if (f.get() != null) {
                created.add(f.get());
            }
        }
        assertThat(created).hasSize(1);
        String runId = created.getFirst();

        EnumSet<RunStatus> allowed = EnumSet.of(RunStatus.QUEUED, RunStatus.IN_PROGRESS, RunStatus.REQUIRES_ACTION);
        AtomicBoolean invalid = new AtomicBoolean();
        List<Callable<Void>> readers = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            readers.add(() -> {
                for (int j = 0; j < 50; j++) {
                    if (!allowed.contains(runs.get(threadId, runId).status())) {
                        invalid.set(true);
                    }
                }
                return null;
            });
        }
        pool.invokeAll(readers);
        assertThat(invalid).isFalse();

        await().atMost(Duration.ofSeconds(5)).until(() -> runs.get(threadId, runId).status() == RunStatus.REQUIRES_ACTION);
        runs.cancel(threadId, runId);
        assertThat(store.active(threadId)).isEmpty();
        assertThat(store.forThread(threadId)).hasSize(1);
        pool.shutdownNow();
    }
}
