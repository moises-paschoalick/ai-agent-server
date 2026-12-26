package ai.agent.channels;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** With the server ready (interrupted runs already closed), continues pending messages and connects the active channels. */
@Component
public class ChannelStartup {

    private final ChannelStore store;
    private final ChannelProcessor processor;
    private final ChannelConnections connections;

    public ChannelStartup(ChannelStore store, ChannelProcessor processor, ChannelConnections connections) {
        this.store = store;
        this.processor = processor;
        this.connections = connections;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        processor.recover();
        // Web channels have nothing to connect: their visitors call /public/channels
        store.channels().stream().filter(c -> c.active() && !c.isWebChannel()).forEach(connections::start);
    }
}
