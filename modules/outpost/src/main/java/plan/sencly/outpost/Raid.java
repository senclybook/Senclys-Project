package plan.sencly.outpost;

import java.util.ArrayList;
import java.util.List;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import plan.sencly.Route;
import plan.sencly.Sencly;
import static plan.sencly.Sencly.tell;

/** Each tick here represents five server ticks. Only mission-owned entities are ever removed. */
public final class Raid {
    public static final String TAG = "sencly.outpost";
    static final int[] WAVES = {2, 3, 4};
    static final int[] SURGE = {3, 4, 5, 6, 8};
    private final UUID commander;
    public final boolean surge;
    public int shots, spent, breaches, plates = 1;
    final List<ArcSentry.Battery> sentries = new ArrayList<>();
    final BlockPos front;
    public final List<Skimmer> mobs = new ArrayList<>();
    public int wave = 0, hull = 3, shield = 1, ticks = 0, delay = 40, lifetime = 0;
    boolean shortage;

    Raid(BlockPos front, boolean surge, UUID commander) {
        this.front = front;
        this.surge = surge;
        this.commander = commander;
    }

    int[] waves() { return surge ? SURGE : WAVES; }

    static List<ArcSentry.Battery> scan(ServerLevel level, BlockPos front) {
        var sentries = new ArrayList<ArcSentry.Battery>();
        int x=front.getX(), z=front.getZ(), radius=ArcSentry.RADIUS;
        for (int cx=(x-radius)>>4;cx<=(x+radius)>>4;cx++) for (int cz=(z-radius)>>4;cz<=(z+radius)>>4;cz++) {
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if (chunk == null || !level.shouldTickBlocksAt(ChunkPos.asLong(cx,cz))) continue;
            for (var pos:chunk.getBlockEntitiesPos()) {
                if (pos.distSqr(front) > radius*radius || !chunk.getBlockState(pos).is(ArcSentry.BLOCK.get())) continue;
                if (chunk.getBlockEntity(pos,LevelChunk.EntityCreationType.CHECK) instanceof ArcSentry.Battery be)
                    sentries.add(be);
            }
        }
        sentries.sort(Comparator.comparing(ArcSentry.Battery::getBlockPos));
        return sentries;
    }

    private void defend(ServerLevel level) {
        if (sentries.isEmpty()) return;
        var center = Vec3.atCenterOf(front);
        mobs.sort(Comparator.comparingDouble(h -> h.position().distanceToSqr(center)));
        for (var sentry:sentries) {
            if (level.shouldTickBlocksAt(ChunkPos.asLong(sentry.getBlockPos())) && sentry.engage(level,this)) shots++;
        }
    }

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

    List<BlockPos> approach(ServerLevel level) {
        var result = new ArrayList<BlockPos>();
        int n = waves()[wave];
        for (int i = 0; i < n; i++) {
            BlockPos start = null;
            for (int j = 0; j < 16; j++) {
                BlockPos candidate = locate(level, front, ((wave+1)*3 + 16*i/n + j) % 16);
                if (candidate == null) continue;
                if (start == null) start = candidate;
                if (!result.contains(candidate)) { start = candidate; break; }
            }
            if (start == null) break;
            result.add(start);
        }
        return result;
    }

    void spawn(ServerLevel level) {
        var sites = approach(level);
        wave++;
        for (int i = 0; i < sites.size(); i++) {
            var start = sites.get(i);
            Skimmer h = Skimmer.TYPE.get().create(level);
            if (h == null) continue;
            h.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);
            h.addTag(TAG);
            boolean leader = surge && wave == SURGE.length && i == 0;
            boolean guard = surge && wave >= 3 && i % 3 == 0;
            boolean runner = surge && wave >= 2 && !guard && (i & 1) == 1;
            double speed = leader ? .145 : guard ? .16 : runner ? .235 : .18;
            int health = leader ? 56 : guard ? 26 : 8;
            h.model(leader?Skimmer.LEADER:guard?Skimmer.GUARD:runner?Skimmer.RUNNER:Skimmer.PATROL);
            if (leader) {
                h.setCustomName(Component.literal("领队机  /  破晓"));
                h.setCustomNameVisible(true);
            }
            h.setYRot((float)Math.toDegrees(Math.atan2(start.getX()-front.getX(),front.getZ()-start.getZ())));
            h.setYBodyRot(h.getYRot());
            h.setPersistenceRequired();
            h.setCanPickUpLoot(false);
            h.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
            h.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
            h.setHealth(health);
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
        if (r.activeRaid != this) return;
        var players = nearby(level);
        if (players.isEmpty() || level.getDifficulty() == Difficulty.PEACEFUL) {
            finish(level, r, "防守已停止。请在非和平难度下留在前哨 40 格内。", false);
            return;
        }
        if (ticks % 4 == 0 || lifetime == 120) {
            sentries.clear();
            sentries.addAll(scan(level,front));
        }
        if (++ticks % 16 == 0 && shield < 3) {
            shortage = !OutpostService.takePlate(r, level);
            if (!shortage) { shield++; plates++; }
        }
        if (delay > 0) {
            if (delay <= 12 && delay % 4 == 0) for (var entry : approach(level))
                level.sendParticles(ParticleTypes.FLAME,entry.getX()+.5,entry.getY()+.12,entry.getZ()+.5,10,.2,.12,.2,.015);
            if (--delay == 0) {
                spawn(level);
                if (mobs.isEmpty()) { finish(level, r, "没有可用落点，请换到平地。", false); return; }
                level.playSound(null,front,net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(),
                    net.minecraft.sounds.SoundSource.BLOCKS,1.0f,surge ? .65f : 1.1f);
            }
        } else {
            defend(level);
            for (var it = mobs.iterator(); it.hasNext(); ) {
                Skimmer h = it.next();
                if (!h.isAlive()) { it.remove(); continue; }
                if (h.position().distanceToSqr(Vec3.atCenterOf(front)) <= 2.25 * 2.25) {
                    breaches++;
                    if (shield > 0) shield--; else hull--;
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, h.getX(), h.getY() + 1, h.getZ(), 14, 0.4, 0.4, 0.4, 0.2);
                    h.discard();
                    it.remove();
                } else if (ticks % 4 == 0 || h.getNavigation().isDone()) {
                    h.getNavigation().moveTo(front.getX() + 0.5, front.getY() + 1, front.getZ() + 0.5, 1.0);
                }
            }
            if (hull <= 0) { finish(level, r, "前哨停机。站点保留，补充铜板后可重试。", false); return; }
            if (--lifetime == 0) {
                if (surge && !mobs.isEmpty()) {
                    finish(level,r,"强潮超时。剩余敌人已撤离，检查炮塔射界和补给再试。",false);
                    return;
                }
                clear();
            }
            if (mobs.isEmpty()) {
                if (wave == waves().length) {
                    finish(level, r, surge ? "五波强潮已守住！回收 3 枚星核碎片。" : "三波已守住！回收 1 星核碎片，可辊压或合成。", true);
                    return;
                }
                delay = 36;
            }
        }
        DefenseNet.live(level,r,this,players);
    }

    void clear() {
        mobs.forEach(h -> { if (h.isAlive()) h.discard(); });
        mobs.clear();
    }

    void finish(ServerLevel level, Route r, String message, boolean won) {
        if (r.activeRaid != this) return;
        clear();
        String line = (surge ? "强潮" : "常规") + (won ? "守住" : "中断") + "  ·  " + wave + " 波  /  "
            + shots + " 发  /  漏过 " + breaches + "  /  " + plates + " 铜板";
        if (OutpostService.storage(level,front) instanceof Relay.Station station) station.record(line);
        DefenseNet.finish(level,r,this,line,won);
        sentries.clear();
        r.activeRaid = null;
        Relay.refresh(level,r,front);
        if (won) {
            r.wins++;
            r.setDirty();
            var winners = nearby(level);
            for(var player:winners)if(!player.isSpectator()&&player.isAlive())
                plan.sencly.research.Research.record(level,plan.sencly.research.Research.teamId(player),"defense");
            if (!winners.isEmpty()) {
                var recipient = winners.stream().filter(p -> p.getUUID().equals(commander)).findFirst().orElse(winners.getFirst());
                Sencly.give(recipient, new ItemStack(Sencly.CORE.get(), surge ? 3 : 1));
                if (surge) {
                    for(var player:winners)if(!player.isSpectator()&&player.isAlive())
                        plan.sencly.research.Research.record(level,plan.sencly.research.Research.teamId(player),"stormbreak");
                    var proof = level.getServer().getAdvancements().get(ResourceLocation.parse("sencly_outpost:stormbreak"));
                    if (proof != null) for (var player : winners) player.getAdvancements().award(proof,"held");
                }
            }
            level.sendParticles(ParticleTypes.FIREWORK, front.getX() + 0.5, front.getY() + 1.5, front.getZ() + 0.5, 45, 0.6, 0.5, 0.6, 0.16);
        }
        for (ServerPlayer p : level.players()) if (p.getUUID().equals(commander) || p.distanceToSqr(Vec3.atCenterOf(front)) <= 40*40) tell(p, message);
    }
}
