package ai.agent.channels;

import ai.agent.api.v1.dto.DeletedResponse;
import ai.agent.api.v1.dto.ListResponse;
import ai.agent.channels.ChannelViews.ChannelView;
import ai.agent.channels.ChannelViews.ContactThreadView;
import ai.agent.channels.ChannelViews.MessageView;
import ai.agent.common.ListQuery;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.util.List;

/** Telegram, WhatsApp and web channels: configuration, activation and the messages received. */
@RestController
@RequestMapping("/channels")
public class ChannelController {

    private final ChannelService channels;
    private final ChannelMessageService messages;
    private final ChannelConnections connections;

    public ChannelController(ChannelService channels, ChannelMessageService messages, ChannelConnections connections) {
        this.channels = channels;
        this.messages = messages;
        this.connections = connections;
    }

    @GetMapping
    public List<ChannelView> list() {
        return channels.list().stream().map(this::view).toList();
    }

    @PostMapping
    public ChannelView create(@RequestBody(required = false) JsonNode body) {
        return view(channels.create(body));
    }

    @GetMapping("/{id}")
    public ChannelView get(@PathVariable String id) {
        return view(channels.get(id));
    }

    @PostMapping("/{id}")
    public ChannelView update(@PathVariable String id, @RequestBody(required = false) JsonNode body) {
        return view(channels.update(id, body));
    }

    @DeleteMapping("/{id}")
    public DeletedResponse delete(@PathVariable String id) {
        channels.delete(id);
        return DeletedResponse.of(id, "channel");
    }

    @PostMapping("/{id}/activate")
    public ChannelView activate(@PathVariable String id, @RequestBody(required = false) JsonNode body) {
        return view(channels.activate(id, body != null && body.path("replace_webhook").asBoolean(false)));
    }

    @PostMapping("/{id}/deactivate")
    public ChannelView deactivate(@PathVariable String id) {
        return view(channels.deactivate(id));
    }

    /** WhatsApp only: replaces the token Meta sends when it checks the webhook. */
    @PostMapping("/{id}/verify-token")
    public ChannelView newVerifyToken(@PathVariable String id) {
        return view(channels.newVerifyToken(id));
    }

    /** Who wrote to the channel, the latest first, with the thread of each one. */
    @GetMapping("/{id}/contacts")
    public ListResponse<ContactThreadView> contacts(@PathVariable String id, @RequestParam(required = false) Integer limit,
                                                    @RequestParam(required = false) String after) {
        ListQuery query = ListQuery.of(limit, null, after, null);
        return ListResponse.of(channels.contacts(id, query.limit(), query.after()).map(ContactThreadView::of));
    }

    @PostMapping("/{id}/contacts/{contactId}")
    public ContactThreadView updateContact(@PathVariable String id, @PathVariable String contactId,
                                           @RequestBody(required = false) JsonNode body) {
        return ContactThreadView.of(channels.updateContact(id, contactId, body));
    }

    /** Newest first. */
    @GetMapping("/{id}/messages")
    public ListResponse<MessageView> messages(@PathVariable String id, @RequestParam(required = false) Integer limit,
                                              @RequestParam(required = false) String after) {
        ListQuery query = ListQuery.of(limit, null, after, null);
        return ListResponse.of(messages.list(id, query.limit(), query.after()).map(MessageView::of));
    }

    @PostMapping("/{id}/messages/{messageId}/cancel")
    public MessageView cancel(@PathVariable String id, @PathVariable String messageId) {
        return MessageView.of(messages.cancel(id, messageId));
    }

    @PostMapping("/{id}/messages/{messageId}/retry")
    public MessageView retry(@PathVariable String id, @PathVariable String messageId) {
        return MessageView.of(messages.retry(id, messageId));
    }

    private ChannelView view(Channel channel) {
        return ChannelView.of(channel, channels.tokenHint(channel),
                channel.type() == ChannelType.WHATSAPP ? channels.appSecretHint(channel) : null, connections.state(channel));
    }
}
