package plan.sencly;

import plan.sencly.multiblock.LandmarkModules;
import plan.sencly.multiblock.LandmarkShapes;

/**
 * Pure-Java offline verification for Sencly's Monumental Gravitational Singularity Accelerator
 * dimensions, concentric clearances, Keplerian animation periodicity, and companion obelisk spires.
 */
public final class MonumentalSingularityTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        checkMonumentalDimensions();
        checkConcentricClearances();
        checkDiskAndJetPhysics();
        checkPlinthAndObeliskClearance();
        System.out.println("PASS: MonumentalSingularityTest (114-block crown, 86-block span, 73-block ring, 12.4-block horizon, 170-block jets, obelisk clearance)");
    }

    private static void checkMonumentalDimensions() {
        check(SingularityArchitecture.CORE_Y == 56.0f,
            "Expected elevated CORE_Y == 56.0, got " + SingularityArchitecture.CORE_Y);
        check(SingularityArchitecture.RING_OUTER_R >= 35.0f,
            "Expected RING_OUTER_R >= 35.0, got " + SingularityArchitecture.RING_OUTER_R);
        check(SingularityArchitecture.RING_INNER_R >= 29.0f
            && SingularityArchitecture.RING_OUTER_R > SingularityArchitecture.RING_INNER_R,
            "Invalid colossal ring radii: inner=" + SingularityArchitecture.RING_INNER_R
                + " outer=" + SingularityArchitecture.RING_OUTER_R);
        check(SingularityArchitecture.RING_HALF_THICKNESS * 2.0f >= 7.0f,
            "Expected ring thickness >= 7.0 blocks, got " + (SingularityArchitecture.RING_HALF_THICKNESS * 2.0f));
        check(SingularityArchitecture.CROWN_TOP_Y >= 110.0f,
            "Expected CROWN_TOP_Y >= 110.0, got " + SingularityArchitecture.CROWN_TOP_Y);
        check(SingularityArchitecture.CROWN_TOP_Y > SingularityArchitecture.CORE_Y + SingularityArchitecture.RING_OUTER_R,
            "Polar collector crown must rise above top of colossal ring");
        check(SingularityArchitecture.BUTTRESS_OUTER_X * 2.0f >= 84.0f,
            "Expected total lateral span >= 84 blocks, got " + (SingularityArchitecture.BUTTRESS_OUTER_X * 2.0f));
        check(SingularityArchitecture.BUTTRESS_TOP_Y >= 72.0f,
            "Expected buttress exhaust stacks >= 72 blocks, got " + SingularityArchitecture.BUTTRESS_TOP_Y);
        check(SingularityArchitecture.HORIZON >= 6.0f,
            "Expected HORIZON >= 6.0, got " + SingularityArchitecture.HORIZON);
        check(SingularityArchitecture.OBELISK_SPIRE_TOP_Y >= 24.0f,
            "Expected OBELISK_SPIRE_TOP_Y >= 24.0, got " + SingularityArchitecture.OBELISK_SPIRE_TOP_Y);
    }

    private static void checkConcentricClearances() {
        float ringOuter = SingularityArchitecture.RING_OUTER_R;
        float ringInner = SingularityArchitecture.RING_INNER_R;
        float diskOuter = SingularityArchitecture.DISK_OUTER_R;
        float diskInner = SingularityArchitecture.DISK_INNER_R;
        float lensOuter = SingularityArchitecture.LENS_OUTER_R;
        float lensInner = SingularityArchitecture.LENS_INNER_R;
        float horizon = SingularityArchitecture.HORIZON;

        check(ringOuter > ringInner && ringInner > diskOuter && diskOuter > diskInner && diskInner > horizon,
            "Expected ringOuter > ringInner > diskOuter > diskInner > horizon");
        check(lensInner > horizon && lensOuter > lensInner && lensOuter >= 11.0f,
            "Expected Einstein lensing halo cleanly outside event horizon up to >= 11 blocks");

        // 3 nested gimbals strictly increasing, clearing horizon/lens inside and colossal ring/emitters outside
        float[] gimbals = SingularityArchitecture.GIMBAL_RADII;
        check(gimbals.length == 3, "Expected exactly 3 nested gimbals");
        check(gimbals[0] > lensOuter, "Innermost gimbal must clear outer Einstein lensing corona");
        check(gimbals[0] < gimbals[1] && gimbals[1] < gimbals[2], "Gimbals must be strictly nested");
        check(gimbals[2] + 0.76f < 28.10f && gimbals[2] + 0.76f < ringInner,
            "Outermost gimbal clamp must clear axial emitter cannon muzzle and ring inner wall");
    }

    private static void checkDiskAndJetPhysics() {
        float[] edges = SingularityArchitecture.DISK_EDGES;
        float[] spin = SingularityArchitecture.DISK_SPIN;
        check(edges.length == 6 && spin.length == 5, "Expected 5-band relativistic accretion disc");
        check(edges[0] == SingularityArchitecture.DISK_INNER_R && edges[5] == SingularityArchitecture.DISK_OUTER_R,
            "Disk edge bounds must match DISK_INNER_R and DISK_OUTER_R");
        for (int i = 0; i < spin.length; i++) {
            check(edges[i] < edges[i + 1], "Disk edges must be strictly increasing at band " + i);
            if (i > 0) {
                check(spin[i] < spin[i - 1], "Keplerian angular velocity must decrease outward at band " + i);
            }
            float revs = 7200.0f * spin[i] / 360.0f;
            check(Math.abs(revs - Math.round(revs)) < 1e-4f,
                "Disk band " + i + " spin must divide 7200-tick clock seamlessly, revs=" + revs);
        }

        // Twin 160+ block relativistic polar jets reaching y = 136+ high into the sky
        check(SingularityArchitecture.JET_LENGTH * 2.0f >= 160.0f,
            "Twin relativistic jets must span >= 160 blocks");
        check(SingularityArchitecture.jetUpperTipY() >= 136.0f,
            "Upper relativistic polar jet must reach >= y=136, got " + SingularityArchitecture.jetUpperTipY());
    }

    private static void checkPlinthAndObeliskClearance() {
        float plinthTop = SingularityArchitecture.PLINTH_TOP_Y;
        check(plinthTop == 20.0f, "Physical plinth top datum must remain y=20");
        check(SingularityArchitecture.CHAMBER_Y == LandmarkShapes.RING_Y + 0.5f,
            "Lower siphon nexus must align with physical RING_Y chamber");

        // Elevated core & inner ring cavity clear physical 23x23x20 plinth cleanly
        check(SingularityArchitecture.CORE_Y - SingularityArchitecture.HORIZON > plinthTop + 25.0f,
            "Elevated event horizon must float high above physical plinth");
        check(SingularityArchitecture.CORE_Y - SingularityArchitecture.RING_INNER_R > plinthTop + 5.0f,
            "Colossal ring inner aperture must clear physical plinth top y=20 by > 5 blocks");

        // At physical cardinal plinth crowns (x = +-6, y = 20), main outer ceramic armor (r = 35.8) clears y = 20
        float ringYAtPlinthCrown = SingularityArchitecture.CORE_Y - (float) Math.sqrt(35.8f * 35.8f - 6.0f * 6.0f);
        check(ringYAtPlinthCrown > plinthTop,
            "Colossal ring outer hull must clear physical plinth cardinal crowns at x=+-6, got y=" + ringYAtPlinthCrown);

        // Companion calibration obelisk spires rise off y=6 physical obelisks and clear both ring and buttresses
        check(LandmarkModules.RING.size() == 2, "Expected 2 companion calibration obelisk sockets");
        for (var socket : LandmarkModules.RING) {
            int sx = socket.foot().x();
            float tipX = SingularityArchitecture.obeliskTipX(sx);
            check(Math.abs(tipX) > Math.abs(sx) && Math.abs(tipX) < 34.0f,
                "Swept obelisk spire tip must sit cleanly between plinth and buttress towers: x=" + tipX);
            check(Math.signum(tipX) == Math.signum(sx), "Obelisk tip must sweep outward on its own side");
        }
        check(SingularityArchitecture.obeliskTipRadiusFromCore() > SingularityArchitecture.RING_OUTER_R + 1.0f,
            "Obelisk spire tip must clear colossal ring outer radius by > 1 block, got r="
                + SingularityArchitecture.obeliskTipRadiusFromCore());
    }
}
