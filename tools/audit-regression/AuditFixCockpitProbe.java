package plan.sencly.stellaris;

import net.minecraft.client.KeyMapping;

/** Headless Java 21 regression; compile and run with the NeoForge client and project jars. */
public final class AuditFixCockpitProbe {
    public static void main(String[] args) throws Exception {
        // Only the native keyboard event is simulated; use the real binding, release and click queue.
        var key = StarshipClient.KEY_WARP;
        var clicks = KeyMapping.class.getDeclaredField("clickCount");
        clicks.setAccessible(true);
        clicks.setInt(key, 2);
        key.setDown(false);
        check(clicks.getInt(key) == 2, "fixture did not reproduce the retained key queue");
        // Opaque identities stand in for client entities. Each world creates its own instances.
        var seat = new Object();
        var otherSeat = new Object();
        check(!StarshipClient.GameEvents.pollWarp(null), "warp requested outside the cockpit");
        check(clicks.getInt(key) == 0, "ineligible queue was not drained");
        clicks.setInt(key, 1);
        check(!StarshipClient.GameEvents.pollWarp(seat), "same-tick boarding replayed a warp click");
        check(!StarshipClient.GameEvents.pollWarp(seat), "first eligible tick left queued input");
        clicks.setInt(key, 1);
        check(StarshipClient.GameEvents.pollWarp(seat), "fresh cockpit warp click was lost");
        check(!StarshipClient.GameEvents.pollWarp(seat), "fresh click was replayed");
        clicks.setInt(key, 1);
        check(!StarshipClient.GameEvents.pollWarp(otherSeat), "replacement ship accepted previous input");
        clicks.setInt(key, 1);
        check(StarshipClient.GameEvents.pollWarp(otherSeat), "new ship failed to accept fresh input");
        check(!StarshipClient.GameEvents.pollWarp(null), "screen opened with lingering action");
        clicks.setInt(key, 1);
        check(!StarshipClient.GameEvents.pollWarp(otherSeat), "closing screen re-used a warp click");
        check(!StarshipClient.GameEvents.pollWarp(null), "seat reset failed");
        for (int w = 320; w <= 1024; ++w) {
            int y = StarshipClient.GameEvents.targetCardY(w, 240);
            check(y >= 24 && y + 64 <= 240, "target outside HUD or over header");
            check(w - 208 >= 178 || y + 64 <= 240 - 76, "target obscures gauges at width " + w);
            check(w < 394 || y == 240 - 76, "wide HUD moved");
        }
        System.out.println("AUDIT_COCKPIT_PASS stale warp queue drained; fresh click fires once; HUD widths 320..1024");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
