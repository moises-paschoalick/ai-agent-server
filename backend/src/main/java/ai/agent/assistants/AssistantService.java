package ai.agent.assistants;

import ai.agent.common.Ids;
import ai.agent.common.ListQuery;
import ai.agent.common.MetadataRules;
import ai.agent.common.Page;
import ai.agent.engine.McpTools;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.llm.ModelRouter;
import ai.agent.mcp.McpTool;
import ai.agent.tools.FlowCatalog;
import ai.agent.tools.SchemaValidator;
import ai.agent.tools.SystemToolExecutor;
import ai.agent.tools.ToolDefinition;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Assistant rules: accepts an OpenAI export as is (id, object, created_at and unknown fields are
 * ignored), validates model, tools (same rules as /tools), ranges and metadata. Field errors carry
 * the field in {@code param}.
 */
@Service
public class AssistantService {

    /** Of file_search, as in the OpenAI API. */
    private static final int MAX_RESULTS = 50;
    private static final Pattern MCP_LABEL = Pattern.compile("[a-z0-9-]{1,24}");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {};
    private static final TypeReference<Map<String, String>> STRINGS = new TypeReference<>() {};

    private final AssistantRepository repository;
    private final ModelRouter router;
    private final SystemToolExecutor systemTools;
    private final FlowCatalog flows;
    private final KnowledgeLinks knowledge;
    private final McpLinks mcpServers;

    @Autowired
    public AssistantService(AssistantRepository repository, ModelRouter router, SystemToolExecutor systemTools, FlowCatalog flows,
                            KnowledgeLinks knowledge, McpLinks mcpServers) {
        this.repository = repository;
        this.router = router;
        this.systemTools = systemTools;
        this.flows = flows;
        this.knowledge = knowledge;
        this.mcpServers = mcpServers;
    }

    /** Without flows, knowledge bases nor MCP servers (tests). */
    public AssistantService(AssistantRepository repository, ModelRouter router, SystemToolExecutor systemTools) {
        this(repository, router, systemTools, FlowCatalog.none(), KnowledgeLinks.unchecked(), McpLinks.none());
    }

    public Assistant create(JsonNode body) {
        JsonNode json = body == null ? MAPPER.createObjectNode() : body;
        Assistant assistant = validated(new Assistant(
                Ids.newId("asst_"),
                Instant.now().getEpochSecond(),
                text(json, "name"),
                text(json, "description"),
                text(json, "model"),
                text(json, "instructions"),
                withFlowDefinitions(parseTools(json)),
                metadata(json),
                number(json, "temperature"),
                number(json, "top_p"),
                nullIfMissing(json.get("response_format")),
                bool(json, "parallel_tool_calls"),
                parseFileSearch(json).withBases(baseIds(json, List.of())),
                checkedMcp(json, List.of())));
        repository.save(assistant);
        return assistant;
    }

    /** Changes only the fields present in the body. */
    public Assistant update(String id, JsonNode body) {
        Assistant current = get(id);
        JsonNode json = body == null ? MAPPER.createObjectNode() : body;
        Assistant updated = validated(new Assistant(
                current.id(),
                current.createdAt(),
                json.has("name") ? text(json, "name") : current.name(),
                json.has("description") ? text(json, "description") : current.description(),
                json.has("model") ? text(json, "model") : current.model(),
                json.has("instructions") ? text(json, "instructions") : current.instructions(),
                json.has("tools") ? withFlowDefinitions(parseTools(json)) : current.tools(),
                json.has("metadata") ? metadata(json) : current.metadata(),
                json.has("temperature") ? number(json, "temperature") : current.temperature(),
                json.has("top_p") ? number(json, "top_p") : current.topP(),
                json.has("response_format") ? nullIfMissing(json.get("response_format")) : current.responseFormat(),
                json.has("parallel_tool_calls") ? bool(json, "parallel_tool_calls") : current.parallelToolCalls(),
                (json.has("tools") ? parseFileSearch(json) : current.fileSearch())
                        .withBases(baseIds(json, current.fileSearch().baseIds())),
                json.has("tools") ? checkedMcp(json, current.mcp()) : current.mcp()));
        repository.save(updated);
        return updated;
    }

    public Assistant get(String id) {
        return repository.find(id)
                .orElseThrow(() -> new NotFoundException("No assistant found with id '" + id + "'."));
    }

    public Page<Assistant> list(ListQuery query) {
        return Page.of(repository.findAll(), Assistant::id, query);
    }

    public void delete(String id) {
        if (!repository.delete(id)) {
            throw new NotFoundException("No assistant found with id '" + id + "'.");
        }
    }

    /**
     * The flow decides its tool: a function that names a flow keeps the flow's description and parameters, not the
     * ones sent, so {"name": "x"} is enough to declare it. Nothing changes with flows off.
     */
    public List<AssistantTool> withFlowDefinitions(List<AssistantTool> tools) {
        return tools.stream().map(t -> flows.definitionOf(t.function().name())
                        .map(d -> AssistantTool.function(d.name(), d.description(), d.parameters(), t.function().strict()))
                        .orElse(t))
                .toList();
    }

    private Assistant validated(Assistant assistant) {
        if (assistant.model() == null || assistant.model().isBlank()) {
            throw new ValidationException("model is required", "model");
        }
        try {
            router.resolve(assistant.model());
        } catch (ValidationException e) {
            throw new ValidationException(e.getMessage(), "model");
        }
        range("temperature", assistant.temperature(), 2);
        range("top_p", assistant.topP(), 1);
        return assistant;
    }

    /**
     * Parses and validates the "tools" field of an assistant or run (same rules as /tools). A
     * function named like a system tool declares it: description and parameters are kept as sent
     * but not validated, since the server's definition is the one the model gets.
     */
    public List<AssistantTool> parseTools(JsonNode json) {
        JsonNode tools = json.get("tools");
        if (tools == null || tools.isNull()) {
            return List.of();
        }
        if (!tools.isArray()) {
            throw new ValidationException("tools must be a list", "tools");
        }
        List<AssistantTool> result = new ArrayList<>();
        for (int i = 0; i < tools.size(); i++) {
            JsonNode tool = tools.get(i);
            String type = tool.has("type") ? tool.get("type").asString() : null;
            if ("retrieval".equals(type) || FileSearch.TYPE.equals(type) || McpItem.TYPE.equals(type)) {
                continue;
            }
            if (!"function".equals(type)) {
                throw new ValidationException("Tool type '" + type + "' is not supported.", "tools[" + i + "].type");
            }
            result.add(function(tool.get("function"), "tools[" + i + "].function", systemTools::isSystem));
        }
        return result;
    }

    /** The {@code file_search} item of the "tools" field, without the bases, which are not part of it. */
    public FileSearch parseFileSearch(JsonNode json) {
        JsonNode tools = json.get("tools");
        FileSearch found = null;
        if (tools == null || !tools.isArray()) {
            return FileSearch.none();
        }
        for (int i = 0; i < tools.size(); i++) {
            JsonNode tool = tools.get(i);
            if (!tool.has("type") || !FileSearch.TYPE.equals(tool.get("type").asString())) {
                continue;
            }
            if (found != null) {
                throw new ValidationException("tools can have only one file_search", "tools");
            }
            String param = "tools[" + i + "].file_search";
            JsonNode options = object(tool, FileSearch.TYPE, param);
            JsonNode ranking = object(options, "ranking_options", param + ".ranking_options");
            JsonNode max = nullIfMissing(options.get("max_num_results"));
            JsonNode score = nullIfMissing(ranking.get("score_threshold"));
            if (max != null && (!max.isIntegralNumber() || !max.canConvertToInt() || max.intValue() < 1 || max.intValue() > MAX_RESULTS)) {
                throw new ValidationException("max_num_results must be between 1 and " + MAX_RESULTS, param + ".max_num_results");
            }
            if (score != null && (!score.isNumber() || score.doubleValue() < 0 || score.doubleValue() > 1)) {
                throw new ValidationException("score_threshold must be between 0 and 1", param + ".ranking_options.score_threshold");
            }
            found = new FileSearch(true, max == null ? null : max.intValue(), score == null ? null : score.doubleValue(),
                    text(ranking, "ranker"), null);
        }
        return found == null ? FileSearch.none() : found;
    }

    /** The {@code mcp} items of the "tools" field, only their format checked. */
    public List<McpItem> parseMcp(JsonNode json) {
        return parseMcp(json, (item, param) -> { });
    }

    private static List<McpItem> parseMcp(JsonNode json, BiConsumer<McpItem, String> check) {
        JsonNode tools = json.get("tools");
        List<McpItem> items = new ArrayList<>();
        for (int i = 0; tools != null && tools.isArray() && i < tools.size(); i++) {
            JsonNode tool = tools.get(i);
            if (!tool.has("type") || !McpItem.TYPE.equals(tool.get("type").asString())) {
                continue;
            }
            String param = "tools[" + i + "]";
            for (String field : List.of("server_url", "headers", "authorization")) {
                if (nullIfMissing(tool.get(field)) != null) {
                    throw new ValidationException(field + " is not accepted here: connect the server in /mcp-servers and send its id in server_id.",
                            param + "." + field);
                }
            }
            String label = text(tool, "server_label");
            if (label == null || !MCP_LABEL.matcher(label).matches()) {
                throw new ValidationException("server_label is required: lower case letters, digits and '-', up to 24 characters.", param + ".server_label");
            }
            if (items.stream().anyMatch(m -> m.serverLabel().equals(label))) {
                throw new ValidationException("server_label '" + label + "' is repeated.", param + ".server_label");
            }
            String serverId = text(tool, "server_id");
            if (serverId == null) {
                throw new ValidationException("server_id is required: the id of a server of /mcp-servers.", param + ".server_id");
            }
            McpItem item = new McpItem(label, serverId, names(nullIfMissing(tool.get("allowed_tools")), param + ".allowed_tools"));
            check.accept(item, param);
            items.add(item);
        }
        return items;
    }

    private static List<String> names(JsonNode list, String param) {
        if (list == null) {
            return null;
        }
        List<String> names = new ArrayList<>();
        if (list.isArray()) {
            list.forEach(n -> names.add(n.isString() ? n.stringValue() : null));
        }
        if (!list.isArray() || names.contains(null)) {
            throw new ValidationException("allowed_tools must be a list of tool names.", param);
        }
        return names;
    }

    /** The items, with servers that exist and tools that can be offered. A tool the service removed stays while it was already there. */
    private List<McpItem> checkedMcp(JsonNode json, List<McpItem> current) {
        List<String> functions = parseTools(json).stream().map(t -> t.function().name()).toList();
        return parseMcp(json, (item, param) -> {
            List<McpTool> tools = mcpServers.tools(item.serverId()).orElseThrow(() -> new ValidationException(
                    "No MCP server found with id '" + item.serverId() + "'.", param + ".server_id"));
            for (String name : item.allowed()) {
                String problem = problem(item, name, tools, current, functions);
                if (problem != null) {
                    throw new ValidationException("The tool '" + name + "' of '" + item.serverLabel() + "' cannot be used: " + problem,
                            param + ".allowed_tools");
                }
            }
        });
    }

    private static String problem(McpItem item, String name, List<McpTool> tools, List<McpItem> current, List<String> functions) {
        McpTool tool = tools.stream().filter(t -> t.name().equals(name)).findFirst().orElse(null);
        if (tool == null) {
            boolean kept = current.stream().anyMatch(m -> m.serverId().equals(item.serverId()) && m.allowed().contains(name));
            return kept ? null : "the server does not have it.";
        }
        if (!tool.available()) {
            return tool.problem();
        }
        String full = McpTools.name(item.serverLabel(), name);
        if (full.length() > McpTools.MAX_NAME) {
            return "with the label, the name has more than " + McpTools.MAX_NAME + " characters.";
        }
        return functions.contains(full) ? "a function has the same name, " + full + "." : null;
    }

    /** The bases of {@code tool_resources.file_search}, checked; {@code current} when the body does not say. */
    private List<String> baseIds(JsonNode json, List<String> current) {
        JsonNode resources = object(json, "tool_resources", "tool_resources");
        JsonNode search = object(resources, FileSearch.TYPE, "tool_resources.file_search");
        JsonNode inline = nullIfMissing(search.get("vector_stores"));
        if (inline != null && !inline.isEmpty()) {
            throw new ValidationException("vector_stores is not supported here: create the vector store first and send its id in "
                    + "vector_store_ids.", "tool_resources.file_search.vector_stores");
        }
        JsonNode ids = nullIfMissing(search.get("vector_store_ids"));
        if (ids == null) {
            return current;
        }
        List<String> result = new ArrayList<>();
        if (!ids.isArray()) {
            throw new ValidationException("vector_store_ids must be a list", KnowledgeLinks.PARAM);
        }
        for (JsonNode id : ids) {
            if (!id.isString()) {
                throw new ValidationException("vector_store_ids must have only ids", KnowledgeLinks.PARAM);
            }
            if (!result.contains(id.stringValue())) {
                result.add(id.stringValue());
            }
        }
        if (!result.isEmpty()) {
            knowledge.check(result, current);
        }
        return result;
    }

    /** An optional object field; an empty one when it is missing or null. */
    private static JsonNode object(JsonNode json, String field, String param) {
        JsonNode value = nullIfMissing(json.get(field));
        if (value == null) {
            return MAPPER.createObjectNode();
        }
        if (!value.isObject()) {
            throw new ValidationException(field + " must be an object", param);
        }
        return value;
    }

    private static AssistantTool function(JsonNode function, String param, Predicate<String> isSystem) {
        if (function == null || !function.isObject()) {
            throw new ValidationException("function is required for tools of type 'function'", param);
        }
        String name = text(function, "name");
        boolean declaration = isSystem.test(name);
        boolean hasParameters = function.has("parameters") && !function.get("parameters").isNull();
        Map<String, Object> parameters = hasParameters
                ? MAPPER.convertValue(function.get("parameters"), OBJECT)
                : declaration ? null : ToolDefinition.emptyParameters();
        try {
            SchemaValidator.validateName(name);
            if (!declaration) {
                SchemaValidator.validateParameters(parameters);
            }
        } catch (ValidationException e) {
            throw new ValidationException(e.getMessage(), param);
        }
        JsonNode strict = function.get("strict");
        return AssistantTool.function(name, text(function, "description"), parameters,
                strict == null || strict.isNull() ? null : strict.asBoolean());
    }

    private static Map<String, String> metadata(JsonNode json) {
        JsonNode metadata = json.get("metadata");
        if (metadata == null || metadata.isNull()) {
            return Map.of();
        }
        if (!metadata.isObject()) {
            throw new ValidationException("metadata must be an object", "metadata");
        }
        return MetadataRules.validated(MAPPER.convertValue(metadata, STRINGS));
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

    private static Double number(JsonNode json, String field) {
        JsonNode value = json.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isNumber()) {
            throw new ValidationException(field + " must be a number", field);
        }
        return value.doubleValue();
    }

    private static Boolean bool(JsonNode json, String field) {
        JsonNode value = json.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isBoolean()) {
            throw new ValidationException(field + " must be a boolean", field);
        }
        return value.booleanValue();
    }

    private static void range(String field, Double value, double max) {
        if (value != null && (value < 0 || value > max)) {
            throw new ValidationException(field + " must be between 0 and " + (int) max, field);
        }
    }

    private static JsonNode nullIfMissing(JsonNode value) {
        return value == null || value.isNull() ? null : value;
    }
}
