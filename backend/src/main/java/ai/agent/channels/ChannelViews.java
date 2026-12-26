package ai.agent.channels;

import ai.agent.media.MediaResolver;
import ai.agent.runs.Run;
import ai.agent.runs.RunStatus;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;

/** JSON of /channels. The bot token has no field here, only a hint to recognize it. {@code bot} is null in web channels. */
final class ChannelViews {

    private ChannelViews() {
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record ChannelView(String id, String object, String type, long createdAt, String name, BotView bot, boolean botTokenSet, String botTokenHint,
                       String assistantId, String requiredGroupId, String refusalText, String failureText,
                       boolean sendFailureText, boolean typing,
                       String transcriptionModel, String imageModel, String audioReply, String speechModel, String speechVoice,
                       boolean readPdf, boolean keepFiles,
                       String welcomeText, List<String> starterPrompts, boolean quickReplies,
                       List<String> allowedOrigins, boolean blockBots,
                       Integer messagesPerMinutePerIp, Integer messagesPerHourPerVisitor, Integer messagesPerDay,
                       boolean active, StepView connection) {

        static ChannelView of(Channel c, String tokenHint, ChannelConnections.State state) {
            return new ChannelView(c.id(), "channel", c.type().json(), c.createdAt(), c.name(),
                    c.isWebChannel() ? null : new BotView(c.botId(), c.botUsername()), !c.isWebChannel(), tokenHint,
                    c.assistantId(), c.requiredGroupId(), c.refusalText(), c.failureText(), c.sendFailureText(), c.typing(),
                    c.media().transcriptionModel(), c.media().imageModel(), c.media().audioReply().json(), c.media().speechModel(),
                    c.media().speechVoice(), c.media().readPdf(), c.media().keepFiles(),
                    c.web().welcomeText(), c.web().starterPrompts(), c.web().quickReplies(),
                    c.web().allowedOrigins(), c.web().blockBots(),
                    c.web().messagesPerMinutePerIp(), c.web().messagesPerHourPerVisitor(), c.web().messagesPerDay(), c.active(),
                    new StepView(state.status().json(), state.error()));
        }
    }

    record BotView(long id, String username) {}

    record StepView(String status, String error) {}

    record ContactView(String id, String name) {}

    /** {@code threadId} null: the next message starts a new thread. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record ContactThreadView(String id, String name, String threadId) {

        static ContactThreadView of(ChannelContact c) {
            return new ContactThreadView(c.id(), c.name(), c.threadId());
        }
    }

    /** {@code duration} in seconds, only for audio; {@code name} only for documents; {@code url} null when the file was not kept. */
    record MediaView(String type, Integer duration, String name, String url) {}

    record ToolCallView(String id, String name, String arguments) {}

    /** {@code status} null: no run yet, or it could not be created ({@code error} says why). */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record RunStepView(String id, String status, String error, List<ToolCallView> toolCalls) {}

    /** {@code media} null: a text message; {@code audio} null: no voice message was asked for. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record MessageView(String id, String object, long createdAt, ContactView contact, String text, MediaView media, String threadId,
                       StepView message, RunStepView run, StepView output, StepView audio, boolean canCancel, boolean canRetry) {

        static MessageView of(ChannelMessageService.Tracked t) {
            ChannelMessage m = t.message();
            Run run = t.run();
            RunStatus status = m.runStatus() != null ? m.runStatus() : run == null ? null : run.status();
            String error = m.runError() != null ? m.runError() : run == null ? null : ChannelProcessor.describe(run);
            List<ToolCallView> calls = status != RunStatus.REQUIRES_ACTION ? List.of() : run.requiredToolCalls().stream()
                    .map(c -> new ToolCallView(c.id(), c.name(), c.argumentsJson() == null ? "{}" : c.argumentsJson())).toList();
            return new MessageView(m.id(), "channel.message", m.createdAt(), new ContactView(m.contactId(), m.contactName()), m.text(),
                    m.media() == null ? null : new MediaView(m.media().kind().value(), m.media().duration(),
                            m.media().name(), MediaResolver.url(m.mediaId())), m.threadId(), new StepView(m.inbound().json(), m.inboundError()),
                    new RunStepView(m.runId(), status == null ? null : status.json(), error, calls),
                    new StepView(m.output().json(), m.outputError()),
                    m.audio() == null ? null : new StepView(m.audio().json(), m.audioError()), t.canCancel(), t.canRetry());
        }
    }
}
