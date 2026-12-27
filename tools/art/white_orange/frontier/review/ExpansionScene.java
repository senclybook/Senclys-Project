package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import plan.sencly.multiblock.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.research.Research;
import plan.sencly.research.TeamSeed;
import static plan.sencly.multiblock.MultiblockBlueprint.*;

/** Disposable expansion QA world. Inject into the test core only, never into the client add-on. */
final class ExpansionScene {
    private static final int Y=170, MIN_X=-37, MAX_X=35, MIN_Z=-28, MAX_Z=34;
    private record Site(MultiblockBlueprint bp,int x,int z,int tiers,int anchor){
        Site(MultiblockBlueprint bp,int x,int z,int tiers){this(bp,x,z,tiers,1);}
        BlockPos at(){return new BlockPos(x,Y,z);}
        BlockPos at(Slot s){return at().offset(s.lx(),s.ly(),s.lz());}
        String part(Slot s){
            if(bp==INDUCTION_FURNACE&&tiers==3&&s.role()==Role.HEAT_COIL)return "sencly:phase_coil";
            if(bp==INTERSTELLAR_TOWER&&s.role()==Role.POWER_PORT&&s.lx()==0)return "sencly:transit_power_inlet";
            if(this==REACTOR&&s.role()==Role.POWER_PORT)return "sencly:grid_power_inlet";
            return s.preferredBlockId();
        }
    }
    private static final Site REACTOR=new Site(CHEMICAL_TOWER,-10,-5,4);
    private static final Site PORT=new Site(INTERSTELLAR_TOWER,12,15,3);
    private static final Site COLD=new Site(ARTIFICIAL_STAR,-28,16,1);
    private static final Site HOT=new Site(ARTIFICIAL_STAR,-14,16,1);
    private static final List<Site> SITES=List.of(
        new Site(INDUCTION_FURNACE,-26,-23,2),new Site(INDUCTION_FURNACE,-13,-23,3),
        new Site(LITHOGRAPHY_ARRAY,9,-23,2),new Site(LITHOGRAPHY_ARRAY,22,-23,3),
        new Site(CHEMICAL_TOWER,-28,-5,1),new Site(CHEMICAL_TOWER,-19,-5,4,2),REACTOR,
        new Site(ORBITAL_LINE,10,-7,4),new Site(ORBITAL_LINE,23,-7,4,2),
        COLD,HOT,PORT);
    private static final Set<ChunkPos> tickets=new HashSet<>();
    private static ServerLevel world;
    private static UUID team;
    private static long exported,consumed,products;
    private static int elapsed;

    private static void require(boolean ok,String what){
        if(!ok)throw new AssertionError("Expansion scene: "+what);
    }
    private static void put(BlockPos at,Block block){
        require(world.getBlockState(at).isAir()&&world.setBlock(at,block.defaultBlockState(),18),
                "occupied or not placed "+block+" at "+at);
    }
    private static Block block(String id){
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElseThrow();
    }
    private static ItemStack stack(String id,int amount){
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly:"+id)).orElseThrow(),amount);
    }
    private static Block surface(int x,int z,int edge){
        if(edge==0)return Blocks.POLISHED_DEEPSLATE;
        if(edge==1)return (Math.abs(x+z)%12==0)?Blocks.SEA_LANTERN:Blocks.WHITE_CONCRETE;
        boolean cross=z==-12||z==12,axis=x==-2||x==-1;
        if(cross||axis)return cross&&axis?Blocks.SEA_LANTERN:Blocks.GRAY_CONCRETE;
        if(z==-13||z==-11||z==11||z==13)return Math.floorMod(x,8)==0?Blocks.SEA_LANTERN:Blocks.POLISHED_ANDESITE;
        if(x==-3||x==0)return Math.floorMod(z,6)<3?Blocks.WHITE_CONCRETE:Blocks.POLISHED_ANDESITE;
        for(var s:SITES){
            int dx=Math.abs(x-s.x);
            if(z==s.z-2&&dx<=2)return dx==0?Blocks.ORANGE_CONCRETE:Blocks.WHITE_CONCRETE;
        }
        return Math.floorMod(x+4,8)==0||Math.floorMod(z,8)==0?Blocks.SMOOTH_STONE:Blocks.LIGHT_GRAY_CONCRETE;
    }
    private static void platform(){
        for(int cx=MIN_X>>4;cx<=MAX_X>>4;cx++)for(int cz=MIN_Z>>4;cz<=MAX_Z>>4;cz++){
            if(world.setChunkForced(cx,cz,true))tickets.add(new ChunkPos(cx,cz));
            world.getChunk(cx,cz);
        }
        for(int x=MIN_X;x<=MAX_X;x++)for(int z=MIN_Z;z<=MAX_Z;z++){
            int u=Math.min(x-MIN_X,MAX_X-x),v=Math.min(z-MIN_Z,MAX_Z-z);
            int edge=Math.min(Math.min(u,v),u+v-4);
            if(edge<0)continue;
            var at=new BlockPos(x,Y-2,z);
            put(at,surface(x,z,edge));
            if(edge==0)put(at.below(),Blocks.POLISHED_ANDESITE);
        }
    }
    private static MultiblockHost host(Site site){
        return (MultiblockHost)Objects.requireNonNull(world.getBlockEntity(site.at()),site.toString());
    }
    private static void check(Site site,int tier){
        var host=host(site);
        var result=host.checkAndUpdate(world);
        var bp=MultiblockHost.activeDesign(host);
        require(team.equals(host.factoryTeam())&&result.formed()&&result.tiers()==tier&&result.facing()==Facing.NORTH
                &&bp.id().equals(site.bp.id())&&bp.anchor()==site.anchor,
                site+" wanted stage "+tier+" found "+result.tiers()+" anchor "+bp.anchor()+" "+result.mismatches().stream().limit(3).toList());
    }
    private static void draw(Site site){
        put(site.at(),block(site.bp.controllerId()));
        var be=Objects.requireNonNull(world.getBlockEntity(site.at()));
        var tag=be.saveWithoutMetadata(world.registryAccess());
        tag.putUUID("Team",team);
        tag.putUUID("ResearchTeam",team);
        if(site.bp==ARTIFICIAL_STAR)tag.putUUID("team",team);
        be.loadWithComponents(tag,world.registryAccess());
        MultiblockHost.stamp(host(site),VERSION);
        // Read the old drawing through the public API. Clear the temporary hint before the
        // first check so the server must recognise the installed cap or bay on its own.
        var bp=site.bp;
        if(site.anchor>1){
            var data=be.getPersistentData();
            data.putInt(MultiblockHost.ANCHOR_KEY,site.anchor);
            try{bp=MultiblockHost.activeDesign(host(site));}
            finally{data.remove(MultiblockHost.ANCHOR_KEY);}
            require(bp.anchor()==site.anchor,"missing anchor "+site);
        }
        // Grow the actual installation. No prior cell may be moved, overwritten or removed.
        var installed=new HashSet<Slot>();
        for(int n=site.anchor;n<=site.tiers;n++){
            var slots=bp.slotsForTiers(n);
            require(new HashSet<>(slots).containsAll(installed),"non-additive stage "+n+" "+site);
            for(var s:slots)if(s.material()&&installed.add(s))put(site.at(s),block(site.part(s)));
            check(site,n);
        }
    }
    private static void fittings(Site site,List<Pos> sockets,Role role){
        for(var socket:sockets){
            var at=site.at().offset(socket.x(),socket.y(),socket.z());
            put(at.below(),Blocks.POLISHED_ANDESITE);
            put(at,block(role.material));
        }
        check(site,site.tiers);
    }
    private static LogisticsTower.TowerBE port(){return (LogisticsTower.TowerBE)host(PORT);}
    private static Substation.StarUnit star(Site site){return (Substation.StarUnit)host(site);}
    static void build(ServerPlayer p){
        require("expansion".equals(System.getProperty("sencly.qa"))&&world==null&&p.isCreative()
                &&p.serverLevel().getServer().isSameThread(),"requires isolated creative expansion world");
        require(INDUCTION_FURNACE.maxTiers()==3&&INTERSTELLAR_TOWER.maxTiers()==3,"incorrect core");
        world=p.serverLevel();
        team=Objects.requireNonNull(Research.teamId(p),"QA team");
        TeamSeed.prepare(world,team);
        elapsed=0;
        exported=consumed=products=0;
        platform();
        for(var s:SITES)draw(s);
        fittings(PORT,TierBenefits.FREIGHT_SOCKETS,Role.WORK_CELL);
        fittings(HOT,StarCooling.SOCKETS,Role.CHILLER);
        var port=port();
        port.setItem(LogisticsTower.SLOT_DRONES,stack("logistics_drone",LogisticsMath.MAX_DRONES));
        port.setItem(LogisticsTower.SLOT_VESSELS,stack("logistics_vessel",LogisticsMath.MAX_VESSELS));
        port.setItem(LogisticsTower.SLOT_WARP,new ItemStack(Sencly.WARPER.get(),16));
        require(((ProcessPlant)host(REACTOR)).verify(world),"reactor access");
        require(star(HOT).multiblockItems().insertItem(0,stack("antimatter_fuel_rod",1),false).isEmpty(),"star fuel");
        System.out.println("[Expansion] constructed "+SITES.size()+" machines, including two migrated and extended in place");
    }

    /** QA load bank on the real extraction API. Route part of the extracted FE to the new
     * tower and port. Never write burn, progress, lamp, formed or buffer state by hand. */
    static void tick(ServerPlayer p){
        if(world==null||world!=p.serverLevel())return;
        elapsed++;
        var source=star(HOT);
        var fuel=source.multiblockItems();
        if(fuel==null)return;
        if(fuel.getStackInSlot(0).isEmpty())fuel.insertItem(0,stack("antimatter_fuel_rod",1),false);
        int power=source.extractMultiblockEnergy(Integer.MAX_VALUE,false);
        exported+=power;
        int drain=host(REACTOR).receiveMultiblockEnergy(power,false);
        consumed+=drain;
        port().receiveMultiblockEnergy(power-drain,false);
        var stock=host(REACTOR).multiblockItems();
        if(stock==null)return;
        if(stock.getStackInSlot(0).getCount()<16)
            require(stock.insertItem(0,stack("spiniform_crystal",32),false).isEmpty(),"spiniform feed");
        for(int i=PlantStock.OUTPUT;i<PlantStock.SIZE;i++){
            var product=stock.extractItem(i,64,false);
            if(product.isEmpty())continue;
            require(product.is(stack("carbon_nanotube",1).getItem()),"unexpected order "+product);
            products+=product.getCount();
        }
    }
    static void verify(ServerPlayer p){
        require(world==p.serverLevel()&&team.equals(Research.teamId(p)),"world or team changed");
        for(var site:SITES){
            check(site,site.tiers);
            var design=MultiblockHost.activeDesign(host(site));
            for(var s:design.slotsForTiers(site.tiers))if(s.solid()){
                var at=site.at(s);
                require(world.getBlockState(at).is(block(site.part(s))),"unexpected material "+site+" at "+at);
            }
        }
        var port=port();
        require(port.maxInputRate()==TierBenefits.freightInput(LogisticsMath.ILS_MAX_IN,3,2)
                &&port.vesselCount()==LogisticsMath.MAX_VESSELS&&port.droneCount()==LogisticsMath.MAX_DRONES,"starport fittings");
        require(star(HOT).effectiveGeneration()==StarCooling.generation(2)&&star(COLD).effectiveGeneration()==StarCooling.BASE,"cooling loops");
        if(elapsed>=40){
            require(exported>0&&consumed>0&&port.getEnergyStored()>0&&star(HOT).burn>0
                    &&star(HOT).getBlockState().getValue(WorkshopVisual.WORKING),"no active star");
            require(star(COLD).burn==0&&star(COLD).getEnergyStored()==0
                    &&!star(COLD).getBlockState().getValue(WorkshopVisual.WORKING),"cold star lit");
        }
        if(elapsed>=240)require(products>0,"no tower output: "+((ProcessPlant)host(REACTOR)).work.state);
        System.out.println("[Expansion] verified "+SITES.size()+" machines at "+elapsed+" ticks, extracted "+exported+
                " FE, tower received "+consumed+" FE, produced "+products+" nanotubes");
    }
    record Sample(String site,int grade,BlockPos at,Slot slot,boolean annex,boolean working){}
    /** Immutable coordinates handed to the real render thread after server validation. */
    static List<Sample> samples(){
        var all=new ArrayList<Sample>();
        for(var site:SITES){
            var design=MultiblockHost.activeDesign(host(site));
            var anchor=Set.copyOf(design.slotsForTiers(site.anchor));
            int finish=site.bp==INTERSTELLAR_TOWER?4:site.bp==INDUCTION_FURNACE?(site.tiers==3?2:1):0;
            int grade=site.bp==ARTIFICIAL_STAR?91:site.tiers==1?1:site.anchor*100+site.tiers*10+finish;
            for(var slot:design.slotsForTiers(site.tiers))if(slot.solid()){
                all.add(new Sample(site.bp.path(),grade,site.at(slot),slot,!anchor.contains(slot),site==HOT));
            }
        }
        return List.copyOf(all);
    }
    static void release(ServerPlayer p){
        if(world==null||world!=p.serverLevel())return;
        for(var chunk:tickets)world.setChunkForced(chunk.x,chunk.z,false);
        tickets.clear();
        world=null;
    }
}
