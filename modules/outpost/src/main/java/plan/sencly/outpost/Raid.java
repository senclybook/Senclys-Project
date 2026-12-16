package plan.sencly.outpost;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import plan.sencly.Route;
import plan.sencly.Sencly;
import static plan.sencly.Sencly.tell;

/** Each tick here represents five server ticks. Only mission-owned entities are ever removed. */
public final class Raid {
    public static final String TAG = "sencly.outpost";
    static final int[] WAVES = {2, 3, 4};
    final BlockPos front;
    final ServerBossEvent bar = new ServerBossEvent(Component.literal("星潮将至"),
        BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_6);
    public final List<Husk> mobs = new ArrayList<>();
    public int wave = 0, hull = 3, shield = 1, ticks = 0, delay = 40, lifetime = 0;
    boolean shortage;

    Raid(BlockPos front) { this.front = front; }

    static BlockPos locate(ServerLevel level, BlockPos front, int index) {
        double angle = index * Math.PI / 8;
        BlockPos axis = front.offset((int) Math.round(Math.cos(angle) * 14), 0, (int) Math.round(Math.sin(angle) * 14));
        if (!level.hasChunkAt(axis) || !level.getWorldBorder().isWithinBounds(axis)) return null;
        for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) {
            BlockPos pos = axis.above(dy);
            if (level.getBlockState(pos.below()).isCollisionShapeFullBlock(level, pos.below()) &&
                level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())) return pos;
        }
        return null;
    }

    static boolean canDeploy(ServerLevel level, BlockPos pos) {
        for (int i = 0; i < 16; i++) if (locate(level, pos, i) != null) return true;
        return false;
    }

    void spawn(ServerLevel level) {
        int n = WAVES[wave++];
        for (int i = 0; i < n; i++) {
            BlockPos start = null;
            for (int j = 0; j < 16 && start == null; j++) start = locate(level, front, (wave * 3 + 16 * i / n + j) % 16);
            if (start == null) break;
            Husk h = EntityType.HUSK.create(level);
            if (h == null) continue;
            h.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);
            h.addTag(TAG);
            h.setCustomName(Component.literal("潮汐侵入者  " + wave));
            h.setPersistenceRequired();
            h.setGlowingTag(true);
            h.setCanPickUpLoot(false);
            h.goalSelector.removeAllGoals(g -> true);
            h.targetSelector.removeAllGoals(g -> true);
            h.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0);
            h.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.18);
            h.getAttribute(Attributes.MAX_HEALTH).setBaseValue(8);
            h.setHealth(8);
            if (level.addFreshEntity(h)) mobs.add(h);
        }
        lifetime = 120;
        delay = 0;
    }

    List<ServerPlayer> nearby(ServerLevel level) {
        return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() &&
            p.position().distanceToSqr(Vec3.atCenterOf(front)) <= 40 * 40).toList();
    }

    public void tick(ServerLevel level, Route r) {
        var players = nearby(level);
        if (players.isEmpty() || level.getDifficulty() == Difficulty.PEACEFUL) {
            finish(level, r, "防守已停止。请在非和平难度下留在前哨 40 格内。", false);
            return;
        }
        for (ServerPlayer p : List.copyOf(bar.getPlayers())) if (!players.contains(p)) bar.removePlayer(p);
        for (ServerPlayer p : players) if (!bar.getPlayers().contains(p)) bar.addPlayer(p);
        if (++ticks % 16 == 0 && shield < 3) {
            shortage = !OutpostService.takePlate(r, level);
            if (!shortage) shield++;
        }
        if (delay > 0) {
            if (--delay == 0) {
                spawn(level);
                if (mobs.isEmpty()) { finish(level, r, "没有可用落点，请换到平地。", false); return; }
                for (ServerPlayer p : players) tell(p, "第 " + wave + " 波抵达，拦下 " + mobs.size() + " 名侵入者！");
            }
        } else {
            for (var it = mobs.iterator(); it.hasNext(); ) {
                Husk h = it.next();
                if (!h.isAlive()) { it.remove(); continue; }
                if (h.position().distanceToSqr(Vec3.atCenterOf(front)) <= 2.25 * 2.25) {
                    if (shield > 0) shield--; else hull--;
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, h.getX(), h.getY() + 1, h.getZ(), 14, 0.4, 0.4, 0.4, 0.2);
                    h.discard();
                    it.remove();
                } else if (ticks % 4 == 0 || h.getNavigation().isDone()) {
                    h.getNavigation().moveTo(front.getX() + 0.5, front.getY() + 1, front.getZ() + 0.5, 1.0);
                }
            }
            if (hull <= 0) { finish(level, r, "前哨停机。站点保留，补充铜板后可重试。", false); return; }
            if (--lifetime == 0) clear();
            if (mobs.isEmpty()) {
                if (wave == WAVES.length) { finish(level, r, "三波已守住！回收 1 星核碎片，可辊压或合成。", true); return; }
                delay = 36;
            }
        }
        bar.setProgress((hull + shield) / 6f);
        bar.setColor(shortage ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.BLUE);
        String phase = delay > 0 ? "第 " + (wave + 1) + " 波 · " + ((delay + 3) / 4) + " 秒" : "第 " + wave + "/3 波 · 剩余 " + mobs.size();
        bar.setName(Component.literal(phase + "  |  护盾 " + shield + "  耐久 " + hull + (shortage ? "  缺铜板" : "")));
    }

    void clear() {
        mobs.forEach(h -> { if (h.isAlive()) h.discard(); });
        mobs.clear();
    }

    void finish(ServerLevel level, Route r, String message, boolean won) {
        clear();
        bar.removeAllPlayers();
        r.activeRaid = null;
        if (won) {
            r.wins++;
            r.setDirty();
            var winners = nearby(level);
            if (!winners.isEmpty()) Sencly.give(winners.getFirst(), new ItemStack(Sencly.CORE.get()));
            level.sendParticles(ParticleTypes.FIREWORK, front.getX() + 0.5, front.getY() + 1.5, front.getZ() + 0.5, 45, 0.6, 0.5, 0.6, 0.16);
        }
        for (ServerPlayer p : level.players()) tell(p, message);
    }
}
