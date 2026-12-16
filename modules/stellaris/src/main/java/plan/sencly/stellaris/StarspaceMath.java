package plan.sencly.stellaris;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Pure-Java 3D Star System orbital coordinates, atmospheric transition math, reticle target locking,
 * and deterministic asteroid-belt placement for No Man's Sky-style free-flight space travel.
 * Zero Minecraft/NeoForge imports so it can be unit-tested standalone on Java 21.
 */
public final class StarspaceMath {
    private StarspaceMath() {}

    public static final String STAR_SPACE_ID = "sencly_stellaris:star_space";
    public static final double EXIT_ALTITUDE = 380.0;
    public static final double REENTRY_ALTITUDE = 330.0;
    public static final double ATMO_FADE_START = 225.0;
    public static final double MIN_SPACE_Y = -200.0;
    public static final double MAX_SPACE_Y = 460.0;

    /**
     * Deterministic coordinates for the Solar Orbital Observation Deck (恒星轨道观测站) in star_space.
     * Positioned at R=613m from the central Sun (safely outside Sun atmoRadius=165 and cleanly between
     * Mercury orbit=470±78 and Venus orbit=780±102 for every save seed), facing +Z toward the Dyson Sphere.
     */
    public static final double DECK_X = 0.0;
    public static final double DECK_Y = 114.0;
    public static final double DECK_Z = -613.0;

    public static final double CRUISE_MAX_SPEED = 1.85;       // ~37 m/s normal flight in space
    public static final double PULSE_MAX_SPEED = 5.60;        // ~112 m/s Pulse Drive in space
    public static double pulseThrust(boolean gravityUpgrade) {
        return gravityUpgrade ? 1.24 : 0.80;
    }

    public static final double PLANET_MAX_SPEED = 1.25;       // ~25 m/s atmospheric flight

    public record Body(
        String id,
        String label,
        String dimensionId,
        String resourceNote,
        double x,
        double y,
        double z,
        double radius,
        double atmoRadius,
        int coreRgb,
        int bandRgb,
        int atmoRgb,
        boolean star,
        boolean hasTitanium
    ) {
        public boolean landable() {
            return !star && dimensionId != null && !dimensionId.isEmpty();
        }

        public double distanceTo(double px, double py, double pz) {
            double dx = x - px, dy = y - py, dz = z - pz;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    public record Vec3d(double x, double y, double z) {}

    public record SpawnPose(double x, double y, double z, float yaw, float pitch) {}

    public record AsteroidCluster(int index, double x, double y, double z, int radius, boolean titaniumRich) {}

    /**
     * Generates a deterministic 3D star-system layout anchored to the save seed.
     * The first neighboring planet ("first" -> stellaris:moon) is always placed within comfortable
     * direct-flight / Pulse Drive reach (1,350-2,050 blocks from Homeworld) and carries titanium reserves.
     */
    public static List<Body> layout(long seed, String firstLabel) {
        Random rng = new Random(seed ^ 0x5E4C1A927B3D0F21L);
        String moonTitle = (firstLabel == null || firstLabel.isBlank()) ? "绯砂星 · 月球" : firstLabel + "（月球）";

        double homeAngle = rng.nextDouble() * Math.PI * 2.0;
        double homeOrbit = 1220.0;
        double hx = Math.cos(homeAngle) * homeOrbit;
        double hz = Math.sin(homeAngle) * homeOrbit;

        // Place first titanium world ~42-58 degrees ahead of Homeworld on the next orbit so players spot it in space!
        double firstDelta = Math.toRadians(42.0 + rng.nextDouble() * 16.0);
        double firstAngle = homeAngle + firstDelta;
        double firstOrbit = 1920.0;
        double fx = Math.cos(firstAngle) * firstOrbit;
        double fy = 165.0 + (rng.nextDouble() - 0.5) * 40.0;
        double fz = Math.sin(firstAngle) * firstOrbit;

        double marsAngle = firstAngle + Math.toRadians(55.0 + rng.nextDouble() * 45.0);
        double marsOrbit = 2780.0;

        double venusAngle = homeAngle - Math.toRadians(80.0 + rng.nextDouble() * 40.0);
        double venusOrbit = 780.0;

        double mercuryAngle = homeAngle + Math.toRadians(165.0 + rng.nextDouble() * 50.0);
        double mercuryOrbit = 470.0;

        List<Body> list = new ArrayList<>(6);
        list.add(new Body(
            "sun", "远辰恒星", "", "恒星辐射区 · 禁止靠近",
            0.0, 140.0, 0.0, 108.0, 165.0,
            0xFFF3B0, 0xFFAE34, 0xFF7B1C, true, false
        ));
        list.add(new Body(
            "home", "母星 · 主世界", "minecraft:overworld", "富氧生态 · 铁/铜/煤/红石",
            hx, 130.0, hz, 68.0, 118.0,
            0x2E74B5, 0x45A863, 0x62C8FF, false, false
        ));
        list.add(new Body(
            "first", moonTitle, "stellaris:moon", "无氧低重力 · 富集异星粗钛 / 戴斯矿",
            fx, fy, fz, 54.0, 98.0,
            0xB8B5C8, 0x8F84AA, 0xA9C6FF, false, true
        ));
        list.add(new Body(
            "mars", "赤锈星 · 火星", "stellaris:mars", "稀薄大气 · 高倍率粗钛 / 紫金 / 铊石",
            Math.cos(marsAngle) * marsOrbit, 115.0, Math.sin(marsAngle) * marsOrbit, 62.0, 110.0,
            0xC95B34, 0x993E23, 0xFF9C5B, false, true
        ));
        list.add(new Body(
            "venus", "硫云星 · 金星", "stellaris:venus", "高温高压 · 金矿 / 钻石 / 镎矿",
            Math.cos(venusAngle) * venusOrbit, 155.0, Math.sin(venusAngle) * venusOrbit, 56.0, 102.0,
            0xE0B85A, 0xB88632, 0xFFE28A, false, false
        ));
        list.add(new Body(
            "mercury", "灼铁星 · 水星", "stellaris:mercury", "近恒星轨道 · 铀矿 / 日耀矿",
            Math.cos(mercuryAngle) * mercuryOrbit, 135.0, Math.sin(mercuryAngle) * mercuryOrbit, 42.0, 78.0,
            0x7D7B82, 0x57545C, 0xD2A078, false, false
        ));
        return List.copyOf(list);
    }

    public static Optional<Body> findByDimension(List<Body> bodies, String dimensionId) {
        for (Body b : bodies) {
            if (b.landable() && b.dimensionId.equals(dimensionId)) return Optional.of(b);
        }
        return Optional.empty();
    }

    /** Computes a safe outer-orbit departure point outside the planet's atmosphere, facing toward the neighboring world. */
    public static SpawnPose exitSpawnPos(List<Body> bodies, String fromDimensionId) {
        Body origin = findByDimension(bodies, fromDimensionId).orElse(bodies.get(1));
        Body lookTarget = origin.id.equals("first") ? bodies.get(1) : bodies.get(2);
        double dx = lookTarget.x - origin.x;
        double dz = lookTarget.z - origin.z;
        double horiz = Math.hypot(dx, dz);
        double nx = horiz > 1e-4 ? dx / horiz : 1.0;
        double nz = horiz > 1e-4 ? dz / horiz : 0.0;
        double clearance = origin.atmoRadius + 64.0;
        double sx = origin.x + nx * clearance;
        double sy = origin.y + 28.0;
        double sz = origin.z + nz * clearance;
        float yaw = (float) Math.toDegrees(Math.atan2(-nx, nz));
        return new SpawnPose(sx, sy, sz, yaw, -4.0f);
    }

    /** Returns the landable body whose atmospheric entry shell contains (px, py, pz), if any. */
    public static Optional<Body> reentryTarget(List<Body> bodies, double px, double py, double pz) {
        Body best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (Body b : bodies) {
            if (!b.landable()) continue;
            double d = b.distanceTo(px, py, pz);
            if (d <= b.atmoRadius && d < bestDist) {
                best = b;
                bestDist = d;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Picks the celestial body closest to the cockpit look vector within maxConeDegrees. */
    public static Optional<Body> targetUnderReticle(List<Body> bodies,
                                                    double cx, double cy, double cz,
                                                    double lx, double ly, double lz,
                                                    double maxConeDegrees) {
        double lLen = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (lLen < 1e-6) return Optional.empty();
        double nlx = lx / lLen, nly = ly / lLen, nlz = lz / lLen;
        double minCos = Math.cos(Math.toRadians(maxConeDegrees));
        Body best = null;
        double bestCos = minCos;
        for (Body b : bodies) {
            double dx = b.x - cx, dy = b.y - cy, dz = b.z - cz;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist < 1.0) continue;
            double cos = (dx * nlx + dy * nly + dz * nlz) / dist;
            if (cos > bestCos) {
                bestCos = cos;
                best = b;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Smooth 0..1 atmospheric exit progression from Y=225 to Y=380. */
    public static double atmosphereFactor(double y) {
        if (y <= ATMO_FADE_START) return 0.0;
        if (y >= EXIT_ALTITUDE) return 1.0;
        double t = (y - ATMO_FADE_START) / (EXIT_ALTITUDE - ATMO_FADE_START);
        return t * t * (3.0 - 2.0 * t);
    }

    /**
     * Generates 24 deterministic physical asteroid clusters along the orbital flight belt between
     * Homeworld, Moon, and Mars while staying safely clear of every planet's atmosphere shell.
     */
    public static List<AsteroidCluster> asteroidClusters(long seed, List<Body> bodies) {
        Random rng = new Random(seed ^ 0xA57E201D4491L);
        List<AsteroidCluster> clusters = new ArrayList<>(24);
        Body home = bodies.get(1);
        Body first = bodies.get(2);
        // 8 clusters along the scenic Homeworld <-> Moon flight corridor + 16 around the outer belt
        for (int i = 0; i < 24; i++) {
            double x, y, z;
            boolean rich;
            if (i < 8) {
                double t = 0.22 + (i + 0.5) * (0.56 / 8.0);
                double perpX = -(first.z - home.z);
                double perpZ = (first.x - home.x);
                double plen = Math.max(1.0, Math.hypot(perpX, perpZ));
                double offset = ((i % 2 == 0) ? 1 : -1) * (95.0 + rng.nextDouble() * 140.0);
                x = home.x + (first.x - home.x) * t + (perpX / plen) * offset;
                z = home.z + (first.z - home.z) * t + (perpZ / plen) * offset;
                y = 110.0 + rng.nextDouble() * 95.0;
                rich = (i % 3 == 0);
            } else {
                double angle = ((i - 8) / 16.0) * Math.PI * 2.0 + rng.nextDouble() * 0.25;
                double orbit = 2280.0 + (rng.nextDouble() - 0.5) * 320.0;
                x = Math.cos(angle) * orbit;
                z = Math.sin(angle) * orbit;
                y = 90.0 + rng.nextDouble() * 130.0;
                rich = (i % 2 == 0);
            }
            boolean clear = true;
            for (Body b : bodies) {
                if (b.distanceTo(x, y, z) < b.atmoRadius + 90.0) {
                    clear = false;
                    break;
                }
            }
            if (clear) {
                clusters.add(new AsteroidCluster(i, x, y, z, 4 + rng.nextInt(3), rich));
            }
        }
        return List.copyOf(clusters);
    }
}
