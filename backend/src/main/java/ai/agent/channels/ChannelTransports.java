package ai.agent.channels;

import org.springframework.stereotype.Component;

/** The transport of each channel. */
@Component
class ChannelTransports {

    private final TelegramTransport telegram;

    ChannelTransports(TelegramTransport telegram) {
        this.telegram = telegram;
    }

    /** Every channel is a Telegram bot for now. */
    ChannelTransport of(Channel channel) {
        return telegram;
    }
}
