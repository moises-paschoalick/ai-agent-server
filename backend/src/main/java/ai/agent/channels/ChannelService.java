package ai.agent.channels;

import ai.agent.assistants.AssistantService;
import ai.agent.channels.MediaSettings.AudioReply;
import ai.agent.channels.telegram.TelegramClient;
import ai.agent.channels.telegram.TelegramException;
import ai.agent.common.Ids;
import ai.agent.common.Page;
import ai.agent.errors.ApiException;
import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.media.MediaReader;
import ai.agent.memory.ConversationStore;
import ai.agent.security.SecretCipher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Channel rules: the token is checked with Telegram or Meta and stored encrypted, and one bot or number belongs to one
 * channel. What is particular to WhatsApp is in {@link WhatsAppChannels}. A web channel has no secret: it is answered
 * through {@code /public/channels} and only has the settings of the chat.
 */
@Service
public class ChannelService {

    static final String DEFAULT_REFUSAL = "Você não tem acesso a este atendimento.";
    static final String DEFAULT_FAILURE = "Desculpe, não consegui responder agora. Tente novamente.";

    private static final int MAX_NAME = 100;
    /** Real tokens have over 40 characters; a short one would be mostly shown by its hint. */
    private static final int MIN_HINTED_TOKEN = 30;
    private static final int EVENT_PRECISION = 10;
    private static final Pattern GROUP = Pattern.compile("-?\\d{1,19}|@\\w+");

    private final ChannelStore store;
    private final ChannelConnections connections;
    private final TelegramClient telegram;
    private final WhatsAppChannels whatsapp;
    private final AssistantService assistants;
    private final ConversationStore conversations;
    private final MediaReader media;
    private final SecretCipher cipher;
    private final Clock clock;

    ChannelService(ChannelStore store, ChannelConnections connections, TelegramClient telegram, WhatsAppChannels whatsapp,
                   AssistantService assistants, ConversationStore conversations, MediaReader media, SecretCipher cipher, Clock clock) {
        this.store = store;
        this.connections = connections;
        this.telegram = telegram;
        this.whatsapp = whatsapp;
        this.assistants = assistants;
        this.conversations = conversations;
        this.media = media;
        this.cipher = cipher;
        this.clock = clock;
    }

    public List<Channel> list() {
        return store.channels();
    }

    public Channel get(String id) {
        return store.channel(id).orElseThrow(() -> new NotFoundException("No channel found with id '" + id + "'."));
    }

    public synchronized Channel create(JsonNode body) {
        JsonNode json = object(body);
        ChannelType type = type(json, ChannelType.TELEGRAM);
        // The visitors' tokens of a web channel are encrypted with the secrets key too
        requireKey();
        Channel channel = withFields(new Channel(Ids.newId("chn_"), clock.instant().getEpochSecond(), null, 0, null, null, null, null,
                DEFAULT_REFUSAL, DEFAULT_FAILURE, false, type != ChannelType.WEB, MediaSettings.NONE, true, type, null, WebSettings.EMPTY), json);
        if (type == ChannelType.WHATSAPP) {
            channel = whatsapp.withFields(channel, json);
        }
        if (type != ChannelType.TELEGRAM) {
            store.saveChannel(channel);
            return channel;
        }
        if (text(json, "bot_token") == null) {
            throw new ValidationException("bot_token is required", "bot_token");
        }
        channel = withToken(channel, text(json, "bot_token"));
        store.saveChannel(channel);
        return channel;
    }

    /**
     * Changes only the fields present in the body, never the type; an empty secret keeps the current one. Another assistant
     * starts new threads: in the old ones, the model tends to go on as the previous assistant.
     */
    public synchronized Channel update(String id, JsonNode body) {
        JsonNode json = object(body);
        Channel current = get(id);
        if (type(json, current.type()) != current.type()) {
            throw new ValidationException("type cannot be changed: create another channel", "type");
        }
        Channel channel = withFields(current, json);
        if (current.type() == ChannelType.WHATSAPP) {
            if (text(json, "access_token") != null || text(json, "app_secret") != null) {
                requireKey();
            }
            channel = whatsapp.withFields(channel, json);
        } else if (current.type() == ChannelType.TELEGRAM && text(json, "bot_token") != null) {
            if (current.active()) {
                throw new ConflictException("Deactivate the channel before changing bot_token.");
            }
            requireKey();
            channel = withToken(channel, text(json, "bot_token"));
        }
        store.saveChannel(channel);
        if (!channel.assistantId().equals(current.assistantId())) {
            store.clearContactThreads(id);
        }
        return channel;
    }

    public synchronized void delete(String id) {
        get(id);
        connections.stop(id);
        store.deleteChannel(id);
    }

    public synchronized Channel activate(String id, boolean replaceWebhook) {
        Channel channel = get(id);
        if (channel.type() != ChannelType.TELEGRAM) {
            Channel active = (channel.isWebChannel() ? channel : whatsapp.checked(channel)).withActive(true);
            store.saveChannel(active);
            return active;
        }
        String token;
        try {
            token = cipher.decrypt(channel.id(), channel.encryptedToken());
        } catch (SecretCipher.UnreadableSecretException e) {
            throw new ConflictException(e.getMessage());
        }
        try {
            if (telegram.hasWebhook(token)) {
                if (!replaceWebhook) {
                    throw new ConflictException("Another integration receives the messages of this bot through a webhook. "
                            + "Send replace_webhook: true to remove it and activate the channel.");
                }
                telegram.deleteWebhook(token);
            }
        } catch (TelegramException e) {
            throw refused(e);
        }
        Channel active = channel.withActive(true);
        store.saveChannel(active);
        connections.start(active);
        return active;
    }

    /** Stops receiving; messages already received are still answered. */
    public synchronized Channel deactivate(String id) {
        Channel inactive = get(id).withActive(false);
        store.saveChannel(inactive);
        connections.stop(id);
        return inactive;
    }

    public Page<ChannelContact> contacts(String id, int limit, String after) {
        get(id);
        return store.contacts(id, limit, after);
    }

    /**
     * Sets the thread of the contact's next messages; {@code thread_id} null starts a new one. The contact can be told
     * anything the thread has, so a thread with the conversation of someone else is refused.
     */
    public synchronized ChannelContact updateContact(String id, String contactId, JsonNode body) {
        get(id);
        ChannelContact contact = contact(id, contactId);
        JsonNode json = object(body);
        if (!json.has("thread_id")) {
            throw new ValidationException("thread_id is required (null starts a new thread)", "thread_id");
        }
        String threadId = text(json, "thread_id");
        if (threadId == null && !json.get("thread_id").isNull()) {
            throw new ValidationException("thread_id must be a thread id or null", "thread_id");
        }
        if (threadId != null) {
            if (!conversations.exists(threadId)) {
                throw missingThread(threadId);
            }
            store.contactsWithThread().stream()
                    .filter(c -> c.threadId().equals(threadId) && !(c.channelId().equals(id) && c.id().equals(contactId)))
                    .findFirst().ifPresent(c -> {
                        throw new ConflictException("This thread is used by the contact '" + c.name() + "' of the channel '"
                                + get(c.channelId()).name() + "'.");
                    });
            if (store.usedByOthers(threadId, contact.id())) {
                throw new ConflictException("This thread has messages of another contact.");
            }
        }
        try {
            store.setContactThread(id, contactId, threadId);
        } catch (DataIntegrityViolationException e) {
            throw missingThread(threadId); // deleted meanwhile
        }
        return contact(id, contactId);
    }

    private ChannelContact contact(String id, String contactId) {
        return store.contact(id, contactId)
                .orElseThrow(() -> new NotFoundException("No contact found with id '" + contactId + "' in this channel."));
    }

    private static ValidationException missingThread(String threadId) {
        return new ValidationException("No thread found with id '" + threadId + "'.", "thread_id");
    }

    /** Another verify token: Meta's checks with the previous one are refused from now on. */
    public synchronized Channel newVerifyToken(String id) {
        Channel channel = get(id);
        if (channel.type() != ChannelType.WHATSAPP) {
            throw new ValidationException("Only WhatsApp channels have a verify token.");
        }
        Channel changed = channel.withWhatsapp(channel.whatsapp().withVerifyToken(WhatsAppChannels.newVerifyToken()));
        store.saveChannel(changed);
        return changed;
    }

    /** Meta checked the webhook of the channel. */
    synchronized void webhookVerified(String id) {
        store.channel(id).ifPresent(c -> store.saveChannel(c.withWhatsapp(c.whatsapp().withVerifiedAt(clock.instant().getEpochSecond()))));
    }

    /**
     * Meta delivered a notification. Saved at most every {@link #EVENT_PRECISION} seconds, and apart from the
     * delivery: another change of the channel may be waiting for Meta with the lock.
     */
    void webhookReceived(String id) {
        long now = clock.instant().getEpochSecond();
        if (store.channel(id).filter(c -> isOld(c, now)).isPresent()) {
            Thread.ofVirtual().name("webhook-" + id).start(() -> {
                synchronized (this) {
                    store.channel(id).filter(c -> isOld(c, now)).ifPresent(c -> store.saveChannel(c.withWhatsapp(c.whatsapp().withLastEventAt(now))));
                }
            });
        }
    }

    private static boolean isOld(Channel channel, long now) {
        Long last = channel.whatsapp().lastEventAt();
        return last == null || now - last >= EVENT_PRECISION;
    }

    /** {@link #tokenHint} of the app secret of a WhatsApp channel. */
    String appSecretHint(Channel channel) {
        try {
            return hint(whatsapp.appSecret(channel), 4);
        } catch (SecretCipher.UnreadableSecretException e) {
            return null;
        }
    }

    private static String hint(String secret, int start) {
        return secret.length() < MIN_HINTED_TOKEN ? "…" : secret.substring(0, start) + "…" + secret.substring(secret.length() - 4);
    }

    /** Start (for Telegram, the bot id, which is public) and last 4 characters of the token, to recognize it; null when it cannot be read. */
    public String tokenHint(Channel channel) {
        if (channel.isWebChannel()) {
            return null;
        }
        try {
            return hint(cipher.decrypt(channel.id(), channel.encryptedToken()), channel.type() == ChannelType.TELEGRAM ? 6 : 4);
        } catch (SecretCipher.UnreadableSecretException e) {
            return null;
        }
    }

    private Channel withFields(Channel c, JsonNode json) {
        String name = json.has("name") ? text(json, "name") : c.name();
        if (name == null) {
            throw new ValidationException("name is required", "name");
        }
        if (name.length() > MAX_NAME) {
            throw new ValidationException("name must have at most " + MAX_NAME + " characters", "name");
        }
        String assistantId = json.has("assistant_id") ? text(json, "assistant_id") : c.assistantId();
        if (assistantId == null) {
            throw new ValidationException("assistant_id is required", "assistant_id");
        }
        if (!assistantId.equals(c.assistantId())) {
            try {
                assistants.get(assistantId);
            } catch (NotFoundException e) {
                throw new ValidationException("assistant_id: " + e.getMessage(), "assistant_id");
            }
        }
        if (c.isWebChannel()) {
            return webFields(c, json).withName(name).withAssistantId(assistantId)
                    .withFailureText(notice(json, "failure_text", c.failureText(), DEFAULT_FAILURE));
        }
        String group = json.has("required_group_id") ? text(json, "required_group_id") : c.requiredGroupId();
        if (group != null && !GROUP.matcher(group).matches()) {
            throw new ValidationException("required_group_id must be a Telegram group id (such as -1001234567890) or @name", "required_group_id");
        }
        return c.withMedia(media(json, c.media())).withTyping(flag(json, "typing", c.typing())).withName(name).withAssistantId(assistantId).withRequiredGroupId(group)
                .withRefusalText(notice(json, "refusal_text", c.refusalText(), DEFAULT_REFUSAL))
                .withFailureText(notice(json, "failure_text", c.failureText(), DEFAULT_FAILURE))
                .withSendFailureText(flag(json, "send_failure_text", c.sendFailureText()));
    }

    /** Only the chat settings; a bot token or a group would be a mistake (a Telegram channel was meant), so they are refused. */
    private Channel webFields(Channel c, JsonNode json) {
        for (String field : List.of("bot_token", "required_group_id")) {
            if (text(json, field) != null) {
                throw new ValidationException(field + " is only for Telegram channels", field);
            }
        }
        WebSettings web = c.web();
        String welcome = json.has("welcome_text") ? text(json, "welcome_text") : web.welcomeText();
        if (welcome != null && welcome.length() > WebSettings.MAX_WELCOME) {
            throw new ValidationException("welcome_text must have at most " + WebSettings.MAX_WELCOME + " characters", "welcome_text");
        }
        List<String> prompts = json.has("starter_prompts") ? starterPrompts(json.get("starter_prompts")) : web.starterPrompts();
        boolean quickReplies = flag(json, "quick_replies", web.quickReplies());
        List<String> origins = json.has("allowed_origins") ? WebChatGuard.origins(json.get("allowed_origins")) : web.allowedOrigins();
        boolean blockBots = flag(json, "block_bots", web.blockBots());
        WebSettings settings = new WebSettings(welcome, prompts, quickReplies, origins, blockBots,
                limit(json, "messages_per_minute_per_ip", web.messagesPerMinutePerIp()),
                limit(json, "messages_per_hour_per_visitor", web.messagesPerHourPerVisitor()),
                limit(json, "messages_per_day", web.messagesPerDay()));
        return c.withTyping(false).withMedia(MediaSettings.NONE).withRequiredGroupId(null).withWeb(settings);
    }

    /** A positive whole number, or null to use the server's default. */
    private static Integer limit(JsonNode json, String field, Integer current) {
        if (!json.has(field)) {
            return current;
        }
        JsonNode value = json.get(field);
        if (value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber() || value.asLong() < 1 || value.asLong() > 1_000_000) {
            throw new ValidationException(field + " must be a whole number from 1 to 1000000, or null for the default", field);
        }
        return value.asInt();
    }

    private static List<String> starterPrompts(JsonNode value) {
        if (value == null || value.isNull()) {
            return List.of();
        }
        if (!value.isArray()) {
            throw new ValidationException("starter_prompts must be a list of texts", "starter_prompts");
        }
        List<String> prompts = new ArrayList<>();
        for (JsonNode item : value) {
            if (!item.isString()) {
                throw new ValidationException("starter_prompts must be a list of texts", "starter_prompts");
            }
            String prompt = item.asString().strip();
            if (prompt.isEmpty()) {
                continue;
            }
            if (prompt.length() > WebSettings.MAX_STARTER_PROMPT) {
                throw new ValidationException("each starter prompt must have at most " + WebSettings.MAX_STARTER_PROMPT + " characters",
                        "starter_prompts");
            }
            prompts.add(prompt);
        }
        if (prompts.size() > WebSettings.MAX_STARTER_PROMPTS) {
            throw new ValidationException("starter_prompts must have at most " + WebSettings.MAX_STARTER_PROMPTS + " items", "starter_prompts");
        }
        return prompts;
    }

    private MediaSettings media(JsonNode json, MediaSettings current) {
        String transcription = model(json, "transcription_model", current.transcriptionModel(), m -> media.checkAudioModel(m, "transcription_model"));
        String image = model(json, "image_model", current.imageModel(), m -> media.checkImageModel(m, "image_model"));
        String speech = model(json, "speech_model", current.speechModel(), m -> media.checkAudioModel(m, "speech_model"));
        String voice = json.has("speech_voice") ? text(json, "speech_voice") : current.speechVoice();
        AudioReply reply = json.has("audio_reply") ? audioReply(text(json, "audio_reply")) : current.audioReply();
        if (reply != AudioReply.NEVER && speech == null) {
            throw new ValidationException("speech_model is required to answer in audio", "speech_model");
        }
        if (reply != AudioReply.NEVER && voice == null) {
            throw new ValidationException("speech_voice is required to answer in audio", "speech_voice");
        }
        return new MediaSettings(transcription, image, reply, speech, voice,
                flag(json, "read_pdf", current.readPdf()), flag(json, "keep_files", current.keepFiles()));
    }

    /** Only a new value is checked, so a provider turned off later does not block the other changes. */
    private static String model(JsonNode json, String field, String current, Consumer<String> check) {
        String value = json.has(field) ? text(json, field) : current;
        if (value != null && !value.equals(current)) {
            check.accept(value);
        }
        return value;
    }

    private static boolean flag(JsonNode json, String field, boolean current) {
        if (json.has(field) && !json.path(field).isBoolean()) {
            throw new ValidationException(field + " must be true or false", field);
        }
        return json.has(field) ? json.path(field).asBoolean() : current;
    }

    private static AudioReply audioReply(String value) {
        return value == null ? AudioReply.NEVER : Arrays.stream(AudioReply.values()).filter(r -> r.json().equals(value)).findFirst()
                .orElseThrow(() -> new ValidationException("audio_reply must be never, on_audio or always", "audio_reply"));
    }

    private static String notice(JsonNode json, String field, String current, String byDefault) {
        if (!json.has(field)) {
            return current;
        }
        String value = text(json, field);
        if (value != null && value.length() > TelegramClient.MAX_TEXT) {
            throw new ValidationException(field + " must have at most " + TelegramClient.MAX_TEXT + " characters", field);
        }
        return value == null ? byDefault : value;
    }

    private Channel withToken(Channel channel, String token) {
        TelegramClient.Bot bot;
        try {
            bot = telegram.getMe(token);
        } catch (TelegramException e) {
            throw refused(e);
        }
        store.channels().stream().filter(c -> c.botId() == bot.id() && !c.id().equals(channel.id())).findFirst().ifPresent(c -> {
            throw new ConflictException("The bot @" + bot.username() + " is already used by the channel '" + c.name() + "'.");
        });
        return channel.withBotId(bot.id()).withBotUsername(bot.username()).withEncryptedToken(cipher.encrypt(channel.id(), token));
    }

    /** The secrets key exists (generated when needed) before Telegram is called; 400 when it cannot be stored. */
    private void requireKey() {
        try {
            cipher.ensureKey();
        } catch (SecretCipher.KeyUnavailableException e) {
            throw new ValidationException(e.getMessage());
        }
    }

    private static ApiException refused(TelegramException e) {
        return e.invalidToken()
                ? new ValidationException("bot_token was refused by Telegram: " + e.getMessage(), "bot_token")
                : new ApiException(HttpStatus.BAD_GATEWAY, "server_error", "server_error", "Telegram: " + e.getMessage());
    }

    private static ChannelType type(JsonNode json, ChannelType current) {
        String type = text(json, "type");
        return type == null ? current : ChannelType.of(type)
                .orElseThrow(() -> new ValidationException("type must be telegram, whatsapp or web", "type"));
    }

    private static JsonNode object(JsonNode body) {
        if (body == null) {
            return JsonNodeFactory.instance.objectNode();
        }
        if (!body.isObject()) {
            throw new ValidationException("The body must be a JSON object.");
        }
        return body;
    }

    /** Stripped text, or null when the field is missing, null or blank. */
    static String text(JsonNode json, String field) {
        JsonNode value = json.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw new ValidationException(field + " must be a string", field);
        }
        return value.asString().isBlank() ? null : value.asString().strip();
    }
}
