package plan.sencly.stellaris;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;
import plan.sencly.*;
import plan.sencly.research.Research;

/** Nine manifest lines, one capacity limit. Arrival is recorded at the surface, before automated unloading. */
final class ShipHold extends SimpleContainer {
    private final StarshipEntity ship;
    private UUID owner,departed;
    private int departedFrom=-1,landing=-1;
    private long lastImpact;
    int capacity=16,integrity=100;
    boolean auto,warpStabilizer,pulseCannon;
    int maxIntegrity(){return capacity>=128?150:100;}
    ShipHold(StarshipEntity ship){super(9);this.ship=ship;}
    int load(){
        long total=0;
        for(int i=0;i<getContainerSize();i++)total+=CargoVolume.units(getItem(i));
        return (int)Math.min(CargoVolume.UNRATED,total);
    }
    void commission(UUID team){
        if(owner!=null)throw new IllegalStateException("Hull already commissioned");
        owner=Objects.requireNonNull(team);
    }
    boolean belongs(ServerPlayer player){
        return player.isCreative()||owner==null||owner.equals(Research.teamId(player));
    }
    boolean claim(ServerPlayer p){
        if(p.isSpectator()||!p.mayBuild()||!belongs(p)||!p.serverLevel().mayInteract(p,ship.blockPosition()))return false;
        if(owner==null)owner=Research.teamId(p);
        return owner!=null||p.isCreative();
    }
    boolean mayHandle(ServerPlayer p){
        return !ship.isRemoved()&&ship.level()==p.level()&&!ship.isTransitioning()&&ship.distanceToSqr(p)<100
            &&(ship.getFirstPassenger()==null||ship.getFirstPassenger()==p)&&!ship.isInStarSpace()
            &&ship.getReentryTicks()==0&&stationary()&&claim(p);
    }
    private boolean stationary(){
        if(ship.getDeltaMovement().lengthSqr()>.09)return false;
        if(ship.onGround())return true;
        var feet=ship.getBoundingBox();
        return ship.level().getBlockCollisions(ship,new AABB(feet.minX+.04,feet.minY-.14,feet.minZ+.04,
                feet.maxX-.04,feet.minY+.01,feet.maxZ-.04)).iterator().hasNext();
    }
    int loadFrom(Container source,int slot,int n){
        var item=source.getItem(slot);int cost=CargoVolume.perItem(item);
        if(cost<=0||cost>=CargoVolume.UNRATED)return 0;
        return CargoVolume.move(source,slot,this,Math.min(n,Math.max(0,capacity-load())/cost));
    }
    void dockTransfer(Warehouse.Stock stock,boolean unload){
        if(!stock.flightDock(owner))return;
        if(unload){
            for(int i=0;i<getContainerSize();i++)CargoVolume.move(this,i,stock,64);
        }else{
            for(int i=0;i<stock.getContainerSize()&&load()<capacity;i++)loadFrom(stock,i,64);
        }
    }
    boolean tool(ServerPlayer p,ItemStack stack){
        String id=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        int size=switch(id){
            case "sencly:cargo_brace" -> 32;
            case "sencly:cargo_carousel" -> 64;
            case "sencly_stellaris:heavy_hold_module" -> 128;
            default -> 0;
        };
        boolean repair=id.equals("sencly:service_kit");
        boolean modWarp=id.equals("sencly_stellaris:warp_stabilizer");
        boolean modCannon=id.equals("sencly_stellaris:pulse_cannon_module");
        if(!repair&&size==0&&!modWarp&&!modCannon&&!stack.is(Sencly.TERMINAL.get())&&!id.equals("sencly:wrench"))return false;
        if(!mayHandle(p)){FlightChart.tell(p,"park");return true;}
        if(repair){
            if(integrity>=maxIntegrity()){FlightChart.tell(p,"sound");return true;}
            integrity=Math.min(maxIntegrity(),integrity+35);
            if(!p.isCreative())stack.shrink(1);
            ship.syncHoldState();
            FlightChart.tell(p,"repaired",integrity);
        }else if(modWarp){
            if(!plan.sencly.research.ProcessAccess.authorized(p,id))return true;
            if(warpStabilizer){FlightChart.tell(p,"module_installed");return true;}
            if(!p.isCreative())stack.shrink(1);
            warpStabilizer=true;
            ship.syncHoldState();
            Research.record(p.serverLevel(),Research.teamId(p),"ship_refit");
            FlightChart.tell(p,"warp_mod_done");
        }else if(modCannon){
            if(!plan.sencly.research.ProcessAccess.authorized(p,id))return true;
            if(pulseCannon){FlightChart.tell(p,"module_installed");return true;}
            if(!p.isCreative())stack.shrink(1);
            pulseCannon=true;
            ship.syncHoldState();
            Research.record(p.serverLevel(),Research.teamId(p),"ship_refit");
            FlightChart.tell(p,"cannon_mod_done");
        }else if(size>0){
            if(!plan.sencly.research.ProcessAccess.authorized(p,id))return true;
            if(size<=capacity||size!=capacity*2){FlightChart.tell(p,"rack_needed",capacity);return true;}
            if(!p.isCreative())stack.shrink(1);
            capacity=size;
            if(capacity>=128)integrity=Math.max(integrity,150);
            ship.syncHoldState();
            Research.record(p.serverLevel(),Research.teamId(p),"ship_refit");
            FlightChart.tell(p,"capacity",size);
        }else{
            p.openMenu(new SimpleMenuProvider((n,inv,player)->new ManifestMenu(n,inv,this),
                net.minecraft.network.chat.Component.translatable("hold.sencly.title")));
        }
        return true;
    }
    void impact(ServerPlayer p,int n){
        long now=ship.level().getGameTime();
        if(n<=0||now-lastImpact<40||p!=null&&p.isCreative())return;
        lastImpact=now;
        integrity=Math.max(1,integrity-n);
        ship.syncHoldState();
        if(p!=null)FlightChart.tell(p,"impact",integrity);
    }
    void cancelReceipt(){landing=departedFrom=-1;departed=null;}
    void transferred(ServerLevel from,ServerPlayer pilot){
        var team=Research.teamId(pilot);
        if(ship.isInStarSpace()){
            var body=WorldAtlas.planet(from).orElse(null);
            departedFrom=body==null?-1:body.slot();departed=team;landing=-1;
            if(departedFrom>=0)Research.record(from,team,"orbit_departure");
        }else{
            var body=WorldAtlas.planet(pilot.serverLevel()).orElse(null);
            landing=body==null?-1:body.slot();
        }
    }
    private static boolean samples(Container inventory,SectorAtlas.Planet from){
        for(int i=0;i<inventory.getContainerSize();i++)if(SampleOrigin.from(inventory.getItem(i),from))return true;
        return false;
    }
    void surface(ServerLevel world,ServerPlayer pilot){
        if(ship.isInStarSpace())return;
        if(pilot!=null&&ship.getReentryTicks()==0&&ship.onGround()&&stationary()&&belongs(pilot)){
            // Persist the last settled launch site, even after an angled ascent or server restart.
            String dim=world.dimension().location().toString();
            double[] pad=ship.returnCoords.computeIfAbsent(dim,k->new double[2]);
            pad[0]=ship.getX();pad[1]=ship.getZ();
        }
        if(ship.tickCount%10==0&&(landing>=0||auto))onArrival(world,pilot);
    }
    void onArrival(ServerLevel world,ServerPlayer pilot){
        if(ship.isInStarSpace()||ship.getReentryTicks()>0||!stationary())return;
        var planet=WorldAtlas.planet(world).orElse(null);if(planet==null)return;
        if(landing==planet.slot()&&pilot!=null&&belongs(pilot)){
            var team=Research.teamId(pilot);
            if(team!=null&&team.equals(departed)){
                Research.record(world,team,"touchdown_"+landing);
                if(landing>0){
                    Research.record(world,team,"alien_landing");
                    if(planet.system()>=1)Research.record(world,team,"second_system");
                    if(planet.star().starClass().exotic()||planet.system()>=2)Research.record(world,team,"neutron_system");
                }
                if(landing==0&&departedFrom>0){
                    var atlas=WorldAtlas.get(pilot.server);
                    var from=atlas.active(departedFrom)?atlas.slot(departedFrom):null;
                    if(from!=null&&Research.hasEvent(world,team,"touchdown_"+departedFrom)
                            &&(samples(this,from)||samples(pilot.getInventory(),from))){
                        Research.record(world,team,"sample_return");
                        FlightChart.tell(pilot,"samples",from.code());
                    }else FlightChart.tell(pilot,"missing_sample");
                    if(from!=null&&from.system()>=1&&!isEmpty())Research.record(world,team,"manual_far_return");
                }
            }
            landing=-1;
        }
        if(!auto||owner==null||landing>=0||ship.tickCount%20!=0)return;
        boolean unload=planet.home();
        if(unload?isEmpty():load()>=capacity)return;
        var around=ship.blockPosition();
        for(int dy=-2;dy<=1;dy++)for(BlockPos pos:BlockPos.betweenClosed(around.offset(-4,dy,-4),around.offset(4,dy,4))){
            if(world.hasChunkAt(pos)&&world.getBlockEntity(pos) instanceof Warehouse.Stock stock&&stock.flightDock(owner)){
                dockTransfer(stock,unload);
                if(unload?isEmpty():load()>=capacity)return;
            }
        }
    }
    void save(CompoundTag tag){
        tag.putInt("Capacity",capacity);tag.putInt("Integrity",integrity);tag.putBoolean("AutoDock",auto);
        if(warpStabilizer)tag.putBoolean("WarpMod",true);
        if(pulseCannon)tag.putBoolean("CannonMod",true);
        tag.putInt("DepartedFrom",departedFrom);tag.putInt("Landing",landing);
        if(departed!=null)tag.putUUID("Departed",departed);
        if(owner!=null)tag.putUUID("ShipTeam",owner);
        var slots=NonNullList.withSize(9,ItemStack.EMPTY);
        for(int i=0;i<9;i++)slots.set(i,getItem(i));
        var contents=new CompoundTag();
        ContainerHelper.saveAllItems(contents,slots,ship.registryAccess());
        tag.put("Manifest",contents);
    }
    void load(CompoundTag tag){
        capacity=switch(tag.getInt("Capacity")){case 32 -> 32;case 64 -> 64;case 128 -> 128;default -> 16;};
        integrity=tag.contains("Integrity")?Math.clamp(tag.getInt("Integrity"),1,maxIntegrity()):100;
        warpStabilizer=tag.getBoolean("WarpMod");
        pulseCannon=tag.getBoolean("CannonMod");
        owner=tag.hasUUID("ShipTeam")?tag.getUUID("ShipTeam"):null;
        auto=tag.getBoolean("AutoDock");
        departed=tag.hasUUID("Departed")?tag.getUUID("Departed"):null;
        departedFrom=tag.contains("DepartedFrom")?tag.getInt("DepartedFrom"):-1;
        landing=tag.contains("Landing")?tag.getInt("Landing"):-1;
        var slots=NonNullList.withSize(9,ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("Manifest"),slots,ship.registryAccess());
        for(int i=0;i<9;i++)setItem(i,slots.get(i));
        ship.syncHoldState();
    }
    void duplicateTo(ShipHold to){
        to.owner=owner;to.auto=auto;to.integrity=integrity;to.capacity=capacity;
        to.warpStabilizer=warpStabilizer;to.pulseCannon=pulseCannon;
        to.departed=departed;to.departedFrom=departedFrom;to.landing=landing;
        for(int i=0;i<9;i++)to.setItem(i,getItem(i).copy());
        to.ship.syncHoldState();
    }
}
