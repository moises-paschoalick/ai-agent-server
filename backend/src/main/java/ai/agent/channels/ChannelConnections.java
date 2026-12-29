package ai.agent.channels;

import ai.agent.channels.telegram.TelegramClient;
import ai.agent.channels.telegram.TelegramException;
import ai.agent.channels.telegram.TelegramUpdate;
import ai.agent.common.Ids;
import ai.agent.security.SecretCipher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One long polling loop (a virtual thread) per active Telegram channel. A message is stored before its update is
 * confirmed to Telegram, so a crash between the two delivers it again and the store drops the repetition.
 */
@Slf4j
@Component
public class ChannelConnections implements DisposableBean {

    public enum Status {
        INACTIVE, CONNECTING, CONNECTED, ERROR;

        public String json() {
            return name().toLowerCase();
        }
    }

    /** Only describes this process; nothing here is stored. */
    public record State(Status status, String error) {
        static final State INACTIVE = new State(Status.INACTIVE, null);
    }

    private static final Duration LONG_POLL = Duration.ofSeconds(50);
    private static final Duration MAX_BACKOFF = Duration.ofMinutes(1);

    private final class Connection {
        volatile State state = new State(Status.CONNECTING, null);
        volatile boolean stopped;
        Thread thread;

        void stop() {
            stopped = true;
            if (thread != null) {
                thread.interrupt();
            }
        }
    }

    private final ChannelStore store;
    private final TelegramClient telegram;
    private final ChannelProcessor processor;
    private final SecretCipher cipher;
    private final Clock clock;
    private final Duration firstBackoff;
    private final Map<String, Connection> connections = new HashMap<>();

    public ChannelConnections(ChannelStore store, TelegramClient telegram, ChannelProcessor processor, SecretCipher cipher,
                              Clock clock, @Value("${agent.channels.first-backoff:1s}") Duration firstBackoff) {
        this.store = store;
        this.telegram = telegram;
        this.processor = processor;
        this.cipher = cipher;
        this.clock = clock;
        this.firstBackoff = firstBackoff;
    }

    /** Starts receiving, replacing the current loop of this channel. */
    synchronized void start(Channel channel) {
        stop(channel.id());
        if (channel.type() != ChannelType.TELEGRAM) {
            return; // Meta and the visitors deliver the messages: there is nothing to keep running
        }
        Connection connection = new Connection();
        connections.put(channel.id(), connection);
        try {
            String token = cipher.decrypt(channel.id(), channel.encryptedToken());
            connection.thread = Thread.ofVirtual().name("channel-" + channel.id()).start(() -> receive(channel, token, connection));
        } catch (SecretCipher.UnreadableSecretException e) {
            connection.state = new State(Status.ERROR, e.getMessage());
        }
    }

    synchronized void stop(String channelId) {
        Connection connection = connections.remove(channelId);
        if (connection != null) {
            connection.stop();
        }
    }

    /** A WhatsApp channel is "connecting" until Meta calls its webhook. */
    synchronized State state(Channel channel) {
        if (channel.isWebChannel()) {
            return channel.active() ? new State(Status.CONNECTED, null) : State.INACTIVE;
        }
        if (channel.type() == ChannelType.WHATSAPP && channel.active()) {
            try {
                cipher.decrypt(channel.id(), channel.encryptedToken());
                cipher.decrypt(WhatsAppChannels.secretOwner(channel), channel.whatsapp().encryptedAppSecret());
            } catch (SecretCipher.UnreadableSecretException e) {
                return new State(Status.ERROR, e.getMessage());
            }
            boolean called = channel.whatsapp().verifiedAt() != null || channel.whatsapp().lastEventAt() != null;
            return new State(called ? Status.CONNECTED : Status.CONNECTING, null);
        }
        Connection connection = connections.get(channel.id());
        return connection == null ? State.INACTIVE : connection.state;
    }

    @Override
    public synchronized void destroy() {
        connections.values().forEach(Connection::stop);
        connections.clear();
    }

    private void receive(Channel channel, String token, Connection connection) {
        Long offset = null;
        Duration backoff = firstBackoff;
        while (!connection.stopped) {
            Duration wait;
            try {
                // Without waiting until the connection is known to work, so its state does not take a long poll to show
                boolean connected = connection.state.status() == Status.CONNECTED;
                List<TelegramUpdate> updates = telegram.getUpdates(token, offset, connected ? LONG_POLL : Duration.ZERO);
                // No offset after an empty answer: Telegram may restart the ids (lower) after a week without updates
                offset = updates.isEmpty() ? null : offset;
                for (TelegramUpdate update : updates) {
                    if (connection.stopped) {
                        return;
                    }
                    store(channel, update);
                    offset = update.id() + 1;
                }
                connection.state = new State(Status.CONNECTED, null);
                backoff = firstBackoff;
                continue;
            } catch (TelegramException e) {
                if (connection.stopped) {
                    return;
                }
                connection.state = new State(Status.ERROR, e.code() == 409
                        ? "Conflict: another process is receiving the messages of this bot. " + e.getMessage() : e.getMessage());
                if (e.invalidToken()) {
                    log.warn("Channel {} stopped: Telegram refused the bot token", channel.id());
                    return;
                }
                wait = e.retryAfter() != null ? Duration.ofSeconds(e.retryAfter()) : backoff;
                log.warn("Channel {} could not receive messages ({}); trying again in {}", channel.id(), e.getMessage(), wait);
            } catch (RuntimeException e) {
                if (connection.stopped) {
                    return;
                }
                connection.state = new State(Status.ERROR, "The received messages could not be stored.");
                wait = backoff;
                log.error("Channel {} could not store the received messages; trying again in {}", channel.id(), wait, e);
            }
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                return;
            }
            backoff = backoff.multipliedBy(2).compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : backoff.multipliedBy(2);
        }
    }

    private void store(Channel channel, TelegramUpdate update) {
        TelegramUpdate.Message message = update.message();
        // The models may have changed since the loop started
        if (message == null || (message.media() != null
                && store.channel(channel.id()).filter(c -> ChannelMedia.reads(c, message.media().kind())).isEmpty())) {
            return;
        }
        if (store.receive(ChannelMessage.received(Ids.newId("chm_"), channel, update.id(), message.userId(), message.userName(),
                message.text(), message.media(), clock.instant().getEpochSecond()))) {
            processor.wake(channel.id(), message.userId());
        }
    }
}
