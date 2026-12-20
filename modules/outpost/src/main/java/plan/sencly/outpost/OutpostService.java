package plan.sencly.outpost;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.Level;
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
        String a = r.home == null ? "用调度器右键航路基站或木桶设立母港" : "母港 " + r.home.toShortString();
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
        if (!level.hasChunkAt(pos) || storage(level,pos) == null) {
            tell(p, "请对准航路基站或木桶。");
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
            var oldFront = r.front;
            if (atHome) r.home = null;
            r.front = null;
            Relay.refresh(level,r,pos);
            Relay.refresh(level,r,oldFront);
            r.setDirty();
            tell(p, atHome ? "航线已解除，站点和库存保留。" : "前哨已解除，可换址重建。");
        } else if (r.home == null) {
            r.home = pos;
            Relay.refresh(level,r,pos);
            r.setDirty();
            tell(p, "母港上线！把铜板放进这里，再在 48～80 格外的平地设前哨。");
        } else if (atHome) {
            tell(p, status(r));
        } else if (r.front == null) {
            double d = Math.hypot(pos.getX() - r.home.getX(), pos.getZ() - r.home.getZ());
            if (d < 48 || d > 80) { tell(p, "水平距离需为 48～80 格，当前约 " + Math.round(d) + " 格。"); return; }
            r.front = pos;
            plan.sencly.research.Research.record(level,plan.sencly.research.Research.teamId(p),"front_online");
            Relay.refresh(level,r,pos);
            r.setDirty();
            tell(p, level.getBlockEntity(pos) instanceof Relay.Station
                ? "前哨上线。放入铜板，再用调度器右键查看雷达和作战方案。潜行点选可解绑。"
                : "前哨上线。调度器右键启动三波，副手持星核则开启五波强潮。潜行点选可解绑。");
        } else if (atFront) {
            if (level.getBlockEntity(pos) instanceof Relay.Station) DefenseNet.open(p,r);
            else start(p,r,p.getOffhandItem().is(Sencly.CORE.get()));
        } else tell(p, status(r) + "。潜行右键原前哨可解绑。");
    }

    static void start(ServerPlayer p, Route route, boolean surge) {
        var level = p.serverLevel();
        if (active(route) != null || route.home == null || route.front == null) return;
        if (level.getDifficulty() == Difficulty.PEACEFUL) { tell(p, "防守需要简单或更高难度。"); return; }
        if (missing(level,route.home) || storage(level,route.front) == null) { tell(p, "航线已断开。请重新绑定站点。"); return; }
        if (surge && !p.getOffhandItem().is(Sencly.CORE.get())) { tell(p, "副手持星核碎片才能激活强潮。"); return; }
        if (!Raid.canDeploy(level,route.front)) { tell(p, "附近没有落点，请在前哨周围 14 格留出平地。"); return; }
        if (!takePlate(route,level)) { tell(p, "两站缺铜板。请给前哨补货，或检查母港是否在加载范围内。"); return; }
        route.activeRaid = new Raid(route.front,surge,p.getUUID());
        Relay.refresh(level,route,route.front);
        DefenseNet.invalidate(level);
        tell(p, surge ? "强潮启动。星核保留，每波 30 秒内肃清来敌。请留在前哨 40 格内。"
            : "防守启动。请留在前哨 40 格内，护盾不足时可给站点补铜板。");
    }

    static Container storage(ServerLevel level, BlockPos pos) {
        if (pos == null || !level.hasChunkAt(pos)) return null;
        var be = level.getBlockEntity(pos);
        if (be instanceof BarrelBlockEntity barrel) return barrel;
        if (be instanceof Relay.Station relay) return relay;
        return null;
    }

    static int plates(ServerLevel level, BlockPos pos) {
        Container inventory = storage(level,pos);
        return inventory == null ? 0 : inventory.countItem(Sencly.createItem("copper_sheet"));
    }

    static boolean takePlate(Route r, ServerLevel level) {
        for (BlockPos pos : new BlockPos[]{r.front, r.home}) {
            Container barrel = storage(level,pos);
            if (barrel == null) continue;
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
        return pos != null && level.hasChunkAt(pos) && storage(level,pos) == null;
    }

    public static void tick(Route r, ServerLevel level) {
        DefenseNet.tick(level,r);
        if (r.home == null) return;
        Raid current = active(r);
        if (missing(level, r.home) || missing(level, r.front)) {
            if (current != null) current.finish(level, r, "站点被移除，防守中止。", false);
            var oldFront = r.front;
            if (missing(level, r.home)) r.home = null;
            r.front = null;
            Relay.refresh(level,r,oldFront);
            r.setDirty();
            for (ServerPlayer p : level.players()) tell(p, "站点已移除。" + status(r));
            return;
        }
        if (level.getGameTime() % 20 == 0) {
            for (BlockPos pos : new BlockPos[]{r.home, r.front}) {
                if (pos != null && level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof BarrelBlockEntity)
                    level.sendParticles(pos == r.home ? ParticleTypes.WAX_OFF : ParticleTypes.WAX_ON,
                        pos.getX() + 0.5, pos.getY() + 1.22, pos.getZ() + 0.5, 4, 0.23, 0.1, 0.23, 0.12);
            }
        }
        if (current != null) current.tick(level, r);
    }
}
