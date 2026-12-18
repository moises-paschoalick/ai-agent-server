package ai.agent.flows;

import ai.agent.audit.AuditLog;
import ai.agent.security.SecretCipher;
import ai.agent.tools.FlowToolListener;
import ai.agent.tools.SystemToolExecutor;
import ai.agent.tools.ToolRepository;
import ai.agent.tools.internal.InternalToolExecutor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.List;

/** The flow engine: expressions, node types, validation, executor, connections, the HTTP client and the Postgres pools. */
@Configuration
public class FlowEngineConfiguration {

    @Bean
    Expressions flowExpressions(FlowSettings settings) {
        return Expressions.of(settings);
    }

    @Bean
    SetNode setNode() {
        return new SetNode();
    }

    @Bean
    SwitchNode switchNode() {
        return new SwitchNode();
    }

    @Bean
    ToolOutputNode toolOutputNode() {
        return new ToolOutputNode();
    }

    @Bean(destroyMethod = "close")
    FlowHttpClient flowHttpClient(FlowSettings settings) {
        return new FlowHttpClient(settings);
    }

    @Bean(destroyMethod = "close")
    PostgresPools postgresPools() {
        return new PostgresPools();
    }

    @Bean
    FlowConnectionService flowConnectionService(FlowConnectionStore store, FlowStore flows, SecretCipher cipher, FlowHttpClient http,
                                                FlowSettings settings, Clock clock, PostgresPools pools,
                                                @Value("${agent.store.type:memory}") String storeType,
                                                @Value("${agent.store.database-url:}") String databaseUrl) {
        return new FlowConnectionService(store, flows, cipher, http, settings, clock, ServerDatabase.of(storeType, databaseUrl), pools);
    }

    @Bean
    TableViewerService tableViewerService(FlowConnectionService connections, PostgresPools pools, FlowSettings settings, AuditLog audit) {
        return new TableViewerService(connections, pools, settings, audit);
    }

    @Bean
    PostgresNode postgresNode(FlowConnectionService connections, PostgresPools pools, FlowSettings settings) {
        return new PostgresNode(connections, pools, settings);
    }

    @Bean
    HttpRequestNode httpRequestNode(FlowHttpClient http, FlowConnectionService connections, FlowSettings settings) {
        return new HttpRequestNode(http, connections, settings);
    }

    @Bean
    FlowNodeRegistry flowNodeRegistry(List<FlowNodeType> types) {
        return new FlowNodeRegistry(types);
    }

    @Bean
    FlowGraphValidator flowGraphValidator(FlowNodeRegistry registry, Expressions expressions) {
        return new FlowGraphValidator(registry, expressions);
    }

    @Bean
    FlowService flowService(FlowStore store, FlowExecutionStore executions, FlowGraphValidator validator, FlowExecutor executor,
                            ToolRepository tools, SystemToolExecutor systemTools, InternalToolExecutor internalTools, AuditLog audit,
                            Clock clock, List<FlowToolListener> listeners) {
        FlowToolListener listener = listeners.isEmpty() ? FlowToolListener.none() : listeners.getFirst();
        return new FlowService(store, executions, validator, executor, tools, systemTools, internalTools, audit, clock, listener);
    }

    @Bean
    FlowToolExecutor flowToolExecutor(FlowSettings settings, FlowService flows, FlowExecutor executor, FlowExecutionStore executions) {
        return new FlowToolExecutor(settings, flows, executor, executions);
    }

    @Bean
    FlowRetentionJob flowRetentionJob(FlowExecutionStore executions, FlowSettings settings, Clock clock) {
        return new FlowRetentionJob(executions, settings, clock);
    }

    @Bean
    FlowExecutor flowExecutor(FlowNodeRegistry registry, FlowSettings settings, Expressions expressions, Clock clock) {
        return new FlowExecutor(registry, settings, expressions, clock);
    }
}
