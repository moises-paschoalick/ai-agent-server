package ai.agent.channels;

import ai.agent.common.Page;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * Channels, their contacts and the messages received, in memory or in PostgreSQL
 * ({@code agent.store.type}). Deleting a thread deletes the messages linked to it and leaves the
 * contact without a thread; deleting a channel deletes its contacts and messages, never the threads. The kept file
 * of a message is deleted with it.
 */
public interface ChannelStore {

    /** In creation order. */
    List<Channel> channels();

    Optional<Channel> channel(String id);

    void saveChannel(Channel channel);

    boolean deleteChannel(String id);

    Optional<ChannelContact> contact(String channelId, String contactId);

    /** The contact who wrote last first, and those without messages at the end; {@code after} is a contact id, or null. */
    Page<ChannelContact> contacts(String channelId, int limit, String after);

    /** Contacts of every channel that have a thread. */
    List<ChannelContact> contactsWithThread();

    /** {@code threadId} null: the next message starts a new thread. */
    void setContactThread(String channelId, String contactId, String threadId);

    /** Gives the thread to a contact that has none; the thread the contact ends up with, or empty without the contact. */
    Optional<String> linkThread(String channelId, String contactId, String threadId);

    /** Whether the thread has channel messages of another person. */
    boolean usedByOthers(String threadId, String contactId);

    /** The next message of every contact starts a new thread; the current ones are kept. */
    void clearContactThreads(String channelId);

    /** Stores a received message and its contact; false when this update of the bot was already stored. */
    boolean receive(ChannelMessage message);

    Optional<ChannelMessage> message(String id);

    /** Atomic read-change-write; empty when the message no longer exists. An exception of {@code change} leaves it as it was. */
    Optional<ChannelMessage> update(String id, UnaryOperator<ChannelMessage> change);

    /** The contact's oldest message that is not finished. */
    Optional<ChannelMessage> nextPending(String channelId, String contactId);

    /** Every message that is not finished, oldest first. */
    List<ChannelMessage> unfinished();

    /** Whether the same contact sent another message after this one. */
    boolean hasNewer(ChannelMessage message);

    /** Newest first; {@code after} is the id of the last message of the previous page, or null. */
    Page<ChannelMessage> messages(String channelId, int limit, String after);

    /** Deletes the messages finished before this time (epoch seconds) and returns how many. */
    int deleteFinishedBefore(long time);
}
