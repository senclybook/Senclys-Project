package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.level.ChunkEvent;
import plan.sencly.multiblock.MultiblockBlocks.EnergyHatchBE;

/** Only topology is cached. A capability is re-resolved at the point of use, never across unloads. */
final class GridRouter {
    private GridRouter() {}
    private static final Map<ServerLevel,Index> LEVELS=new WeakHashMap<>();
    private static final ThreadLocal<Boolean> ROUTING=new ThreadLocal<>();
    static final class Index {
        final Map<BlockPos,Circuit> lookup=new HashMap<>();
        final Map<Long,Set<Circuit>> chunks=new HashMap<>();
        long revision;
        void discard(Circuit c) {
            if(c==null||!c.live)return;
            revision++;
            c.live=false;
            for(var pos:c.nodes)lookup.remove(pos,c);
            for(long pos:c.chunks){
                var set=chunks.get(pos);
                if(set!=null&&set.remove(c)&&set.isEmpty())chunks.remove(pos);
            }
        }
    }
    private static Index index(ServerLevel world){ return LEVELS.computeIfAbsent(world,k->new Index()); }
    static long revision(ServerLevel world){return index(world).revision;}
    static void invalidate(ServerLevel level,BlockPos pos){
        Index ix=LEVELS.get(level);
        if(ix==null)return;
        ix.revision++;
        ix.discard(ix.lookup.get(pos));
        for(Direction d:Direction.values())ix.discard(ix.lookup.get(pos.relative(d)));
    }
    static void changed(ChunkEvent event){
        if(!(event.getLevel() instanceof ServerLevel world))return;
        Index ix=LEVELS.get(world);if(ix==null)return;
        ix.revision++;
        Set<Circuit> touched=ix.chunks.get(event.getChunk().getPos().toLong());
        if(touched!=null)List.copyOf(touched).forEach(ix::discard);
    }
    record Socket(BlockPos point,Direction face,int length){}
    static final class Circuit {
        final Set<BlockPos> nodes=new HashSet<>();
        // Cache positions, never block entities. Re-read mode and direction before crossing a transformer.
        final Set<BlockPos> transformers=new LinkedHashSet<>();
        final Set<Long> chunks=new HashSet<>();
        final Map<BlockPos,List<Socket>> ports=new LinkedHashMap<>();
        final int tier;
        final GridPhysics.Meter meter;
        boolean live=true,blown,insulated=true;
        BlockPos first;
        long sampleAt=Long.MIN_VALUE,request,load,primary;
        long ratedAt=Long.MIN_VALUE,ratedRevision;
        int grade;
        Circuit(int tier){this.tier=tier;meter=new GridPhysics.Meter(tier);}
        List<Socket> paths(ServerLevel world,BlockPos start){
            if(ports.containsKey(start))return ports.get(start);
            var result=new ArrayList<Socket>();
            var q=new ArrayDeque<BlockPos>();
            var distance=new HashMap<BlockPos,Integer>();
            q.add(start);distance.put(start,1);
            while(!q.isEmpty()){
                var pos=q.remove();
                int length=distance.get(pos);
                for(var d:Direction.values()) {
                    BlockPos next=pos.relative(d);
                    if(nodes.contains(next)){
                        if(distance.putIfAbsent(next,length+1)==null)q.add(next);
                    }else if(world.hasChunkAt(next)){
                        var state=world.getBlockState(next);
                        if(!state.isAir()&&!(state.getBlock() instanceof PowerGrid.Cable)
                                && (state.hasBlockEntity()||world.getCapability(Capabilities.EnergyStorage.BLOCK,next,d.getOpposite())!=null))
                            result.add(new Socket(next,d.getOpposite(),length));
                    }
                }
            }
            // Bound cached feeder trees, not the number of connected cable segments.
            if(ports.size()>=128)ports.remove(ports.keySet().iterator().next());
            ports.put(start,result);
            return result;
        }
    }
    static Circuit network(ServerLevel world,BlockPos start){
        Index ix=index(world);
        Circuit old=ix.lookup.get(start);
        if(old!=null)return rated(world,old);
        if(!world.hasChunkAt(start)||!(world.getBlockState(start).getBlock() instanceof PowerGrid.Cable wire))return null;
        var settings=GridSettings.get(world);
        Circuit c=new Circuit(wire.tier);
        c.first=start.immutable();
        var q=new ArrayDeque<BlockPos>();
        c.nodes.add(c.first);q.add(c.first);
        while(!q.isEmpty()){
            var pos=q.remove();
            if(pos.compareTo(c.first)<0)c.first=pos;
            c.blown|=settings.fuses.contains(pos.asLong());
            c.insulated&=world.getBlockState(pos).is(PowerGrid.SUPER.get());
            ix.discard(ix.lookup.get(pos));
            ix.lookup.put(pos,c);
            for(var direction:Direction.values()){
                var next=pos.relative(direction);
                c.chunks.add(ChunkPos.asLong(next));
                if(c.nodes.contains(next)||!world.hasChunkAt(next))continue;
                var neighbor=world.getBlockState(next).getBlock();
                if(neighbor instanceof PowerGrid.Cable other && other.tier==wire.tier){
                    c.nodes.add(next);q.add(next);
                }else if(neighbor instanceof Substation.Plant hub && hub.generation==0)c.transformers.add(next);
            }
        }
        for(long key:c.chunks)ix.chunks.computeIfAbsent(key,k->new HashSet<>()).add(c);
        return rated(world,c);
    }

    private static Circuit rated(ServerLevel world,Circuit c){
        if(!c.transformers.isEmpty()&&(c.ratedAt!=world.getGameTime()||c.ratedRevision!=revision(world))){
            c.grade=protocol(world,c);
            c.meter.protocol(c.grade);
            c.ratedAt=world.getGameTime();
            c.ratedRevision=revision(world);
        }
        return c;
    }

    /** A hub authorizes only the bus on its arrow, never its input or an adjacent parallel bus. */
    static int protocol(ServerLevel world,Circuit c){
        int grade=0;
        for(var pos:c.transformers){
            if(!world.hasChunkAt(pos)||!(world.getBlockEntity(pos) instanceof Substation.Unit hub)
                ||!hub.transformer()||hub.outputTier()!=c.tier||!c.nodes.contains(pos.relative(hub.out())))continue;
            grade=Math.max(grade,hub.protocol(world));
        }
        return grade;
    }

    static int bankProtocol(ServerLevel world,BlockPos pos,int band){
        int result=0;
        for(var d:Direction.values()){
            var cable=pos.relative(d);
            if(!world.hasChunkAt(cable)||!(world.getBlockState(cable).getBlock() instanceof PowerGrid.Cable wire)
                ||wire.tier!=band)continue;
            var c=network(world,cable);
            if(c!=null)result=Math.max(result,c.grade);
        }
        return result;
    }

    /** Only follow the two matched faces. A cable touching the side of a transformer is a different grid. */
    private static Circuit opposite(ServerLevel world,Circuit branch,BlockPos pos) {
        if(!world.hasChunkAt(pos)||!(world.getBlockEntity(pos) instanceof Substation.Unit u)||!u.transformer())return null;
        var back=pos.relative(u.out().getOpposite());
        var front=pos.relative(u.out());
        boolean upstream=branch.nodes.contains(back)&&branch.tier==u.inputTier();
        if(!upstream&&!(branch.nodes.contains(front)&&branch.tier==u.outputTier()))return null;
        var other=network(world,upstream?front:back);
        return other!=null&&other.tier==(upstream?u.outputTier():u.inputTier())?other:null;
    }

    /** A dark line has no feeder to poll its loads. Only the open scope needs this simulation. */
    private static long restingLoad(ServerLevel world,Circuit branch,Set<BlockPos> seen){
        long load=0;
        for(var socket:branch.paths(world,branch.first)){
            var pos=socket.point;
            if(seen.contains(pos)||!world.hasChunkAt(pos))continue;
            var entity=world.getBlockEntity(pos);
            if(entity instanceof PowerGrid.Bank||entity instanceof Substation.Unit||entity instanceof TieredPower.ExchangerBE)continue;
            int band=inputTier(entity);
            if(band>=0&&band!=branch.tier)continue;
            var port=world.getCapability(Capabilities.EnergyStorage.BLOCK,pos,socket.face);
            if(port==null||!port.canReceive())continue;
            int limit=branch.meter.rating*2;
            int ask=Math.clamp(port.receiveEnergy(limit,true),0,limit);
            if(ask>0){seen.add(pos);load+=ask;}
        }
        return load;
    }

    /** The server chooses the starting circuit. No dimension-wide scan, chunk tickets or client coordinates. */
    static void diagnose(ServerLevel world,Circuit start,BlockPos observer,CompoundTag data){
        var visited=new LinkedHashSet<Circuit>();
        var queue=new ArrayDeque<Circuit>();
        var idleLoads=new HashSet<BlockPos>();
        visited.add(start);queue.add(rated(world,start));
        long now=world.getGameTime(),demand=0,generation=0,peak=0;
        Circuit worst=start;
        while(!queue.isEmpty()){
            var line=queue.remove();
            for(var hub:line.transformers){
                var next=opposite(world,line,hub);
                if(next!=null&&visited.add(next))queue.add(next);
            }
            var m=line.meter;
            boolean live=line.sampleAt>=now-1&&line.sampleAt<=now&&!line.blown&&now>=m.tripUntil;
            long load=live?line.load:restingLoad(world,line,idleLoads);
            long ask=live?Math.max(line.request,m.used):load;
            // A blocked or overloaded branch cannot be fixed by adding another generator.
            if(!line.blown&&now>=m.tripUntil)demand+=Math.min(load,m.rating);
            if(live)generation+=line.primary;
            if(ask*worst.meter.rating>peak*m.rating ||
                    ask*worst.meter.rating==peak*m.rating&&line.first.compareTo(worst.first)<0){
                peak=ask;worst=line;
            }
        }
        int count=0;
        BlockPos closest=null;
        var lookup=index(world).lookup;
        for(long key:GridSettings.get(world).fuses){
            BlockPos pos=BlockPos.of(key);
            if(!visited.contains(lookup.get(pos)))continue;
            count++;
            if(closest==null||observer.distSqr(pos)<observer.distSqr(closest)
                    ||observer.distSqr(pos)==observer.distSqr(closest)&&pos.compareTo(closest)<0)closest=pos;
        }
        data.putInt("Branches",visited.size());
        data.putInt("PeakBand",worst.tier);
        data.putLong("PeakAt",worst.first.asLong());
        data.putLong("PeakPct",Math.ceilDiv(peak*100,worst.meter.rating));
        data.putInt("FuseCount",count);
        if(closest!=null)data.putLong("FuseAt",closest.asLong());
        data.putLong("Gap",Math.max(0,demand-generation));
        data.putLong("Demand",demand);data.putLong("Primary",generation);
        data.putInt("Limit",start.meter.rating);
        data.putInt("Protocol",start.grade);
    }
    static int outputTier(BlockEntity entity) {
        if(entity instanceof PowerGrid.Bank b)return b.tier;
        if(entity instanceof Substation.Unit m)return m.outputTier();
        if(entity instanceof EnergyHatchBE h)return h.powerTier();
        if(entity instanceof OrbitalUnit receiver&&receiver.isEnergyProducer()
                ||entity instanceof ProcessPlant.Structure plant&&plant.isEnergyProducer())return 3;
        if(entity instanceof ProcessPlant plant&&plant.station.equals("pulse_fusion"))return 1;
        if(entity instanceof TieredPower.ExchangerBE)return 0;
        if(entity instanceof TieredPower.GeothermalBE)return 1;
        if(entity instanceof TieredPower.GeneratorBE||entity instanceof CoalGenerator.Engine)return 0;
        return -1;
    }
    static int priority(BlockEntity be) {
        if(be instanceof PowerGrid.Bank)return 3;
        if(be instanceof Substation.Unit)return 1;
        if(be instanceof MatrixManufacturer || be instanceof Dock)return 0;
        if(be!=null){
            String name=BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath();
            if(ProcessSeries.dock(name)||name.equals("fluid_pump")||ProcessSeries.generator(name))return 0;
            if(name.endsWith("_tower")||name.contains("inlet"))return 1;
        }
        return 2;
    }
    static int inputTier(BlockEntity be){
        if(be instanceof EnergyHatchBE h)return h.powerTier();
        if(be instanceof PowerGrid.Bank b)return b.tier;
        if(be instanceof Substation.Unit m)return m.inputTier();
        if(be instanceof TieredPower.ExchangerBE)return 0;
        return -1;
    }
    private record Consumer(IEnergyStorage handler,Circuit network,int efficiency,int priority,int demand,boolean transformer){}
    private static void endpoint(ServerLevel w,BlockPos source,Map<BlockPos,Consumer> found,Socket link,Circuit c,
                                 int band,boolean bank,int available,GridSettings settings,boolean simulate){
        BlockPos pos=link.point;
        if(pos.equals(source)||found.containsKey(pos)||!w.hasChunkAt(pos))return;
        var state=w.getBlockState(pos);
        if(state.isAir()||state.getBlock() instanceof PowerGrid.Cable)return;
        BlockEntity be=w.getBlockEntity(pos);
        if(bank && be instanceof PowerGrid.Bank)return;
        // Keep storage from feeding a transformer loop or another storage cell.
        if(bank && be instanceof Substation.Unit)return;
        IEnergyStorage port=w.getCapability(Capabilities.EnergyStorage.BLOCK,pos,link.face);
        if(port==null&&link.face==null)for(var dir:Direction.values()){
            port=w.getCapability(Capabilities.EnergyStorage.BLOCK,pos,dir);
            if(port!=null&&port.canReceive())break;
        }
        if(port==null||!port.canReceive())return;
        int rated=inputTier(be);
        if(band>=0&&rated>=0&&band!=rated){
            if(c!=null&&!simulate)c.meter.mismatch=true;
            return;
        }
        int efficiency=GridPhysics.efficiency(link.length,Math.max(0,band),c!=null&&c.insulated);
        int possible=GridPhysics.deliver(available,efficiency);
        if(possible<=0)return;
        int demand=Math.clamp(port.receiveEnergy(possible,true),0,possible);
        if(demand<=0)return;
        int group=be instanceof PowerGrid.Bank?3:settings.priority.getOrDefault(pos.asLong(),priority(be));
        if(be instanceof TieredPower.PriorityLoad load){
            int emergency=load.distributionPriority();
            if(emergency>=0&&emergency<=2)group=emergency;
        }
        found.put(pos,new Consumer(port,c,efficiency,group,GridPhysics.required(demand,efficiency),
            be instanceof Substation.Unit u&&u.transformer()));
    }
    static int distribute(ServerLevel w,BlockPos source,BlockPos feeder,int amount,boolean simulate,boolean bank){
        if(amount<=0||!w.getServer().isSameThread()||ROUTING.get()!=null||!w.hasChunkAt(source))return 0;
        ROUTING.set(true);
        try {
            var unit=w.getBlockEntity(source);
            int sourceBand=outputTier(unit);
            UUID collector=unit instanceof OrbitalUnit o?o.collectorTeam():
                    unit instanceof EnergyHatchBE e?e.collectorTeam():null;
            var found=new LinkedHashMap<BlockPos,Consumer>();
            var networks=new HashSet<Circuit>();
            var cfg=GridSettings.get(w);
            long tick=w.getGameTime();
            for(Direction d:Direction.values()){
                var next=source.relative(d);
                if(feeder!=null&&!next.equals(feeder)||!w.hasChunkAt(next))continue;
                if(unit instanceof Substation.Unit m&&m.transformer()&&d!=m.out())continue;
                if(!(w.getBlockState(next).getBlock() instanceof PowerGrid.Cable)){
                    if(feeder==null)endpoint(w,source,found,new Socket(next,d.getOpposite(),0),null,sourceBand,bank,Math.max(amount,128000),cfg,simulate);
                    continue;
                }
                Circuit c=network(w,next);
                if(c==null||!networks.add(c)||c.blown)continue;
                if(!simulate){
                    c.meter.advance(tick);
                    if(c.meter.tripUntil==tick+100&&cfg.severe){
                        c.blown=true;cfg.fuses.add(c.first.asLong());cfg.setDirty();continue;
                    }
                }
                if(sourceBand>=0 && sourceBand!=c.tier){ if(!simulate)c.meter.mismatch=true;continue; }
                
                int limit=Math.min(amount,c.meter.remaining(tick));
                if(limit<=0)continue;
                // Heat tracks sustained load at the sinks. Spinning reserve and spare inlets create no overload.
                boolean survey=!simulate&&!bank&&!c.meter.surveyed;
                int quote=c.meter.rating*2;
                for(var socket:c.paths(w,next))endpoint(w,source,found,socket,c,c.tier,bank,quote,cfg,simulate);
                if(!simulate&&(survey||c.sampleAt!=tick)){
                    // Observe battery-only ticks too. Neither an accumulator nor a second transformer
                    // is a new power plant. Do not count transformer input and final demand twice.
                    if(c.sampleAt!=tick){c.sampleAt=tick;c.primary=0;}
                    c.request=c.load=0;
                    if(survey)c.meter.surveyed=true;
                    for(var device:found.values())if(device.network==c&&device.priority<3){
                        if(survey)c.meter.request(tick,device.demand);
                        c.request+=device.demand;
                        if(!device.transformer)c.load+=device.demand;
                    }
                }
            }
            if(feeder==null && !(unit instanceof Substation.Unit m&&m.transformer())){
                for(BlockPos pos:PowerLinks.reachable(w,source)) {
                    int span=(int)Math.ceil(Math.sqrt(source.distSqr(pos)));
                    endpoint(w,source,found,new Socket(pos,null,span),null,sourceBand,bank,Math.max(amount,128000),cfg,simulate);
                }
            }
            if(found.isEmpty())return 0;
            int paid=0;
            Map<Circuit,Integer> quoted=new HashMap<>();
            for(int group=0;group<=3&&paid<amount;group++){
                List<Consumer> sinks=new ArrayList<>();
                for(Consumer c:found.values())if(c.priority==group)sinks.add(c);
                if(sinks.isEmpty())continue;
                Collections.rotate(sinks,Math.floorMod(tick,sinks.size()));
                int[] demand=new int[sinks.size()];
                for(int i=0;i<demand.length;i++)demand[i]=sinks.get(i).demand();
                // First split each constrained bus among its own loads. Then share the
                // source between buses, so a saturated spur cannot take an unused share.
                var byBus=new LinkedHashMap<Circuit,List<Integer>>();
                for(int i=0;i<sinks.size();i++){
                    var circuit=sinks.get(i).network;
                    if(circuit!=null)byBus.computeIfAbsent(circuit,k->new ArrayList<>()).add(i);
                }
                for(var entry:byBus.entrySet()){
                    var c=entry.getKey();var indices=entry.getValue();
                    int free=Math.max(0,c.meter.remaining(tick)-quoted.getOrDefault(c,0));
                    int[] ask=new int[indices.size()];
                    for(int i=0;i<ask.length;i++)ask[i]=demand[indices.get(i)];
                    int[] quota=PowerMath.allocateEnergy(free,ask);
                    for(int i=0;i<ask.length;i++)demand[indices.get(i)]=quota[i];
                }
                int[] budget=PowerMath.allocateEnergy(amount-paid,demand);
                for(int i=0;i<budget.length;i++){
                    var target=sinks.get(i);
                    var c=target.network;
                    int give=Math.min(budget[i],amount-paid);
                    if(c!=null){
                        if(!c.live||c.blown)continue;
                        give=Math.min(give,c.meter.remaining(tick)-quoted.getOrDefault(c,0));
                    }
                    int send=GridPhysics.deliver(give,target.efficiency);
                    if(send<=0)continue;
                    int moved=Math.clamp(target.handler.receiveEnergy(send,simulate),0,send);
                    int debit=GridPhysics.required(moved,target.efficiency);
                    if(!simulate&&moved>0&&collector!=null){
                        if(target.handler instanceof EnergyHatchBE e)e.fromOrbit(collector,moved);
                        else if(target.handler instanceof LogisticsTower.TowerBE tower)tower.fromOrbit(collector,moved);
                    }
                    if(c!=null&&debit>0) {
                        if(simulate)quoted.merge(c,debit,Integer::sum);
                        else {
                            c.meter.record(tick,debit,moved);
                            c.meter.trace(bank,target.priority==3,unit instanceof TieredPower.SolarBE,debit,moved);
                            if(!bank&&!(unit instanceof TieredPower.ExchangerBE)
                                    &&!(unit instanceof Substation.Unit step&&step.transformer()))c.primary+=debit;
                        }
                    }
                    paid+=debit;
                }
            }
            return paid;
        } finally {ROUTING.remove();}
    }
}
