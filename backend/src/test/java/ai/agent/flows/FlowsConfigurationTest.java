package ai.agent.flows;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FlowsConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(FlowsConfiguration.class);

    @Test
    void defaults() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            FlowSettings s = context.getBean(FlowSettings.class);
            assertThat(s.enabled()).isTrue();
            assertThat(s.allowedHosts()).isEmpty();
            assertThat(s.timeout()).isEqualTo(Duration.ofSeconds(30));
            assertThat(s.maxSteps()).isEqualTo(200);
            assertThat(s.maxConcurrent()).isEqualTo(20);
            assertThat(s.maxMsgBytes()).isEqualTo(1024 * 1024);
            assertThat(s.httpTimeout()).isEqualTo(Duration.ofSeconds(10));
            assertThat(s.postgresMaxRows()).isEqualTo(1000);
            assertThat(s.executionRetention()).isEqualTo(Duration.ofDays(30));
        });
    }

    @Test
    void hostsAndVariablesAreReadAsLists() {
        runner.withPropertyValues("agent.flows.allowed-hosts= API-Loja , 10.0.0.5", "agent.flows.env=STORE_URL,API_REGION")
                .run(context -> {
                    FlowSettings s = context.getBean(FlowSettings.class);
                    assertThat(s.allowedHosts()).isEqualTo(Set.of("api-loja", "10.0.0.5"));
                    assertThat(s.allowsHost("api-loja")).isTrue();
                    assertThat(s.env()).isEqualTo(Set.of("STORE_URL", "API_REGION"));
                });
    }

    private void failsNaming(String variable, String... properties) {
        runner.withPropertyValues(properties).run(context -> assertThat(context).hasFailed()
                .getFailure().rootCause().hasMessageContaining(variable));
    }

    @Test
    void badConfigurationStopsTheStartup() {
        failsNaming("AGENT_FLOWS_ALLOWED_HOSTS", "agent.flows.allowed-hosts=*.internal");
        failsNaming("AGENT_FLOWS_ALLOWED_HOSTS", "agent.flows.allowed-hosts=10.0.0.0/8");
        failsNaming("AGENT_FLOWS_ENV", "agent.flows.env=lower-case");
        failsNaming("AGENT_FLOWS_MAX_STEPS", "agent.flows.max-steps=0");
        failsNaming("AGENT_FLOWS_MAX_CONCURRENT", "agent.flows.max-concurrent=-1");
        failsNaming("AGENT_FLOWS_TIMEOUT", "agent.flows.timeout=0s");
        failsNaming("AGENT_FLOWS_EXECUTION_RETENTION", "agent.flows.execution-retention=0d");
        failsNaming("AGENT_FLOWS_HTTP_MAX_BYTES", "agent.flows.http-max-bytes=0B");
    }
}
