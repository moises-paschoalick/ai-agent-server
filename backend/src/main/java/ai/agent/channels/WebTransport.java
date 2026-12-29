package ai.agent.channels;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * The web chat sends nothing: the visitor asks for the answer, or for the failure text, at {@code /public/channels}
 * ({@link WebChatService}). Who may write was checked when the message arrived ({@link WebChatGuard}).
 */
@Component
class WebTransport implements ChannelTransport {

    @Override
    public boolean allowed(Channel channel, String token, String contactId) {
        return true;
    }

    @Override
    public void busy(Channel channel, String token, ChannelMessage message, Busy busy) {
        // The widget shows "typing" by itself while the message is pending
    }

    @Override
    public Duration busyEvery() {
        return Duration.ofMinutes(1);
    }

    @Override
    public List<FormattedText> parts(String text, boolean markdown) {
        return List.of(new FormattedText(text, List.of()));
    }

    @Override
    public void send(Channel channel, String token, ChannelMessage message, FormattedText part, int index) {
        // Already in the thread, where the visitor reads it
    }

    @Override
    public void sendAudio(Channel channel, String token, ChannelMessage message, byte[] mp3) {
        throw new UnsupportedOperationException("The web chat has no audio");
    }

    @Override
    public byte[] download(Channel channel, String token, ChannelMessage.Media media, int maxBytes) {
        throw new UnsupportedOperationException("The web chat receives no files");
    }
}
