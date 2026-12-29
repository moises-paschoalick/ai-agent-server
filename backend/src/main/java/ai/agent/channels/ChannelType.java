package ai.agent.channels;

import java.util.Arrays;
import java.util.Optional;

/** Where the contacts write from. Channels saved before the type existed are Telegram. */
public enum ChannelType {
    TELEGRAM, WHATSAPP, WEB;

    public String json() {
        return name().toLowerCase();
    }

    static Optional<ChannelType> of(String value) {
        return Arrays.stream(values()).filter(t -> t.json().equals(value)).findFirst();
    }
}
