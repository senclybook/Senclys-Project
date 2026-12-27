package plan.senclydocks;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.multiblock.MultiblockHost;
import static plan.sencly.multiblock.MultiblockBlueprint.*;

/** Client-only physical footprints. Never loads the expansion's package-private anchor API. */
final class SiteReadout {
    record Pattern(String site,int grade){}
    record Station(Pattern pattern,int turn){}
    private record Key(String site,int stages,int anchor){}
    private record Layout(MultiblockBlueprint bp,int stages,int anchor,List<Slot> probes,List<Slot> body,
                          Slot coil,int x0,int y0,int z0,int x1,int y1,int z1){}
    private static final boolean EXPANDED=INDUCTION_FURNACE.maxTiers()==3&&INTERSTELLAR_TOWER.maxTiers()==3;
    private static final Set<MultiblockBlueprint> CHANGED=Set.of(CHEMICAL_TOWER,ORBITAL_LINE,
        INDUCTION_FURNACE,LITHOGRAPHY_ARRAY,INTERSTELLAR_TOWER);
    private static final Map<String,List<Layout>> DESIGNS=new HashMap<>();

    private static Map<Key,List<Slot>> extensions(){
        var groups=new HashMap<Key,List<Slot>>();
        try(var in=new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                SiteReadout.class.getResourceAsStream("/extended-sites.tsv")),StandardCharsets.UTF_8))){
            for(String line;(line=in.readLine())!=null;){
                var c=line.split("\t",-1);
                if(c.length!=8)throw new IllegalArgumentException("Malformed extended site row");
                var key=new Key(c[0],Integer.parseInt(c[1]),Integer.parseInt(c[2]));
                // Slot.ly is already relative to the controller. Do not subtract the floor offset again.
                var slot=new Slot(Integer.parseInt(c[3]),Integer.parseInt(c[4]),Integer.parseInt(c[5]),
                                  Role.valueOf(c[6]),c[7]);
                groups.computeIfAbsent(key,k->new ArrayList<>()).add(slot);
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        return groups;
    }
    static {
        var extended=EXPANDED?extensions():Map.<Key,List<Slot>>of();
        for(var bp:MultiblockBlueprint.ALL){
            var variants=new ArrayList<Layout>();
            var base=Set.copyOf(bp.slotsForTiers(1));
            for(int n=bp.maxTiers();n>0;n--){
                if(EXPANDED&&n>1&&CHANGED.contains(bp)){
                    int count=bp==CHEMICAL_TOWER||bp==ORBITAL_LINE?n:1;
                    for(int a=1;a<=count;a++){
                        var key=new Key(bp.path(),n,a);
                        var solid=Objects.requireNonNull(extended.remove(key),key::toString);
                        variants.add(layout(bp,n,a,solid,base));
                    }
                }else{
                    var solid=bp.slotsForTiers(n).stream().filter(Slot::solid).toList();
                    variants.add(layout(bp,n,0,solid,base));
                }
            }
            DESIGNS.put(bp.controllerId(),List.copyOf(variants));
        }
        if(!extended.isEmpty())throw new IllegalArgumentException("Unexpected extended sites "+extended.keySet());
    }

    // Check the last added wing first. For lines and columns, old sockets and jackets
    // distinguish structures with the same dimensions but different installed anchors.
    private static int priority(MultiblockBlueprint bp,Slot s){
        if(bp==ORBITAL_LINE)return s.lz()+(s.lx()==0&&s.ly()==0?100:0);
        if(bp==CHEMICAL_TOWER)return s.ly()+(s.lx()==0&&s.lz()==1?100:0);
        return Math.abs(s.lx())*64+s.lx();
    }
    private static Layout layout(MultiblockBlueprint bp,int n,int anchor,List<Slot> solid,Set<Slot> base){
        var probes=new ArrayList<Slot>();
        var body=new ArrayList<Slot>();
        var cap=solid.stream().max(Comparator.comparingInt(s->
            (bp==PROCESSING_ARRAY||bp==ORBITAL_LINE?s.lz()*64+s.ly():s.ly()*64+s.lz()))).orElseThrow();
        Slot coil=null;
        for(var s:solid){
            if(s.role()==Role.HEAT_COIL)coil=s;
            // In anchor 1 the original roof and loading bay still match the one-stage base.
            // Test them too: switching to anchor 2 need not change the last bay at all.
            boolean joint=bp==ORBITAL_LINE&&(s.role()==Role.OUTLET||s.role()==Role.POWER_PORT)
                       ||bp==CHEMICAL_TOWER&&(s.role()==Role.DUCT||s.role()==Role.CHILLER);
            if(s==cap||s.role()==Role.HEAT_COIL||(anchor!=0&&(joint||!base.contains(s))))probes.add(s);
            else body.add(s);
        }
        if(anchor!=0)probes.sort(Comparator.<Slot>comparingInt(s->priority(bp,s)).reversed());
        var x=solid.stream().mapToInt(Slot::lx).summaryStatistics();
        var y=solid.stream().mapToInt(Slot::ly).summaryStatistics();
        var z=solid.stream().mapToInt(Slot::lz).summaryStatistics();
        return new Layout(bp,n,anchor,List.copyOf(probes),List.copyOf(body),coil,
            x.getMin(),y.getMin(),z.getMin(),x.getMax(),y.getMax(),z.getMax());
    }
    static Set<String> controllers(){return DESIGNS.keySet();}
    static String name(BlockState state){return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();}
    static BlockPos offset(BlockPos pos,int x,int y,int z,int turn){
        return switch(turn){
            case 0->pos.offset(x,y,z);
            case 1->pos.offset(-z,y,x);
            case 2->pos.offset(-x,y,-z);
            default->pos.offset(z,y,-x);
        };
    }
    private static String actual(ClientLevel level,BlockPos at,int turn,Slot slot){
        var p=offset(at,slot.lx(),slot.ly(),slot.lz(),turn);
        return name(level.getBlockState(p));
    }
    private static boolean loaded(ClientLevel level,BlockPos at,Layout l,int turn){
        var a=offset(at,l.x0,l.y0,l.z0,turn);
        var b=offset(at,l.x1,l.y1,l.z1,turn);
        return level.hasChunksAt(new BlockPos(Math.min(a.getX(),b.getX()),a.getY(),Math.min(a.getZ(),b.getZ())),
                                 new BlockPos(Math.max(a.getX(),b.getX()),b.getY(),Math.max(a.getZ(),b.getZ())));
    }
    private static int socket(ClientLevel level,BlockPos p){
        return switch(name(level.getBlockState(p))){
            case "sencly:grid_power_inlet"->3;
            case "sencly:transit_power_inlet"->4;
            default->0;
        };
    }
    static Station inspect(ClientLevel level,BlockPos at,BlockState state,String id,Station old){
        var layouts=DESIGNS.get(id);
        if(layouts==null)return null;
        var bp=layouts.getFirst().bp;
        Direction facing=state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.NORTH);
        if(bp==ARTIFICIAL_STAR){
            if(!(level.getBlockEntity(at) instanceof MultiblockHost host)||host.multiblockItems()==null)return null;
            facing=Direction.valueOf(host.preferredFacing().name());
        }else{
            var formed=state.getBlock().getStateDefinition().getProperty("formed");
            if(formed==null||!Boolean.TRUE.equals(state.getValue(formed)))return null;
        }
        int turn=switch(facing){case EAST->1;case SOUTH->2;case WEST->3;default->0;};
        candidates: for(var l:layouts){
            if(!loaded(level,at,l,turn))continue;
            String coil=l.coil==null?null:actual(level,at,turn,l.coil);
            for(var s:l.probes){
                String block=actual(level,at,turn,s);
                if(!bp.accepts(s,block)||s.role()==Role.HEAT_COIL&&!block.equals(coil))continue candidates;
            }
            int finish=0;
            if(bp==INTERSTELLAR_TOWER||bp==PLANETARY_TOWER){
                // The side halls have their own power inputs. Only the two axial sockets select the skin.
                finish=Math.min(socket(level,at.below()),socket(level,offset(at,0,-1,l.z1,turn)));
                if(finish<3)continue;
            }else if(coil!=null)finish=coil.equals("sencly:phase_coil")?2:1;
            // On the extended core the injector's activity ring is drawn on the outer face.
            int grade=EXPANDED&&bp==ARTIFICIAL_STAR?91:l.anchor!=0?100*l.anchor+10*l.stages+finish:finish!=0?finish:l.stages;
            boolean same=old!=null&&old.turn()==turn&&old.pattern().site().equals(bp.path())&&old.pattern().grade()==grade;
            // A new binding gets a full pass. On a stable site keep checking changes to the whole
            // extension, but sweep only a small slice of the common base per five-tick refresh.
            int end=l.body.size(),start=0;
            if(same&&end>16){
                start=16*Math.floorMod(level.getGameTime()/5,(end+15)/16);
                end=Math.min(end,start+16);
            }
            for(int i=start;i<end;i++){
                var s=l.body.get(i);
                if(!bp.accepts(s,actual(level,at,turn,s)))continue candidates;
            }
            return same?old:new Station(new Pattern(bp.path(),grade),turn);
        }
        return null;
    }
}
