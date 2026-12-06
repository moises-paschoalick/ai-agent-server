package ai.agent.channels;

import ai.agent.channels.telegram.TelegramClient;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who may talk to a channel that requires a group. Only a "yes" is remembered, so a person who just
 * joined is answered at once, and one who left stops being answered within {@link #MEMORY}.
 */
@Component
public class GroupAccess {

    static final Duration MEMORY = Duration.ofMinutes(10);

    private record Key(String channelId, String groupId, String contactId) {}

    private final Map<Key, Instant> members = new ConcurrentHashMap<>();
    private final TelegramClient telegram;
    private final Clock clock;

    public GroupAccess(TelegramClient telegram, Clock clock) {
        this.telegram = telegram;
        this.clock = clock;
    }

    boolean allowed(Channel channel, String token, String contactId) {
        if (channel.requiredGroupId() == null) {
            return true;
        }
        Instant now = clock.instant();
        members.values().removeIf(until -> !now.isBefore(until));
        Key key = new Key(channel.id(), channel.requiredGroupId(), contactId);
        if (members.containsKey(key)) {
            return true;
        }
        boolean member = telegram.isMember(token, channel.requiredGroupId(), contactId);
        if (member) {
            members.put(key, now.plus(MEMORY));
        }
        return member;
    }
}
