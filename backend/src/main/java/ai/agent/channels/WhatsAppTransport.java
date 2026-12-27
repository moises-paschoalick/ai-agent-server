package ai.agent.channels;

import ai.agent.channels.whatsapp.WhatsAppClient;
import ai.agent.channels.whatsapp.WhatsAppException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static ai.agent.channels.ChannelTransport.patiently;

/** A WhatsApp Business number, by Meta's Cloud API. */
@Component
class WhatsAppTransport implements ChannelTransport {

    /** The indicator lasts about 25 seconds. */
    private static final Duration BUSY_EVERY = Duration.ofSeconds(20);

    private final WhatsAppClient whatsapp;

    WhatsAppTransport(WhatsAppClient whatsapp) {
        this.whatsapp = whatsapp;
    }

    /** Someone who hides their number is not on a list of numbers, so is refused when there is one. */
    @Override
    public boolean allowed(Channel channel, String token, String contactId) {
        List<String> numbers = channel.whatsapp().allowedNumbers();
        return numbers.isEmpty() || numbers.stream().map(WhatsAppTransport::comparable).anyMatch(comparable(contactId)::equals);
    }

    /** Older Brazilian accounts have an id without the 9 that mobile numbers got later: both forms are the same person. */
    private static String comparable(String number) {
        return number.length() == 13 && number.startsWith("55") && number.charAt(4) == '9'
                ? number.substring(0, 4) + number.substring(5) : number;
    }

    /** With the typing option on, {@link #busy} already marks it. */
    @Override
    public void accepted(Channel channel, String token, ChannelMessage message) {
        if (!channel.typing()) {
            markRead(channel, token, message, false);
        }
    }

    /** WhatsApp has only "typing", also for an audio. */
    @Override
    public void busy(Channel channel, String token, ChannelMessage message, Busy busy) {
        markRead(channel, token, message, true);
    }

    private void markRead(Channel channel, String token, ChannelMessage message, boolean typing) {
        call(() -> whatsapp.markRead(token, phone(channel), message.externalId(), typing));
    }

    @Override
    public Duration busyEvery() {
        return BUSY_EVERY;
    }

    @Override
    public List<FormattedText> parts(String text, boolean markdown) {
        return (markdown ? WhatsAppText.ofMarkdown(text) : WhatsAppText.plain(text)).stream().map(FormattedText::plain).toList();
    }

    @Override
    public void send(Channel channel, String token, ChannelMessage message, FormattedText part, int index) throws InterruptedException {
        patiently(() -> call(() -> whatsapp.sendText(token, phone(channel), message.contactId(), part.text(),
                index == 0 ? message.externalId() : null)));
    }

    @Override
    public void sendAudio(Channel channel, String token, ChannelMessage message, byte[] mp3) throws InterruptedException {
        AtomicReference<String> mediaId = new AtomicReference<>();
        patiently(() -> mediaId.set(get(() -> whatsapp.uploadAudio(token, phone(channel), mp3))));
        patiently(() -> call(() -> whatsapp.sendAudio(token, phone(channel), message.contactId(), mediaId.get())));
    }

    @Override
    public byte[] download(Channel channel, String token, ChannelMessage.Media media, int maxBytes) {
        return get(() -> whatsapp.download(token, phone(channel), media.fileId(), maxBytes));
    }

    private static String phone(Channel channel) {
        return channel.whatsapp().phoneNumberId();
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
        } catch (WhatsAppException e) {
            throw new TransportException(e.code(), e.retryAfter(), !e.temporary(), e.getMessage());
        }
    }
}
