package ai.agent.channels;

import ai.agent.common.AtomicJsonFile;
import ai.agent.common.ListQuery;
import ai.agent.common.Page;
import tools.jackson.core.type.TypeReference;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Channels in {@code <agent.data-dir>/channels.json} (tokens encrypted); contacts and messages in
 * memory, as the threads they belong to. {@code threadExists} makes them follow a deleted thread.
 */
public class InMemoryChannelStore implements ChannelStore {

    public static final String FILE_NAME = "channels.json";
    private static final TypeReference<List<Channel>> LIST = new TypeReference<>() {};

    private record ContactKey(String channelId, String contactId) {}

    private final Map<String, Channel> channels = new LinkedHashMap<>();
    private final Map<ContactKey, ChannelContact> contacts = new LinkedHashMap<>();
    private final Map<String, ChannelMessage> messages = new LinkedHashMap<>();
    private final AtomicJsonFile file;
    private final Predicate<String> threadExists;
    private final Consumer<String> deleteMedia;

    public InMemoryChannelStore(String dataDir, Clock clock, Predicate<String> threadExists, Consumer<String> deleteMedia) {
        this.file = new AtomicJsonFile(Path.of(dataDir).resolve(FILE_NAME), clock);
        this.threadExists = threadExists;
        this.deleteMedia = deleteMedia;
        file.read(LIST).ifPresent(list -> list.forEach(c -> channels.put(c.id(), c)));
    }

    @Override
    public synchronized List<Channel> channels() {
        return List.copyOf(channels.values());
    }

    @Override
    public synchronized Optional<Channel> channel(String id) {
        return Optional.ofNullable(channels.get(id));
    }

    @Override
    public synchronized void saveChannel(Channel channel) {
        channels.put(channel.id(), channel);
        file.write(new ArrayList<>(channels.values()));
    }

    @Override
    public synchronized boolean deleteChannel(String id) {
        if (channels.remove(id) == null) {
            return false;
        }
        contacts.keySet().removeIf(k -> k.channelId().equals(id));
        deleteMessages(m -> m.channelId().equals(id));
        file.write(new ArrayList<>(channels.values()));
        return true;
    }

    @Override
    public synchronized Optional<ChannelContact> contact(String channelId, String contactId) {
        return Optional.ofNullable(contacts.get(new ContactKey(channelId, contactId))).map(this::current);
    }

    private ChannelContact current(ChannelContact c) {
        return c.threadId() == null || threadExists.test(c.threadId()) ? c : new ChannelContact(c.channelId(), c.id(), c.name(), null);
    }

    @Override
    public synchronized Page<ChannelContact> contacts(String channelId, int limit, String after) {
        Map<String, Integer> last = new HashMap<>();
        int position = 0;
        for (ChannelMessage m : messages.values()) {
            position++;
            if (m.channelId().equals(channelId) && alive(m)) {
                last.put(m.contactId(), position);
            }
        }
        return Page.of(contacts.values().stream().filter(c -> c.channelId().equals(channelId)).map(this::current)
                        .sorted(Comparator.comparing((ChannelContact c) -> -last.getOrDefault(c.id(), 0)).thenComparing(ChannelContact::id))
                        .toList(),
                ChannelContact::id, new ListQuery(limit, true, after, null));
    }

    @Override
    public synchronized List<ChannelContact> contactsWithThread() {
        return contacts.values().stream().map(this::current).filter(c -> c.threadId() != null).toList();
    }

    @Override
    public synchronized Optional<String> linkThread(String channelId, String contactId, String threadId) {
        Optional<ChannelContact> contact = contact(channelId, contactId);
        if (contact.isPresent() && contact.get().threadId() == null) {
            setContactThread(channelId, contactId, threadId);
            return Optional.of(threadId);
        }
        return contact.map(ChannelContact::threadId);
    }

    @Override
    public synchronized boolean usedByOthers(String threadId, String contactId) {
        return messages.values().stream().anyMatch(m -> threadId.equals(m.threadId()) && !m.contactId().equals(contactId));
    }

    @Override
    public synchronized void setContactThread(String channelId, String contactId, String threadId) {
        contacts.computeIfPresent(new ContactKey(channelId, contactId),
                (k, c) -> new ChannelContact(c.channelId(), c.id(), c.name(), threadId));
    }

    @Override
    public synchronized void clearContactThreads(String channelId) {
        contacts.replaceAll((k, c) -> k.channelId().equals(channelId) ? new ChannelContact(c.channelId(), c.id(), c.name(), null) : c);
    }

    @Override
    public synchronized boolean receive(ChannelMessage message) {
        if (!channels.containsKey(message.channelId()) || messages.values().stream().anyMatch(m -> m.channelId().equals(message.channelId())
                && m.botId() == message.botId() && m.updateId() == message.updateId())) {
            return false;
        }
        contacts.merge(new ContactKey(message.channelId(), message.contactId()),
                new ChannelContact(message.channelId(), message.contactId(), message.contactName(), null),
                (old, added) -> new ChannelContact(old.channelId(), old.id(), added.name(), old.threadId()));
        messages.put(message.id(), message);
        return true;
    }

    @Override
    public synchronized Optional<ChannelMessage> message(String id) {
        return Optional.ofNullable(messages.get(id)).filter(this::alive);
    }

    @Override
    public synchronized Optional<ChannelMessage> update(String id, UnaryOperator<ChannelMessage> change) {
        Optional<ChannelMessage> changed = message(id).map(change);
        changed.ifPresent(m -> messages.put(id, m));
        return changed;
    }

    @Override
    public synchronized Optional<ChannelMessage> nextPending(String channelId, String contactId) {
        return messages.values().stream()
                .filter(m -> !m.finished() && m.channelId().equals(channelId) && m.contactId().equals(contactId))
                .filter(this::alive)
                .findFirst();
    }

    @Override
    public synchronized List<ChannelMessage> unfinished() {
        return messages.values().stream().filter(m -> !m.finished()).filter(this::alive).toList();
    }

    @Override
    public synchronized boolean hasNewer(ChannelMessage message) {
        boolean found = false;
        for (ChannelMessage m : messages.values()) {
            if (found && m.channelId().equals(message.channelId()) && m.contactId().equals(message.contactId()) && alive(m)) {
                return true;
            }
            found |= m.id().equals(message.id());
        }
        return false;
    }

    @Override
    public synchronized Page<ChannelMessage> messages(String channelId, int limit, String after) {
        return Page.of(messages.values().stream().filter(m -> m.channelId().equals(channelId)).filter(this::alive).toList(),
                ChannelMessage::id, new ListQuery(limit, false, after, null));
    }

    @Override
    public synchronized int deleteFinishedBefore(long time) {
        int before = messages.size();
        deleteMessages(m -> (m.finished() && m.finishedAt() < time) || !alive(m));
        return before - messages.size();
    }

    private void deleteMessages(Predicate<ChannelMessage> which) {
        messages.values().stream().filter(which).map(ChannelMessage::mediaId).filter(Objects::nonNull).forEach(deleteMedia);
        messages.values().removeIf(which);
    }

    private boolean alive(ChannelMessage message) {
        return message.threadId() == null || threadExists.test(message.threadId());
    }
}
