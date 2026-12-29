package ai.agent.knowledge;

import ai.agent.api.v1.dto.DeletedResponse;
import ai.agent.api.v1.dto.ListResponse;
import ai.agent.common.Page;
import ai.agent.errors.ValidationException;
import ai.agent.knowledge.KnowledgeStore.Stats;
import ai.agent.llm.EmbeddingModels.EmbeddingModelInfo;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** The knowledge bases and their documents, for the panel and for programs. */
@RestController
@RequestMapping("/knowledge-bases")
public class KnowledgeController {

    /** {@code embeddingModels}: the suggested ones, of the providers that have a key. {@code youtubeAvailable}: APIFY_TOKEN is set. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Status(boolean available, String reason, String defaultEmbeddingModel, List<EmbeddingModelInfo> embeddingModels,
                         int maxChunksPerAssistant, boolean youtubeAvailable) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record BaseRequest(String name, String description, String embeddingModel) {}

    /** A text with its name, or a video. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record DocumentRequest(String name, String text, String youtubeUrl, String language) {}

    private final KnowledgeAvailability availability;
    private final Embeddings embeddings;
    private final KnowledgeService service;

    public KnowledgeController(KnowledgeAvailability availability, Embeddings embeddings, KnowledgeService service) {
        this.availability = availability;
        this.embeddings = embeddings;
        this.service = service;
    }

    @GetMapping("/status")
    public Status status() {
        return new Status(availability.available(), availability.reason(), embeddings.defaultModel(), embeddings.suggested(),
                service.maxChunksPerAssistant(), service.youtubeAvailable());
    }

    @GetMapping
    public ListResponse<KnowledgeViews.Base> list() {
        Map<String, Stats> stats = service.stats();
        return list(service.bases().stream().map(b -> view(b, stats)).toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public KnowledgeViews.Base create(@RequestBody BaseRequest body) {
        return view(service.create(body.name(), body.description(), body.embeddingModel()), service.stats());
    }

    @GetMapping("/{id}")
    public KnowledgeViews.Base get(@PathVariable String id) {
        return view(service.base(id), service.stats());
    }

    /** An empty description removes it. */
    @PatchMapping("/{id}")
    public KnowledgeViews.Base edit(@PathVariable String id, @RequestBody BaseRequest body) {
        String model = service.base(id).embeddingModel();
        if (body.embeddingModel() != null && !body.embeddingModel().equals(model)) {
            throw new ValidationException("The embedding model of a base does not change: create another base to use a different one.",
                    "embedding_model");
        }
        return view(service.edit(id, body.name(), body.description()), service.stats());
    }

    @DeleteMapping("/{id}")
    public DeletedResponse delete(@PathVariable String id) {
        service.delete(id);
        return new DeletedResponse(id, "knowledge_base", true);
    }

    @GetMapping("/{id}/documents")
    public ListResponse<KnowledgeViews.Document> documents(@PathVariable String id) {
        return list(service.documents(id).stream().map(KnowledgeViews.Document::of).toList());
    }

    @PostMapping(path = "/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public KnowledgeViews.Document upload(@PathVariable String id, @RequestPart("file") MultipartFile file) throws IOException {
        return KnowledgeViews.Document.of(service.upload(id, file.getOriginalFilename(), file.getBytes()));
    }

    @PostMapping(path = "/{id}/documents", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public KnowledgeViews.Document add(@PathVariable String id, @RequestBody DocumentRequest body) {
        if (body.youtubeUrl() != null) {
            if (body.text() != null || body.name() != null) {
                throw new ValidationException("Send youtube_url or name and text, not both.", YoutubeVideo.PARAM);
            }
            return KnowledgeViews.Document.of(service.addVideo(id, body.youtubeUrl(), body.language()));
        }
        return KnowledgeViews.Document.of(service.paste(id, body.name(), body.text()));
    }

    @PostMapping("/{id}/documents/{documentId}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public KnowledgeViews.Document retry(@PathVariable String id, @PathVariable String documentId) {
        return KnowledgeViews.Document.of(service.retry(id, documentId));
    }

    @DeleteMapping("/{id}/documents/{documentId}")
    public DeletedResponse remove(@PathVariable String id, @PathVariable String documentId) {
        service.removeDocument(id, documentId);
        return new DeletedResponse(documentId, "knowledge_document", true);
    }

    private KnowledgeViews.Base view(KnowledgeBase base, Map<String, Stats> stats) {
        return KnowledgeViews.Base.of(base, stats.get(base.id()), service.usedBy(base.id(), stats));
    }

    private static <T> ListResponse<T> list(List<T> data) {
        return ListResponse.of(new Page<>(data, null, null, false));
    }
}
