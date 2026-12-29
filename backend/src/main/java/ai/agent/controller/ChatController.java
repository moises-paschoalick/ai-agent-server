package ai.agent.controller;

import ai.agent.audit.ApiCallScope;
import ai.agent.dto.ChatPromptRequest;
import ai.agent.dto.ChatReply;
import ai.agent.errors.ValidationException;
import ai.agent.media.FileInput;
import ai.agent.memory.ImageInputs;
import ai.agent.memory.MessageImage;
import ai.agent.services.ChatFiles;
import ai.agent.services.ChatService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;
    private final ChatFiles chatFiles;

    /** JSON reply; with {@code stream: true}, server-sent events written here (then null is returned). */
    @PostMapping
    public ChatReply chat(@RequestBody ChatPromptRequest request, HttpServletResponse response) {

        ApiCallScope.thread(request.conversationId());
        boolean hasImages = request.images() != null && !request.images().isEmpty();
        boolean hasFiles = request.files() != null && !request.files().isEmpty();
        if (request.conversationId() == null || (request.prompt() == null && !hasImages && !hasFiles)) {
            throw new ValidationException("conversation_id and prompt (or images or files) are required");
        }
        // Validated before anything is written: an invalid image or file leaves the history as it was
        List<MessageImage> images = ImageInputs.parse(request.images(), "images");
        long imageBytes = images.stream().mapToLong(i -> i.data().length() / 4 * 3).sum();
        ChatFiles.Request files = chatFiles.check(FileInput.parse(request.files(), imageBytes), request.transcriptionModel(), request.imageModel());
        String prompt = request.prompt() == null ? "" : request.prompt();

        if (!request.streaming()) {
            return chatService.chat(request.conversationId(), prompt, images, files, request.assistantId(), null);
        }
        new SseResponse(response).run(stream ->
                chatService.chat(request.conversationId(), prompt, images, files, request.assistantId(), stream));
        return null;
    }

}
