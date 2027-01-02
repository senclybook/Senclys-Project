package plan.sencly;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * Offline pure-Java verification for the Monumental Tokamak Fusion Station (FusionArchitecture)
 * and the three Dyson Swarm Megastructures (DysonArchitecture + DysonRenderer + entityculling.json).
 */
public final class MonumentalFusionAndDysonTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) throws IOException {
        checkFusionDimensions();
        checkDysonDimensionsAndCycles();
        checkReceiverParabolicDish();
        checkMirrorFacets();
        checkRailClearanceAndRecoil();
        checkSiloRocketKinematics();
        checkEntityCullingWhitelist();
        System.out.println("PASS: MonumentalFusionAndDysonTest (Tokamak 42x43, Ejector 48, Receiver 46x38, Silo 56, entityculling)");
    }

    private static void checkFusionDimensions() {
        check(FusionArchitecture.FUSION_CROWN_Y >= 40.0f,
            "Fusion crown must be >= 40 blocks tall, got " + FusionArchitecture.FUSION_CROWN_Y);
        check(FusionArchitecture.FUSION_TORUS_R >= 11.0f,
            "Fusion elevated plasma torus radius must be >= 11 blocks, got " + FusionArchitecture.FUSION_TORUS_R);
        check(FusionArchitecture.FUSION_OUTER_R >= 18.0f,
            "Fusion D-coil outer radius must span >= 36 blocks wide, got r=" + FusionArchitecture.FUSION_OUTER_R);
        float half=FusionArchitecture.PLASMA_BORE+.2f;
        check(FusionArchitecture.FUSION_TORUS_Y-half>FusionArchitecture.PORT_FLOOR
                        && FusionArchitecture.FUSION_TORUS_Y+half<FusionArchitecture.PORT_CEILING,
                "Plasma sheaths must be visible through the vessel ports");
        check(FusionArchitecture.FUSION_TORUS_R+half < FusionArchitecture.FUSION_OUTER_R-1.5f,
                "Plasma hits magnetic yoke");
        check(FusionArchitecture.FUSION_COIL_COUNT == 8, "Expected 8 toroidal field coil arches");
        check(FusionArchitecture.FUSION_PYLON_COUNT == 4, "Expected 4 grounded cryo-radiator pylons");
        check(7200 % FusionArchitecture.FUSION_CYCLE == 0,
            "Fusion cycle must divide 7200-tick animation clock, got " + FusionArchitecture.FUSION_CYCLE);
    }

    private static void checkMirrorFacets() {
        int n = DysonArchitecture.receiverRings();
        check(n>=5, "Dish must have enough radial subdivisions to follow the parabola");
        check(DysonArchitecture.receiverRadius(0)==DysonArchitecture.RECEIVER_DISH_INNER_R,
                "Reflector must seat on the inner collar");
        check(DysonArchitecture.receiverRadius(n-1)==DysonArchitecture.RECEIVER_DISH_R,
                "Reflector must meet the rim");
        for (int i=1; i<n; i++) {
            float r0=DysonArchitecture.receiverRadius(i-1), r1=DysonArchitecture.receiverRadius(i);
            check(r1>r0,"Inverted dish row " + i);
            float mid=(r0+r1)/2;
            float chord=(DysonArchitecture.receiverDishY(r0)+DysonArchitecture.receiverDishY(r1))/2;
            check(Math.abs(chord-DysonArchitecture.receiverDishY(mid))<.1f,"Coarse reflector row " + i);
        }
    }

    private static void checkRailClearanceAndRecoil() {
        check(DysonArchitecture.EJECTOR_CLEARANCE-.13f > 1.05f, "Sail clips the inner guide lights");
        float prev=Float.POSITIVE_INFINITY;
        for (int i=0; i<DysonArchitecture.EJECTOR_COLLAR_COUNT; i++) {
            float width=DysonArchitecture.stageWidth(i);
            check(width<prev && width>DysonArchitecture.EJECTOR_CLEARANCE+2,
                    "Yokes should narrow without closing the launch channel at " + i);
            check((i+1)*DysonArchitecture.EJECTOR_COLLAR_SPACING < DysonArchitecture.EJECTOR_LENGTH,
                    "Inductor extends beyond the muzzle");
            prev=width;
        }
        float peak=0, last=0;
        for (int i=0; i<=1000; i++) {
            float t=DysonArchitecture.EJECTOR_CYCLE*(i/1000f);
            float stroke=DysonArchitecture.feederStroke(t);
            check(stroke>=0 && stroke<.83f && Math.abs(stroke-last)<.025f, "Rough recoil at tick " + t);
            if (i<560 || i>960) check(stroke==0, "Magazine moved while docked");
            peak=Math.max(peak,stroke);
            last=stroke;
        }
        check(peak>.81f && DysonArchitecture.feederStroke(7200)==0, "Feeder cycle failed to reset");
    }

    private static void checkDysonDimensionsAndCycles() {
        // Rail Ejector
        check(DysonArchitecture.EJECTOR_LENGTH >= 44.0f,
            "Rail Ejector barrel length must be >= 44 blocks, got " + DysonArchitecture.EJECTOR_LENGTH);
        check(DysonArchitecture.EJECTOR_COLLAR_COUNT == 7, "Expected 7 accelerator ring collars on Rail Ejector");
        check(7200 % DysonArchitecture.EJECTOR_CYCLE == 0,
            "Ejector launch cycle must divide 7200, got " + DysonArchitecture.EJECTOR_CYCLE);
        float muzzleY = DysonArchitecture.ejectorMuzzleY();
        float muzzleZ = DysonArchitecture.ejectorMuzzleZ();
        check(muzzleY >= 30.0f && muzzleY <= 35.0f, "Unexpected Ejector muzzle Y: " + muzzleY);
        check(muzzleZ <= -39.0f && muzzleZ >= -43.0f, "Unexpected Ejector muzzle Z: " + muzzleZ);

        // Ray Receiver
        check(DysonArchitecture.RECEIVER_DISH_R >= 18.0f,
            "Ray Receiver dish radius must be >= 18 (36+ block span), got " + DysonArchitecture.RECEIVER_DISH_R);
        check(DysonArchitecture.RECEIVER_TOP_Y >= 44.0f,
            "Ray Receiver antenna top must be >= 44 blocks, got " + DysonArchitecture.RECEIVER_TOP_Y);
        check(DysonArchitecture.RECEIVER_FOCAL_Y >= 36.0f && DysonArchitecture.RECEIVER_FOCAL_Y < DysonArchitecture.RECEIVER_TOP_Y,
            "Ray Receiver focal chamber must sit near y=38 below antenna spire: " + DysonArchitecture.RECEIVER_FOCAL_Y);
        check(DysonArchitecture.RECEIVER_PETAL_COUNT == 12, "Expected 12 parabolic reflector petals");
        check(DysonArchitecture.RECEIVER_PYLON_COUNT == 3, "Expected 3 sweeping tripod receiver pylons");

        // Vertical Launch Silo
        check(DysonArchitecture.SILO_TOP_Y >= 54.0f,
            "Vertical Silo gantry top must be >= 54 blocks, got " + DysonArchitecture.SILO_TOP_Y);
        check(DysonArchitecture.SILO_ROCKET_HEIGHT >= 28.0f,
            "Carrier rocket must be ~30 blocks tall, got " + DysonArchitecture.SILO_ROCKET_HEIGHT);
        check(7200 % DysonArchitecture.SILO_CYCLE == 0,
            "Silo launch cycle must divide 7200, got " + DysonArchitecture.SILO_CYCLE);
    }

    private static void checkReceiverParabolicDish() {
        float prevY = DysonArchitecture.receiverDishY(DysonArchitecture.RECEIVER_DISH_INNER_R);
        check(Math.abs(prevY - DysonArchitecture.RECEIVER_DISH_INNER_Y) < 1e-4f, "Dish inner Y mismatch: " + prevY);
        for (int i = 1; i <= 32; i++) {
            float r = DysonArchitecture.RECEIVER_DISH_INNER_R
                + (DysonArchitecture.RECEIVER_DISH_R - DysonArchitecture.RECEIVER_DISH_INNER_R) * (i / 32.0f);
            float y = DysonArchitecture.receiverDishY(r);
            check(y > prevY, "Parabolic dish height must strictly increase with radius at r=" + r);
            prevY = y;
        }
        check(Math.abs(prevY - DysonArchitecture.RECEIVER_DISH_RIM_Y) < 1e-4f, "Dish rim Y mismatch: " + prevY);
    }

    private static void checkSiloRocketKinematics() {
        int cycle = DysonArchitecture.SILO_CYCLE;

        // Exact periodicity at 240-tick and 7200-tick wraparound
        float y0 = DysonArchitecture.siloRocketY(0f);
        float yCycle = DysonArchitecture.siloRocketY(cycle);
        float y7200 = DysonArchitecture.siloRocketY(7200f);
        check(Math.abs(y0 - DysonArchitecture.SILO_PAD_Y) < 1e-4f, "Rocket must start on launch pad y=11, got " + y0);
        check(Math.abs(y0 - yCycle) < 1e-4f && Math.abs(y0 - y7200) < 1e-4f,
            "Silo rocket wraparound discontinuity: " + y0 + " / " + yCycle + " / " + y7200);

        // Seamless C0/C1 continuity at end of reload approaching wraparound (u -> 1.0 returns to PAD_Y)
        float yAlmostEnd = DysonArchitecture.siloRocketY(cycle - 0.01f);
        check(Math.abs(yAlmostEnd - DysonArchitecture.SILO_PAD_Y) < 0.05f,
            "Reload must smoothly arrive at PAD_Y before cycle wrap, got " + yAlmostEnd);

        // Phase 1 (0.00..0.28): stationary on pad
        int liftStartTick = (int) Math.ceil(cycle * DysonArchitecture.SILO_LIFTOFF_START);
        int liftEndTick = (int) Math.floor(cycle * DysonArchitecture.SILO_LIFTOFF_END);
        for (int t = 0; t < liftStartTick; t++) {
            float y = DysonArchitecture.siloRocketY(t);
            check(Math.abs(y - DysonArchitecture.SILO_PAD_Y) < 1e-4f,
                "Rocket should remain stationary during staging at tick " + t + ", got " + y);
        }

        // Phase 2 (0.28..0.82): strictly monotonically accelerating quadratic liftoff from y=11 to y=210
        float prevY = DysonArchitecture.siloRocketY(cycle * DysonArchitecture.SILO_LIFTOFF_START);
        float prevDelta = -1f;
        check(Math.abs(prevY - DysonArchitecture.SILO_PAD_Y) < 1e-3f,
            "Liftoff must begin continuously at PAD_Y, got " + prevY);
        for (int t = liftStartTick; t < liftEndTick; t++) {
            float y = DysonArchitecture.siloRocketY(t);
            float delta = y - prevY;
            check(y > prevY, "Liftoff must strictly ascend at tick " + t + ": " + prevY + " -> " + y);
            check(delta >= prevDelta - 1e-3f, "Quadratic liftoff must accelerate monotonically at tick " + t);
            check(y >= DysonArchitecture.SILO_PAD_Y && y <= DysonArchitecture.SILO_MAX_Y + 1e-3f,
                "Liftoff Y out of bounds at tick " + t + ": " + y);
            prevY = y;
            prevDelta = delta;
        }
        float nearPeakY = DysonArchitecture.siloRocketY(cycle * DysonArchitecture.SILO_LIFTOFF_END - 0.05f);
        check(nearPeakY > 205.0f && nearPeakY <= DysonArchitecture.SILO_MAX_Y + 1e-3f,
            "Liftoff must climb near SILO_MAX_Y=210, got " + nearPeakY);

        // Phase 3 (0.82..1.00): fresh rocket smoothly elevates monotonically back from subterranean silo to PAD_Y
        float reloadPrev = DysonArchitecture.siloRocketY(cycle * DysonArchitecture.SILO_LIFTOFF_END);
        for (int t = liftEndTick + 1; t < cycle; t++) {
            float y = DysonArchitecture.siloRocketY(t);
            check(y >= reloadPrev - 1e-4f, "Subterranean reload must rise monotonically at tick " + t + ": " + reloadPrev + " -> " + y);
            check(y <= DysonArchitecture.SILO_PAD_Y + 1e-3f, "Reload must not overshoot PAD_Y at tick " + t + ": " + y);
            reloadPrev = y;
        }

        // Umbilical service swing arms retract fully before liftoff and dock back on idle/staging
        check(DysonArchitecture.siloArmSwingDeg(0f, false) == 0f, "Idle umbilical arms must be docked");
        check(DysonArchitecture.siloArmSwingDeg(0f, true) == 0f, "Staging umbilical arms must start docked");
        check(DysonArchitecture.siloArmSwingDeg(cycle * 0.30f, true) >= 50.0f,
            "Umbilical arms must be fully retracted clear of the rocket at liftoff");
    }

    private static void checkEntityCullingWhitelist() throws IOException {
        Path cfgPath = Path.of("pack/config/entityculling.json");
        check(Files.isRegularFile(cfgPath), "Missing " + cfgPath);
        var root = JsonParser.parseString(Files.readString(cfgPath, StandardCharsets.UTF_8)).getAsJsonObject();
        var list = root.getAsJsonArray("blockEntityWhitelist");
        Set<String> seen = new HashSet<>();
        for (JsonElement el : list) {
            String id = el.getAsString();
            check(seen.add(id), "Duplicate blockEntityWhitelist entry: " + id);
        }
        for (String required : new String[]{"sencly:rail_ejector", "sencly:ray_receiver", "sencly:vertical_silo"}) {
            check(seen.contains(required), "Missing required Dyson BER in entityculling.json: " + required);
        }
    }
}
