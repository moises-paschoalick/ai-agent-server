package ai.agent.channels;

import ai.agent.support.MutableClock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChannelRetentionJobTest {

    @TempDir
    Path dir;

    @Test
    void deletesOnlyWhatFinishedBeforeTheRetention() {
        MutableClock clock = new MutableClock();
        ChannelStore store = new InMemoryChannelStore(dir.toString(), clock, thread -> true, media -> {});
        Channel channel = ChannelStoreContract.channel("chn_1", 10);
        store.saveChannel(channel);
        long start = clock.instant().getEpochSecond();
        store.receive(ChannelMessage.received("chm_done", channel, 1, "1", "Ana", "oi", null, start));
        store.receive(ChannelMessage.received("chm_open", channel, 2, "1", "Ana", "oi", null, start));
        store.update("chm_done", m -> m.withFinishedAt(start));
        ChannelRetentionJob job = new ChannelRetentionJob(store, clock, Duration.ofDays(30));

        clock.advance(Duration.ofDays(29));
        assertThat(job.purge()).isZero();
        clock.advance(Duration.ofDays(2));
        assertThat(job.purge()).isEqualTo(1);
        assertThat(store.messages("chn_1", 10, null).data()).extracting(ChannelMessage::id).containsExactly("chm_open");
    }

    @Test
    void theRetentionMustBePositive() {
        assertThatThrownBy(() -> new ChannelRetentionJob(null, null, Duration.ZERO)).hasMessageContaining("AGENT_CHANNELS_RETENTION");
    }
}
