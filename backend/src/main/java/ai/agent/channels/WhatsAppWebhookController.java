package ai.agent.channels;

import ai.agent.channels.whatsapp.WhatsAppNotification;
import ai.agent.channels.whatsapp.WhatsAppSignature;
import ai.agent.common.Ids;
import ai.agent.security.SecretCipher;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Where Meta delivers the messages of a WhatsApp channel. Open without an API key: the GET proves to Meta that the
 * address is ours, and each POST is only read when its signature was made with the channel's app secret. A message is
 * stored before the 200, so Meta delivers it again after a failure, and the store drops the repetition.
 */
@Slf4j
@RestController
@RequestMapping("/public/whatsapp/{channelId}/webhook")
class WhatsAppWebhookController {

    static final int MAX_BODY = 1024 * 1024;
    /** Signed notifications of one channel in a minute; Meta delivers the refused ones again later. */
    static final int MAX_PER_MINUTE = 600;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Minute(long minute, int count) {}

    private final ChannelStore store;
    private final ChannelService channels;
    private final WhatsAppChannels whatsapp;
    private final ChannelProcessor processor;
    private final Clock clock;
    private final Map<String, Minute> received = new HashMap<>();

    WhatsAppWebhookController(ChannelStore store, ChannelService channels, WhatsAppChannels whatsapp, ChannelProcessor processor, Clock clock) {
        this.store = store;
        this.channels = channels;
        this.whatsapp = whatsapp;
        this.processor = processor;
        this.clock = clock;
    }

    @GetMapping
    ResponseEntity<String> verify(@PathVariable String channelId, @RequestParam(name = "hub.mode", required = false) String mode,
                                  @RequestParam(name = "hub.verify_token", required = false) String token,
                                  @RequestParam(name = "hub.challenge", required = false) String challenge) {
        Channel channel = channel(channelId).orElse(null);
        if (channel == null || !"subscribe".equals(mode) || token == null || challenge == null
                || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), channel.whatsapp().verifyToken().getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(403).build();
        }
        channels.webhookVerified(channelId);
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).header("X-Content-Type-Options", "nosniff").body(challenge);
    }

    @PostMapping
    ResponseEntity<Void> receive(@PathVariable String channelId, HttpServletRequest request,
                                 @RequestHeader(name = "X-Hub-Signature-256", required = false) String signature) throws IOException {
        if (request.getContentLengthLong() > MAX_BODY) {
            return status(413);
        }
        byte[] body = request.getInputStream().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            return status(413);
        }
        Channel channel = channel(channelId).orElse(null);
        if (channel == null || !signed(channel, signature, body)) {
            return status(401);
        }
        // Only signed notifications count, so a stranger cannot use up the limit of the channel
        if (overLimit(channelId)) {
            log.warn("Channel {} received more than {} notifications in a minute", channelId, MAX_PER_MINUTE);
            return status(429);
        }
        JsonNode json;
        try {
            json = JSON.readTree(body);
        } catch (JacksonException e) {
            return status(400);
        }
        if (!channel.active()) {
            log.debug("Channel {} is inactive: notification ignored", channelId);
            return status(200);
        }
        for (WhatsAppNotification notification : WhatsAppNotification.parse(json)) {
            if (notification.phoneNumberId().equals(channel.whatsapp().phoneNumberId())) {
                notification.messages().forEach(m -> store(channel, m));
                notification.undelivered().forEach(u -> undelivered(channel, u));
            } else {
                log.debug("Channel {} ignored a notification of another number", channelId);
            }
        }
        channels.webhookReceived(channelId);
        return status(200);
    }

    private static ResponseEntity<Void> status(int status) {
        return ResponseEntity.status(status).build();
    }

    private Optional<Channel> channel(String id) {
        return store.channel(id).filter(c -> c.type() == ChannelType.WHATSAPP);
    }

    private boolean signed(Channel channel, String signature, byte[] body) {
        try {
            return WhatsAppSignature.matches(signature, body, whatsapp.appSecret(channel));
        } catch (SecretCipher.UnreadableSecretException e) {
            log.warn("Channel {} refused a notification: its app secret cannot be read", channel.id());
            return false;
        }
    }

    private boolean overLimit(String channelId) {
        long now = clock.instant().getEpochSecond() / 60;
        synchronized (received) {
            received.values().removeIf(m -> m.minute() != now);
            return received.merge(channelId, new Minute(now, 1), (a, b) -> new Minute(now, a.count() + 1)).count() > MAX_PER_MINUTE;
        }
    }

    private void store(Channel channel, WhatsAppNotification.Message message) {
        if (message.media() != null && !ChannelMedia.reads(channel, message.media().kind())) {
            return;
        }
        if (store.receive(ChannelMessage.received(Ids.newId("chm_"), channel, updateId(message.id()), message.contactId(), message.contactName(),
                message.text(), message.media(), clock.instant().getEpochSecond()).withExternalId(message.id()))) {
            processor.wake(channel.id(), message.contactId());
        }
    }

    private void undelivered(Channel channel, WhatsAppNotification.Undelivered undelivered) {
        WhatsAppTransport.sent(undelivered.tag()).ifPresent(sent -> store.message(sent.messageId())
                .filter(m -> m.channelId().equals(channel.id())).ifPresent(m -> {
                    store.update(m.id(), current -> current.undelivered(sent.part(), undelivered.error()));
                    log.warn("Channel {}: Meta did not deliver the answer of message {}", channel.id(), m.id());
                }));
    }

    /** The number the store recognizes a repeated message by: 63 bits of the hash of the message id. */
    static long updateId(String wamid) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(wamid.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(hash).getLong() & Long.MAX_VALUE;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
