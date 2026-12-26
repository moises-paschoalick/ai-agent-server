package ai.agent.channels;

import ai.agent.channels.ChannelMessage.Audio;
import ai.agent.channels.ChannelMessage.Inbound;
import ai.agent.channels.ChannelMessage.Output;
import ai.agent.channels.telegram.TelegramClient;
import ai.agent.channels.telegram.TelegramException;
import ai.agent.common.Ids;
import ai.agent.errors.ActiveRunException;
import ai.agent.errors.ApiException;
import ai.agent.errors.ValidationException;
import ai.agent.llm.AudioGateway;
import ai.agent.media.MediaException;
import ai.agent.media.MediaKind;
import ai.agent.media.MediaStore;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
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

    static final String AUDIO_INTERRUPTED = "The server stopped before the audio was confirmed. It may have arrived.";

    private static final Duration TYPING_EVERY = Duration.ofSeconds(4);
    private static final Duration STORAGE_RETRY = Duration.ofSeconds(5);
    private static final int MAX_SEND_RETRIES = 3;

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
    private final TelegramClient telegram;
    private final GroupAccess access;
    private final ChannelMedia media;
    private final MediaStore files;
    private final SecretCipher cipher;
    private final Clock clock;
    private final Duration runPoll;
    private final Duration busyLimit;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    /** Contacts with a worker; true when a message arrived since the worker last looked. */
    private final Map<Contact, Boolean> workers = new HashMap<>();

    public ChannelProcessor(ChannelStore store, ConversationStore conversations, RunService runs, RunStore runStore,
                            TelegramClient telegram, GroupAccess access, ChannelMedia media, MediaStore files,
                            SecretCipher cipher, Clock clock,
                            @Value("${agent.channels.run-poll:1s}") Duration runPoll,
                            @Value("${agent.channels.busy-limit:10m}") Duration busyLimit) {
        this.store = store;
        this.conversations = conversations;
        this.runs = runs;
        this.runStore = runStore;
        this.telegram = telegram;
        this.access = access;
        this.media = media;
        this.files = files;
        this.cipher = cipher;
        this.clock = clock;
        this.runPoll = runPoll;
        this.busyLimit = busyLimit;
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
        if (message.output() == Output.SENT) {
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
            allowed = access.allowed(channel, token, message.contactId());
        } catch (TelegramException e) {
            stopIfInterrupted();
            return inbound(message, m -> m.withInbound(Inbound.FAILED)
                    .withInboundError("Could not check the required group: " + e.getMessage()));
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
            executor.execute(() -> show(token, message.contactId(), TelegramClient.TYPING));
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
        while (true) {
            Run run = runStore.find(current.runId()).orElse(null);
            if (run == null) {
                return update(current, m -> m.withRunError("The run no longer exists."));
            }
            if (run.status().isTerminal()) {
                return update(current, m -> m.withRunStatus(run.status()).withRunError(describe(run)));
            }
            if (channel.typing() && run.status() != RunStatus.REQUIRES_ACTION && System.nanoTime() >= nextTyping) {
                nextTyping = System.nanoTime() + TYPING_EVERY.toNanos();
                executor.execute(() -> show(token, message.contactId(), TelegramClient.TYPING));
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

    private void cancelRun(ChannelMessage m) {
        try {
            runs.cancel(m.threadId(), m.runId());
        } catch (ValidationException e) {
            log.debug("Run {} ended before it could be cancelled", m.runId());
        }
    }

    private void show(String token, String contactId, String action) {
        try {
            telegram.sendAction(token, contactId, action);
        } catch (TelegramException e) {
            log.debug("Could not show the bot as busy ({}): {}", action, e.getMessage());
        }
    }

    /** 3. The answer of the run or, when there is none, a notice. */
    private void deliver(Channel channel, String token, ChannelMessage message) throws InterruptedException {
        String answer = answer(message);
        boolean notice = answer.isBlank();
        if (channel.isWebChannel()) {
            // Nothing to send: the visitor polls /public/channels and reads the answer (or the failure text) there
            update(message, m -> m.withOutput(notice ? Output.NOTICE_SENT : Output.SENT).withOutputError(null)
                    .withPartsSent(notice ? 0 : 1).withFinishedAt(now()));
            return;
        }
        if (notice && message.inbound() != Inbound.REJECTED && !channel.sendFailureText()) {
            update(message, m -> m.withOutput(Output.NOTICE_SKIPPED).withOutputError(null).withFinishedAt(now()));
            return;
        }
        String text = !notice ? answer : message.inbound() == Inbound.REJECTED ? channel.refusalText() : channel.failureText();
        FormattedText formatted = notice ? FormattedText.plain(text) : FormattedText.ofMarkdown(text);
        List<FormattedText> parts = formatted.split(TelegramClient.MAX_TEXT);
        ChannelMessage current = update(message, m -> m.withOutput(Output.SENDING).withOutputError(null));
        try {
            for (int i = notice ? 0 : current.partsSent(); i < parts.size(); i++) {
                send(token, message.contactId(), parts.get(i));
                if (!notice) {
                    int sent = i + 1;
                    update(current, m -> m.withPartsSent(sent));
                }
            }
        } catch (TelegramException e) {
            stopIfInterrupted();
            update(current, m -> failedOutput(m, e.getMessage()));
            return;
        }
        if (notice || !wantsAudio(channel, message)) {
            update(current, m -> m.withOutput(notice ? Output.NOTICE_SENT : Output.SENT).withFinishedAt(now()));
        } else if (formatted.text().length() > AudioGateway.MAX_SPEECH_TEXT) {
            update(current, m -> m.withOutput(Output.SENT).withAudio(Audio.SKIPPED)
                    .withAudioError("The answer has more than " + AudioGateway.MAX_SPEECH_TEXT + " characters, the limit for audio.")
                    .withFinishedAt(now()));
        } else {
            sendAudio(channel, token, update(current, m -> m.withOutput(Output.SENT).withAudio(Audio.PENDING)), formatted.text());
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
            executor.execute(() -> show(token, message.contactId(), TelegramClient.RECORDING));
        }
        try {
            byte[] mp3 = media.speak(channel, text, message.threadId());
            try {
                patiently(() -> telegram.sendVoice(token, message.contactId(), mp3));
            } catch (TelegramException e) {
                if (e.code() != 400) {
                    throw e;
                }
                // Not accepted as a voice message (by Telegram, or by the privacy settings of the contact)
                patiently(() -> telegram.sendAudio(token, message.contactId(), mp3));
            }
        } catch (MediaException | TelegramException e) {
            stopIfInterrupted();
            update(message, m -> m.withAudio(Audio.FAILED).withAudioError(e.getMessage()).withFinishedAt(now()));
            return;
        }
        update(message, m -> m.withAudio(Audio.SENT).withFinishedAt(now()));
    }

    private void send(String token, String contactId, FormattedText part) throws InterruptedException {
        try {
            patiently(() -> telegram.sendMessage(token, contactId, part.text(), part.entities()));
        } catch (TelegramException e) {
            if (e.code() != 400 || part.entities().isEmpty()) {
                throw e;
            }
            log.warn("Telegram refused a formatted answer, sending it as plain text: {}", e.getMessage());
            patiently(() -> telegram.sendMessage(token, contactId, part.text()));
        }
    }

    /** Repeats only what Telegram refused for being too soon (429, with when to come back). Any other failure may have been delivered. */
    private static void patiently(Runnable call) throws InterruptedException {
        for (int retries = 0; ; retries++) {
            try {
                call.run();
                return;
            } catch (TelegramException e) {
                if (e.code() != 429 || e.retryAfter() == null || retries == MAX_SEND_RETRIES) {
                    throw e;
                }
                sleep(Duration.ofSeconds(e.retryAfter()));
            }
        }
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
