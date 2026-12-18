package ai.agent.flows;

import java.util.List;
import java.util.Optional;

/** Flows, with their draft and versions. */
public interface FlowStore {

    List<Flow> list();

    Optional<Flow> find(String id);

    void save(Flow flow);

    boolean delete(String id);
}
