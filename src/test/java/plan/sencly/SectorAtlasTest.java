package plan.sencly;

import java.util.*;

/** Verifies procedural star-cluster randomness, home-system titanium guarantee, and anti-softlock invariants. */
public final class SectorAtlasTest {
    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        var seenOuterClasses = EnumSet.noneOf(SectorAtlas.StarClass.class);
        var seenExoticVeins = EnumSet.noneOf(SectorAtlas.Vein.class);
        var seenGasKinds = EnumSet.noneOf(SectorAtlas.GasKind.class);
        var seenSys2Landscapes = EnumSet.noneOf(SectorAtlas.Landscape.class);

        for (long seed = 1001L; seed < 1061L; seed++) {
            var atlas = new SectorAtlas(seed);
            check(atlas.stars().size() == SectorAtlas.SYSTEMS, "expected 4 star systems");
            check(atlas.slot(0).home(), "slot 0 must be homeworld");
            // Home system guarantee: Titanium/Ironsand always available nearby!
            check(atlas.slot(1).system() == 0 && atlas.slot(1).titanium(), "slot 1 titanium guarantee");
            check(atlas.slot(2).system() == 0 && atlas.slot(2).titanium(), "slot 2 titanium guarantee");

            // Cluster-wide anti-softlock: at least 1 active outer planet has PRISM, and >= 1 Gas Giant exists
            boolean hasOuterPrism = atlas.planets().stream()
                .anyMatch(p -> p.system() >= 1 && p.minerals().contains(SectorAtlas.Vein.PRISM));
            check(hasOuterPrism, "outer cluster must contain PRISM for Stellar Alloy on seed " + seed);
            check(!atlas.gasGiants().isEmpty(), "cluster must contain at least 1 Gas Giant on seed " + seed);

            for (int s = 1; s < SectorAtlas.SYSTEMS; s++) {
                seenOuterClasses.add(atlas.stars().get(s).starClass());
            }
            for (var g : atlas.gasGiants()) seenGasKinds.add(g.kind());
            for (var p : atlas.planets()) {
                if (p.system() == 2) seenSys2Landscapes.add(p.landscape());
                for (var v : p.minerals()) if (v.exotic()) seenExoticVeins.add(v);
                // Ensure PlanetSurface relief & deposit lookup never fail on any active slot
                int h = PlanetSurface.height(p, PlanetSurface.LANDING_X + 25, PlanetSurface.LANDING_Z - 15);
                check(h >= 20 && h <= 186, "valid surface height");
            }
        }

        // Verify genuine procedural diversity across seeds (nothing hardcoded!)
        check(seenOuterClasses.size() >= 5, "outer stars must procedurally roll diverse spectral classes: " + seenOuterClasses);
        check(seenExoticVeins.size() == 4, "all 4 optional exotic veins must appear across seeds: " + seenExoticVeins);
        check(seenGasKinds.size() == 2, "both Hydrogen Giant and Ice Giant must appear across seeds: " + seenGasKinds);
        check(seenSys2Landscapes.size() >= 4, "System 2 landscapes must vary procedurally: " + seenSys2Landscapes);
    }
}
