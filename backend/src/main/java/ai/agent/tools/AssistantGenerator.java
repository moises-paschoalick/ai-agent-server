package ai.agent.tools;

import ai.agent.engine.LlmFailures;
import ai.agent.errors.ApiException;
import ai.agent.errors.LlmUpstreamException;
import ai.agent.errors.ValidationException;
import ai.agent.llm.CallOptions;
import ai.agent.llm.LlmGateway;
import ai.agent.llm.ModelRouter;
import ai.agent.llm.RecommendedModels;
import ai.agent.services.ChatSettings;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Asks the model for the instructions and tools of a new assistant, from its name and what it will do. Nothing is saved: the
 * result is a proposal the user reviews. A tool may reuse a published flow or a system tool by name; a new tool follows the
 * rules of {@link ToolGenerator}. A reply that fails the rules gets one more attempt, with the reason sent back to the model.
 */
@Component
public class AssistantGenerator {

    static final int MAX_NAME_LENGTH = 256;
    static final int MAX_DESCRIPTION_LENGTH = 2_000;

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    /**
     * Instructions in the language of who creates the assistant, who reviews and edits them; new tools in English. The existing
     * tools may be in another language (flows in Portuguese, a request in English): without saying it plainly, models follow
     * them. Repeated next to the request, which models weigh the most.
     */
    static final String LANGUAGE_RULE = "Write the instructions in the language of the \"What it will do\" text above, even "
            + "when the name or the existing tools are in another language. Write new tools (names, descriptions and parameters) in "
            + "English, whatever the language of the instructions.";

    /** A snake_case name: one word alone (calculate) could be plain text. */
    private static final String TOOL_NAME = "([a-z][a-z0-9]*(?:_[a-z0-9]+)+)";
    /** A list item or heading about the tool: "- `find_order`: ...", "## find_order". */
    private static final Pattern TOOL_LABEL =
            Pattern.compile("(?m)^\\s*(?:[-*]|#+|\\d+\\.)\\s*[`*]*" + TOOL_NAME + "[`*]*\\s*(?:[:(]|$)");
    private static final Pattern TOOL_CALL =
            Pattern.compile("\\b(?i:call|calling|use|using|chame|chamar|usar|utilize|utilizar|llame|llamar|utilice)\\s+"
                    + "(?:(?:the|a|la)\\s+)?(?:tool\\s+|ferramenta\\s+|herramienta\\s+)?[`*]*" + TOOL_NAME + "\\b");

    private final LlmGateway gateway;
    private final ChatSettings settings;
    private final RecommendedModels recommended;
    private final ModelRouter router;
    private final SystemToolExecutor systemTools;
    private final FlowCatalog flows;
    private final ToolGenerator tools;

    public AssistantGenerator(LlmGateway gateway, ChatSettings settings, RecommendedModels recommended, ModelRouter router,
                              SystemToolExecutor systemTools, FlowCatalog flows, ToolGenerator tools) {
        this.gateway = gateway;
        this.settings = settings;
        this.recommended = recommended;
        this.router = router;
        this.systemTools = systemTools;
        this.flows = flows;
        this.tools = tools;
    }

    public record Request(String name, String description, String model) {}

    /** The proposal: instructions and the tools in the OpenAI format ({type: function, function: {...}}). */
    public record Proposal(String instructions, List<Map<String, Object>> tools) {}

    public Proposal generate(Request request) {
        String name = text(request.name(), "name", MAX_NAME_LENGTH);
        String description = text(request.description(), "description", MAX_DESCRIPTION_LENGTH);
        String model = request.model() == null || request.model().isBlank() ? recommended.generation().orElseGet(settings::model)
                : request.model().strip();
        router.resolve(model);

        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from(systemPrompt()));
        messages.add(UserMessage.from("Name: " + name + "\nWhat it will do: " + description + "\n\n" + LANGUAGE_RULE));

        String reply = call(model, messages);
        try {
            return parse(reply);
        } catch (ToolGenerator.InvalidTool first) {
            messages.add(AiMessage.from(reply));
            messages.add(UserMessage.from("Invalid: " + first.getMessage() + ". Answer again with only the JSON object."));
            try {
                return parse(call(model, messages));
            } catch (ToolGenerator.InvalidTool second) {
                throw new LlmUpstreamException("The model did not return a valid assistant: " + second.getMessage());
            }
        }
    }

    private static String text(String value, String param, int max) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty()) {
            throw new ValidationException(param + " is required", param);
        }
        if (text.length() > max) {
            throw new ValidationException(param + " must have at most " + max + " characters", param);
        }
        return text;
    }

    private String call(String model, List<ChatMessage> messages) {
        try {
            String text = gateway.chat(model, messages, CallOptions.defaults()).response().aiMessage().text();
            return text == null ? "" : text;
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw LlmFailures.toApiException(LlmFailures.classify(e, null));
        }
    }

    /** The proposal in the reply; InvalidTool with the reason otherwise. */
    Proposal parse(String reply) {
        Map<String, Object> object;
        try {
            object = MAPPER.readValue(ToolGenerator.extractJson(reply), new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (RuntimeException e) {
            throw new ToolGenerator.InvalidTool("the reply is not a JSON object");
        }
        if (object == null) {
            throw new ToolGenerator.InvalidTool("the reply is not a JSON object");
        }
        if (!(object.get("instructions") instanceof String instructions) || instructions.isBlank()) {
            throw new ToolGenerator.InvalidTool("instructions must be a non-empty string");
        }
        Object rawTools = object.getOrDefault("tools", List.of());
        if (!(rawTools instanceof List<?> list)) {
            throw new ToolGenerator.InvalidTool("tools must be a list");
        }
        List<Map<String, Object>> result = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> raw)) {
                throw new ToolGenerator.InvalidTool("every tool must be an object");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> tool = (Map<String, Object>) raw;
            Map<String, Object> function = tool.containsKey("use") ? existing(tool.get("use")) : newTool(tool);
            if (!names.add((String) function.get("name"))) {
                throw new ToolGenerator.InvalidTool("the tool '" + function.get("name") + "' appears twice");
            }
            result.add(Map.of("type", "function", "function", function));
        }
        Set<String> missing = undeclared(instructions, names, result);
        if (!missing.isEmpty()) {
            throw new ToolGenerator.InvalidTool("the instructions tell the assistant to use " + String.join(", ", missing)
                    + ", missing from tools; declare every tool the instructions name, or do not name it");
        }
        return new Proposal(instructions.strip(), result);
    }

    /**
     * Names the instructions present as tools ("- `find_order`: call it when...", "call find_order", also in
     * Portuguese and Spanish) and that are not in the
     * proposal: the assistant would be told to use a tool it does not have. Arguments and their fixed values are not tools.
     */
    private Set<String> undeclared(String instructions, Set<String> declared, List<Map<String, Object>> proposed) {
        Set<String> found = new TreeSet<>();
        for (Pattern pattern : List.of(TOOL_LABEL, TOOL_CALL)) {
            pattern.matcher(instructions).results().forEach(m -> found.add(m.group(1)));
        }
        found.removeAll(declared);
        if (!found.isEmpty()) {
            Set<String> arguments = new HashSet<>();
            proposed.forEach(tool -> argumentNames(tool, arguments));
            systemTools.definitions().forEach(tool -> argumentNames(tool.parameters(), arguments));
            found.removeAll(arguments);
        }
        return found;
    }

    /** Property names and enum values anywhere in a JSON Schema. */
    private static void argumentNames(Object schema, Set<String> names) {
        if (schema instanceof Map<?, ?> map) {
            map.forEach((key, value) -> {
                if ("properties".equals(key) && value instanceof Map<?, ?> properties) {
                    properties.keySet().forEach(name -> names.add(String.valueOf(name)));
                } else if ("enum".equals(key) && value instanceof List<?> values) {
                    values.forEach(v -> names.add(String.valueOf(v)));
                }
                argumentNames(value, names);
            });
        } else if (schema instanceof List<?> list) {
            list.forEach(item -> argumentNames(item, names));
        }
    }

    /** A published flow (with its definition) or a system tool (by name only), as an assistant declares them. */
    private Map<String, Object> existing(Object use) {
        String name = use instanceof String s ? s : "";
        Optional<FlowCatalog.PublishedFlow> flow = flows.find(name);
        if (flow.isPresent()) {
            ToolDefinition tool = flow.get().tool();
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", tool.name());
            function.put("description", tool.description());
            function.put("parameters", tool.parameters());
            return function;
        }
        if (systemTools.isSystem(name)) {
            return Map.of("name", name);
        }
        throw new ToolGenerator.InvalidTool("'" + name + "' in use is not a published flow nor a system tool");
    }

    private Map<String, Object> newTool(Map<String, Object> tool) {
        ToolDefinition checked = tools.checkNewTool(tool);
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", checked.name());
        function.put("description", checked.description());
        function.put("parameters", checked.parameters());
        return function;
    }

    private String systemPrompt() {
        String existing = flows.published().stream().map(f -> "- " + f.tool().name() + " (flow): " + f.tool().description())
                .collect(Collectors.joining("\n"));
        String system = systemTools.definitions().stream().map(t -> "- " + t.name() + " (system): " + t.description())
                .collect(Collectors.joining("\n"));
        String available = (existing + "\n" + system).strip();
        return """
                You design AI assistants. The user gives the name of an assistant and what it will do; answer with only one JSON \
                object, no text around it:
                {"instructions": "...", "tools": [{"use": "existing_tool"}, {"name": "...", "description": "...", "parameters": {...}}]}
                Instructions (the system prompt of the assistant), in the language of the "What it will do" text (not of the \
                name nor of the existing tools, which may be in another language), section titles included, in Markdown \
                sections: who the assistant is and its tone; what it does and what it does not do; when to call each tool, by its \
                name, and what to ask first when an argument is missing; how to answer with the result; what to say when a tool \
                fails, without showing technical errors; when the user asks several things in one message, call every tool \
                needed before answering and answer each part.
                Tools: only the ones the assistant needs, possibly none. Prefer an existing tool when one fits, with \
                {"use": "<its name>"}. Existing tools:
                %s
                A new tool:
                - name: in English, snake_case, verb + object (for example get_order_status), 1 to 64 letters, digits, '_' or '-'; never \
                the name of an existing tool nor one of these reserved names: %s.
                - description: when the assistant should call it and what it returns, in English.
                - parameters: a JSON Schema with "type": "object" and "properties"; every property has a name in English, "type" and \
                "description" in English; "required" lists only what the tool cannot guess.
                Do not repeat a tool. Every tool the instructions name must be in "tools", and the other way around.
                """.formatted(available.isEmpty() ? "(none)" : available, tools.reservedNames());
    }
}
