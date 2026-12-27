package plan.sencly.outpost;

import static plan.sencly.Words.tr;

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

    public static net.minecraft.network.chat.MutableComponent status(Route r) {
        var msg=r.home==null?tr("raid.set"):tr("raid.home",r.home.toShortString());
        if(r.front!=null)msg.append(tr("raid.front",r.front.toShortString()));
        else if(r.home!=null)msg.append(tr("raid.select",48,80));
        msg.append(tr("raid.wins",r.wins));
        return active(r)==null?msg:msg.append(tr("raid.active"));
    }

    static boolean supported(ServerLevel level) {
        return level.dimension().equals(Level.OVERWORLD)
            || level.dimension().location().toString().startsWith(plan.sencly.SectorAtlas.PREFIX);
    }

    static boolean offworld(ServerLevel level) {
        return level.dimension().location().toString().startsWith(plan.sencly.SectorAtlas.PREFIX);
    }

    public static void interact(Route r, ServerPlayer p, BlockPos pos, boolean shift) {
        ServerLevel level = p.serverLevel();
        if (!supported(level)) {
            tell(p,tr("not_home"));
            return;
        }
        if (p.isSpectator() || !p.mayBuild() || !level.mayInteract(p, pos)) {
            tell(p,tr("raid.denied"));
            return;
        }
        if (r!=Route.get(level) || storage(level,pos)==null) {
            tell(p,tr("raid.aim"));
            return;
        }
        boolean atHome = pos.equals(r.home), atFront = pos.equals(r.front);
        Raid current = active(r);
        if (current != null) {
            if (shift && (atFront || atHome)) current.finish(level,r,tr("raid.abort"),false);
            else tell(p, status(r));
            return;
        }
        if (shift) {
            if (!atHome && !atFront) {tell(p,tr("raid.not_bound"));return;}
            var oldFront = r.front;
            if (atHome || offworld(level)) r.home = null;
            r.front = null;
            DefenseNet.invalidate(level);
            Relay.refresh(level,r,pos);
            Relay.refresh(level,r,oldFront);
            r.setDirty();
            tell(p,tr(atHome?"raid.clear_home":"raid.clear_front"));
        } else if (atFront) {
            if (r.home==null) {tell(p,tr("raid.lost"));return;}
            DefenseNet.open(p,r);
        } else if (atHome) {
            tell(p,status(r));
        } else if (r.home==null && r.front!=null) {
            tell(p,tr("raid.lost"));
        } else if (offworld(level) && r.front==null && r.home==null) {
            // Standalone exoplanet frontier beacon: binds directly without requiring a distant home station!
            r.home = pos;
            r.front = pos;
            plan.sencly.research.Research.record(level,plan.sencly.research.Research.teamId(p),"front_online");
            Relay.refresh(level,r,pos);
            r.setDirty();
            tell(p,tr("raid.relay"));
        } else if (r.home == null) {
            r.home = pos;
            Relay.refresh(level,r,pos);
            r.setDirty();
            tell(p,tr("raid.created",48,80));
        } else if (r.front == null) {
            // An old home remains usable on its original route, but cannot anchor a new one.
            if (!(storage(level,r.home) instanceof Relay.Station)) {tell(p,tr("raid.aim"));return;}
            double d = Math.hypot(pos.getX() - r.home.getX(), pos.getZ() - r.home.getZ());
            if (d < 48 || d > 80) {tell(p,tr("raid.distance",48,80,Math.round(d)));return;}
            r.front = pos;
            plan.sencly.research.Research.record(level,plan.sencly.research.Research.teamId(p),"front_online");
            Relay.refresh(level,r,pos);
            r.setDirty();
            tell(p,tr("raid.relay"));
        } else tell(p,status(r).append(tr("raid.reset")));
    }

    static void start(ServerPlayer p, Route route, boolean surge) {
        var level = p.serverLevel();
        if (route!=Route.get(level) || active(route) != null || route.home == null || route.front == null) return;
        if (level.getDifficulty() == Difficulty.PEACEFUL) { tell(p,tr("raid.peace")); return; }
        if (missing(level,route.home) || storage(level,route.front) == null) { tell(p,tr("raid.lost")); return; }
        if (surge && !p.getOffhandItem().is(Sencly.CORE.get())) { tell(p,tr("raid.need_core")); return; }
        if (!Raid.canDeploy(level,route.front)) { tell(p,tr("raid.no_ground")); return; }
        boolean gridStart = false;
        if (!takePlate(route,level)) {
            gridStart = consumeShieldStartup(level, route.front);
            if (!gridStart) { tell(p,tr("raid.no_plate")); return; }
        }
        var raid = new Raid(route.front,surge,p.getUUID(),offworld(level));
        if (gridStart) {
            raid.plates=0;
            raid.spent += DefenseTurrets.ShieldBE.CHARGE_COST;
            plan.sencly.research.Research.record(level, plan.sencly.research.Research.teamId(p), "shield_online");
        }
        route.activeRaid = raid;
        Relay.refresh(level,route,route.front);
        DefenseNet.invalidate(level);
        tell(p,tr(surge?"raid.surge_on":"raid.started"));
        raid.warn(level);
    }

    private static Raid shortage(Level level,BlockPos pos,int radius) {
        if (!(level instanceof ServerLevel world) || !supported(world) || !world.getServer().isSameThread()) return null;
        var raid=active(Route.get(world));
        return raid!=null && raid.pressure!=DefensePolicy.CLEAR && pos.distSqr(raid.front)<=radius*radius ? raid : null;
    }

    /** Only the front relay (radius zero) and undercharged shields preempt the normal grid order. */
    static int priority(net.minecraft.world.level.block.entity.BlockEntity device,int radius) {
        if(device.isRemoved())return -1;
        var pos=device.getBlockPos();
        var raid=shortage(device.getLevel(),pos,radius);
        if(raid==null)return -1;
        if(device instanceof Relay.Station station)
            return DefensePolicy.corePriority(raid.pressure,station.getEnergyStored(),DefensePolicy.RELAY_RESERVE);
        if(device instanceof DefenseTurrets.ShieldBE shield) {
            if(raid.shield>=DefenseTurrets.ShieldBE.MAX_ENERGY_SHIELDS || device.getLevel().hasNeighborSignal(pos))return -1;
            return DefensePolicy.corePriority(raid.pressure,shield.getEnergyStored(),DefenseTurrets.ShieldBE.CHARGE_COST);
        }
        return DefensePolicy.weaponPriority(raid.pressure,device instanceof ArcSentry.Battery,pos.distSqr(raid.front));
    }

    static int intake(Level level, BlockPos pos, int radius, boolean arc, DefensePolicy.Gate gate, int request, boolean simulate) {
        var raid=shortage(level,pos,radius);
        if(raid==null)return request;
        int limit=DefensePolicy.inputLimit(raid.pressure,arc,pos.distSqr(raid.front));
        return gate.admit(level.getGameTime(),limit,request,simulate);
    }

    static void allocate(ServerLevel level,Raid raid) {
        boolean lowSignal=false;
        raid.signal=false;
        if (storage(level,raid.front) instanceof Relay.Station station) {
            raid.signal=station.pulse();
            if (raid.signal) {
                raid.spent+=DefensePolicy.RELAY_COST;
                raid.poweredRelay=true;
            }
            // Unwired copper-only outposts keep their original operation.
            lowSignal=(raid.poweredRelay || station.getEnergyStored()>0)
                && station.getEnergyStored()<DefensePolicy.RELAY_RESERVE;
        }
        boolean wired=false, reserve=false;
        for(var shield:raid.shields) {
            if(shield.isRemoved() || !level.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(shield.getBlockPos()))
                    || level.hasNeighborSignal(shield.getBlockPos()))continue;
            wired=true;
            if(shield.getEnergyStored()>=DefenseTurrets.ShieldBE.CHARGE_COST) reserve=true;
        }
        boolean lowArc=false;
        for(var tower:raid.sentries) {
            if(!tower.isRemoved() && tower.rounds()>0 && DefensePolicy.close(true,tower.getBlockPos().distSqr(raid.front))
                    && tower.getEnergyStored()<ArcSentry.COST*2
                    && level.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(tower.getBlockPos()))
                    && !level.hasNeighborSignal(tower.getBlockPos())) { lowArc=true; break; }
        }
        raid.pressure=DefensePolicy.pressure(wired&&!reserve&&raid.shield<DefenseTurrets.ShieldBE.MAX_ENERGY_SHIELDS,
            lowSignal,lowArc);
    }

    static java.util.List<DefenseTurrets.LaserBE> scanLasers(ServerLevel level, BlockPos front) {
        var out = new java.util.ArrayList<DefenseTurrets.LaserBE>();
        if (front == null) return out;
        int r = DefenseTurrets.LaserBE.RADIUS;
        for (int cx = (front.getX()-r)>>4; cx <= (front.getX()+r)>>4; cx++)
            for (int cz = (front.getZ()-r)>>4; cz <= (front.getZ()+r)>>4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var pos : chunk.getBlockEntitiesPos())
                    if (pos.distSqr(front) <= r*r && chunk.getBlockEntity(pos) instanceof DefenseTurrets.LaserBE be) out.add(be);
            }
        return out;
    }

    static java.util.List<DefenseTurrets.MortarBE> scanMortars(ServerLevel level, BlockPos front) {
        var out = new java.util.ArrayList<DefenseTurrets.MortarBE>();
        if (front == null) return out;
        int r = DefenseTurrets.MortarBE.RADIUS;
        for (int cx = (front.getX()-r)>>4; cx <= (front.getX()+r)>>4; cx++)
            for (int cz = (front.getZ()-r)>>4; cz <= (front.getZ()+r)>>4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var pos : chunk.getBlockEntitiesPos())
                    if (pos.distSqr(front) <= r*r && chunk.getBlockEntity(pos) instanceof DefenseTurrets.MortarBE be) out.add(be);
            }
        return out;
    }

    static java.util.List<DefenseTurrets.ShieldBE> scanShields(ServerLevel level, BlockPos front) {
        var out = new java.util.ArrayList<DefenseTurrets.ShieldBE>();
        if (front == null) return out;
        int r = DefenseTurrets.ShieldBE.RADIUS;
        for (int cx = (front.getX()-r)>>4; cx <= (front.getX()+r)>>4; cx++)
            for (int cz = (front.getZ()-r)>>4; cz <= (front.getZ()+r)>>4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var pos : chunk.getBlockEntitiesPos())
                    if (pos.distSqr(front) <= r*r && chunk.getBlockEntity(pos) instanceof DefenseTurrets.ShieldBE be) out.add(be);
            }
        return out;
    }

    static boolean hasShieldPower(ServerLevel level, BlockPos front) {
        for (var gen : scanShields(level, front)) {
            if (!gen.isRemoved() && !level.hasNeighborSignal(gen.getBlockPos())
                    && gen.getEnergyStored() >= DefenseTurrets.ShieldBE.CHARGE_COST) return true;
        }
        return false;
    }

    private static boolean consumeShieldStartup(ServerLevel level, BlockPos front) {
        for (var gen : scanShields(level, front)) {
            if (!gen.isRemoved() && !level.hasNeighborSignal(gen.getBlockPos())
                    && gen.getEnergyStored() >= DefenseTurrets.ShieldBE.CHARGE_COST) {
                gen.energy -= DefenseTurrets.ShieldBE.CHARGE_COST;
                gen.setChanged();
                level.sendBlockUpdated(gen.getBlockPos(), gen.getBlockState(), gen.getBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                return true;
            }
        }
        return false;
    }

    static Container storage(ServerLevel level, BlockPos pos) {
        if (pos == null || !level.hasChunkAt(pos)) return null;
        var be = level.getBlockEntity(pos);
        if (be==null || be.isRemoved()) return null;
        if (be instanceof BarrelBlockEntity barrel) {
            var route=Route.get(level);
            return pos.equals(route.home) || pos.equals(route.front) ? barrel : null;
        }
        if (be instanceof Relay.Station relay) return relay;
        return null;
    }

    static int plates(ServerLevel level, BlockPos pos) {
        Container inventory = storage(level,pos);
        return inventory == null ? 0 : inventory.countItem(Sencly.createItem("copper_sheet"));
    }

    static boolean takePlate(Route r, ServerLevel level) {
        for (BlockPos pos : new BlockPos[]{r.front, r.home}) {
            Container depot = storage(level,pos);
            if (depot == null) continue;
            for (int slot = 0; slot < depot.getContainerSize(); slot++) {
                if (depot.getItem(slot).is(Sencly.createItem("copper_sheet"))) {
                    depot.removeItem(slot, 1);
                    depot.setChanged();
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
            if (current != null) current.finish(level,r,tr("raid.removed"),false);
            var oldFront = r.front;
            if (missing(level, r.home)) r.home = null;
            r.front = null;
            DefenseNet.invalidate(level);
            Relay.refresh(level,r,oldFront);
            r.setDirty();
            for(ServerPlayer p:level.players())tell(p,tr("raid.removed").append(" ").append(status(r)));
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
