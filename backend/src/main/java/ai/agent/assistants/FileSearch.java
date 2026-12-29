package ai.agent.assistants;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The search in the knowledge bases, apart from the function tools: whether the {@code file_search} tool is on, its
 * options as sent (null: the defaults) and the linked bases, which stay linked while the tool is off.
 */
public record FileSearch(boolean enabled, Integer maxNumResults, Double scoreThreshold, String ranker, List<String> baseIds) {

    public static final String TYPE = "file_search";
    public static final int DEFAULT_RESULTS = 5;
    private static final FileSearch NONE = new FileSearch(false, null, null, null, List.of());

    public FileSearch {
        baseIds = baseIds == null ? List.of() : List.copyOf(baseIds);
    }

    public static FileSearch none() {
        return NONE;
    }

    /** The tool and options of this one, with the bases {@code ids}. */
    public FileSearch withBases(List<String> ids) {
        return new FileSearch(enabled, maxNumResults, scoreThreshold, ranker, ids);
    }

    /** The tool in the format of the OpenAI list of tools. */
    public Map<String, Object> tool() {
        Map<String, Object> options = new LinkedHashMap<>();
        if (maxNumResults != null) {
            options.put("max_num_results", maxNumResults);
        }
        if (scoreThreshold != null || ranker != null) {
            Map<String, Object> ranking = new LinkedHashMap<>();
            if (ranker != null) {
                ranking.put("ranker", ranker);
            }
            if (scoreThreshold != null) {
                ranking.put("score_threshold", scoreThreshold);
            }
            options.put("ranking_options", ranking);
        }
        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("type", TYPE);
        if (!options.isEmpty()) {
            tool.put(TYPE, options);
        }
        return tool;
    }

    /** {@code tool_resources} of the assistant: empty without bases. */
    public Map<String, Object> resources() {
        return baseIds.isEmpty() ? Map.of() : Map.of(TYPE, Map.of("vector_store_ids", baseIds));
    }
}
