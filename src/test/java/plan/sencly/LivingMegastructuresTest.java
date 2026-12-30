package plan.sencly;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Offline verification for Space Elevator orbital climbers, Matrix Lab holograms, and OGG Vorbis assets. */
public final class LivingMegastructuresTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) throws IOException {
        checkOrbitalClimbers();
        checkMatrixColors();
        checkSoundAssets();
        System.out.println("PASS: LivingMegastructuresTest (climbers, matrix holograms, 5 mono 44.1kHz Vorbis assets)");
    }

    private static void checkOrbitalClimbers() {
        float cycle = LandmarkRenderer.CLIMBER_CYCLE;
        check(Math.abs(7200f % cycle) < 1e-4f, "Climber cycle must divide 7200-tick animation clock");

        // Exact periodicity at 7200-tick wraparound
        for (int idx = 0; idx < 2; idx++) {
            var p0 = LandmarkRenderer.orbitalClimberPose(0f, idx);
            var pEnd = LandmarkRenderer.orbitalClimberPose(7200f, idx);
            check(Math.abs(p0.y() - pEnd.y()) < 1e-3f && Math.abs(p0.velocity() - pEnd.velocity()) < 1e-3f,
                "Climber wrap discontinuity for carriage " + idx);
        }

        // Verify opposing counter-motion, station docking deceleration, and radial structural clearance
        boolean sawGroundDock = false, sawHaloDock = false, sawGateDock = false, sawOrbitDock = false;
        boolean sawAscent = false, sawDescent = false;
        float prevY = LandmarkRenderer.orbitalClimberPose(0f, 0).y();
        for (int tick = 0; tick <= (int) cycle; tick++) {
            var a = LandmarkRenderer.orbitalClimberPose(tick, 0);
            var b = LandmarkRenderer.orbitalClimberPose(tick, 1);

            check(a.y() >= LandmarkRenderer.CLIMBER_MIN_Y - 1e-3f && a.y() <= LandmarkRenderer.CLIMBER_MAX_Y + 1e-3f,
                "Climber A out of bounds y=" + a.y());
            check(b.y() >= LandmarkRenderer.CLIMBER_MIN_Y - 1e-3f && b.y() <= LandmarkRenderer.CLIMBER_MAX_Y + 1e-3f,
                "Climber B out of bounds y=" + b.y());

            // Continuity: single-tick displacement stays smooth (<= 1.6 blocks/tick)
            if (tick > 0) {
                check(Math.abs(a.y() - prevY) <= 1.6f, "Jump detected at tick " + tick + ": " + prevY + " -> " + a.y());
            }
            prevY = a.y();

            // 180-degree counter-moving symmetry: opposite directions whenever both are moving
            if (Math.abs(a.velocity()) > 0.05f && Math.abs(b.velocity()) > 0.05f) {
                check(a.velocity() * b.velocity() < 0f,
                    "Carriages should counter-move at tick " + tick + " (" + a.velocity() + ", " + b.velocity() + ")");
            }

            if (a.velocity() > 0.5f) sawAscent = true;
            if (a.velocity() < -0.5f) sawDescent = true;
            if (Math.abs(a.y() - 6f) < 0.05f && Math.abs(a.velocity()) < 1e-3f && a.docking() > 0.99f) sawGroundDock = true;
            if (Math.abs(a.y() - ElevatorArchitecture.HALO_Y) < 0.05f && Math.abs(a.velocity()) < 1e-3f && a.docking() > 0.99f) sawHaloDock = true;
            if (Math.abs(a.y() - ElevatorArchitecture.GATE_Y) < 0.05f && Math.abs(a.velocity()) < 1e-3f && a.docking() > 0.99f) sawGateDock = true;
            if (Math.abs(a.y() - 336f) < 0.05f && Math.abs(a.velocity()) < 1e-3f && a.docking() > 0.99f) sawOrbitDock = true;

            // Radial clearance checks against ground docking collar (11.24), Transfer Station inner ring (12.75), and upper buoy vanes
            float innerEdge = a.radius() - 0.52f;
            float outerEdge = a.radius() + 0.58f;
            if (a.y() >= 32f && a.y() <= 39f) check(innerEdge > 11.24f, "Carriage clips y=35.5 docking collar at y=" + a.y());
            if (a.y() >= 78f && a.y() <= 90f) check(innerEdge > 9.15f && outerEdge < 12.75f, "Carriage clips Transfer Station ring at y=" + a.y());
            if (a.y() >= 208f && a.y() <= 216f) check(innerEdge > 9.10f, "Carriage clips y=212 relay buoy vanes at y=" + a.y());
            if (a.y() >= 320f && a.y() <= 328f) check(innerEdge > 7.30f, "Carriage clips y=324 relay buoy vanes at y=" + a.y());
        }
        check(sawGroundDock && sawHaloDock && sawGateDock && sawOrbitDock,
            "Missing station docking stop: ground=" + sawGroundDock + " halo=" + sawHaloDock + " gate=" + sawGateDock + " orbit=" + sawOrbitDock);
        check(sawAscent && sawDescent, "Climber must both ascend and descend");
    }

    private static void checkMatrixColors() {
        int[] expected = {0x3CE6F2, 0xFF6B4A, 0xFFCA58, 0xB87AFF, 0x52F2B0};
        for (int i = 0; i < expected.length; i++) {
            int rgb = FactoryMotion.matrixColor(1 << i, 42.5f, 0);
            check(rgb == expected[i], "Matrix " + i + " primary color mismatch: got 0x" + Integer.toHexString(rgb));
        }
        // Universe matrix (bit 5): prismatic shifting glow anchored near bright #E6F8FF
        int u0 = FactoryMotion.matrixColor(1 << 5, 0f, 0);
        int u1 = FactoryMotion.matrixColor(1 << 5, 75f, 0);
        check(u0 != u1, "Universe matrix color should shimmer over time");
        check(((u0 >> 16) & 0xFF) >= 0x90 && ((u0 >> 8) & 0xFF) >= 0x90 && (u0 & 0xFF) >= 0x90,
            "Universe matrix should stay bright/crystalline: 0x" + Integer.toHexString(u0));
        // Unbound cyan-gold fallback + all 64 bitmasks produce valid 24-bit colors
        int unboundPrimary = FactoryMotion.matrixColor(0, 12f, 0);
        int unboundAccent = FactoryMotion.matrixColor(0, 12f, 2);
        check(unboundPrimary != 0 && unboundAccent != 0 && unboundPrimary != unboundAccent,
            "Unbound matrix lab should emit distinct cyan-gold pulse colors");
        for (int mask = 0; mask < 64; mask++) {
            for (int layer = 0; layer < 3; layer++) {
                int c = FactoryMotion.matrixColor(mask, 123.4f, layer);
                check((c & 0xFF000000) == 0 && c != 0, "Invalid RGB for mask=" + mask + " layer=" + layer);
            }
        }
    }

    private static void checkSoundAssets() throws IOException {
        List<String> names = List.of("elevator_hum", "singularity_pulse", "star_reactor_hum", "matrix_slot", "belt_loop");
        var soundsJson = JsonParser.parseString(
            Files.readString(Path.of("src/main/resources/assets/sencly/sounds.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        var zhJson = JsonParser.parseString(
            Files.readString(Path.of("src/main/resources/assets/sencly/lang/zh_cn.json"), StandardCharsets.UTF_8)).getAsJsonObject();

        for (String name : names) {
            check(soundsJson.has(name), "Missing sounds.json entry: " + name);
            var entry = soundsJson.getAsJsonObject(name);
            String subKey = entry.get("subtitle").getAsString();
            check(subKey.equals("subtitles.sencly." + name), "Unexpected subtitle key for " + name + ": " + subKey);
            check(zhJson.has(subKey) && !zhJson.get(subKey).getAsString().isBlank(), "Missing zh_cn subtitle: " + subKey);

            Path ogg = Path.of("src/main/resources/assets/sencly/sounds", name + ".ogg");
            check(Files.isRegularFile(ogg), "Missing ogg asset: " + ogg);
            byte[] raw = Files.readAllBytes(ogg);
            check(raw.length > 1024, "Ogg file too small: " + ogg);
            check(raw[0] == 'O' && raw[1] == 'g' && raw[2] == 'g' && raw[3] == 'S', "Invalid OggS header: " + name);
            int vorbisIdx = indexOf(raw, new byte[]{1, 'v', 'o', 'r', 'b', 'i', 's'});
            check(vorbisIdx > 0 && vorbisIdx < 128, "Missing Vorbis ID header: " + name);
            ByteBuffer bb = ByteBuffer.wrap(raw, vorbisIdx + 7, 9).order(ByteOrder.LITTLE_ENDIAN);
            int version = bb.getInt();
            int channels = bb.get() & 0xFF;
            int sampleRate = bb.getInt();
            check(version == 0, "Unexpected Vorbis version for " + name + ": " + version);
            check(channels == 1, "Spatial sound must be mono (1 ch) for " + name + ", got " + channels);
            check(sampleRate == 44100, "Expected 44100 Hz for " + name + ", got " + sampleRate);
        }
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }
}
