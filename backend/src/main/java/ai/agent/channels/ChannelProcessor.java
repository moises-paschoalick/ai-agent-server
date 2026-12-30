package ai.agent.channels;

import ai.agent.channels.ChannelMessage.Audio;
import ai.agent.channels.ChannelMessage.Inbound;
import ai.agent.channels.ChannelMessage.Output;
import ai.agent.channels.ChannelTransport.Busy;
import ai.agent.common.Ids;
import ai.agent.errors.ActiveRunException;
import ai.agent.errors.ApiException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.llm.AudioGateway;
import ai.agent.media.MediaException;
import ai.agent.media.MediaKind;
import ai.agent.media.MediaStore;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import ai.agent.runs.Run;
import ai.agent.runs.RunRequest;
import ai.agent.runs.RunService;
import ai.agent.runs.RunStatus;
import ai.agent.runs.RunStore;
import ai.agent.security.SecretCipher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;

/**
 * Takes each received message through its three steps: access, run and output. At most one worker
 * (a virtual thread) per contact, so a contact's messages are answered one at a time, in order. Every
 * step is stored before the next, so a worker of the next process continues from where this one stopped.
 */
@Slf4j
@Component
public class ChannelProcessor implements DisposableBean {

    /** Run metadata: which message, and which attempt of it, the run answers. */
    static final String RUN_MESSAGE = "channel_message_id";
    static final String RUN_ATTEMPT = "channel_attempt";
    static final String INTERRUPTED = "The server restarted while the answer was being sent. It may have arrived.";

    /** Result of a client tool that nobody answered, for the model. */
    static final String TOOL_UNAVAILABLE = "This tool is not available in this conversation: no program answered the call. "
            + "Do not call it again. Use another tool, or say that you could not get this information.";

    static final String AUDIO_INTERRUPTED = "The server stopped before the audio was confirmed. It may have arrived.";

    private static final Duration STORAGE_RETRY = Duration.ofSeconds(5);

    private record Contact(String channelId, String contactId) {}

    /** The message was deleted (with its thread or channel): nothing else to do. */
    private static final class GoneException extends RuntimeException {
        GoneException() {
            super(null, null, false, false);
        }
    }

    private final ChannelStore store;
    private final ConversationStore conversations;
    private final RunService runs;
    private final RunStore runStore;
    private final ChannelTransports transports;
    private final ChannelMedia media;
    private final MediaStore files;
    private final SecretCipher cipher;
    private final Clock clock;
    private final Duration runPoll;
    private final Duration busyLimit;
    private final Duration clientToolWait;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    /** Contacts with a worker; true when a message arrived since the worker last looked. */
    private final Map<Contact, Boolean> workers = new HashMap<>();

    ChannelProcessor(ChannelStore store, ConversationStore conversations, RunService runs, RunStore runStore,
                     ChannelTransports transports, ChannelMedia media, MediaStore files,
                     SecretCipher cipher, Clock clock,
                     @Value("${agent.channels.run-poll:1s}") Duration runPoll,
                     @Value("${agent.channels.busy-limit:10m}") Duration busyLimit,
                     @Value("${agent.channels.client-tool-wait:30s}") Duration clientToolWait) {
        this.store = store;
        this.conversations = conversations;
        this.runs = runs;
        this.runStore = runStore;
        this.transports = transports;
        this.media = media;
        this.files = files;
        this.cipher = cipher;
        this.clock = clock;
        this.runPoll = runPoll;
        this.busyLimit = busyLimit;
        this.clientToolWait = clientToolWait;
    }

    /** Continues what the previous process left. An interrupted delivery is not repeated: it may have arrived. */
    void recover() {
        for (ChannelMessage message : store.unfinished()) {
            if (message.output() == Output.SENDING) {
                store.update(message.id(), m -> failedOutput(m, INTERRUPTED));
            } else {
                wake(message.channelId(), message.contactId());
            }
        }
    }

    /** There may be work for this contact. */
    void wake(String channelId, String contactId) {
        Contact contact = new Contact(channelId, contactId);
        synchronized (workers) {
            if (workers.containsKey(contact)) {
                workers.put(contact, true);
                return;
            }
            workers.put(contact, false);
        }
        try {
            executor.execute(() -> drain(contact));
        } catch (RejectedExecutionException e) {
            log.info("Server stopping; messages of {} continue on the next start", channelId);
        }
    }

    @Override
    public void destroy() throws InterruptedException {
        executor.shutdownNow();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }

    private void drain(Contact contact) {
        try {
            while (true) {
                try {
                    Optional<ChannelMessage> next = store.nextPending(contact.channelId(), contact.contactId());
                    if (next.isPresent()) {
                        process(next.get());
                    } else if (leave(contact)) {
                        return;
                    }
                } catch (DataAccessException | TransactionException e) {
                    if (Thread.currentThread().isInterrupted()) {
                        return;
                    }
                    log.warn("Storage unavailable while answering on channel {}; trying again", contact.channelId());
                    sleep(STORAGE_RETRY);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean leave(Contact contact) {
        synchronized (workers) {
            if (workers.get(contact)) {
                workers.put(contact, false);
                return false;
            }
            workers.remove(contact);
            return true;
        }
    }

    private void process(ChannelMessage message) throws InterruptedException {
        // Failed with an audio: Meta told that the text did not arrive while the audio was on its way
        if (message.output() == Output.SENT || (message.output() == Output.FAILED && message.audio() != null)) {
            // The text was delivered and the worker stopped during the audio
            store.update(message.id(), m -> m.withAudio(Audio.FAILED).withAudioError(AUDIO_INTERRUPTED).withFinishedAt(now()));
            return;
        }
        try {
            Channel channel = store.channel(message.channelId()).orElseThrow(GoneException::new);
            // A web channel has no bot: its answers are read by the visitor from the thread
            String token = channel.isWebChannel() ? null : cipher.decrypt(channel.id(), channel.encryptedToken());
            ChannelMessage current = message;
            if (current.inbound().waiting()) {
                current = admit(channel, token, current);
                if (current.inbound() == Inbound.ACCEPTED) {
                    ChannelMessage accepted = current;
                    executor.execute(() -> quietly(() -> transports.of(channel).accepted(channel, token, accepted)));
                }
            }
            if (current.inbound() == Inbound.ACCEPTED && !runEnded(current)) {
                current = run(channel, token, current);
            }
            deliver(channel, token, current);
        } catch (GoneException e) {
            log.debug("Channel message {} was deleted while being answered", message.id());
        } catch (SecretCipher.UnreadableSecretException e) {
            store.update(message.id(), m -> failedOutput(m.inbound().waiting() ? m.withInbound(Inbound.FAILED) : m, e.getMessage()));
        } catch (DataAccessException | TransactionException e) {
            throw e;
        } catch (RuntimeException e) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            if (store.message(message.id()).isEmpty()) {
                return; // its thread was deleted meanwhile
            }
            log.error("Channel message {} failed unexpectedly", message.id(), e);
            store.update(message.id(), ChannelProcessor::internalError).filter(m -> m.output() == Output.FAILED)
                    .ifPresent(m -> store.update(m.id(), x -> x.withFinishedAt(now())));
        }
    }

    /** Ends the step that broke, so the next round tells the contact; a broken output ends the message. */
    private static ChannelMessage internalError(ChannelMessage m) {
        String error = "Internal server error.";
        if (m.output() == Output.SENT) {
            return m; // only the audio broke: the next round ends it
        }
        if (m.output() == Output.PENDING && m.inbound().waiting()) {
            return m.withInbound(Inbound.FAILED).withInboundError(error);
        }
        if (m.output() == Output.PENDING && m.inbound() == Inbound.ACCEPTED && !runEnded(m)) {
            return m.withRunError(error);
        }
        return m.withOutput(Output.FAILED).withOutputError(error);
    }

    /** 1. Who may be answered, what a file says, and in which thread. */
    private ChannelMessage admit(Channel channel, String token, ChannelMessage message) throws InterruptedException {
        boolean allowed;
        try {
            allowed = transports.of(channel).allowed(channel, token, message.contactId());
        } catch (TransportException e) {
            stopIfInterrupted();
            return inbound(message, m -> m.withInbound(Inbound.FAILED).withInboundError(e.getMessage()));
        }
        if (!allowed) {
            return inbound(message, m -> m.withInbound(Inbound.REJECTED));
        }
        ChannelMedia.Read file = null;
        if (message.media() != null && !message.mediaRead()) {
            ChannelMessage reading = inbound(message, m -> m.withInbound(Inbound.READING));
            if (reading.inbound() != Inbound.READING) {
                return reading;
            }
            try {
                file = read(channel, token, message);
            } catch (MediaException e) {
                stopIfInterrupted();
                return inbound(message, m -> m.withInbound(Inbound.FAILED).withInboundError(e.getMessage()));
            }
            // Kept even when the message was cancelled meanwhile: trying again does not read (and pay) twice
            String text = file.text();
            ChannelMessage read = update(message, m -> m.withText(text).withMediaRead(true));
            if (!read.inbound().waiting()) {
                return read;
            }
        }
        String threadId = contactThread(message);
        if (threadId == null) {
            threadId = startThread(channel, message);
        }
        String thread = threadId;
        // The option as it is now: it may have been turned off during the reading
        String mediaId = file == null || !store.channel(channel.id()).orElseThrow(GoneException::new).media().keepFiles() ? null
                : files.save(thread, message.media().kind(), file.mimeType(), file.bytes()).id();
        boolean linked = false;
        try {
            ChannelMessage accepted = inbound(message, m -> m.withInbound(Inbound.ACCEPTED).withThreadId(thread)
                    .withUserMessageId(Ids.newId("msg_")).withMediaId(mediaId));
            linked = mediaId == null || mediaId.equals(accepted.mediaId());
            return accepted;
        } finally {
            if (!linked && mediaId != null) {
                files.delete(mediaId); // cancelled or deleted meanwhile: no message would lead to the file
            }
        }
    }

    /** A thread chosen for the contact meanwhile wins over the new one. */
    private String startThread(Channel channel, ChannelMessage message) {
        String created = conversations.create(Map.of("channel_id", channel.id()));
        String linked = store.linkThread(message.channelId(), message.contactId(), created).orElse(null);
        if (!created.equals(linked)) {
            conversations.delete(created);
        }
        if (linked == null) {
            throw new GoneException();
        }
        return linked;
    }

    private String contactThread(ChannelMessage message) {
        return store.contact(message.channelId(), message.contactId()).map(ChannelContact::threadId).orElse(null);
    }

    private ChannelMedia.Read read(Channel channel, String token, ChannelMessage message) {
        if (channel.typing()) {
            executor.execute(() -> show(channel, token, message, Busy.TYPING));
        }
        return media.read(channel, token, message, contactThread(message));
    }

    /** Leaves the message as it is when it was cancelled meanwhile. */
    private ChannelMessage inbound(ChannelMessage message, UnaryOperator<ChannelMessage> change) {
        return update(message, m -> m.inbound().waiting() ? change.apply(m) : m);
    }

    /** 2. Creates the run (or finds the one a previous process created) and waits for its end. */
    private ChannelMessage run(Channel channel, String token, ChannelMessage message) throws InterruptedException {
        ChannelMessage current = message;
        if (current.runId() == null) {
            Run run = findRun(current).orElse(null);
            long giveUp = System.nanoTime() + busyLimit.toNanos();
            while (run == null) {
                if (update(current, m -> m).cancelRequested()) {
                    return update(current, m -> m.withRunStatus(RunStatus.CANCELLED));
                }
                try {
                    run = createRun(channel, current);
                } catch (ActiveRunException e) {
                    if (System.nanoTime() > giveUp) {
                        return update(current, m -> m.withRunError(e.getMessage()));
                    }
                    sleep(runPoll);
                } catch (ApiException e) {
                    return update(current, m -> m.withRunError(e.getMessage()));
                }
            }
            String runId = run.id();
            current = update(current, m -> m.withRunId(runId));
            if (current.cancelRequested()) {
                cancelRun(current);
            }
        }
        long nextTyping = System.nanoTime();
        List<String> waitingFor = List.of();
        long waitingSince = 0;
        boolean unanswered = false;
        while (true) {
            Run run = runStore.find(current.runId()).orElse(null);
            if (run == null) {
                return update(current, m -> m.withRunError("The run no longer exists."));
            }
            if (run.status().isTerminal()) {
                return update(current, m -> m.withRunStatus(run.status()).withRunError(describe(run)));
            }
            if (run.status() == RunStatus.REQUIRES_ACTION) {
                List<String> calls = run.requiredToolCalls().stream().map(ToolCall::id).toList();
                if (!calls.equals(waitingFor)) {
                    waitingFor = calls;
                    waitingSince = System.nanoTime();
                }
                // Once nobody answered in this run, the next calls do not wait again
                if (unanswered || System.nanoTime() - waitingSince >= clientToolWait.toNanos()) {
                    unanswered = true;
                    toolsUnavailable(current, calls);
                }
            } else {
                waitingFor = List.of();
            }
            if (channel.typing() && run.status() != RunStatus.REQUIRES_ACTION && System.nanoTime() >= nextTyping) {
                nextTyping = System.nanoTime() + transports.of(channel).busyEvery().toNanos();
                executor.execute(() -> show(channel, token, message, Busy.TYPING));
            }
            sleep(runPoll);
        }
    }

    private Optional<Run> findRun(ChannelMessage m) {
        return runStore.forThread(m.threadId()).stream()
                .filter(r -> m.id().equals(r.metadata().get(RUN_MESSAGE)) && String.valueOf(m.attempt()).equals(r.metadata().get(RUN_ATTEMPT)))
                .findFirst();
    }

    private Run createRun(Channel channel, ChannelMessage m) {
        boolean stored = conversations.messages(m.threadId()).stream().anyMatch(s -> s.id().equals(m.userMessageId()));
        List<StoredMessage> text = stored ? List.of() : List.of(new StoredMessage(m.userMessageId(), m.threadId(), StoredMessage.Role.USER,
                m.text(), List.of(), null, null, null, null, null, now(), Map.of(), List.of(), List.of(), null));
        String additional = channel.isWebChannel() && channel.web().quickReplies() ? WebReply.INSTRUCTIONS : null;
        return runs.createForChannel(m.threadId(), new RunRequest(channel.assistantId(), null, null, additional, null, null, null, null, null,
                Map.of(RUN_MESSAGE, m.id(), RUN_ATTEMPT, String.valueOf(m.attempt())), text, false));
    }

    /** Nobody sent the results of the client tools: the model goes on without them, so the contact is not left waiting. */
    private void toolsUnavailable(ChannelMessage m, List<String> calls) {
        try {
            runs.submitToolOutputs(m.threadId(), m.runId(), calls.stream().map(id -> new RunService.ToolOutput(id, TOOL_UNAVAILABLE)).toList());
            log.info("Run {} of channel {} went on without {} client tool result(s): none arrived in {}s",
                    m.runId(), m.channelId(), calls.size(), clientToolWait.toSeconds());
        } catch (ValidationException | NotFoundException e) {
            log.debug("Run {} changed before its tools were answered: {}", m.runId(), e.getMessage());
        }
    }

    private void cancelRun(ChannelMessage m) {
        try {
            runs.cancel(m.threadId(), m.runId());
        } catch (ValidationException e) {
            log.debug("Run {} ended before it could be cancelled", m.runId());
        }
    }

    private void show(Channel channel, String token, ChannelMessage message, Busy busy) {
        quietly(() -> transports.of(channel).busy(channel, token, message, busy));
    }

    /** What only shows the contact that the message is being handled never stops the answer. */
    private static void quietly(Runnable call) {
        try {
            call.run();
        } catch (TransportException e) {
            log.debug("Could not show the message as being handled: {}", e.getMessage());
        }
    }

    /** 3. The answer of the run or, when there is none, a notice. */
    private void deliver(Channel channel, String token, ChannelMessage message) throws InterruptedException {
        String answer = answer(message);
        boolean notice = answer.isBlank();
        if (notice && message.inbound() != Inbound.REJECTED && !channel.sendFailureText()) {
            update(message, m -> m.withOutput(Output.NOTICE_SKIPPED).withOutputError(null).withFinishedAt(now()));
            return;
        }
        String text = !notice ? answer : message.inbound() == Inbound.REJECTED ? channel.refusalText() : channel.failureText();
        ChannelTransport transport = transports.of(channel);
        List<FormattedText> parts = transport.parts(text, !notice);
        ChannelMessage current = update(message, m -> m.withOutput(Output.SENDING).withOutputError(null));
        try {
            for (int i = notice ? 0 : current.partsSent(); i < parts.size(); i++) {
                transport.send(channel, token, message, parts.get(i), i);
                int sent = i + 1;
                if (update(current, m -> notice || m.outputError() != null ? m : m.withPartsSent(sent)).outputError() != null) {
                    break;
                }
            }
        } catch (TransportException e) {
            stopIfInterrupted();
            update(current, m -> failedOutput(m, e.getMessage()));
            return;
        }
        boolean audio = !notice && wantsAudio(channel, message);
        // The error is of a part that was accepted and then not delivered
        current = update(current, m -> m.outputError() != null ? failedOutput(m, m.outputError())
                : m.withOutput(notice ? Output.NOTICE_SENT : Output.SENT).withFinishedAt(audio ? null : now()));
        if (current.finished()) {
            return;
        }
        String spoken = FormattedText.ofMarkdown(text).text();
        if (spoken.length() > AudioGateway.MAX_SPEECH_TEXT) {
            update(current, m -> m.withAudio(Audio.SKIPPED)
                    .withAudioError("The answer has more than " + AudioGateway.MAX_SPEECH_TEXT + " characters, the limit for audio.")
                    .withFinishedAt(now()));
        } else {
            sendAudio(channel, token, update(current, m -> m.withAudio(Audio.PENDING).withAudioError(null)), spoken);
        }
    }

    private static boolean wantsAudio(Channel channel, ChannelMessage message) {
        return switch (channel.media().audioReply()) {
            case NEVER -> false;
            case ON_AUDIO -> message.media() != null && message.media().kind() == MediaKind.AUDIO;
            case ALWAYS -> true;
        };
    }

    /** The contact already has the text, so a failure here is only shown to the operator. */
    private void sendAudio(Channel channel, String token, ChannelMessage message, String text) throws InterruptedException {
        if (channel.typing()) {
            executor.execute(() -> show(channel, token, message, Busy.RECORDING));
        }
        try {
            byte[] mp3 = media.speak(channel, text, message.threadId());
            transports.of(channel).sendAudio(channel, token, message, mp3);
        } catch (MediaException | TransportException e) {
            stopIfInterrupted();
            update(message, m -> m.withAudio(Audio.FAILED).withAudioError(e.getMessage()).withFinishedAt(now()));
            return;
        }
        update(message, m -> m.withAudio(m.audioError() == null ? Audio.SENT : Audio.FAILED).withFinishedAt(now()));
    }

    /** What the assistant answered, even when cut by the token limit; "" when there is no answer, also when it was stopped. */
    private String answer(ChannelMessage m) {
        if (m.runStatus() != RunStatus.COMPLETED && m.runStatus() != RunStatus.INCOMPLETE) {
            return "";
        }
        return conversations.messages(m.threadId()).stream()
                .filter(s -> s.role() == StoredMessage.Role.ASSISTANT && s.visible() && m.runId().equals(s.runId()))
                .reduce((first, last) -> last)
                // An incomplete run without a cut answer stopped for another reason: its text is a notice, not an answer
                .filter(s -> m.runStatus() == RunStatus.COMPLETED || StoredMessage.MAX_TOKENS.equals(s.incompleteReason()))
                .map(StoredMessage::content).orElse("");
    }

    static boolean runEnded(ChannelMessage m) {
        return m.runStatus() != null || m.runError() != null;
    }

    static String describe(Run run) {
        return run.lastError() != null ? run.lastError().message() : run.incompleteReason();
    }

    private ChannelMessage failedOutput(ChannelMessage m, String error) {
        return m.withOutput(Output.FAILED).withOutputError(error).withFinishedAt(now());
    }

    private ChannelMessage update(ChannelMessage message, UnaryOperator<ChannelMessage> change) {
        return store.update(message.id(), change).orElseThrow(GoneException::new);
    }

    /** The failure was the server stopping; a model client may hide the interruption, hence the executor. */
    private void stopIfInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted() || executor.isShutdown()) {
            throw new InterruptedException();
        }
    }

    private static void sleep(Duration duration) throws InterruptedException {
        Thread.sleep(duration);
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }
}
