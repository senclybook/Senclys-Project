package plan.sencly;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

public final class BeamShapeTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        // Verify unprojectNdc maps any (ndcX, ndcY) across arbitrary world FOV, aspect ratio, depth, and camera orientation
        // back to the exact same screen pixel (< 1e-4 NDC error) when transformed by worldProjection * worldModelView.
        float[] fovs = {50f, 70f, 90f, 110f};
        float[] aspects = {4f / 3f, 16f / 9f, 21f / 9f};
        float[] depths = {0.08f, 0.25f, 0.55f};
        float[][] angles = {{0f, 0f}, {45f, -35f}, {-130f, 78f}, {179f, -85f}};
        float[][] ndcs = {{0.275f, -0.311f}, {-0.275f, -0.311f}, {0.42f, -0.58f}, {0f, 0f}};

        int cases = 0;
        for (float fov : fovs) {
            for (float aspect : aspects) {
                Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(fov), aspect, 0.05f, 512f);
                for (float[] ang : angles) {
                    Matrix4f mv = new Matrix4f()
                        .rotateX((float) Math.toRadians(ang[1]))
                        .rotateY((float) Math.toRadians(ang[0]))
                        .translate(0.02f, -0.015f, 0.01f); // simulate view bobbing
                    for (float depth : depths) {
                        for (float[] ndc : ndcs) {
                            Vec3 rel = BeamShape.unprojectNdc(ndc[0], ndc[1], depth, mv, proj);
                            Vector4f clip = new Vector4f((float) rel.x, (float) rel.y, (float) rel.z, 1.0f);
                            mv.transform(clip);
                            proj.transform(clip);
                            check(clip.w > 0f, "projected point behind camera");
                            float gotX = clip.x / clip.w;
                            float gotY = clip.y / clip.w;
                            check(Math.abs(gotX - ndc[0]) < 1e-4f && Math.abs(gotY - ndc[1]) < 1e-4f,
                                "NDC mismatch fov=" + fov + " aspect=" + aspect + " expected=(" + ndc[0] + "," + ndc[1]
                                    + ") got=(" + gotX + "," + gotY + ")");
                            cases++;
                        }
                    }
                }
            }
        }
        System.out.println("PASS: BeamShapeTest (" + cases + " FOV/aspect/pitch/bob round-trip projections exact < 1e-4 NDC)");
    }
}
