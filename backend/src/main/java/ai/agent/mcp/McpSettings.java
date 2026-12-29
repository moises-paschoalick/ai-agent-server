package ai.agent.mcp;

import ai.agent.flows.FlowSettings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** {@code agent.mcp.*}: whether the server uses MCP servers, and the hosts allowed to be internal or to use http. */
@Component
public class McpSettings {

    public static final String ALLOWED_HOSTS = "AGENT_MCP_ALLOWED_HOSTS";

    private final boolean enabled;
    private final Set<String> allowedHosts;

    @Autowired
    public McpSettings(@Value("${agent.mcp.enabled:true}") boolean enabled,
                       @Value("${agent.mcp.allowed-hosts:}") List<String> allowedHosts) {
        this.enabled = enabled;
        this.allowedHosts = FlowSettings.hosts(allowedHosts, ALLOWED_HOSTS);
    }

    public boolean enabled() {
        return enabled;
    }

    public boolean allowsHost(String host) {
        return host != null && allowedHosts.contains(host.toLowerCase(Locale.ROOT));
    }
}
