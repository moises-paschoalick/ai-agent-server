package ai.agent.tools;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** A proposal of instructions and tools for a new assistant, for the editor; nothing is saved. */
@RestController
public class AssistantGeneratorController {

    private final AssistantGenerator generator;

    public AssistantGeneratorController(AssistantGenerator generator) {
        this.generator = generator;
    }

    @PostMapping("/assistants/generate")
    public AssistantGenerator.Proposal generate(@RequestBody AssistantGenerator.Request request) {
        return generator.generate(request);
    }
}
