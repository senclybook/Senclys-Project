package plan.sencly;

import plan.sencly.multiblock.CoreDetail;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockBlueprint.Role;

/**
 * Pure-Java offline verification for monumental Artificial Star (72x48) and
 * Interstellar / Planetary Logistics Tower superstructures, landing pad clearances,
 * arch geometry continuity, and smooth LOD schedules.
 */
public final class MonumentalStarAndPortTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        checkArtificialStarDimensions();
        checkArchAndRadiatorGeometry();
        checkCollectorMotion();
        checkInterstellarAndPlanetaryTowers();
        checkLandingPadClearances();
        checkLocalFlightCorridors();
        checkLodSchedules();
        checkLegacyCoreDetailUntouched();
        System.out.println("PASS: MonumentalStarAndPortTest (72x48 Star Matrix, 68m Interstellar & 30m Planetary Towers, clearances, LODs)");
    }

    private static void checkCollectorMotion() {
        for (int i=0; i<StarArchitecture.STAR_COLLECTOR_RADII.length; i++) {
            float start = StarArchitecture.collectorYaw(i,0);
            float end = StarArchitecture.collectorYaw(i,7200);
            float step = StarArchitecture.collectorYaw(i,1)-start;
            check(Math.abs(Math.IEEEremainder(end-start,360)) < .001, "Collector jumps at time wrap: " + i);
            check(Math.abs(end-StarArchitecture.collectorYaw(i,7199)-step) < .001, "Collector speed: " + i);
            check(i==1 ? step<0 : step>0, "Collector lost counter-rotation: " + i);
        }
    }

    private static void checkArtificialStarDimensions() {
        check(StarArchitecture.STAR_CORE_Y == 38.0f, "Elevated star core must be centered at y=38");
        check(StarArchitecture.STAR_PHOTOSPHERE_R >= 6.0f, "Giant star photosphere radius must be >= 6.0");
        check(StarArchitecture.STAR_DORMANT_R > 0f && StarArchitecture.STAR_DORMANT_R < StarArchitecture.STAR_PHOTOSPHERE_R,
            "Dormant star radius must be positive and smaller than active photosphere");
        check(StarArchitecture.STAR_CROWN_TOP_Y >= 70.0f, "Artificial Star crown must reach >= 70 blocks");
        check(StarArchitecture.STAR_LOWER_RING_Y == 14.0f && StarArchitecture.STAR_LOWER_RING_R == 15.5f,
            "Lower structural tie ring must sit at y=14, r=15.5");
        check(StarArchitecture.STAR_UPPER_RING_Y == 60.0f && StarArchitecture.STAR_UPPER_RING_R == 12.5f,
            "Upper orbital containment ring must sit at y=60, r=12.5");
        check(StarArchitecture.STAR_SIPHON_BOTTOM_Y >= 7.0f
                && StarArchitecture.STAR_SIPHON_TOP_Y <= StarArchitecture.STAR_CORE_Y - StarArchitecture.STAR_PHOTOSPHERE_R + 0.05f,
            "Plasma siphon column must span cleanly from physical core top to bottom of elevated star");

        float[] rings = StarArchitecture.STAR_COLLECTOR_RADII;
        check(rings.length == 3, "Expected 3 magnetic collector rings");
        check(rings[0] > StarArchitecture.STAR_PHOTOSPHERE_R + 5.0f && rings[0] < rings[1] && rings[1] < rings[2],
            "Collector rings must be strictly nested outside the giant photosphere");
        // Outer collector ring (20.6) + inward-offset emitter pods (outer face ~21.0) must clear the arch inner face at y=38
        check(rings[2] + 0.45f < StarArchitecture.archRadius(StarArchitecture.STAR_CORE_Y) - 1.0f,
            "Outer collector ring pods must clear equatorial containment arch inner face");
    }

    private static void checkArchAndRadiatorGeometry() {
        // Base plinth must stay cleanly outside the physical 9x9x9 reactor diagonal corner (3.5 * sqrt(2) ~ 4.95)
        float r0 = StarArchitecture.archRadius(0.0f);
        check(Math.abs(r0 - 7.5f) < 1e-4f && r0 - 2.0f > 4.95f, "Base plinth radius must clear 9x9x9 core: r0=" + r0);

        // Arch must lock directly onto Lower Tie Ring (y=14, r=15.5), Equatorial Belly (y=38, r=22.5), Upper Ring (y=60, r=12.5)
        check(Math.abs(StarArchitecture.archRadius(14.0f) - StarArchitecture.STAR_LOWER_RING_R) < 0.25f,
            "Arch must pass through lower tie ring at y=14: got " + StarArchitecture.archRadius(14.0f));
        check(Math.abs(StarArchitecture.archRadius(38.0f) - StarArchitecture.STAR_ARCH_EQUATOR_R) < 1e-4f,
            "Arch must peak at equatorial belly y=38");
        check(Math.abs(StarArchitecture.archRadius(60.0f) - StarArchitecture.STAR_UPPER_RING_R) < 1e-4f,
            "Arch must lock onto upper containment ring at y=60");

        // Monotonic outward sweep 0..38, monotonic inward curve 38..72, and C0 step smoothness
        float prev = r0;
        for (int y = 1; y <= 72; y++) {
            float r = StarArchitecture.archRadius(y);
            check(r > 0f && r <= StarArchitecture.STAR_ARCH_EQUATOR_R + 1e-4f, "Arch radius out of range at y=" + y);
            if (y <= 38) check(r >= prev - 1e-4f, "Arch should expand monotonically up to equator at y=" + y);
            else check(r <= prev + 1e-4f, "Arch should taper monotonically above equator at y=" + y);
            check(Math.abs(r - prev) < 1.6f, "Arch discontinuity at y=" + y + ": " + prev + " -> " + r);
            prev = r;
        }

        // Radiator wing arrays cantilevered strictly outside the arches across y = 20..52
        for (int y = 20; y <= 52; y++) {
            float tip = StarArchitecture.radiatorTipRadius(y);
            check(tip > StarArchitecture.archRadius(y) + 2.0f && tip <= StarArchitecture.STAR_RADIATOR_OUTER_R + 1e-4f,
                "Radiator wing tip out of bounds at y=" + y + ": tip=" + tip);
        }
        check(Math.abs(StarArchitecture.radiatorTipRadius(38.0f) - StarArchitecture.STAR_RADIATOR_OUTER_R) < 1e-4f,
            "Radiator wing array should reach full outer span at equatorial midpoint y=38");
    }

    private static void checkInterstellarAndPlanetaryTowers() {
        check(StarArchitecture.INTERSTELLAR_TOP_Y >= 66.0f, "Interstellar spire must reach >= 66 blocks");
        check(StarArchitecture.INTERSTELLAR_BEAM_TOP_Y >= 140.0f, "Interstellar warp beam should extend high into sky");
        check(StarArchitecture.INTERSTELLAR_BASE_TOP_Y > CoreDetail.PORT_Y,
            "Interstellar superstructure must start cleanly above physical PORT_Y=" + CoreDetail.PORT_Y);
        check(StarArchitecture.INTERSTELLAR_COLLAR_MAX_R <= 4.5f,
            "Interstellar central collar below y=26 must stay <= 4.5 blocks radius");
        check(StarArchitecture.INTERSTELLAR_RING_LOW_Y > StarArchitecture.INTERSTELLAR_COLLAR_CLEAR_Y,
            "Lower warp ring must sit cleanly above the y=26 clearance deck");
        check(StarArchitecture.INTERSTELLAR_RING_HIGH_Y > StarArchitecture.INTERSTELLAR_RING_LOW_Y,
            "Upper warp ring must sit above lower warp ring");

        check(StarArchitecture.PLANETARY_TOP_Y >= 28.0f, "Planetary relay spire must reach >= 28 blocks");
        check(StarArchitecture.PLANETARY_BEAM_TOP_Y > StarArchitecture.PLANETARY_TOP_Y,
            "Planetary dispatch beacon beam must extend above spire apex");
        check(StarArchitecture.PLANETARY_BASE_TOP_Y > StarArchitecture.PLANETARY_GUIDE_Y,
            "Planetary spire must start cleanly above physical guide block");
        check(StarArchitecture.PLANETARY_RING_Y == 21.0f && StarArchitecture.PLANETARY_RING_R == 4.5f,
            "Planetary telemetry ring must sit at y=21, r=4.5");

        // Verify real blueprint guide anchors for both Interstellar (all tiers) and Planetary towers
        for (int tier = 1; tier <= MultiblockBlueprint.INTERSTELLAR_TOWER.maxTiers(); tier++) {
            boolean hasGuide = MultiblockBlueprint.INTERSTELLAR_TOWER.slotsForTiers(tier).stream()
                .anyMatch(s -> s.lx() == 0 && s.ly() == CoreDetail.PORT_Y && s.lz() == CoreDetail.PORT_DEPTH && s.role() == Role.GUIDE);
            check(hasGuide, "Interstellar tower tier " + tier + " missing GUIDE anchor at (0,21,7)");
        }
        boolean hasPlanetaryGuide = MultiblockBlueprint.PLANETARY_TOWER.slotsForTiers(1).stream()
            .anyMatch(s -> s.lx() == 0 && s.ly() == StarArchitecture.PLANETARY_GUIDE_Y
                && s.lz() == StarArchitecture.PLANETARY_DEPTH && s.role() == Role.GUIDE);
        check(hasPlanetaryGuide, "Planetary tower missing GUIDE anchor at (0,11,4)");
    }

    private static void checkLocalFlightCorridors() {
        double xLimit=Double.POSITIVE_INFINITY, zLimit=0;
        int samples=0;
        for (var s:MultiblockBlueprint.PLANETARY_TOWER.slotsForTiers(1)) {
            if (s.role()!=Role.AIR || s.ly()!=10) continue;
            xLimit=Math.min(xLimit,Math.abs(s.lx())-.5);
            zLimit=Math.max(zLimit,Math.abs(s.lz()-StarArchitecture.PLANETARY_DEPTH)+.5);
            samples++;
        }
        check(samples==12 && xLimit==2.5 && zLimit==1.5, "Local drone pad slots changed");
        check(PlanetaryRelay.CAB_HALF_WIDTH<xLimit, "Cab blocks the vertical takeoff corridor");
        for (int i=PlanetaryRelay.ARC_START; i<=PlanetaryRelay.ARC_END; i++) {
            double z=PlanetaryRelay.ARRAY_INNER*Math.sin(Math.PI*2*i/PlanetaryRelay.ARC_FACETS);
            check(z>zLimit, "Array reaches across the vertical takeoff corridor");
        }
        for (int t=0; t<=7200; t++) {
            double angle=Math.toRadians(PlanetaryRelay.sweep(t));
            double span=Math.abs(Math.cos(angle))*PlanetaryRelay.SCANNER_HALF_SPAN
                    + Math.abs(Math.sin(angle))*PlanetaryRelay.SCANNER_HALF_DEPTH;
            check(span+.04 < xLimit, "Turning antenna crosses the pad at tick "+t);
        }
        check(PlanetaryRelay.sweep(7200)%360==0, "Antenna phase discontinuity");
    }

    private static void checkLandingPadClearances() {
        // 1) Central superstructure must never encroach on y <= 21 or expand > 4.5 below y = 26
        for (float y = 0.0f; y <= 21.5f; y += 0.5f) {
            check(StarArchitecture.interstellarCentralRadius(y) == 0.0f,
                "No central superstructure should exist at y=" + y);
        }
        for (float y = 22.0f; y < 26.0f; y += 0.25f) {
            float r = StarArchitecture.interstellarCentralRadius(y);
            check(r > 0.0f && r <= 4.5f, "Central collar radius must stay <= 4.5 below y=26 at y=" + y + ": " + r);
            check(StarArchitecture.clearsInterstellarLandingPads(0f, y, 0f, r, 0.25f),
                "Central collar unexpectedly intersects landing pad at y=" + y);
        }

        // 2) All 4 outer flight-deck corner beacon pillars (x = +-16.75, z = +-5.75, y = 13.5..18.0) must clear pads
        float midY = (StarArchitecture.INTERSTELLAR_BEACON_MIN_Y + StarArchitecture.INTERSTELLAR_BEACON_MAX_Y) * 0.5f;
        float halfH = (StarArchitecture.INTERSTELLAR_BEACON_MAX_Y - StarArchitecture.INTERSTELLAR_BEACON_MIN_Y) * 0.5f;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                float bx = sx * StarArchitecture.INTERSTELLAR_BEACON_X;
                float bz = sz * StarArchitecture.INTERSTELLAR_BEACON_Z;
                check(StarArchitecture.clearsInterstellarLandingPads(bx, midY, bz, StarArchitecture.INTERSTELLAR_BEACON_HALF_W, halfH),
                    "Corner beacon pillar clips landing pad at (" + bx + ", " + bz + ")");
            }
        }

        // 3) Cross-check against EVERY real Role.AIR landing-zone slot in MultiblockBlueprint.INTERSTELLAR_TOWER!
        int landingAirSlots = 0;
        for (var slot : MultiblockBlueprint.INTERSTELLAR_TOWER.slotsForTiers(1)) {
            if (slot.role() != Role.AIR) continue;
            landingAirSlots++;
            float sx = slot.lx();
            float sy = slot.ly() + 0.5f;
            float sz = slot.lz() - CoreDetail.PORT_DEPTH;
            // Verify detector flags an obstacle inside this real AIR landing slot
            check(!StarArchitecture.clearsInterstellarLandingPads(sx, sy, sz, 0.25f, 0.25f),
                "Clearance predicate failed to catch intrusion at real AIR landing slot " + slot);
            // Verify central superstructure has zero presence at this landing slot's elevation
            check(StarArchitecture.interstellarCentralRadius(sy) == 0.0f,
                "Central superstructure present at landing slot elevation " + slot);
            // Verify none of the 4 corner beacons overlap this landing slot block
            for (int cx = -1; cx <= 1; cx += 2) {
                for (int cz = -1; cz <= 1; cz += 2) {
                    boolean hitX = Math.abs(cx * StarArchitecture.INTERSTELLAR_BEACON_X - sx) < 0.5f + StarArchitecture.INTERSTELLAR_BEACON_HALF_W;
                    boolean hitZ = Math.abs(cz * StarArchitecture.INTERSTELLAR_BEACON_Z - sz) < 0.5f + StarArchitecture.INTERSTELLAR_BEACON_HALF_W;
                    check(!(hitX && hitZ), "Corner beacon overlaps real AIR landing slot " + slot);
                }
            }
        }
        check(landingAirSlots > 1000, "Expected full twin Interstellar landing AIR volume, saw " + landingAirSlots);
    }

    private static void checkLodSchedules() {
        // Monumental Artificial Star LOD: 96 / 192 / 288
        check(StarArchitecture.STAR_VIEW_DISTANCE == 288, "Star view distance must be 288");
        check(StarArchitecture.starLod(0) == CoreDetail.NEAR, "starLod(0)");
        check(StarArchitecture.starLod(96.0 * 96.0 - 1.0) == CoreDetail.NEAR, "starLod(<96)");
        check(StarArchitecture.starLod(96.0 * 96.0) == CoreDetail.MEDIUM, "starLod(96)");
        check(StarArchitecture.starLod(192.0 * 192.0 - 1.0) == CoreDetail.MEDIUM, "starLod(<192)");
        check(StarArchitecture.starLod(192.0 * 192.0) == CoreDetail.DISTANT, "starLod(192)");
        check(StarArchitecture.starLod(288.0 * 288.0 - 1.0) == CoreDetail.DISTANT, "starLod(<288)");
        check(StarArchitecture.starLod(288.0 * 288.0) == CoreDetail.HIDDEN, "starLod(288)");
        check(StarArchitecture.starLod(Double.POSITIVE_INFINITY) == CoreDetail.HIDDEN, "starLod(inf)");

        // Monumental Logistics Towers LOD: 80 / 160 / 240
        check(StarArchitecture.PORT_VIEW_DISTANCE == 240, "Port view distance must be 240");
        check(StarArchitecture.portLod(0) == CoreDetail.NEAR, "portLod(0)");
        check(StarArchitecture.portLod(80.0 * 80.0 - 1.0) == CoreDetail.NEAR, "portLod(<80)");
        check(StarArchitecture.portLod(80.0 * 80.0) == CoreDetail.MEDIUM, "portLod(80)");
        check(StarArchitecture.portLod(160.0 * 160.0 - 1.0) == CoreDetail.MEDIUM, "portLod(<160)");
        check(StarArchitecture.portLod(160.0 * 160.0) == CoreDetail.DISTANT, "portLod(160)");
        check(StarArchitecture.portLod(240.0 * 240.0 - 1.0) == CoreDetail.DISTANT, "portLod(<240)");
        check(StarArchitecture.portLod(240.0 * 240.0) == CoreDetail.HIDDEN, "portLod(240)");
        check(StarArchitecture.portLod(Double.POSITIVE_INFINITY) == CoreDetail.HIDDEN, "portLod(inf)");

        // Smooth monotonic progression (no LOD popping backwards as distance grows)
        int prevStar = -1, prevPort = -1;
        for (int d = 0; d <= 340; d += 4) {
            int sOrd = StarArchitecture.starLod((double) d * d).ordinal();
            int pOrd = StarArchitecture.portLod((double) d * d).ordinal();
            check(sOrd >= prevStar, "Star LOD regressed at d=" + d);
            check(pOrd >= prevPort, "Port LOD regressed at d=" + d);
            prevStar = sOrd;
            prevPort = pOrd;
        }
    }

    private static void checkLegacyCoreDetailUntouched() {
        // CoreDetail.java must stay 100% untouched for CoreDetailTest compatibility
        check(CoreDetail.STAR_RANGE == 96 && CoreDetail.PORT_RANGE == 64, "CoreDetail legacy ranges must remain untouched");
        check(CoreDetail.star(24 * 24 - 1) == CoreDetail.NEAR && CoreDetail.star(96 * 96) == CoreDetail.HIDDEN,
            "CoreDetail.star legacy cutoffs must remain untouched");
    }
}
