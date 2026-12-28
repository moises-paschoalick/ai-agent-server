package ai.agent.channels;

import org.springframework.stereotype.Component;

/** The transport of each channel. */
@Component
class ChannelTransports {

    private final TelegramTransport telegram;
    private final WhatsAppTransport whatsapp;

    ChannelTransports(TelegramTransport telegram, WhatsAppTransport whatsapp) {
        this.telegram = telegram;
        this.whatsapp = whatsapp;
    }

    ChannelTransport of(Channel channel) {
        return switch (channel.type()) {
            case TELEGRAM -> telegram;
            case WHATSAPP -> whatsapp;
        };
    }
}
