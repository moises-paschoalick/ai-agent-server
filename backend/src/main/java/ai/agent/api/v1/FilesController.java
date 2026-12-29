package ai.agent.api.v1;

import ai.agent.api.v1.dto.DeletedResponse;
import ai.agent.api.v1.dto.ListResponse;
import ai.agent.api.v1.dto.VectorStoreViews.FileView;
import ai.agent.common.ListQuery;
import ai.agent.common.Page;
import ai.agent.errors.ValidationException;
import ai.agent.knowledge.KnowledgeFile;
import ai.agent.knowledge.KnowledgeService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** OpenAI files, only for the assistants; also the files sent to the knowledge bases by the panel. */
@RestController
@RequestMapping("/v1/files")
public class FilesController {

    private static final String PURPOSE = "assistants";
    /** Limit and default of the OpenAI list of files, larger than in the other lists. */
    private static final int MAX_LIST = 10_000;

    private final KnowledgeService service;

    public FilesController(KnowledgeService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public FileView create(@RequestPart("file") MultipartFile file, @RequestParam(required = false) String purpose) throws IOException {
        if (!PURPOSE.equals(purpose)) {
            throw new ValidationException("purpose must be 'assistants'", "purpose");
        }
        return FileView.of(service.createFile(file.getOriginalFilename(), file.getBytes()));
    }

    @GetMapping
    public ListResponse<FileView> list(@RequestParam(required = false) String purpose, @RequestParam(required = false) Integer limit,
                                       @RequestParam(required = false) String order, @RequestParam(required = false) String after) {
        if (limit != null && (limit < 1 || limit > MAX_LIST)) {
            throw new ValidationException("limit must be between 1 and " + MAX_LIST, "limit");
        }
        ListQuery rest = ListQuery.of(null, order, after, null);
        List<KnowledgeFile> files = purpose == null || PURPOSE.equals(purpose) ? service.files() : List.of();
        return ListResponse.of(Page.of(files, KnowledgeFile::id,
                new ListQuery(limit == null ? MAX_LIST : limit, rest.ascending(), rest.after(), null)).map(FileView::of));
    }

    @GetMapping("/{id}")
    public FileView get(@PathVariable String id) {
        return FileView.of(service.file(id));
    }

    /** As a download: a file of a user is never opened as a page of this address. */
    @GetMapping("/{id}/content")
    public ResponseEntity<byte[]> content(@PathVariable String id) {
        KnowledgeFile file = service.file(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.name(), StandardCharsets.UTF_8).build().toString())
                .body(service.fileContent(id));
    }

    @DeleteMapping("/{id}")
    public DeletedResponse delete(@PathVariable String id) {
        service.deleteFile(id);
        return new DeletedResponse(id, "file", true);
    }
}
