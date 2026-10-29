package com.agentcore.assistants;

import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;

class FileAssistantRepositoryContractTest extends AssistantRepositoryContract {

    @TempDir
    Path dir;

    @Override
    protected AssistantRepository fresh() {
        return reopen();
    }

    @Override
    protected AssistantRepository reopen() {
        return new FileAssistantRepository(true, dir.toString(), Clock.systemUTC());
    }
}
