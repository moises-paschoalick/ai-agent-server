package ai.agent.channels;

import ai.agent.channels.ChannelMessage.Inbound;
import ai.agent.channels.ChannelMessage.Output;
import ai.agent.common.Page;
import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.runs.Run;
import ai.agent.runs.RunService;
import ai.agent.runs.RunStatus;
import ai.agent.runs.RunStore;
import org.springframework.stereotype.Service;

/** What an operator sees and does with the messages of a channel: list, cancel and try again. */
@Service
public class ChannelMessageService {

    private final ChannelService channels;
    private final ChannelStore store;
    private final ChannelProcessor processor;
    private final RunService runs;
    private final RunStore runStore;

    /** A message with its run as it is now (null without one) and what can be done with it. */
    public record Tracked(ChannelMessage message, Run run, boolean canCancel, boolean canRetry) {}

    public ChannelMessageService(ChannelService channels, ChannelStore store, ChannelProcessor processor, RunService runs, RunStore runStore) {
        this.channels = channels;
        this.store = store;
        this.processor = processor;
        this.runs = runs;
        this.runStore = runStore;
    }

    public Page<Tracked> list(String channelId, int limit, String after) {
        channels.get(channelId);
        return store.messages(channelId, limit, after).map(this::track);
    }

    public Tracked cancel(String channelId, String messageId) {
        get(channelId, messageId);
        ChannelMessage message = store.update(messageId, m -> {
            if (!cancellable(m)) {
                throw new ConflictException("This message can no longer be cancelled.");
            }
            if (m.inbound().waiting()) {
                return m.withInbound(Inbound.CANCELLED);
            }
            // The worker cancels the run it is about to create
            return m.runId() == null ? m.withCancelRequested(true) : m;
        }).orElseThrow(() -> missing(messageId));
        if (message.runId() != null) {
            try {
                runs.cancel(message.threadId(), message.runId());
            } catch (ValidationException e) {
                throw new ConflictException(e.getMessage());
            }
        }
        processor.wake(channelId, message.contactId());
        return track(message);
    }

    /** Repeats only what failed: the delivery when there is an answer, otherwise the run. */
    public Tracked retry(String channelId, String messageId) {
        boolean newer = store.hasNewer(get(channelId, messageId));
        ChannelMessage message = store.update(messageId, m -> {
            if (!retryable(m)) {
                throw new ConflictException("Only a message that ended without an answer can be tried again.");
            }
            ChannelMessage again = m.withOutput(Output.PENDING).withOutputError(null).withCancelRequested(false).withFinishedAt(null);
            if (onlyDeliveryFailed(m)) {
                return again;
            }
            if (newer) {
                throw new ConflictException("The contact already sent another message; only the last one can be run again.");
            }
            again = again.withAttempt(m.attempt() + 1).withRunId(null).withRunStatus(null).withRunError(null).withPartsSent(0);
            return m.inbound() == Inbound.ACCEPTED ? again : again.withInbound(Inbound.QUEUED).withInboundError(null);
        }).orElseThrow(() -> missing(messageId));
        processor.wake(channelId, message.contactId());
        return track(message);
    }

    private Tracked track(ChannelMessage m) {
        Run run = m.runId() == null ? null : runStore.find(m.runId()).orElse(null);
        boolean canCancel = cancellable(m) && !m.cancelRequested()
                && (run == null || (run.status().isActive() && run.status() != RunStatus.CANCELLING));
        boolean canRetry = retryable(m) && (onlyDeliveryFailed(m) || !store.hasNewer(m));
        return new Tracked(m, run, canCancel, canRetry);
    }

    private static boolean cancellable(ChannelMessage m) {
        return !m.finished() && m.output() == Output.PENDING && !ChannelProcessor.runEnded(m)
                && (m.inbound().waiting() || m.inbound() == Inbound.ACCEPTED);
    }

    private static boolean retryable(ChannelMessage m) {
        return m.finished() && m.output() != Output.SENT && m.inbound() != Inbound.REJECTED;
    }

    private static boolean onlyDeliveryFailed(ChannelMessage m) {
        return m.runStatus() == RunStatus.COMPLETED && m.output() == Output.FAILED;
    }

    private ChannelMessage get(String channelId, String messageId) {
        channels.get(channelId);
        return store.message(messageId).filter(m -> m.channelId().equals(channelId)).orElseThrow(() -> missing(messageId));
    }

    private static NotFoundException missing(String messageId) {
        return new NotFoundException("No channel message found with id '" + messageId + "'.");
    }
}
