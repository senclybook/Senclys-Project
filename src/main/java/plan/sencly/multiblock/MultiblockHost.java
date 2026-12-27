package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.research.ProcessAccess;
import plan.sencly.research.Research;

/** A controller retains its inventory and ownership when a site is reconfigured. */
public interface MultiblockHost {
    MultiblockBlueprint blueprint();
    Facing preferredFacing();
    UUID factoryTeam();
    CheckResult checkAndUpdate(ServerLevel level);
    /** Explicit surveys and construction commits bypass the idle retry timer. */
    default CheckResult refreshNow(ServerLevel level) {
        var pending = watch(this);
        if (pending != null) pending.retry.reset();
        return checkAndUpdate(level);
    }
    IItemHandler multiblockItems();
    default IItemHandler serviceIntake(){return null;}
    int receiveMultiblockEnergy(int maxReceive,boolean simulate);
    default boolean isEnergyProducer(){return false;}
    /** Origin metadata follows the part of an already paid transfer used for route commissioning. */
    default UUID collectorTeam(){return null;}
    default void fromOrbit(UUID owner,int accepted){}
    default int extractMultiblockEnergy(int maxExtract,boolean simulate){return 0;}
    default IFluidHandler multiblockFluids(Role role){return null;}
    /** Returns false when dismantling would discard pressurized fluids or stored tower cargo. */
    default boolean canDismantle(){return true;}
    default void service(ServerPlayer player){
        if(this instanceof BlockEntity be) MultiblockBlocks.ProjectorItem.inspect(player.serverLevel(),player,be.getBlockPos(),this);
    }

    static boolean editAllowed(ServerPlayer actor,BlockPos pos){return Construction.mayEdit(actor,pos);}
    static Pos toPos(BlockPos p){return new Pos(p.getX(),p.getY(),p.getZ());}
    static BlockPos toBlockPos(Pos p){return new BlockPos(p.x(),p.y(),p.z());}
    static String blockIdAt(ServerLevel level,BlockPos at){
        if(!level.hasChunkAt(at)||level.isOutsideBuildHeight(at))return "minecraft:barrier";
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock()).toString();
    }

    String VERSION_KEY="SenclySiteVersion";
    String ANCHOR_KEY="SenclySiteAnchor";
    static int version(MultiblockHost host){return ((BlockEntity)host).getPersistentData().getInt(VERSION_KEY);}
    static void stamp(MultiblockHost host,int version){
        BlockEntity be=(BlockEntity)host;
        be.getPersistentData().putInt(VERSION_KEY,version);
        be.setChanged();
        Active.SITES.remove(host);
    }
    static String required(MultiblockBlueprint bp,int tiers){
        return plan.sencly.research.ProductionPolicy.formation(bp.anchored(1),tiers);
    }
    static boolean permitted(ServerLevel world,MultiblockHost host,MultiblockBlueprint bp,int tiers){
        if(bp.version()==1&&version(host)==1)return true;
        return ProcessAccess.allowed(world,host.factoryTeam(),bp.controllerId(),required(bp,tiers));
    }

    final class Active {
        private Active(){}
        private record Site(MultiblockBlueprint design,CheckResult check,SiteChanges.Watch watch,Map<BlockPos,Role> ports){}
        private static final Map<MultiblockHost,Site> SITES=Collections.synchronizedMap(new WeakHashMap<>());
    }

    static MultiblockBlueprint activeDesign(MultiblockHost host){
        if(version(host)==1){
            var old=host.blueprint().historic();
            if(old!=null)return old;
        }
        return host.blueprint().anchored(((BlockEntity)host).getPersistentData().getInt(ANCHOR_KEY));
    }
    static SiteChanges.Watch watch(MultiblockHost host){
        var site=Active.SITES.get(host);
        return site==null?null:site.watch();
    }
    static CheckResult active(MultiblockHost host){
        var site=Active.SITES.get(host);
        return site==null?null:site.check();
    }
    static boolean ownsHatch(MultiblockHost host,BlockPos hatch,boolean energy){
        var site=Active.SITES.get(host);
        if(site==null||!site.check().formed())return false;
        Role role=site.ports().get(hatch);
        return role!=null&&energy==(role==Role.POWER_PORT||role==Role.GENERATOR);
    }
    static List<BlockPos> boundEnergyHatches(MultiblockHost host){
        CheckResult result=active(host);
        if(result==null||!result.formed())return List.of();
        return result.energyHatches().stream().map(MultiblockHost::toBlockPos).toList();
    }

    /** Distinguish a half-built old pad from an untouched controller without changing either. */
    static int evidence(MultiblockBlueprint bp,Pos origin,Facing facing,BlockProbe probe) {
        int exact=0;
        for(Slot s:bp.slotsForTiers(1)){
            if(!s.material())continue;
            String actual=probe.blockAt(s.place(origin,facing));
            if(s.preferredBlockId().equals(actual))exact+=3;
            else if(bp.accepts(s,actual))exact++;
        }
        return exact;
    }

    /** Keep an already formed orientation stable. A missing chunk is never loaded by validation. */
    static CheckResult validateAndBind(ServerLevel world,BlockPos origin,MultiblockBlueprint current,Facing preferred){
        Pos at=toPos(origin);
        BlockProbe probe=p->blockIdAt(world,toBlockPos(p));
        if(!(world.getBlockEntity(origin) instanceof MultiblockHost host))return current.validate(at,preferred,probe);
        int version=version(host);
        var bp=activeDesign(host);
        if(version<0||version>MultiblockBlueprint.VERSION||version==1&&bp.version()!=1)
            return new CheckResult(false,preferred,1,List.of(),List.of(),
                List.of(new Mismatch(at,Role.CONTROLLER,current.controllerId(),true)));
        var old=Active.SITES.get(host);
        var idle=old!=null && old.design()==bp ? old.watch() : null;
        if(idle!=null && !idle.retry.due(world.getGameTime()))return old.check();
        var facing=preferred==null?Facing.NORTH:preferred;
        CheckResult check=null;
        if(old!=null&&old.design()==bp&&old.check().formed()){
            var previous=old.check();
            check=bp.checkOrientation(at,previous.facing(),previous.tiers(),probe);
            if(check.formed()&&previous.tiers()<bp.maxTiers()){
                // Upper modules can be completed by hand, too.
                for(int t=bp.maxTiers();t>previous.tiers();t--){
                    if(!bp.possible(at,previous.facing(),t,probe))continue;
                    var candidate=bp.checkOrientation(at,previous.facing(),t,probe);
                    if(candidate.formed()&&permitted(world,host,bp,t)){check=candidate;break;}
                }
            }
        }
        if(check==null||!check.formed()){
            check=bp.validate(at,facing,probe);
            if(!check.formed()){
                var compatible=bp.compatible(at,probe);
                if(compatible!=bp){
                    bp=compatible;
                    check=bp.validate(at,facing,probe);
                }
            }
        }
        if(version==0&&current.historic()!=null&&!check.formed()){
            var historic=current.historic();
            var before=historic.validate(at,facing,probe);
            int e=evidence(historic,at,before.facing(),probe);
            if(before.formed()||e>=6&&e>evidence(current,at,check.facing(),probe)){
                bp=historic;check=before;stamp(host,1);
            }
        }
        if(check.formed()&&!permitted(world,host,bp,check.tiers())){
            // An unresearched extension must not disable a permitted, intact base on reload.
            var denied=check;
            check=check.reject(at,Role.CONTROLLER,bp.controllerId());
            for(int t=denied.tiers()-1;t>=1;t--){
                if(!permitted(world,host,bp,t)||!bp.possible(at,denied.facing(),t,probe))continue;
                check=bp.checkOrientation(at,denied.facing(),t,probe);
                if(check.formed())break;
            }
        }
        var ports=new LinkedHashMap<BlockPos,Role>();
        if(check.formed()){
            final Facing direction=check.facing();
            final var layout=bp.slotsForTiers(check.tiers());
            Set<BlockPos> body=new HashSet<>();
            for(Slot s:layout)if(s.solid())body.add(toBlockPos(s.place(at,direction)));
            var checkedMaterials=new HashMap<String,Boolean>();
            for(Slot slot:layout){
                if(bp.version()!=1&&(slot.role()==Role.HEAT_COIL||slot.role()==Role.POWER_PORT)){
                    var where=slot.place(at,direction);
                    String installed=probe.blockAt(where);
                    // A higher fitting must be unlocked by the controller owner as well as the installer.
                    if(!checkedMaterials.computeIfAbsent(installed,id->ProcessAccess.allowed(world,host.factoryTeam(),id,""))){
                        check=check.reject(where,slot.role(),slot.preferredBlockId());break;
                    }
                }
                if(!slot.role().port()&&bp.version()!=1)continue;
                var p=toBlockPos(slot.place(at,check.facing()));
                var entity=world.getBlockEntity(p);
                boolean blocked=false;
                if(entity instanceof MultiblockBlocks.EnergyHatchBE energy) {
                    blocked=!energy.available(origin);
                    ports.put(p,host.isEnergyProducer()?Role.GENERATOR:Role.POWER_PORT);
                }else if(entity instanceof MultiblockBlocks.ItemHatchBE bus){
                    blocked=!bus.available(origin)||!bus.outward(body,Direction.valueOf(direction.name()));
                    ports.put(p,slot.role().port()?slot.role():Role.ITEM_PORT);
                }else if(slot.role().port())blocked=true;
                if(blocked){
                    check=check.reject(toPos(p),slot.role(),slot.preferredBlockId());
                    break;
                }
            }
        }
        if(!check.formed())ports.clear();
        if(old!=null)for(BlockPos p:old.ports().keySet()){
            if(ports.containsKey(p)||!world.hasChunkAt(p))continue;
            if(world.getBlockEntity(p) instanceof MultiblockBlocks.EnergyHatchBE hatch)hatch.unbind(origin);
            if(world.getBlockEntity(p) instanceof MultiblockBlocks.ItemHatchBE bus)bus.unbind(origin);
        }
        for(var e:ports.entrySet()){
            var entity=world.getBlockEntity(e.getKey());
            if(entity instanceof MultiblockBlocks.EnergyHatchBE hatch)hatch.bind(origin);
            if(entity instanceof MultiblockBlocks.ItemHatchBE bus)bus.bind(origin,e.getValue());
        }
        if(check.formed()&&bp!=activeDesign(host)){
            var be=(BlockEntity)host;
            be.getPersistentData().putInt(ANCHOR_KEY,bp.anchor());
            be.setChanged();
        }
        if(check.formed()&&version(host)==0)stamp(host,bp.version());
        if(check.formed())idle=null;
        else {
            if(idle==null)idle=SiteChanges.observe(world,origin,current);
            idle.retry.failed(world.getGameTime());
        }
        Active.SITES.put(host,new Active.Site(bp,check,idle,Map.copyOf(ports)));
        // Send capability invalidations only after ownership is visible to adjacent automation.
        if(!ports.isEmpty()&&(old==null||!ports.equals(old.ports()))){
            for(var p:ports.keySet())world.invalidateCapabilities(p);
        }
        return check;
    }
}
