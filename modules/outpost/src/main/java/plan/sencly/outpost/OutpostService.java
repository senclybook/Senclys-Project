package plan.sencly.outpost;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import plan.sencly.Route;
import plan.sencly.Sencly;
import static plan.sencly.Sencly.tell;

/** Outpost route management, copper-sheet logistics supply, and active raid orchestration. */
public final class OutpostService {
    private OutpostService() {}

    public static Raid active(Route r) {
        return r.activeRaid instanceof Raid raid ? raid : null;
    }

    public static String status(Route r) {
        String a = r.home == null ? "用调度器右键木桶设立母港" : "母港 " + r.home.toShortString();
        String b = r.front == null ? (r.home == null ? "" : "  /  在水平距离 48～80 格处选前哨") : "  /  前哨 " + r.front.toShortString();
        return a + b + "  /  胜场 " + r.wins + (active(r) == null ? "" : "  /  防守中");
    }

    public static void interact(Route r, ServerPlayer p, BlockPos pos, boolean shift) {
        ServerLevel level = p.serverLevel();
        if (!level.dimension().equals(Level.OVERWORLD)) {
            tell(p, "前哨与母港航线仅可在主世界设置。");
            return;
        }
        if (p.isSpectator() || !p.mayBuild() || !level.mayInteract(p, pos)) {
            tell(p, "此区域受保护，无法修改站点。");
            return;
        }
        boolean atHome = pos.equals(r.home), atFront = pos.equals(r.front);
        Raid current = active(r);
        if (current != null) {
            if (shift && (atFront || atHome)) current.finish(level, r, "防守已中止。", false);
            else tell(p, status(r));
            return;
        }
        if (shift) {
            if (!atHome && !atFront) { tell(p, "仅可解除已绑定的站点。"); return; }
            if (atHome) r.home = null;
            r.front = null;
            r.setDirty();
            tell(p, atHome ? "航线已解除，木桶和库存保留。" : "前哨已解除，可换址重建。");
        } else if (r.home == null) {
            r.home = pos;
            r.setDirty();
            tell(p, "母港上线！把铜板放进这个桶，再在 48～80 格外的平地设前哨。");
        } else if (atHome) {
            tell(p, status(r));
        } else if (r.front == null) {
            double d = Math.hypot(pos.getX() - r.home.getX(), pos.getZ() - r.home.getZ());
            if (d < 48 || d > 80) { tell(p, "水平距离需为 48～80 格，当前约 " + Math.round(d) + " 格。"); return; }
            r.front = pos;
            r.setDirty();
            tell(p, "前哨上线！先存好铜板，再用调度器右键前哨开启三波防守。潜行点选可解绑。");
        } else if (atFront) {
            if (level.getDifficulty() == Difficulty.PEACEFUL) { tell(p, "防守需要简单或更高难度。"); return; }
            if (!Raid.canDeploy(level, r.front)) { tell(p, "前哨附近没有落点。请换到周围 16 格较平坦的地面。"); return; }
            if (!takePlate(r, level)) { tell(p, "两站均无可用铜板。请给前哨补货，或检查母港是否在加载范围内。"); return; }
            r.activeRaid = new Raid(r.front);
            tell(p, "防守启动！请留在前哨 40 格内。护盾上限 3，缺货时可直接往前哨木桶补铜板。");
        } else tell(p, status(r) + "。潜行右键原前哨可解绑。");
    }

    static boolean takePlate(Route r, ServerLevel level) {
        for (BlockPos pos : new BlockPos[]{r.front, r.home}) {
            if (pos == null || !level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)) continue;
            for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
                if (barrel.getItem(slot).is(Sencly.createItem("copper_sheet"))) {
                    barrel.removeItem(slot, 1);
                    barrel.setChanged();
                    if (r.front != null) {
                        level.sendParticles(ParticleTypes.END_ROD, r.front.getX() + 0.5, r.front.getY() + 1.2, r.front.getZ() + 0.5, 7, 0.35, 0.1, 0.35, 0.02);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean missing(ServerLevel level, BlockPos pos) {
        return pos != null && level.hasChunkAt(pos) && !level.getBlockState(pos).is(Blocks.BARREL);
    }

    public static void tick(Route r, ServerLevel level) {
        if (r.home == null) return;
        Raid current = active(r);
        if (missing(level, r.home) || missing(level, r.front)) {
            if (current != null) current.finish(level, r, "站点被移除，防守中止。", false);
            if (missing(level, r.home)) r.home = null;
            r.front = null;
            r.setDirty();
            for (ServerPlayer p : level.players()) tell(p, "站点已移除。" + status(r));
            return;
        }
        if (level.getGameTime() % 20 == 0) {
            for (BlockPos pos : new BlockPos[]{r.home, r.front}) {
                if (pos != null && level.hasChunkAt(pos))
                    level.sendParticles(pos == r.home ? ParticleTypes.WAX_OFF : ParticleTypes.WAX_ON,
                        pos.getX() + 0.5, pos.getY() + 1.22, pos.getZ() + 0.5, 4, 0.23, 0.1, 0.23, 0.12);
            }
        }
        if (current != null) current.tick(level, r);
    }
}
