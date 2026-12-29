package ai.agent.channels;

import ai.agent.channels.ChannelMessage.Output;
import ai.agent.channels.WebChatGuard.Caller;
import ai.agent.common.Ids;
import ai.agent.errors.ApiException;
import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.security.SecretCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

/**
 * The public side of a web channel: visitors, their messages and the answers. A visitor is a contact of the channel; its
 * token is its id encrypted (AES-GCM, so it cannot be forged) for that channel alone, so nothing else is stored for it.
 * Each visitor has at most one message being answered, which also limits how fast a page can spend the model. Every call
 * goes through the channel's site and browser checks ({@link WebChatGuard}); new visitors and messages also go through
 * the rate limits ({@link WebChatLimiter}). A token expires {@code agent.web-chat.token-ttl}
 * after its last use, each use giving a new one ({@link #renew}), and {@code agent.web-chat.token-max-age} after it was created.
 */
@Service
public class WebChatService {

    public static final int MAX_TEXT = 4000;
    private static final SecureRandom RANDOM = new SecureRandom();

    public enum Status {
        PENDING, ANSWERED, FAILED;

        public String json() {
            return name().toLowerCase();
        }
    }

    /** Epoch seconds. */
    private record Token(String visitorId, long createdAt, long usedAt) {}

    public record Visitor(String id, String token) {}

    /** {@code options} only in answers. */
    public record Entry(String id, String role, String text, List<String> options, long createdAt) {}

    /** {@code reply} null while pending. */
    public record Tracked(String id, Status status, Entry reply) {}

    public record History(List<Entry> messages, String pendingMessageId) {}

    private final ChannelStore store;
    private final ChannelProcessor processor;
    private final ConversationStore conversations;
    private final SecretCipher cipher;
    private final WebChatGuard guard;
    private final WebChatLimiter limiter;
    private final Clock clock;
    private final Duration tokenTtl;
    private final Duration tokenMaxAge;

    public WebChatService(ChannelStore store, ChannelProcessor processor, ConversationStore conversations, SecretCipher cipher,
                          WebChatGuard guard, WebChatLimiter limiter, Clock clock,
                          @Value("${agent.web-chat.token-ttl:24h}") Duration tokenTtl,
                          @Value("${agent.web-chat.token-max-age:7d}") Duration tokenMaxAge) {
        this.store = store;
        this.processor = processor;
        this.conversations = conversations;
        this.cipher = cipher;
        this.guard = guard;
        this.limiter = limiter;
        this.clock = clock;
        this.tokenTtl = tokenTtl;
        this.tokenMaxAge = tokenMaxAge;
    }

    /** The channel, if this caller may use it. */
    public Channel channel(String id, Caller caller) {
        Channel channel = channel(id);
        guard.check(channel, caller);
        return channel;
    }

    /** Only web channels exist here: the others answer as if they did not. */
    public Channel channel(String id) {
        return store.channel(id).filter(Channel::isWebChannel)
                .orElseThrow(() -> new NotFoundException("No web chat found with id '" + id + "'."));
    }

    public Visitor createVisitor(String channelId, Caller caller) {
        Channel channel = channel(channelId, caller);
        limiter.visitor(channel, caller.ip());
        String visitorId = Ids.newId("vis_");
        long now = clock.instant().getEpochSecond();
        return new Visitor(visitorId, encrypt(channelId, new Token(visitorId, now, now)));
    }

    /** The same visitor with a token used now; its creation stays, so it still ends at the maximum age. */
    public String renew(String channelId, String token) {
        Token current = token(channelId, token);
        return encrypt(channelId, new Token(current.visitorId(), current.createdAt(), clock.instant().getEpochSecond()));
    }

    private String encrypt(String channelId, Token token) {
        try {
            return cipher.encrypt(owner(channelId), token.visitorId() + "|" + token.createdAt() + "|" + token.usedAt());
        } catch (SecretCipher.KeyUnavailableException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "server_error", "server_error", "The chat is not available now.");
        }
    }

    public Tracked send(String channelId, String token, String text, Caller caller) {
        Channel channel = channel(channelId, caller);
        String visitorId = visitor(channelId, token);
        if (!channel.active()) {
            throw new ConflictException("This chat is not available now.");
        }
        String question = text == null ? "" : text.strip();
        if (question.isEmpty()) {
            throw new ValidationException("text is required", "text");
        }
        if (question.length() > MAX_TEXT) {
            throw new ValidationException("text must have at most " + MAX_TEXT + " characters", "text");
        }
        if (store.nextPending(channelId, visitorId).isPresent()) {
            throw new ConflictException("Wait for the answer to the previous message.");
        }
        limiter.message(channel, visitorId, caller.ip());
        // No Telegram update here: a random positive number keeps the (channel, bot, update) uniqueness of the store
        long updateId = RANDOM.nextLong(1, Long.MAX_VALUE);
        ChannelMessage message = ChannelMessage.received(Ids.newId("chm_"), channel, updateId, visitorId,
                "Visitor " + visitorId.substring(visitorId.length() - 6), question, null, clock.instant().getEpochSecond());
        store.receive(message);
        processor.wake(channelId, visitorId);
        return new Tracked(message.id(), Status.PENDING, null);
    }

    public Tracked status(String channelId, String token, String messageId, Caller caller) {
        Channel channel = channel(channelId, caller);
        String visitorId = visitor(channelId, token);
        ChannelMessage message = store.message(messageId)
                .filter(m -> m.channelId().equals(channelId) && m.contactId().equals(visitorId))
                .orElseThrow(() -> new NotFoundException("No message found with id '" + messageId + "'."));
        if (!message.finished()) {
            return new Tracked(message.id(), Status.PENDING, null);
        }
        String answer = message.output() == Output.SENT ? answer(message) : "";
        if (answer.isBlank()) {
            String notice = message.inbound() == ChannelMessage.Inbound.REJECTED ? channel.refusalText() : channel.failureText();
            return new Tracked(message.id(), Status.FAILED,
                    new Entry(message.id() + "_notice", "assistant", notice, List.of(), message.finishedAt()));
        }
        WebReply reply = WebReply.parse(answer);
        return new Tracked(message.id(), Status.ANSWERED,
                new Entry(message.id() + "_answer", "assistant", reply.text(), reply.options(), message.finishedAt()));
    }

    /** What the visitor and the assistant said in the visitor's current thread, oldest first. */
    public History history(String channelId, String token, Caller caller) {
        channel(channelId, caller);
        String visitorId = visitor(channelId, token);
        String pending = store.nextPending(channelId, visitorId).map(ChannelMessage::id).orElse(null);
        String threadId = store.contact(channelId, visitorId).map(ChannelContact::threadId).orElse(null);
        if (threadId == null || !conversations.exists(threadId)) {
            return new History(List.of(), pending);
        }
        List<Entry> entries = conversations.messages(threadId).stream()
                .filter(m -> m.visible() && m.content() != null && !m.content().isBlank())
                .map(WebChatService::entry)
                .toList();
        return new History(entries, pending);
    }

    private static Entry entry(StoredMessage m) {
        if (m.role() == StoredMessage.Role.USER) {
            return new Entry(m.id(), "user", m.content(), List.of(), m.createdAt());
        }
        WebReply reply = WebReply.parse(m.content());
        return new Entry(m.id(), "assistant", reply.text(), reply.options(), m.createdAt());
    }

    private String answer(ChannelMessage m) {
        if (m.threadId() == null || m.runId() == null) {
            return "";
        }
        return conversations.messages(m.threadId()).stream()
                .filter(s -> s.role() == StoredMessage.Role.ASSISTANT && s.visible() && m.runId().equals(s.runId()))
                .reduce((first, last) -> last)
                .map(StoredMessage::content).orElse("");
    }

    private String visitor(String channelId, String token) {
        return token(channelId, token).visitorId();
    }

    private Token token(String channelId, String value) {
        if (value == null || value.isBlank()) {
            throw unauthorized();
        }
        Token token;
        try {
            String[] parts = cipher.decrypt(owner(channelId), value.strip()).split("\\|");
            if (parts.length != 3) {
                throw unauthorized();
            }
            token = new Token(parts[0], Long.parseLong(parts[1]), Long.parseLong(parts[2]));
        } catch (SecretCipher.UnreadableSecretException | NumberFormatException e) {
            throw unauthorized();
        }
        long now = clock.instant().getEpochSecond();
        if (now - token.usedAt() > tokenTtl.toSeconds() || now - token.createdAt() > tokenMaxAge.toSeconds()) {
            throw unauthorized();
        }
        return token;
    }

    private static String owner(String channelId) {
        return "web:" + channelId;
    }

    private static ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_request_error", "invalid_visitor_token",
                "Missing or invalid X-Visitor-Token: create a visitor with POST /public/channels/{id}/visitors.");
    }
}
