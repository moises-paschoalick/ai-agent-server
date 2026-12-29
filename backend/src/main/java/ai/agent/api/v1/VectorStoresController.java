package ai.agent.api.v1;

import ai.agent.api.v1.dto.DeletedResponse;
import ai.agent.api.v1.dto.ListResponse;
import ai.agent.api.v1.dto.VectorStoreViews.FileBatchView;
import ai.agent.api.v1.dto.VectorStoreViews.SearchPage;
import ai.agent.api.v1.dto.VectorStoreViews.VectorStoreFileView;
import ai.agent.api.v1.dto.VectorStoreViews.VectorStoreView;
import ai.agent.common.Ids;
import ai.agent.common.ListQuery;
import ai.agent.common.Page;
import ai.agent.errors.LlmUpstreamException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.knowledge.EmbeddingException;
import ai.agent.knowledge.Embeddings;
import ai.agent.knowledge.KnowledgeBase;
import ai.agent.knowledge.KnowledgeDocument;
import ai.agent.knowledge.KnowledgeService;
import ai.agent.knowledge.KnowledgeService.Split;
import ai.agent.knowledge.KnowledgeStore.Match;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** OpenAI vector stores: the knowledge bases of the panel, with the same ids. */
@RestController
@RequestMapping("/v1/vector_stores")
public class VectorStoresController {

    static final int MAX_BATCH = 100;
    private static final int DEFAULT_RESULTS = 10;
    private static final int MAX_RESULTS = 50;
    private static final int MIN_CHUNK = 100;
    private static final int MAX_CHUNK = 4096;
    private static final String CHUNKING = "chunking_strategy";
    private static final Set<String> STATUSES = Set.of("in_progress", "completed", "failed", "cancelled");

    private record Attachment(String fileId, Split split) {}

    private final KnowledgeService service;

    public VectorStoresController(KnowledgeService service) {
        this.service = service;
    }

    @PostMapping
    public VectorStoreView create(@RequestBody(required = false) JsonNode body) {
        JsonNode json = json(body);
        String name = text(json, "name");
        Map<String, String> metadata = RunRequests.metadata(json.get("metadata"));
        List<Attachment> files = attachments(json, false);
        files.forEach(f -> requireFile(f.fileId()));
        KnowledgeBase base = service.createVectorStore(name, metadata);
        files.forEach(f -> service.attach(base.id(), f.fileId(), f.split(), null));
        return view(base.id());
    }

    @GetMapping
    public ListResponse<VectorStoreView> list(@RequestParam(required = false) Integer limit, @RequestParam(required = false) String order,
                                              @RequestParam(required = false) String after, @RequestParam(required = false) String before) {
        var stats = service.stats();
        return ListResponse.of(Page.of(service.bases(), KnowledgeBase::id, ListQuery.of(limit, order, after, before))
                .map(b -> VectorStoreView.of(b, stats.get(b.id()))));
    }

    @GetMapping("/{id}")
    public VectorStoreView get(@PathVariable String id) {
        return view(id);
    }

    @PostMapping("/{id}")
    public VectorStoreView update(@PathVariable String id, @RequestBody(required = false) JsonNode body) {
        JsonNode json = json(body);
        service.editVectorStore(id, text(json, "name"), json.has("metadata") ? RunRequests.metadata(json.get("metadata")) : null);
        return view(id);
    }

    @DeleteMapping("/{id}")
    public DeletedResponse delete(@PathVariable String id) {
        service.delete(id);
        return DeletedResponse.of(id, "vector_store");
    }

    @PostMapping("/{id}/files")
    public VectorStoreFileView attach(@PathVariable String id, @RequestBody(required = false) JsonNode body) {
        service.base(id);
        Attachment file = attachment(json(body), Split.AUTO);
        requireFile(file.fileId());
        return VectorStoreFileView.of(service.attach(id, file.fileId(), file.split(), null));
    }

    @GetMapping("/{id}/files")
    public ListResponse<VectorStoreFileView> files(@PathVariable String id, @RequestParam(required = false) String filter,
                                                   @RequestParam(required = false) Integer limit, @RequestParam(required = false) String order,
                                                   @RequestParam(required = false) String after, @RequestParam(required = false) String before) {
        return page(service.documents(id), filter, ListQuery.of(limit, order, after, before));
    }

    @GetMapping("/{id}/files/{fileId}")
    public VectorStoreFileView file(@PathVariable String id, @PathVariable String fileId) {
        return VectorStoreFileView.of(service.document(id, fileId));
    }

    /** The file itself stays. */
    @DeleteMapping("/{id}/files/{fileId}")
    public DeletedResponse detach(@PathVariable String id, @PathVariable String fileId) {
        service.detach(id, fileId);
        return DeletedResponse.of(fileId, "vector_store.file");
    }

    @PostMapping("/{id}/file_batches")
    public FileBatchView createBatch(@PathVariable String id, @RequestBody(required = false) JsonNode body) {
        service.base(id);
        List<Attachment> files = attachments(json(body), true);
        files.forEach(f -> requireFile(f.fileId()));
        String batchId = Ids.newId("vsfb_");
        files.forEach(f -> service.attach(id, f.fileId(), f.split(), batchId));
        return FileBatchView.of(batchId, batch(id, batchId));
    }

    @GetMapping("/{id}/file_batches/{batchId}")
    public FileBatchView batchStatus(@PathVariable String id, @PathVariable String batchId) {
        return FileBatchView.of(batchId, batch(id, batchId));
    }

    @GetMapping("/{id}/file_batches/{batchId}/files")
    public ListResponse<VectorStoreFileView> batchFiles(@PathVariable String id, @PathVariable String batchId,
                                                        @RequestParam(required = false) String filter,
                                                        @RequestParam(required = false) Integer limit, @RequestParam(required = false) String order,
                                                        @RequestParam(required = false) String after, @RequestParam(required = false) String before) {
        return page(batch(id, batchId), filter, ListQuery.of(limit, order, after, before));
    }

    @PostMapping("/{id}/search")
    public SearchPage search(@PathVariable String id, @RequestBody(required = false) JsonNode body) {
        KnowledgeBase base = service.base(id);
        JsonNode json = json(body);
        JsonNode filters = json.get("filters");
        if (filters != null && !filters.isNull()) {
            throw new ValidationException("filters are not supported", "filters");
        }
        List<String> queries = queries(json.get("query"));
        int limit = integer(json, "max_num_results", "max_num_results", DEFAULT_RESULTS, 1, MAX_RESULTS);
        JsonNode threshold = json.path("ranking_options").get("score_threshold");
        double minScore = threshold == null || threshold.isNull() ? 0 : threshold.isNumber() ? threshold.doubleValue() : -1;
        if (minScore < 0 || minScore > 1) {
            throw new ValidationException("score_threshold must be between 0 and 1", "ranking_options.score_threshold");
        }
        // A chunk found by two questions comes once, with its best score
        Map<String, Match> found = new LinkedHashMap<>();
        try {
            for (String query : queries) {
                service.search(List.of(base), query, limit, minScore, Embeddings.Scope.NONE).forEach(m ->
                        found.merge(m.fileId() + "/" + m.position(), m, (a, b) -> a.score() >= b.score() ? a : b));
            }
        } catch (EmbeddingException e) {
            throw new LlmUpstreamException(e.getMessage());
        }
        return SearchPage.of(queries, found.values().stream()
                .sorted(Comparator.comparingDouble(Match::score).reversed()).limit(limit).toList());
    }

    private VectorStoreView view(String id) {
        return VectorStoreView.of(service.base(id), service.stats().get(id));
    }

    private List<KnowledgeDocument> batch(String id, String batchId) {
        List<KnowledgeDocument> documents = service.documents(id).stream().filter(d -> batchId.equals(d.batchId())).toList();
        if (documents.isEmpty()) {
            throw new NotFoundException("No file batch found with id '" + batchId + "'.");
        }
        return documents;
    }

    private static ListResponse<VectorStoreFileView> page(List<KnowledgeDocument> documents, String filter, ListQuery query) {
        if (filter != null && !STATUSES.contains(filter)) {
            throw new ValidationException("filter must be one of in_progress, completed, failed or cancelled", "filter");
        }
        return ListResponse.of(Page.of(documents.stream().filter(d -> filter == null || filter.equals(d.status())).toList(),
                KnowledgeDocument::fileId, query).map(VectorStoreFileView::of));
    }

    private void requireFile(String fileId) {
        try {
            service.file(fileId);
        } catch (NotFoundException e) {
            throw new ValidationException(e.getMessage(), "file_id");
        }
    }

    /** {@code file_ids}, or {@code files} with a split for each one. */
    private static List<Attachment> attachments(JsonNode json, boolean required) {
        Split split = split(json, Split.AUTO);
        JsonNode ids = json.get("file_ids");
        JsonNode files = json.get("files");
        JsonNode list = ids != null && !ids.isNull() ? ids : files;
        String param = list == files && files != null ? "files" : "file_ids";
        if (list == null || list.isNull()) {
            list = JsonNodeFactory.instance.arrayNode();
        }
        if (!list.isArray() || required && list.isEmpty()) {
            throw new ValidationException(param + " must be a list of files", param);
        }
        if (list.size() > MAX_BATCH) {
            throw new ValidationException(param + " can have at most " + MAX_BATCH + " files", param);
        }
        Map<String, Attachment> result = new LinkedHashMap<>();
        for (JsonNode item : list) {
            Attachment file = item.isString() ? new Attachment(item.stringValue(), split) : attachment(item, split);
            result.putIfAbsent(file.fileId(), file);
        }
        return List.copyOf(result.values());
    }

    private static Attachment attachment(JsonNode json, Split defaults) {
        String fileId = text(json, "file_id");
        if (fileId == null || fileId.isBlank()) {
            throw new ValidationException("file_id is required", "file_id");
        }
        return new Attachment(fileId, split(json, defaults));
    }

    private static Split split(JsonNode json, Split defaults) {
        JsonNode strategy = json.get(CHUNKING);
        if (strategy == null || strategy.isNull()) {
            return defaults;
        }
        String type = strategy.isObject() ? text(strategy, "type") : null;
        if ("auto".equals(type)) {
            return Split.AUTO;
        }
        JsonNode values = strategy.path("static");
        if (!"static".equals(type) || !values.isObject()) {
            throw new ValidationException("chunking_strategy must be of type 'auto' or 'static'", CHUNKING);
        }
        int size = integer(values, "max_chunk_size_tokens", CHUNKING, null, MIN_CHUNK, MAX_CHUNK);
        int overlap = integer(values, "chunk_overlap_tokens", CHUNKING, null, 0, MAX_CHUNK);
        if (overlap > size / 2) {
            throw new ValidationException("chunk_overlap_tokens must be at most half of max_chunk_size_tokens", CHUNKING);
        }
        return new Split(size, overlap);
    }

    private static List<String> queries(JsonNode query) {
        List<String> queries = new ArrayList<>();
        if (query != null && query.isString()) {
            queries.add(query.stringValue());
        } else if (query != null && query.isArray()) {
            query.forEach(q -> queries.add(q.isString() ? q.stringValue() : ""));
        }
        if (queries.isEmpty() || queries.stream().anyMatch(String::isBlank)) {
            throw new ValidationException("query must be a text or a list of texts", "query");
        }
        return queries;
    }

    /** Without a default the field is required. */
    private static int integer(JsonNode json, String field, String param, Integer defaultValue, int min, int max) {
        JsonNode value = json.get(field);
        if ((value == null || value.isNull()) && defaultValue != null) {
            return defaultValue;
        }
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < min || value.intValue() > max) {
            throw new ValidationException(field + " must be between " + min + " and " + max, param);
        }
        return value.intValue();
    }

    private static String text(JsonNode json, String field) {
        JsonNode value = json.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw new ValidationException(field + " must be a string", field);
        }
        return value.stringValue();
    }

    private static JsonNode json(JsonNode body) {
        return body == null || body.isNull() ? JsonNodeFactory.instance.objectNode() : body;
    }
}
