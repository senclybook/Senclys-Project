package plan.sencly;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-Java per-team Dyson Swarm / Sphere ledger.
 * Legacy worlds stored only four global counters; the first team that launches after migration inherits them,
 * so old single-player saves keep their sky while new multiplayer teams no longer steal each other's sails.
 */
public final class DysonLedger {
    public static final class Counters {
        public int activeSails, totalLaunched, activeNodes, totalRockets;

        public Counters() {}

        public Counters(int activeSails, int totalLaunched, int activeNodes, int totalRockets) {
            this.activeSails = activeSails;
            this.totalLaunched = totalLaunched;
            this.activeNodes = activeNodes;
            this.totalRockets = totalRockets;
        }
    }

    private final Map<UUID, Counters> teams = new LinkedHashMap<>();
    private Counters legacy = new Counters();

    public void putLegacy(int sails, int launched, int nodes, int rockets) {
        legacy = new Counters(sails, launched, nodes, rockets);
    }

    public void putTeam(UUID team, int sails, int launched, int nodes, int rockets) {
        if (team == null) return;
        teams.put(team, new Counters(sails, launched, nodes, rockets));
    }

    public Map<UUID, Counters> teams() { return Collections.unmodifiableMap(teams); }

    public Counters legacy() { return legacy; }

    private static boolean empty(Counters c) {
        return c.activeSails == 0 && c.totalLaunched == 0 && c.activeNodes == 0 && c.totalRockets == 0;
    }

    private Counters owned(UUID team) {
        if (teams.isEmpty() && !empty(legacy)) {
            teams.put(team, new Counters(legacy.activeSails, legacy.totalLaunched, legacy.activeNodes, legacy.totalRockets));
            legacy = new Counters();
        }
        return teams.computeIfAbsent(team, ignored -> new Counters());
    }

    /** Team sails; unowned (null) keys read the legacy global counter, an untouched old save is visible to everyone until first claim. */
    public int sails(UUID team) {
        if (team == null) return legacy.activeSails;
        Counters c = teams.get(team);
        return c != null ? c.activeSails : (teams.isEmpty() ? legacy.activeSails : 0);
    }

    public int nodes(UUID team) {
        if (team == null) return legacy.activeNodes;
        Counters c = teams.get(team);
        return c != null ? c.activeNodes : (teams.isEmpty() ? legacy.activeNodes : 0);
    }

    /** Global sky used by the shared 3D megastructure renderer: every team's contribution adds up. */
    public int globalSails() {
        int total = legacy.activeSails;
        for (Counters c : teams.values()) total += c.activeSails;
        return total;
    }

    public int globalNodes() {
        int total = legacy.activeNodes;
        for (Counters c : teams.values()) total += c.activeNodes;
        return total;
    }

    public int launchSails(UUID team, int count, int max) {
        if (count <= 0) return sails(team);
        if (team == null) {
            legacy.totalLaunched += count;
            legacy.activeSails = Math.min(max, legacy.activeSails + count);
            return legacy.activeSails;
        }
        Counters c = owned(team);
        c.totalLaunched += count;
        c.activeSails = Math.min(max, c.activeSails + count);
        return c.activeSails;
    }

    public int launchRockets(UUID team, int count, int max) {
        if (count <= 0) return nodes(team);
        if (team == null) {
            legacy.totalRockets += count;
            legacy.activeNodes = Math.min(max, legacy.activeNodes + count);
            return legacy.activeNodes;
        }
        Counters c = owned(team);
        c.totalRockets += count;
        c.activeNodes = Math.min(max, c.activeNodes + count);
        return c.activeNodes;
    }
}
