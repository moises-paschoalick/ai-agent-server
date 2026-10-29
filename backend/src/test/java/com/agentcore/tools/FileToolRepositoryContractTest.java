package com.agentcore.tools;

import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;

class FileToolRepositoryContractTest extends ToolRepositoryContract {

    @TempDir
    Path dir;

    /** The file catalog starts with the seed; the contract starts empty. */
    @Override
    protected ToolRepository fresh() {
        ToolRepository repository = reopen();
        repository.findAll().forEach(t -> repository.delete(t.name()));
        return repository;
    }

    @Override
    protected ToolRepository reopen() {
        return new FileToolRepository(dir.toString(), Clock.systemUTC());
    }
}
