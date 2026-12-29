package ai.agent.channels;

import ai.agent.channels.WebChatService.Entry;
import ai.agent.channels.WebChatService.History;
import ai.agent.channels.WebChatService.Tracked;
import ai.agent.errors.ValidationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;

/**
 * The web chat of a web channel, open to anyone (no API key, see SecurityConfig): what the widget shows, the visitor and
 * its messages. The answers to a visitor bring its renewed token in {@code X-Visitor-Token}. Nothing here tells which assistant or model answers.
 */
@RestController
@RequestMapping("/public/channels/{id}")
public class WebChatController {

    static final String VISITOR_HEADER = "X-Visitor-Token";

    private final WebChatService chat;
    private final WebChatGuard guard;

    public WebChatController(WebChatService chat, WebChatGuard guard) {
        this.chat = chat;
        this.guard = guard;
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record ChatView(String id, String object, String name, String welcomeText, List<String> starterPrompts, boolean quickReplies,
                    boolean active) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record VisitorView(String visitorId, String token) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record EntryView(String id, String role, String text, List<String> options, long createdAt) {
        static EntryView of(Entry e) {
            return e == null ? null : new EntryView(e.id(), e.role(), e.text(), e.options(), e.createdAt());
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record MessageStatusView(String id, String object, String status, EntryView reply) {
        static MessageStatusView of(Tracked t) {
            return new MessageStatusView(t.id(), "web_chat.message", t.status().json(), EntryView.of(t.reply()));
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record HistoryView(String object, List<EntryView> data, String pendingMessageId) {
        static HistoryView of(History h) {
            return new HistoryView("list", h.messages().stream().map(EntryView::of).toList(), h.pendingMessageId());
        }
    }

    @GetMapping
    public ChatView get(@PathVariable String id, HttpServletRequest request) {
        Channel c = chat.channel(id, guard.caller(request));
        return new ChatView(c.id(), "web_chat", c.name(), c.web().welcomeText(), c.web().starterPrompts(), c.web().quickReplies(), c.active());
    }

    @PostMapping("/visitors")
    public VisitorView createVisitor(@PathVariable String id, HttpServletRequest request) {
        WebChatService.Visitor visitor = chat.createVisitor(id, guard.caller(request));
        return new VisitorView(visitor.id(), visitor.token());
    }

    @GetMapping("/messages")
    public HistoryView history(@PathVariable String id, @RequestHeader(value = VISITOR_HEADER, required = false) String token,
                               HttpServletRequest request, HttpServletResponse response) {
        HistoryView history = HistoryView.of(chat.history(id, token, guard.caller(request)));
        response.setHeader(VISITOR_HEADER, chat.renew(id, token));
        return history;
    }

    @PostMapping("/messages")
    public MessageStatusView send(@PathVariable String id, @RequestHeader(value = VISITOR_HEADER, required = false) String token,
                                  @RequestBody(required = false) JsonNode body, HttpServletRequest request,
                                  HttpServletResponse response) {
        if (body == null || !body.isObject()) {
            throw new ValidationException("The body must be a JSON object with text.");
        }
        JsonNode text = body.get("text");
        if (text != null && !text.isNull() && !text.isString()) {
            throw new ValidationException("text must be a string", "text");
        }
        Tracked sent = chat.send(id, token, text == null || text.isNull() ? null : text.asString(), guard.caller(request));
        response.setHeader(VISITOR_HEADER, chat.renew(id, token));
        return MessageStatusView.of(sent);
    }

    @GetMapping("/messages/{messageId}")
    public MessageStatusView status(@PathVariable String id, @PathVariable String messageId,
                                    @RequestHeader(value = VISITOR_HEADER, required = false) String token,
                                    HttpServletRequest request, HttpServletResponse response) {
        Tracked message = chat.status(id, token, messageId, guard.caller(request));
        response.setHeader(VISITOR_HEADER, chat.renew(id, token));
        return MessageStatusView.of(message);
    }

    /** The chat on a page of its own, to share as a link: the same widget, full screen. */
    @GetMapping(value = "/chat", produces = MediaType.TEXT_HTML_VALUE)
    public String page(@PathVariable String id) {
        Channel c = chat.channel(id);
        String name = HtmlUtils.htmlEscape(c.name());
        String channelId = HtmlUtils.htmlEscape(c.id());
        return """
                <!DOCTYPE html>
                <html lang="pt-BR">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s</title>
                <style>html,body{margin:0;height:100%%;background:#f4f4f5}</style>
                </head>
                <body>
                <script src="/public/web-chat.js" data-channel="%s" data-mode="page"></script>
                </body>
                </html>
                """.formatted(name, channelId);
    }
}
