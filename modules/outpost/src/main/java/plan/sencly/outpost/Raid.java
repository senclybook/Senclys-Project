package plan.sencly.outpost;

import static plan.sencly.Words.tr;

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
    static final int[] WAVES = RaidForecast.WAVES;
    static final int[] SURGE = RaidForecast.SURGE;
    private final UUID commander;
    public final boolean surge, offworld;
    public int shots, spent, breaches, plates = 1;
    final List<ArcSentry.Battery> sentries = new ArrayList<>();
    final List<DefenseTurrets.LaserBE> lasers = new ArrayList<>();
    final List<DefenseTurrets.MortarBE> mortars = new ArrayList<>();
    final List<DefenseTurrets.ShieldBE> shields = new ArrayList<>();
    final BlockPos front;
    public final List<Skimmer> mobs = new ArrayList<>();
    public int wave = 0, hull = 3, shield = 1, ticks = 0, delay = RaidForecast.FIRST, lifetime = 0;
    boolean shortage;
    int pressure;
    boolean signal, poweredRelay, urgent;
    Object waveToken=new Object();
    private final DefensePolicy.Patrol roster=new DefensePolicy.Patrol();
    private List<BlockPos> announced=List.of();

    Raid(BlockPos front, boolean surge, UUID commander) {
        this(front, surge, commander, false);
    }

    Raid(BlockPos front, boolean surge, UUID commander, boolean offworld) {
        this.front = front;
        this.surge = surge;
        this.commander = commander;
        this.offworld = offworld;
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

    private void scanAux(ServerLevel level) {
        lasers.clear(); mortars.clear(); shields.clear();
        int x=front.getX(), z=front.getZ(), radius=DefenseTurrets.MortarBE.RADIUS;
        for (int cx=(x-radius)>>4;cx<=(x+radius)>>4;cx++) for (int cz=(z-radius)>>4;cz<=(z+radius)>>4;cz++) {
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if (chunk == null || !level.shouldTickBlocksAt(ChunkPos.asLong(cx,cz))) continue;
            for (var pos:chunk.getBlockEntitiesPos()) {
                double d2 = pos.distSqr(front);
                if (d2 > radius*radius) continue;
                var be = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
                if (be instanceof DefenseTurrets.LaserBE l && d2 <= DefenseTurrets.LaserBE.RADIUS*DefenseTurrets.LaserBE.RADIUS) lasers.add(l);
                else if (be instanceof DefenseTurrets.MortarBE m) mortars.add(m);
                else if (be instanceof DefenseTurrets.ShieldBE s && d2 <= DefenseTurrets.ShieldBE.RADIUS*DefenseTurrets.ShieldBE.RADIUS) shields.add(s);
            }
        }
    }

    private void defend(ServerLevel level) {
        if (sentries.isEmpty() && lasers.isEmpty() && mortars.isEmpty()) return;
        var center = Vec3.atCenterOf(front);
        mobs.sort(Comparator.comparingDouble(h -> h.position().distanceToSqr(center)));
        // Once attackers have crossed the outer approach, reevaluate cover and tags every raid step.
        urgent=!mobs.isEmpty() && mobs.getFirst().position().distanceToSqr(center)<=11*11;
        for (var sentry:sentries) {
            if (level.shouldTickBlocksAt(ChunkPos.asLong(sentry.getBlockPos())) && sentry.engage(level,this)) shots++;
        }
        for (var laser:lasers) {
            if (level.shouldTickBlocksAt(ChunkPos.asLong(laser.getBlockPos())) && laser.engage(level,this)) shots++;
        }
        for (var mortar:mortars) {
            if (level.shouldTickBlocksAt(ChunkPos.asLong(mortar.getBlockPos())) && mortar.engage(level,this)) shots++;
        }
    }

    static BlockPos locate(ServerLevel level, BlockPos front, int index) {
        BlockPos axis = front.offset(RaidForecast.dx(index),0,RaidForecast.dz(index));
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
        int mask=0;
        var sites=new BlockPos[16];
        for(int i=0;i<16;i++) if((sites[i]=locate(level,front,i))!=null)mask|=1<<i;
        return RaidForecast.wave(surge,offworld,wave+1,mask).stream().map(c->sites[c.site()]).toList();
    }

    List<BlockPos> predicted() { return announced; }
    void warn(ServerLevel level) {
        var sites=approach(level);
        if (!sites.equals(announced) || delay==RaidForecast.FIRST || delay==RaidForecast.BETWEEN) {
            announced=sites;
            var alert=AlertText.notice(this,sites);
            for(var p:nearby(level))tell(p,alert);
        }
    }

    void spawn(ServerLevel level) {
        warn(level);
        var sites = announced;
        waveToken=new Object();
        wave++;
        for (int i = 0; i < sites.size(); i++) {
            var start = sites.get(i);
            Skimmer h = Skimmer.TYPE.get().create(level);
            if (h == null) continue;
            h.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);
            h.addTag(TAG);
            int model=RaidForecast.model(surge,offworld,wave,i);
            boolean overlord=model==Skimmer.OVERLORD, leader=model==Skimmer.LEADER,
                    breaker=model==Skimmer.BREAKER, guard=model==Skimmer.GUARD, runner=model==Skimmer.RUNNER;
            double speed = overlord ? .14 : leader ? .145 : breaker ? .22 : guard ? .16 : runner ? .235 : .18;
            int health = overlord ? 90 : leader ? 56 : breaker ? 20 : guard ? 26 : (offworld ? 12 : 8);
            h.model(model);
            if (overlord || leader) {
                h.setCustomName(tr(overlord ? "raid.overlord" : "raid.leader"));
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
            finish(level,r,tr("raid.departed"),false);
            return;
        }
        long now=level.getGameTime();
        if (roster.due(now,waveToken,lifetime==120 && delay==0 || delay==12)) {
            sentries.clear();
            sentries.addAll(scan(level,front));
            scanAux(level);
            roster.missed(now,20,delay>12 && !signal ? 80 : 20);
        }
        OutpostService.allocate(level,this);
        if (++ticks % 16 == 0) {
            int maxShield = shields.isEmpty() ? 3 : DefenseTurrets.ShieldBE.MAX_ENERGY_SHIELDS;
            if (shield < maxShield) {
                boolean chargedByGrid = false;
                for (var gen : shields) {
                    if (level.shouldTickBlocksAt(ChunkPos.asLong(gen.getBlockPos())) && gen.chargeShield(level, this)) {
                        shield++; chargedByGrid = true; shortage = false; break;
                    }
                }
                if (!chargedByGrid && shield < 3) {
                    shortage = !OutpostService.takePlate(r, level);
                    if (!shortage) { shield++; plates++; }
                }
            }
        }
        if (delay > 0) {
            if (delay%4==0 && delay!=RaidForecast.FIRST && delay!=RaidForecast.BETWEEN) warn(level);
            if (delay <= 12 && delay % 4 == 0) for (var entry : announced)
                level.sendParticles(ParticleTypes.FLAME,entry.getX()+.5,entry.getY()+.12,entry.getZ()+.5,10,.2,.12,.2,.015);
            if (--delay == 0) {
                spawn(level);
                if (mobs.isEmpty()) {finish(level,r,tr("raid.no_ground"),false);return;}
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
                    int impact = h.model() == Skimmer.BREAKER ? 2 : 1;
                    if (shield > 0) shield = Math.max(0, shield - impact); else hull--;
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, h.getX(), h.getY() + 1, h.getZ(), 14, 0.4, 0.4, 0.4, 0.2);
                    h.discard();
                    it.remove();
                } else if (ticks % 4 == 0 || h.getNavigation().isDone()) {
                    h.getNavigation().moveTo(front.getX() + 0.5, front.getY() + 1, front.getZ() + 0.5, 1.0);
                }
            }
            if (hull <= 0) {finish(level,r,tr("raid.damage"),false);return;}
            if (--lifetime == 0) {
                if (surge && !mobs.isEmpty()) {
                    finish(level,r,tr("raid.timeout"),false);
                    return;
                }
                clear();
            }
            if (mobs.isEmpty()) {
                if (wave == waves().length) {
                    int cores = offworld ? (surge ? 5 : 2) : (surge ? 3 : 1);
                    finish(level,r,tr("raid.secure",surge?5:3,cores),true);
                    return;
                }
                delay = RaidForecast.BETWEEN;
                warn(level);
            }
        }
        DefenseNet.live(level,r,this,players);
    }

    void clear() {
        mobs.forEach(h -> { if (h.isAlive()) h.discard(); });
        mobs.clear();
    }

    void finish(ServerLevel level, Route r, Component message, boolean won) {
        if (r.activeRaid != this) return;
        clear();
        String line = "v2/"+(surge?1:0)+"/"+(won?1:0)+"/"+wave+"/"+shots+"/"+breaches+"/"+plates;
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
                int cores = offworld ? (surge ? 5 : 2) : (surge ? 3 : 1);
                Sencly.give(recipient, new ItemStack(Sencly.CORE.get(), cores));
                if (offworld) {
                    for (var player : winners) if (!player.isSpectator() && player.isAlive())
                        plan.sencly.research.Research.record(level, plan.sencly.research.Research.teamId(player), "offworld_defense");
                }
                if (surge) {
                    for(var player:winners)if(!player.isSpectator()&&player.isAlive())
                        plan.sencly.research.Research.record(level,plan.sencly.research.Research.teamId(player),"stormbreak");
                    var proof = level.getServer().getAdvancements().get(ResourceLocation.parse("sencly_outpost:stormbreak"));
                    if (proof != null) for (var player : winners) player.getAdvancements().award(proof,"held");
                }
            }
            level.sendParticles(ParticleTypes.FIREWORK, front.getX() + 0.5, front.getY() + 1.5, front.getZ() + 0.5, 45, 0.6, 0.5, 0.6, 0.16);
            if (!plan.sencly.FactoryMute.muted(level, front))
                level.playSound(null, front, plan.sencly.FxSounds.TECH_COMPLETE.get(), net.minecraft.sounds.SoundSource.BLOCKS, .65f, 1.04f);
        }
        for (ServerPlayer p : level.players()) if (p.getUUID().equals(commander) || p.distanceToSqr(Vec3.atCenterOf(front)) <= 40*40) tell(p, message);
    }
}
