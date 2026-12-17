package plan.sencly;

import plan.sencly.LogisticsMath.Mode;

public final class LogisticsMathTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        var red = new java.util.UUID(0, 1);
        var blue = new java.util.UUID(0, 2);
        check(LogisticsMath.sharesNetwork(red, false, red, false), "private same-team works");
        check(!LogisticsMath.sharesNetwork(red, false, blue, false), "private teams isolated");
        check(!LogisticsMath.sharesNetwork(red, true, blue, false), "public supply cannot reach private demand");
        check(!LogisticsMath.sharesNetwork(red, false, blue, true), "private supply cannot reach public demand");
        check(LogisticsMath.sharesNetwork(red, true, blue, true), "public both permits cross-team");
        check(!LogisticsMath.sharesNetwork(null, true, blue, true), "unclaimed legacy towers cannot ship");

        String moon="stellaris:moon", mars="stellaris:mars", home="minecraft:overworld";
        check(LogisticsMath.recordTitanium(0, 7, red, red, moon, home) == 7, "partial lunar shipment");
        check(LogisticsMath.recordTitanium(7, 12, red, red, mars, home) == 16, "receipt capped at 16");
        check(LogisticsMath.recordTitanium(2, 16, red, blue, moon, home) == 2, "public shipment excluded");
        check(LogisticsMath.recordTitanium(2, 16, null, null, moon, home) == 2, "unbound towers excluded");
        check(LogisticsMath.recordTitanium(2, 16, red, red, moon, mars) == 2, "not a home shipment");
        check(LogisticsMath.recordTitanium(2, 16, red, red, home, home) == 2, "no drone credit");
        check(LogisticsMath.recordTitanium(2, 16, red, red, "minecraft:the_end", home) == 2, "not a mining planet");
        check(LogisticsMath.recordTitanium(2, 0, red, red, moon, home) == 2, "rejected cargo");
        // Channel wrapping
        check(LogisticsMath.clampChannel(0) == 16 && LogisticsMath.clampChannel(17) == 1
            && LogisticsMath.clampChannel(5) == 5, "channel wrap");
        // Mode cycling
        check(Mode.STORAGE.next() == Mode.SUPPLY && Mode.SUPPLY.next() == Mode.DEMAND
            && Mode.DEMAND.next() == Mode.STORAGE, "mode cycle");

        // Planetary energy cost scaling + cap
        check(LogisticsMath.planetaryEnergyCost(0) == 500, "zero distance base cost");
        check(LogisticsMath.planetaryEnergyCost(100) == 1300, "100m planetary cost");
        check(LogisticsMath.planetaryEnergyCost(5000) == 8000, "planetary cost cap");
        check(LogisticsMath.dispatchEnergyCost(false, 9999) == 12000, "interstellar flat trip cost");

        // A source's fleet budget is shared across destination ticks, including the boundary.
        check(LogisticsMath.canDispatchAt(Long.MIN_VALUE, 100), "new fleet can dispatch");
        check(!LogisticsMath.canDispatchAt(100, 100), "no second trip in same tick");
        check(!LogisticsMath.canDispatchAt(100, 119), "no second trip before 20 ticks");
        check(LogisticsMath.canDispatchAt(100, 120), "fleet becomes available at 20 ticks");
        check(LogisticsMath.canDispatchAt(100, 20), "clock rewind cannot jam fleet");

        // Batch throughput scaling
        check(LogisticsMath.batchSize(true, 1, 0) == 8 && LogisticsMath.batchSize(true, 8, 0) == 64
            && LogisticsMath.batchSize(true, 99, 0) == 128, "drone batch");
        check(LogisticsMath.batchSize(false, 16, 0) == 0 && LogisticsMath.batchSize(false, 0, 4) == 64
            && LogisticsMath.batchSize(false, 0, 8) == 128, "vessel batch");

        // Same-dimension PLS -> PLS routing works with drones
        check(LogisticsMath.canRoute(true, Mode.SUPPLY, 1, false, "minecraft:overworld",
            true, Mode.DEMAND, 1, false, "minecraft:overworld", 2, 0), "PLS same-dim must route");
        // Different channel must NOT route
        check(!LogisticsMath.canRoute(true, Mode.SUPPLY, 1, false, "minecraft:overworld",
            true, Mode.DEMAND, 2, false, "minecraft:overworld", 2, 0), "mismatched channel rejected");
        // Cross-dimension PLS -> ILS must NOT route (both must be ILS!)
        check(!LogisticsMath.canRoute(true, Mode.SUPPLY, 1, false, "stellaris:moon",
            true, Mode.DEMAND, 1, true, "minecraft:overworld", 4, 2), "PLS cannot ship cross-dim");
        // Cross-dimension ILS -> ILS without vessel must NOT route
        check(!LogisticsMath.canRoute(true, Mode.SUPPLY, 1, true, "stellaris:moon",
            true, Mode.DEMAND, 1, true, "minecraft:overworld", 4, 0), "ILS cross-dim needs vessel");
        // Cross-dimension ILS -> ILS with vessel routes cleanly!
        check(LogisticsMath.canRoute(true, Mode.SUPPLY, 1, true, "stellaris:moon",
            true, Mode.DEMAND, 1, true, "minecraft:overworld", 0, 1), "ILS cross-dim with vessel must route");

        System.out.println("PASS: LogisticsMath PLS/ILS routing, channel isolation, drone/vessel throughput & energy curves");
    }
}
