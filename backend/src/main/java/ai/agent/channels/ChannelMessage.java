package ai.agent.channels;

import ai.agent.media.MediaKind;
import ai.agent.runs.RunStatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.With;

/**
 * One message received by a channel and how far it went: 1. message ({@code inbound}), 2. run and
 * 3. output. Every transition goes through {@link ChannelStore#update}.
 *
 * @param text          what the assistant gets; until {@code mediaRead}, only the caption of the media
 * @param userMessageId id the text has (or will have) in the thread, so it is never stored twice
 * @param attempt       run attempt, from 1; with the id, it identifies the run in the run's metadata
 * @param runStatus     how the run ended; null while it is active or when it could not be created
 * @param partsSent     pieces of the answer the contact already received
 * @param finishedAt    null while there is work to do
 * @param media         the audio, image or PDF received; null in a text message
 * @param mediaRead     the text already has what the media says, so it is not read (and paid) again
 * @param audio         the answer as a voice message, sent after the text; null when it was not asked for
 * @param mediaId       the received file in the media store; null when the channel does not keep files
 * @param externalId    id of the message in WhatsApp (wamid), for the reply and the read mark; null in Telegram
 */
@With
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChannelMessage(
        String id,
        String channelId,
        long botId,
        long updateId,
        String contactId,
        String contactName,
        String text,
        long createdAt,
        String threadId,
        String userMessageId,
        Inbound inbound,
        String inboundError,
        int attempt,
        String runId,
        RunStatus runStatus,
        String runError,
        Output output,
        String outputError,
        int partsSent,
        boolean cancelRequested,
        Long finishedAt,
        Media media,
        Boolean mediaRead,
        Audio audio,
        String audioError,
        String mediaId,
        String externalId) {

    public ChannelMessage {
        mediaRead = mediaRead != null && mediaRead;
    }

    /** A file to be downloaded by {@code fileId}. {@code size} (bytes) and {@code duration} (seconds, audio) are null when not told,
     * {@code name} when it is not a document. */
    public record Media(MediaKind kind, String fileId, String mimeType, Long size, Integer duration, String name) {}

    public enum Inbound {
        /** READING: the file is being downloaded and turned into text. */
        QUEUED, READING, ACCEPTED, REJECTED, FAILED, CANCELLED;

        /** Not decided yet. */
        public boolean waiting() {
            return this == QUEUED || this == READING;
        }

        public String json() {
            return name().toLowerCase();
        }
    }

    public enum Output {
        /** NOTICE_SKIPPED: there was no answer and the channel does not tell the contact. */
        PENDING, SENDING, SENT, NOTICE_SENT, NOTICE_SKIPPED, FAILED;

        public String json() {
            return name().toLowerCase();
        }
    }

    public enum Audio {
        PENDING, SENT, FAILED, SKIPPED;

        public String json() {
            return name().toLowerCase();
        }
    }

    public static ChannelMessage received(String id, Channel channel, long updateId, String contactId, String contactName,
                                          String text, Media media, long now) {
        return new ChannelMessage(id, channel.id(), channel.botId(), updateId, contactId, contactName, text, now, null, null,
                Inbound.QUEUED, null, 1, null, null, null, Output.PENDING, null, 0, false, null,
                media, false, null, null, null, null);
    }

    public boolean finished() {
        return finishedAt != null;
    }

    /**
     * WhatsApp accepted part {@code index} of the answer (or, when null, the audio) and told later that the contact did
     * not get it. While the answer is still being sent, only the error is noted, for the sender to stop.
     */
    ChannelMessage undelivered(Integer index, String error) {
        if (index == null) {
            return audio == null ? this : withAudio(audio == Audio.SENT ? Audio.FAILED : audio).withAudioError(error);
        }
        return switch (output) {
            // Trying again goes on from the first part that did not arrive
            case SENDING, SENT, NOTICE_SENT, FAILED -> withOutput(output == Output.SENDING ? output : Output.FAILED)
                    .withOutputError(error).withPartsSent(Math.min(partsSent, index));
            case PENDING, NOTICE_SKIPPED -> this;
        };
    }
}
