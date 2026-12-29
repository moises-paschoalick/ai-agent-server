package ai.agent.llm.provider;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * OpenAI's models that refuse tools in Chat Completions while they reason, which is their default. Some take tools with
 * the reasoning turned off; the others only take them in the Responses API, which this server does not use. Checked
 * against the API on 2026-12-28. A model that is in neither list and refuses is recognised by OpenAI's message.
 */
final class OpenAiToolCalls {

    static final String NO_REASONING = "none";

    /** gpt-5.6-terra, gpt-6-luna, gpt-6-sol, gpt-6.1-terra, and their dated versions. */
    private static final Pattern WITHOUT_REASONING = Pattern.compile("gpt-5\\.6\\b|gpt-6-(?:luna|sol)\\b|gpt-6\\.1-terra\\b");
    /** gpt-6-astra, gpt-6.3-astra, gpt-6.1-sol, gpt-6.2-sol. */
    private static final Pattern RESPONSES_ONLY = Pattern.compile("gpt-6(?:\\.\\d+)?-astra\\b|gpt-6\\.\\d+-sol\\b");

    private OpenAiToolCalls() {}

    static boolean onlyWithoutReasoning(String modelName) {
        return matches(WITHOUT_REASONING, modelName);
    }

    static boolean onlyInResponses(String modelName) {
        return matches(RESPONSES_ONLY, modelName);
    }

    private static boolean matches(Pattern pattern, String modelName) {
        return modelName != null && pattern.matcher(modelName.strip().toLowerCase(Locale.ROOT)).lookingAt();
    }
}
