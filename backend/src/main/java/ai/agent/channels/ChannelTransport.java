package ai.agent.channels;

import java.time.Duration;
import java.util.List;

/**
 * How a type of channel talks to its contacts. {@code token} is the decrypted secret of the channel. Every
 * method fails with {@link TransportException}.
 */
interface ChannelTransport {

    /** What the contact sees the channel doing. */
    enum Busy { TYPING, RECORDING }

    int MAX_RETRIES = 3;
    Duration RETRY_WAIT = Duration.ofSeconds(2);

    /** Whether the contact may be answered. */
    boolean allowed(Channel channel, String token, String contactId);

    /** The message will be answered. */
    default void accepted(Channel channel, String token, ChannelMessage message) {
    }

    void busy(Channel channel, String token, ChannelMessage message, Busy busy);

    /** How often {@link #busy} has to be repeated to stay visible. */
    Duration busyEvery();

    /** The pieces to send for a text. The same text always gives the same pieces. */
    List<FormattedText> parts(String text, boolean markdown);

    /** {@code index}: position of the part in the answer, from 0. */
    void send(Channel channel, String token, ChannelMessage message, FormattedText part, int index) throws InterruptedException;

    void sendAudio(Channel channel, String token, ChannelMessage message, byte[] mp3) throws InterruptedException;

    /** The content of a received file, or null when it has more than {@code maxBytes}. */
    byte[] download(Channel channel, String token, ChannelMessage.Media media, int maxBytes);

    /**
     * Repeats a call a few times, unless its failure is permanent. Goes around each call and not around a whole
     * {@link #send}, so a second form of the message is repeated without going back to the first one.
     */
    static void patiently(Runnable call) throws InterruptedException {
        for (int retries = 0; ; retries++) {
            try {
                call.run();
                return;
            } catch (TransportException e) {
                if (e.permanent() || retries == MAX_RETRIES) {
                    throw e;
                }
                Thread.sleep(e.retryAfter() == null ? RETRY_WAIT : Duration.ofSeconds(e.retryAfter()));
            }
        }
    }
}
