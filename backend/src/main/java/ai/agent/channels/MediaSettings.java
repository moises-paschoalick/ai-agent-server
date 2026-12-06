package ai.agent.channels;

/**
 * Models that turn media into text and text into voice, as "provider:model". Without a transcription or
 * image model, that kind of message is ignored; {@code speechModel} and {@code speechVoice} are set
 * whenever {@code audioReply} is not NEVER. {@code readPdf}: PDFs are read, their scanned pages by the image model.
 * {@code keepFiles}: the files received are stored until their message is deleted. Both are null in channels saved
 * before they existed (off).
 */
public record MediaSettings(String transcriptionModel, String imageModel, AudioReply audioReply, String speechModel, String speechVoice,
                            Boolean readPdf, Boolean keepFiles) {

    public static final MediaSettings NONE = new MediaSettings(null, null, AudioReply.NEVER, null, null, false, false);

    /** When the answer also goes as a voice message. */
    public enum AudioReply {
        NEVER, ON_AUDIO, ALWAYS;

        public String json() {
            return name().toLowerCase();
        }
    }

    public MediaSettings {
        audioReply = audioReply == null ? AudioReply.NEVER : audioReply;
        readPdf = readPdf != null && readPdf;
        keepFiles = keepFiles != null && keepFiles;
    }
}
