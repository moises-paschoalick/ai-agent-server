package ai.agent.channels;

import org.springframework.stereotype.Component;

/** The transport of each channel. */
@Component
class ChannelTransports {

    private final TelegramTransport telegram;
    private final WhatsAppTransport whatsapp;
    private final WebTransport web;

    ChannelTransports(TelegramTransport telegram, WhatsAppTransport whatsapp, WebTransport web) {
        this.telegram = telegram;
        this.whatsapp = whatsapp;
        this.web = web;
    }

    ChannelTransport of(Channel channel) {
        return switch (channel.type()) {
            case TELEGRAM -> telegram;
            case WHATSAPP -> whatsapp;
            case WEB -> web;
        };
    }
}
