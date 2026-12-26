package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** One face projection for both the click handler and the client preview. */
final class WrenchGrid {
    static final double EDGE = .25;

    record Cell(int x, int y) {}

    static double height(BlockState state) {
        if (state.getBlock() instanceof MachineBlock machine && machine.belt)
            return MachineBlock.TRACK.max(Direction.Axis.Y);
        if (state.is(Industry.SPLITTER.get()) || state.is(Industry.PRIORITY_SPLITTER.get()) || state.is(Industry.SORTER.get()))
            return MachineBlock.FORK.max(Direction.Axis.Y);
        return 1;
    }

    private static Direction right(Direction face) {
        return face.getAxis().isHorizontal() ? face.getCounterClockWise() : Direction.EAST;
    }

    private static Direction up(Direction face) {
        return switch (face) {
            case UP -> Direction.NORTH;
            case DOWN -> Direction.SOUTH;
            default -> Direction.UP;
        };
    }

    private static Vec3 vector(Direction direction) {
        return Vec3.atLowerCornerOf(direction.getNormal());
    }

    static Cell cell(Direction face, BlockPos pos, Vec3 hit, double height) {
        Vec3 relative = hit.subtract(Vec3.atLowerCornerOf(pos).add(.5, height / 2, .5));
        double u = .5 + relative.dot(vector(right(face)));
        double v = .5 + relative.dot(vector(up(face))) / (face.getAxis().isHorizontal() ? height : 1);
        return new Cell(band(u), band(v));
    }

    static Cell cell(Direction face, BlockPos pos, Vec3 hit) {
        return cell(face, pos, hit, 1);
    }

    private static int band(double value) {
        // Ignore tiny float/double discrepancies between the local hit and the wire hit.
        double epsilon = 1.0e-6;
        return value < EDGE - epsilon ? 0 : value > 1 - EDGE + epsilon ? 2 : 1;
    }

    static Direction target(Direction face, Cell c) {
        boolean side = face.getAxis().isHorizontal();
        if (c.x() == 1) {
            if (c.y() == 1) return side ? face : null;
            return side ? null : c.y() == 2 ? up(face) : up(face).getOpposite();
        }
        if (c.y() != 1) return side ? face.getOpposite() : null;
        return c.x() == 2 ? right(face) : right(face).getOpposite();
    }

    static Vec3 point(Direction face, BlockPos pos, double u, double v, double lift, double height) {
        boolean side = face.getAxis().isHorizontal();
        return Vec3.atLowerCornerOf(pos).add(.5, height / 2, .5)
            .add(vector(face).scale((side ? .5 : height / 2) + lift))
            .add(vector(right(face)).scale(u - .5))
            .add(vector(up(face)).scale((v - .5) * (side ? height : 1)));
    }

    static Vec3 point(Direction face, BlockPos pos, double u, double v, double lift) {
        return point(face, pos, u, v, lift, 1);
    }
}
