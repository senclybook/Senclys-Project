package plan.sencly.stellaris;

import java.util.List;

public final class StarspaceMathTest {
    public static void main(String[] args) {
        var layoutA = StarspaceMath.layout(123456789L, "绯砂星");
        var layoutB = StarspaceMath.layout(123456789L, "绯砂星");
        var layoutC = StarspaceMath.layout(987654321L, "苍砾星");

        check(layoutA.size() == 6, "Expected 6 celestial bodies (sun + 5 planets)");
        check(layoutA.equals(layoutB), "Same seed must produce identical 3D layout");
        check(!layoutA.get(1).equals(layoutC.get(1)), "Different seeds must randomize orbital angle");

        // No overlapping atmospheric shells across 100 random seeds
        for (long seed = 1; seed <= 100; seed++) {
            List<StarspaceMath.Body> bodies = StarspaceMath.layout(seed * 7919L, "绯砂星");
            for (int i = 0; i < bodies.size(); i++) {
                for (int j = i + 1; j < bodies.size(); j++) {
                    var a = bodies.get(i);
                    var b = bodies.get(j);
                    double dist = a.distanceTo(b.x(), b.y(), b.z());
                    double minGap = a.atmoRadius() + b.atmoRadius() + 200.0;
                    check(dist >= minGap, "Bodies overlap for seed " + seed + ": " + a.id() + " vs " + b.id() + " dist=" + dist);
                }
            }
            // Homeworld <-> First Titanium World distance strictly in direct-flight range
            var home = bodies.get(1);
            var first = bodies.get(2);
            double dFirst = home.distanceTo(first.x(), first.y(), first.z());
            check(dFirst >= 1100.0 && dFirst <= 2400.0, "Home<->First distance out of range: " + dFirst);
            check(first.hasTitanium() && "stellaris:moon".equals(first.dimensionId()), "First world must map to stellaris:moon with titanium");

            // Exit spawn point must be safely outside atmosphere (no bounce loop!)
            var spawn = StarspaceMath.exitSpawnPos(bodies, "minecraft:overworld");
            check(StarspaceMath.reentryTarget(bodies, spawn.x(), spawn.y(), spawn.z()).isEmpty(),
                "Exit spawn must not trigger instant reentry");

            // Reentry trigger inside moon atmosphere
            var hit = StarspaceMath.reentryTarget(bodies, first.x() + 10, first.y(), first.z());
            check(hit.isPresent() && hit.get().id().equals("first"), "Must trigger moon reentry inside atmoRadius");

            // Asteroid clusters must stay outside every atmosphere shell
            var belts = StarspaceMath.asteroidClusters(seed * 7919L, bodies);
            check(belts.size() >= 18, "Expected ample asteroid belt clusters");
            for (var c : belts) {
                for (var b : bodies) {
                    check(b.distanceTo(c.x(), c.y(), c.z()) >= b.atmoRadius() + 89.9, "Asteroid too close to " + b.id());
                }
            }

            // Orbital Observation Deck must stay clear of every planet atmosphere & the Sun's radiation shell
            for (var b : bodies) {
                double deckDist = b.distanceTo(StarspaceMath.DECK_X, StarspaceMath.DECK_Y, StarspaceMath.DECK_Z);
                check(deckDist >= b.atmoRadius() + 55.0,
                    "Observation Deck too close to " + b.id() + " on seed " + seed + " (dist=" + deckDist + ")");
            }
        }

        // Reticle target lock test
        var home = layoutA.get(1);
        var first = layoutA.get(2);
        var locked = StarspaceMath.targetUnderReticle(
            layoutA, home.x(), home.y(), home.z(),
            first.x() - home.x(), first.y() - home.y(), first.z() - home.z(), 12.0);
        check(locked.isPresent() && locked.get().id().equals("first"), "Reticle lock should pick targeted planet");

        // Atmospheric fade monotonicity
        check(StarspaceMath.atmosphereFactor(100) == 0.0, "Low altitude fade must be 0");
        check(StarspaceMath.atmosphereFactor(300) > 0.4 && StarspaceMath.atmosphereFactor(300) < 0.6, "Mid altitude smoothstep");
        check(StarspaceMath.atmosphereFactor(400) == 1.0, "High altitude fade must be 1");

        System.out.println("PASS: StarspaceMath 3D orbital layouts (100 seeds), exit/reentry clearance, reticle lock & asteroid belt safety");
    }

    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
