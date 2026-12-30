package plan.sencly.outpost;

/**
 * Offline unit tests validating ShieldDomeRenderer geodesic dome geometry, Fresnel & scan-wave math,
 * CommandScreen radar sweep normalization / phosphor decay / HUD placement, and Sentry/Relay animation curves.
 * Runs cleanly with: java -ea plan.sencly.outpost.OutpostVisualsTest
 */
public final class OutpostVisualsTest {
    private static final float TWO_PI = (float) (Math.PI * 2.0);

    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        checkShieldDomeGeometry();
        checkShieldDomeWaveAndFresnel();
        checkRadarSweepAndTrail();
        checkHudPlacementAndEase();
        checkSentryAndRelayCurves();
        System.out.println("SENCLY_OUTPOST_VISUALS_PASS dome=6x24 radar=360deg hud=non_colliding");
    }

    private static void checkShieldDomeGeometry() {
        check(Math.abs(ShieldDomeRenderer.DOME_RADIUS - 3.6f) < 1e-6f, "Expected dome radius 3.6");
        check(ShieldDomeRenderer.LAT_BANDS == 6, "Expected 6 latitude bands");
        check(ShieldDomeRenderer.LON_SEGS == 24, "Expected 24 longitude segments");
        check(ShieldDomeRenderer.VIEW_DISTANCE == 128, "Expected shield view distance 128");
        check(Math.abs(7200f % ShieldDomeRenderer.SCAN_CYCLE_TICKS) < 1e-4f,
            "Scan wave cycle must divide 7200-tick clock cleanly");

        float r = ShieldDomeRenderer.DOME_RADIUS;
        float prevRadius = Float.POSITIVE_INFINITY;
        float prevHeight = -1f;
        for (int lat = 0; lat <= ShieldDomeRenderer.LAT_BANDS; lat++) {
            float rad = ShieldDomeRenderer.latitudeRadius(r, lat);
            float h = ShieldDomeRenderer.latitudeHeight(r, lat);
            check(Float.isFinite(rad) && Float.isFinite(h), "Non-finite dome coordinates at lat=" + lat);
            check(rad >= 0f && rad <= r + 1e-5f, "Latitude radius out of range at lat=" + lat + ": " + rad);
            check(h >= 0f && h <= r + 1e-5f, "Latitude height out of range at lat=" + lat + ": " + h);
            check(rad < prevRadius, "Latitude radius must strictly decrease toward apex at lat=" + lat);
            check(h > prevHeight, "Latitude height must strictly increase toward apex at lat=" + lat);
            // Spherical hemisphere invariant: r_lat^2 + h_lat^2 == R^2
            float distSq = rad * rad + h * h;
            check(Math.abs(distSq - r * r) < 1e-3f,
                "Latitude ring " + lat + " off sphere: " + distSq + " vs " + (r * r));
            prevRadius = rad;
            prevHeight = h;
        }
        check(Math.abs(ShieldDomeRenderer.latitudeRadius(r, 0) - r) < 1e-5f, "Equator radius must equal DOME_RADIUS");
        check(Math.abs(ShieldDomeRenderer.latitudeHeight(r, 0)) < 1e-5f, "Equator height must be 0");
        check(Math.abs(ShieldDomeRenderer.latitudeRadius(r, ShieldDomeRenderer.LAT_BANDS)) < 1e-5f, "Apex radius must be 0");
        check(Math.abs(ShieldDomeRenderer.latitudeHeight(r, ShieldDomeRenderer.LAT_BANDS) - r) < 1e-5f, "Apex height must equal DOME_RADIUS");

        // Defensive handling of out-of-range inputs
        check(ShieldDomeRenderer.latitudeRadius(-1f, 2) == 0f, "Negative dome radius should clamp to 0");
        check(ShieldDomeRenderer.latitudeRadius(Float.NaN, 2) == 0f, "NaN dome radius should clamp to 0");
        check(ShieldDomeRenderer.domeChargeRatio(-100) == 0f, "Negative energy charge ratio");
        check(ShieldDomeRenderer.domeChargeRatio(0) == 0f, "Zero energy charge ratio");
        check(Math.abs(ShieldDomeRenderer.domeChargeRatio(100_000) - 0.5f) < 1e-5f, "Half energy charge ratio");
        check(ShieldDomeRenderer.domeChargeRatio(500_000) == 1f, "Overflow energy charge ratio must clamp to 1");
    }

    private static void checkShieldDomeWaveAndFresnel() {
        float cycle = ShieldDomeRenderer.SCAN_CYCLE_TICKS;
        float[] testTicks = {-250.5f, -0.001f, 0f, 15.25f, 45f, 89.999f, 90f, 7200f, 123456.75f, Float.NaN, Float.POSITIVE_INFINITY};
        for (float t : testTicks) {
            float p = ShieldDomeRenderer.scanWavePhase(t);
            check(Float.isFinite(p) && p >= 0f && p < 1f, "scanWavePhase out of [0,1) for t=" + t + ": " + p);
        }
        // Exact periodicity across single cycle and 7200-tick wrap
        for (int i = 0; i < 30; i++) {
            float t = i * 3.0f;
            float p0 = ShieldDomeRenderer.scanWavePhase(t);
            float p1 = ShieldDomeRenderer.scanWavePhase(t + cycle);
            float pWrap = ShieldDomeRenderer.scanWavePhase(t + 7200f);
            check(Math.abs(p0 - p1) < 1e-5f, "Scan wave cycle drift at t=" + t);
            check(Math.abs(p0 - pWrap) < 1e-4f, "Scan wave 7200-tick wrap discontinuity at t=" + t);
        }

        // Scan wave bell pulse bounds and peak
        for (int h = 0; h <= 20; h++) {
            float nh = h / 20f;
            check(Math.abs(ShieldDomeRenderer.scanWavePulse(nh, nh) - 1f) < 1e-5f,
                "Scan pulse must peak at 1.0 when height matches phase");
            for (int wp = 0; wp <= 20; wp++) {
                float p = wp / 20f;
                float val = ShieldDomeRenderer.scanWavePulse(nh, p);
                check(val >= 0f && val <= 1f, "Scan pulse out of [0,1]: " + val);
                if (Math.abs(nh - p) >= 0.17f) {
                    check(val == 0f, "Scan pulse should decay cleanly to 0 outside wave band");
                }
            }
        }

        // Vertical Fresnel rim brightening: bright equator, clearer overhead canopy
        float eq = ShieldDomeRenderer.fresnelRimWeight(0f);
        float mid = ShieldDomeRenderer.fresnelRimWeight(0.5f);
        float apex = ShieldDomeRenderer.fresnelRimWeight(1f);
        check(Math.abs(eq - 1f) < 1e-5f, "Equator Fresnel weight should be 1.0");
        check(eq > mid && mid > apex && apex > 0.15f && apex < 0.4f,
            "Fresnel must brighten rim and stay clear overhead: " + eq + " > " + mid + " > " + apex);
        check(ShieldDomeRenderer.fresnelRimWeight(Float.NaN) > 0f, "NaN Fresnel fallback");
    }

    private static void checkRadarSweepAndTrail() {
        float[] angles = {-100f, -TWO_PI, -0.0001f, 0f, 1.234f, TWO_PI - 1e-5f, TWO_PI, 1000f, Float.NaN, Float.NEGATIVE_INFINITY};
        for (float a : angles) {
            float n = CommandScreen.normalizeAngleRad(a);
            check(Float.isFinite(n) && n >= 0f && n < TWO_PI, "normalizeAngleRad out of [0,2PI): " + a + " -> " + n);
        }

        // Monotonic clockwise sweep within one revolution & smooth wraparound
        long period = (long) CommandScreen.RADAR_SWEEP_PERIOD_MS;
        float prev = -1f;
        for (long ms = 0; ms < period; ms += 64) {
            float a = CommandScreen.radarSweepAngleRad(ms);
            check(a >= 0f && a < TWO_PI, "radarSweepAngleRad out of bounds at ms=" + ms);
            check(a > prev, "Radar sweep must rotate monotonically clockwise at ms=" + ms);
            prev = a;
        }
        check(Math.abs(CommandScreen.radarSweepAngleRad(0L) - CommandScreen.radarSweepAngleRad(period)) < 1e-5f,
            "Radar sweep must wrap seamlessly at period");
        check(CommandScreen.radarSweepAngleRad(-500L) >= 0f && CommandScreen.radarSweepAngleRad(-500L) < TWO_PI,
            "Negative timestamp must still yield valid sweep angle");

        // Phosphor trail decay & wrap-around across North (0 / 2*PI)
        float arc = CommandScreen.RADAR_TRAIL_ARC_RAD;
        check(Math.abs(CommandScreen.radarTrailWeight(1.0f, 1.0f, arc) - 1f) < 1e-5f, "Trail weight at sweep ray must be 1");
        float prevW = 1.01f;
        for (int i = 0; i <= 20; i++) {
            float lag = arc * i / 20f;
            float w = CommandScreen.radarTrailWeight(0.2f - lag, 0.2f, arc); // intentionally crosses 0 rad wrap!
            check(w >= 0f && w <= 1f && w <= prevW + 1e-6f, "Trail decay non-monotonic across wrap at i=" + i + ": " + w);
            prevW = w;
        }
        check(CommandScreen.radarTrailWeight(0.2f - arc - 0.15f, 0.2f, arc) == 0f, "Outside trail arc must be 0");
        check(CommandScreen.radarTrailWeight(0.35f, 0.2f, arc) == 0f, "Ahead of sweep ray must be 0");

        // Threat pulse bounds
        for (long ms = 0; ms <= 2200; ms += 55) {
            float p = CommandScreen.radarThreatPulse(ms);
            check(p >= 0f && p <= 1f, "Threat pulse out of [0,1]: " + p);
        }
    }

    private static void checkHudPlacementAndEase() {
        // 300ms holographic entrance ease curve
        check(CommandScreen.holoEnterEase(-10L) == 0f, "Ease before open must be 0");
        check(CommandScreen.holoEnterEase(0L) == 0f, "Ease at t=0 must be 0");
        check(CommandScreen.holoEnterEase(CommandScreen.ENTER_DURATION_MS) == 1f, "Ease at 300ms must be 1");
        check(CommandScreen.holoEnterEase(5000L) == 1f, "Ease after 300ms must clamp to 1");
        float prev = -1f;
        for (long ms = 0; ms <= CommandScreen.ENTER_DURATION_MS; ms += 15) {
            float e = CommandScreen.holoEnterEase(ms);
            check(e >= prev && e <= 1f, "Enter ease must be monotonic at ms=" + ms);
            prev = e;
        }

        // HUD non-collision anchor check across standard Minecraft GUI resolutions (scales 2..4)
        int[][] viewports = {{427, 240}, {480, 270}, {640, 360}, {854, 480}, {960, 540}};
        int panelW = 152, panelH = 74;
        for (int[] vp : viewports) {
            int gw = vp[0], gh = vp[1];
            int[] pos = CommandScreen.hudAnchor(gw, gh, panelW, panelH);
            int x = pos[0], y = pos[1];
            check(x >= 6 && x + panelW <= gw - 4, "HUD X out of bounds for " + gw + "x" + gh + ": x=" + x);
            check(y >= 34 && y + panelH <= gh - 4, "HUD Y collides with top-right pill or bottom for " + gw + "x" + gh + ": y=" + y);
            // Must remain right of FTB Chunks top-left minimap zone
            check(x >= gw / 2, "HUD must stay anchored on right side for " + gw + "x" + gh + ": x=" + x);
        }
    }

    private static void checkSentryAndRelayCurves() {
        check(SentryRenderer.barrelHeat(-1f) == 0f, "Negative shot age heat must be 0");
        check(Math.abs(SentryRenderer.barrelHeat(0f) - 1f) < 1e-5f, "Heat at firing instant must be 1");
        check(SentryRenderer.barrelHeat(SentryRenderer.HEAT_COOL_TICKS) == 0f, "Heat after cool period must be 0");
        check(SentryRenderer.barrelHeat(Float.NaN) == 0f, "NaN heat must be 0");
        float prevHeat = 1.01f;
        for (int i = 0; i <= 50; i += 2) {
            float h = SentryRenderer.barrelHeat(i);
            check(h >= 0f && h <= 1f && h <= prevHeat + 1e-6f, "Barrel heat must cool monotonically at tick " + i);
            prevHeat = h;
        }

        // Relay staggered upward telemetry pulse progress
        for (int t = -30; t <= 2400; t += 15) {
            float p0 = RelayRenderer.signalPulseProgress(t, 0);
            float p1 = RelayRenderer.signalPulseProgress(t, 1);
            check(p0 >= 0f && p0 < 1f && p1 >= 0f && p1 < 1f, "Relay pulse progress out of [0,1) at t=" + t);
            float diff = Math.abs(p0 - p1);
            check(Math.abs(diff - 0.5f) < 1e-4f, "Staggered relay pulses must stay 0.5 out of phase at t=" + t);
        }
        check(RelayRenderer.signalPulseProgress(Float.NaN, 0) == 0f, "NaN relay pulse fallback");
    }
}
