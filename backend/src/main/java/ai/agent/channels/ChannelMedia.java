package ai.agent.channels;

import ai.agent.channels.ChannelMessage.Media;
import ai.agent.media.MediaException;
import ai.agent.media.MediaKind;
import ai.agent.media.MediaReader;
import ai.agent.memory.ImageInputs;
import ai.agent.memory.MessageFile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Turns what a contact sent into text and an answer into voice, with the models of the channel. */
@Component
public class ChannelMedia {

    static final String IMAGE_MARKER = "[Image sent by the user]";

    /** What the assistant gets for the message, and the file it came from. */
    record Read(String text, byte[] bytes, String mimeType) {}

    private final ChannelTransports transports;
    private final MediaReader reader;
    private final Duration maxAudio;

    ChannelMedia(ChannelTransports transports, MediaReader reader, @Value("${agent.channels.max-audio:10m}") String maxAudio) {
        this.transports = transports;
        this.reader = reader;
        this.maxAudio = parse(maxAudio);
    }

    private static Duration parse(String value) {
        try {
            Duration duration = DurationStyle.detectAndParse(value.strip());
            if (duration.isPositive()) {
                return duration;
            }
        } catch (IllegalArgumentException e) {
            // falls through to the same message
        }
        throw new IllegalStateException("AGENT_CHANNELS_MAX_AUDIO must be a positive duration, such as 10m (got '" + value + "').");
    }

    /** Whether the channel is set to read this kind of media. */
    static boolean reads(Channel channel, MediaKind kind) {
        return switch (kind) {
            case AUDIO -> channel.media().transcriptionModel() != null;
            case IMAGE -> channel.media().imageModel() != null;
            case DOCUMENT -> channel.media().readPdf();
        };
    }

    /** The caption, if any, and what is in the file. */
    Read read(Channel channel, String token, ChannelMessage message, String threadId) {
        Media media = message.media();
        if (!reads(channel, media.kind())) {
            throw new MediaException("The channel is no longer set to read this kind of message.");
        }
        int maxBytes = switch (media.kind()) {
            case AUDIO -> MediaReader.MAX_AUDIO_BYTES;
            case IMAGE -> ImageInputs.MAX_BYTES;
            case DOCUMENT -> MediaReader.MAX_PDF_BYTES;
        };
        if (media.duration() != null) {
            checkLength(Duration.ofSeconds(media.duration()));
        }
        if (media.size() != null && media.size() > maxBytes) {
            throw tooLarge(maxBytes);
        }
        byte[] bytes;
        try {
            bytes = transports.of(channel).download(channel, token, media, maxBytes);
        } catch (TransportException e) {
            throw new MediaException("Could not download the file: " + e.getMessage());
        }
        if (bytes == null) {
            throw tooLarge(maxBytes);
        }
        if (media.kind() == MediaKind.AUDIO && media.duration() == null) {
            checkLength(OggDuration.of(bytes)); // WhatsApp does not tell it
        }
        MediaReader.Scope scope = scope(channel, threadId);
        MediaSettings settings = channel.media();
        String text = switch (media.kind()) {
            case AUDIO -> after(message.text(), reader.transcribe(settings.transcriptionModel(), bytes, media.mimeType(), scope));
            case IMAGE -> after(message.text(), IMAGE_MARKER + "\n" + reader.readImage(settings.imageModel(), bytes, media.mimeType(), scope));
            case DOCUMENT -> MessageFile.append(message.text(), MessageFile.cleanName(media.name()),
                    reader.readPdf(settings.imageModel(), bytes, scope));
        };
        return new Read(text, bytes, MediaReader.storedType(media.kind(), bytes, media.mimeType()));
    }

    /** {@code length} null: unknown. */
    private void checkLength(Duration length) {
        if (length != null && length.compareTo(maxAudio) > 0) {
            throw new MediaException("The audio is longer than the limit of " + minutes(maxAudio)
                    + " (AGENT_CHANNELS_MAX_AUDIO).");
        }
    }

    private static String after(String caption, String text) {
        return caption.isBlank() ? text : caption + "\n\n" + text;
    }

    /** MP3 of an answer, at most {@link ai.agent.llm.AudioGateway#MAX_SPEECH_TEXT} characters. */
    byte[] speak(Channel channel, String text, String threadId) {
        return reader.speak(channel.media().speechModel(), channel.media().speechVoice(), text, scope(channel, threadId));
    }

    private static MediaReader.Scope scope(Channel channel, String threadId) {
        return new MediaReader.Scope(threadId, channel.assistantId(), channel.id());
    }

    private static String minutes(Duration d) {
        return d.toSecondsPart() == 0 ? d.toMinutes() + " min" : d.toSeconds() + " s";
    }

    private static MediaException tooLarge(int maxBytes) {
        return new MediaException("The file is larger than the limit of " + maxBytes / (1024 * 1024) + " MB.");
    }
}
