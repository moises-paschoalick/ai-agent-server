package ai.agent.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * The version of this backend and when it was built, from META-INF/build-info.properties (Gradle's bootBuildInfo).
 * Behind the API key, unlike /health: the version tells an attacker which known flaws to try. Without the file (an IDE
 * that skips the task), "dev" and no build time.
 */
@RestController
public class VersionController {

    public record Version(String version, @JsonProperty("built_at") Instant builtAt) {}

    private final Version version;

    public VersionController(ObjectProvider<BuildProperties> build) {
        BuildProperties properties = build.getIfAvailable();
        this.version = properties == null
                ? new Version("dev", null)
                : new Version(properties.getVersion(), properties.getTime());
    }

    @GetMapping("/version")
    public Version version() {
        return version;
    }
}
