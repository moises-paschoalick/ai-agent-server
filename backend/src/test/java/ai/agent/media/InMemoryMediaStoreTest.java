package ai.agent.media;

import ai.agent.common.Ids;

import java.time.Clock;

class InMemoryMediaStoreTest extends MediaStoreContract {

    @Override
    protected MediaStore fresh() {
        return new InMemoryMediaStore(Clock.systemUTC());
    }

    @Override
    protected String thread() {
        return Ids.newId("thread_");
    }
}
