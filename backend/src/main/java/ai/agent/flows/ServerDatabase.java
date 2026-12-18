package ai.agent.flows;

import ai.agent.persistence.DatabaseUrl;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The server's own database (AGENT_STORE=postgres): a flow connection may not point to it. Hosts are compared by name
 * and by the addresses they resolve to, with the port and the database name.
 */
public final class ServerDatabase {

    private record Target(String host, int port, String database) {}

    private final List<Target> targets;

    private ServerDatabase(List<Target> targets) {
        this.targets = List.copyOf(targets);
    }

    public static ServerDatabase none() {
        return new ServerDatabase(List.of());
    }

    public static ServerDatabase of(String storeType, String databaseUrl) {
        if (!"postgres".equalsIgnoreCase(storeType) || databaseUrl == null || databaseUrl.isBlank()) {
            return none();
        }
        // jdbc:postgresql://host1:port1,host2/db?params
        String jdbc = DatabaseUrl.parse(databaseUrl).jdbcUrl().substring("jdbc:postgresql://".length());
        int slash = jdbc.indexOf('/');
        String hosts = slash < 0 ? jdbc : jdbc.substring(0, slash);
        String database = slash < 0 ? "" : jdbc.substring(slash + 1).split("\\?", 2)[0];
        List<Target> targets = new ArrayList<>();
        for (String hostPort : hosts.split(",")) {
            URI uri = URI.create("postgresql://" + hostPort);
            targets.add(new Target(normalize(uri.getHost()), uri.getPort() > 0 ? uri.getPort() : 5432,
                    java.net.URLDecoder.decode(database, java.nio.charset.StandardCharsets.UTF_8)));
        }
        return new ServerDatabase(targets);
    }

    public boolean matches(FlowConnection.Postgres p) {
        if (targets.isEmpty()) {
            return false;
        }
        String host = normalize(p.host());
        for (Target t : targets) {
            if (t.port() == p.port() && t.database().equals(p.database()) && sameHost(t.host(), host)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameHost(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        try {
            Set<InetAddress> left = new HashSet<>(Arrays.asList(InetAddress.getAllByName(a)));
            return Arrays.stream(InetAddress.getAllByName(b)).anyMatch(left::contains);
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private static String normalize(String host) {
        String h = host == null ? "" : host.strip().toLowerCase(Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1);
        }
        return h.endsWith(".") ? h.substring(0, h.length() - 1) : h;
    }
}
