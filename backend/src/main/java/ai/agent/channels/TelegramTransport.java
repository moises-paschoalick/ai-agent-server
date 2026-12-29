package ai.agent.channels;

import ai.agent.channels.telegram.TelegramClient;
import ai.agent.channels.telegram.TelegramException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import static ai.agent.channels.ChannelTransport.patiently;

/** A Telegram bot. */
@Slf4j
@Component
class TelegramTransport implements ChannelTransport {

    private static final Duration BUSY_EVERY = Duration.ofSeconds(4);

    private final TelegramClient telegram;
    private final GroupAccess access;

    TelegramTransport(TelegramClient telegram, GroupAccess access) {
        this.telegram = telegram;
        this.access = access;
    }

    @Override
    public boolean allowed(Channel channel, String token, String contactId) {
        try {
            return access.allowed(channel, token, contactId);
        } catch (TelegramException e) {
            TransportException failure = failure(e);
            throw new TransportException(failure.code(), failure.retryAfter(), failure.permanent(),
                    "Could not check the required group: " + e.getMessage());
        }
    }

    @Override
    public void busy(Channel channel, String token, ChannelMessage message, Busy busy) {
        call(() -> telegram.sendAction(token, message.contactId(), switch (busy) {
            case TYPING -> TelegramClient.TYPING;
            case RECORDING -> TelegramClient.RECORDING;
        }));
    }

    @Override
    public Duration busyEvery() {
        return BUSY_EVERY;
    }

    @Override
    public List<FormattedText> parts(String text, boolean markdown) {
        return (markdown ? FormattedText.ofMarkdown(text) : FormattedText.plain(text)).split(TelegramClient.MAX_TEXT);
    }

    @Override
    public void send(Channel channel, String token, ChannelMessage message, FormattedText part, int index) throws InterruptedException {
        try {
            patiently(() -> call(() -> telegram.sendMessage(token, message.contactId(), part.text(), part.entities())));
        } catch (TransportException e) {
            if (e.code() != 400 || part.entities().isEmpty()) {
                throw e;
            }
            log.warn("Telegram refused a formatted answer, sending it as plain text: {}", e.getMessage());
            patiently(() -> call(() -> telegram.sendMessage(token, message.contactId(), part.text())));
        }
    }

    @Override
    public void sendAudio(Channel channel, String token, ChannelMessage message, byte[] mp3) throws InterruptedException {
        try {
            patiently(() -> call(() -> telegram.sendVoice(token, message.contactId(), mp3)));
        } catch (TransportException e) {
            if (e.code() != 400) {
                throw e;
            }
            // Not accepted as a voice message (by Telegram, or by the privacy settings of the contact)
            patiently(() -> call(() -> telegram.sendAudio(token, message.contactId(), mp3)));
        }
    }

    @Override
    public byte[] download(Channel channel, String token, ChannelMessage.Media media, int maxBytes) {
        return get(() -> telegram.download(token, media.fileId(), maxBytes));
    }

    private static void call(Runnable call) {
        get(() -> {
            call.run();
            return null;
        });
    }

    private static <T> T get(Supplier<T> call) {
        try {
            return call.get();
        } catch (TelegramException e) {
            throw failure(e);
        }
    }

    /** Only what Telegram refused for being too soon (429, with when to come back) is repeated. Any other failure may have been delivered. */
    private static TransportException failure(TelegramException e) {
        return new TransportException(e.code(), e.retryAfter(), e.code() != 429 || e.retryAfter() == null, e.getMessage());
    }
}
