package ai.agent.flows;

import java.util.List;
import java.util.Optional;

/** Connections of the HTTP and Postgres nodes, with their secrets encrypted. */
public interface FlowConnectionStore {

    List<FlowConnection> list();

    Optional<FlowConnection> find(String id);

    void save(FlowConnection connection);

    boolean delete(String id);
}
