package plan.senclydocks;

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

/** Uses only the ordinary client snapshot. Never calls a server validity or ownership routine. */
final class SiteReadout {
    record Pattern(String site,int grade){}
    record Station(Pattern pattern,int turn){}
    private record Layout(MultiblockBlueprint bp,int stages,List<Slot> solid,Slot cap,Slot coil,
                          int x0,int y0,int z0,int x1,int y1,int z1){}
    private static final Map<String,List<Layout>> DESIGNS=new HashMap<>();
    static {
        for(var bp:MultiblockBlueprint.ALL){
            var variants=new ArrayList<Layout>();
            for(int n=bp.maxTiers();n>0;n--){
                var solid=bp.slotsForTiers(n).stream().filter(Slot::solid).toList();
                // Trains extend along Z. Columns add Y layers. The outer end is a cheap rejection probe.
                var cap=solid.stream().max(Comparator.comparingInt(s->
                    (bp==PROCESSING_ARRAY||bp==ORBITAL_LINE ? s.lz()*64+s.ly():s.ly()*64+s.lz()))).orElseThrow();
                var coil=solid.stream().filter(s->s.role()==Role.HEAT_COIL).findFirst().orElse(null);
                var x=solid.stream().mapToInt(Slot::lx).summaryStatistics();
                var y=solid.stream().mapToInt(Slot::ly).summaryStatistics();
                var z=solid.stream().mapToInt(Slot::lz).summaryStatistics();
                variants.add(new Layout(bp,n,solid,cap,coil,x.getMin(),y.getMin(),z.getMin(),x.getMax(),y.getMax(),z.getMax()));
            }
            DESIGNS.put(bp.controllerId(),List.copyOf(variants));
        }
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
            // The stellar generator already synchronises Formed and Front to the client BE for its native core.
            if(!(level.getBlockEntity(at) instanceof MultiblockHost host)||host.multiblockItems()==null)return null;
            facing=Direction.valueOf(host.preferredFacing().name());
        }else{
            var formed=state.getBlock().getStateDefinition().getProperty("formed");
            if(formed==null||!Boolean.TRUE.equals(state.getValue(formed)))return null;
        }
        int turn=switch(facing){case EAST->1;case SOUTH->2;case WEST->3;default->0;};
        for(var l:layouts){
            if(!loaded(level,at,l,turn)||!bp.accepts(l.cap,actual(level,at,turn,l.cap)))continue;
            int grade=l.stages;
            if(bp==INTERSTELLAR_TOWER||bp==PLANETARY_TOWER){
                grade=Math.min(socket(level,at.below()),socket(level,offset(at,0,-1,l.z1,turn)));
                if(grade<3)continue;
            }else if(l.coil!=null&&actual(level,at,turn,l.coil).equals("sencly:phase_coil"))grade=2;
            if(old!=null&&old.turn()==turn&&old.pattern().site().equals(bp.path())&&old.pattern().grade()==grade)return old;
            // Reject legacy footprints, partly received chunks and other mods' replacements.
            boolean matches=true;
            for(var slot:l.solid){
                if(!bp.accepts(slot,actual(level,at,turn,slot))){matches=false;break;}
            }
            if(matches)return new Station(new Pattern(bp.path(),grade),turn);
        }
        return null;
    }
}
