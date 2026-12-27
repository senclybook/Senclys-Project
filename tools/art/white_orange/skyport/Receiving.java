package plan.sencly;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import plan.sencly.research.Research;

import static net.minecraft.world.level.block.Blocks.*;

/** Two self-contained working lines. Only the overhead coal bins are filled by the builder. */
final class Receiving {
    private static final int DRILL=-31, FURNACE=-23, STORE=-14, COAL=64, SLOT=53;
    private record Lane(int z,String metal,Block deposit,Block trim,Item raw,Item ingot) {
        BlockPos at(int x) { return new BlockPos(x,170,z); }
        Direction aisle() { return z==-15 ? Direction.SOUTH : Direction.NORTH; }
        Block device(int x) {
            return x==DRILL ? Industry.MINER.get() : x==FURNACE ? Industry.SMELTER.get() : Industry.BELT.get();
        }
    }
    private static List<Lane> lanes() {
        return List.of(
            new Lane(-15,"铜",Industry.COPPER.get(),WAXED_CUT_COPPER,Items.RAW_COPPER,Items.COPPER_INGOT),
            new Lane(-9,"铁",Industry.IRON.get(),IRON_BLOCK,Items.RAW_IRON,Items.IRON_INGOT));
    }

    private final Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
    private final Map<BlockPos,List<String>> labels=new LinkedHashMap<>();

    private static void require(boolean ok,String detail) {
        if(!ok) throw new IllegalStateException("Receiving / "+detail);
    }
    private void put(BlockPos pos,BlockState state) {
        int z=pos.getZ();
        require(pos.getX()>=-33 && pos.getX()<=-13 && pos.getY()>=169 && pos.getY()<=175
            && z>=-17 && z<=-7 && (z< -13 || z> -11),"outside bay "+pos);
        require(blocks.putIfAbsent(pos,state)==null,"overlap "+pos);
    }
    private void put(BlockPos pos,Block block) { put(pos,block.defaultBlockState()); }
    private void label(Lane line,int x,String... lines) {
        var face=line.aisle();
        var pos=line.at(x).below().relative(face);
        put(pos,WARPED_WALL_SIGN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,face));
        labels.put(pos,List.of(lines));
    }

    private void design(Lane line) {
        var back=line.aisle().getOpposite();
        // The low cut bank leaves the working deposit visible from the central walkway.
        var foot=line.at(DRILL).below();
        put(foot.west(2),TUFF);
        put(foot.west(2).above(),ANDESITE_SLAB);
        put(foot.west(),ANDESITE);
        put(foot.west().above(),STONE_SLAB);
        put(foot.west().relative(back),TUFF);
        put(foot.relative(back),STONE);
        put(foot.relative(back).above(),ANDESITE_SLAB);
        put(foot.relative(back,2),ANDESITE_SLAB);
        put(foot.east().relative(back),TUFF_SLAB);
        for(int x=DRILL;x<=STORE;x++) {
            var at=line.at(x);
            Block bed=switch(x) {
                case DRILL -> line.deposit();
                case FURNACE,STORE -> POLISHED_DEEPSLATE;
                case FURNACE-1,FURNACE+1 -> ORANGE_CONCRETE;
                case DRILL+1,STORE-1 -> line.trim();
                case -28,-18 -> SEA_LANTERN;
                case -27,-19 -> SMOOTH_QUARTZ;
                default -> POLISHED_ANDESITE;
            };
            put(at.below(),bed);
            if(x==STORE) put(at,Warehouse.BLOCK.get());
            else put(at,line.device(x).defaultBlockState().setValue(MachineBlock.FACING,Direction.EAST));
        }

        // A narrow, lit frame behind the furnace. The top and aisle side of both stores stay open.
        put(line.at(FURNACE).above(),Warehouse.BLOCK.get());
        for(int dx=-1;dx<=1;dx++) {
            var post=line.at(FURNACE+dx).relative(back);
            put(post.below(),POLISHED_DEEPSLATE);
            put(post.below().relative(back),SMOOTH_STONE_SLAB);
            if(dx!=0) {
                put(post,ORANGE_CONCRETE);
                put(post.above(),WHITE_CONCRETE);
            }
            put(post.above(2),dx==0 ? SEA_LANTERN : SMOOTH_QUARTZ);
            put(post.above(3),SMOOTH_STONE_SLAB);
        }
        var dock=line.at(STORE).relative(back);
        put(dock.below(),POLISHED_ANDESITE);
        put(dock,line.trim());
        put(dock.above(),SMOOTH_STONE_SLAB);
        put(dock.east().below(),ORANGE_CONCRETE);
        put(dock.east(),POLISHED_DEEPSLATE_SLAB);
        label(line,FURNACE,"自动冶炼炉","煤放炉顶工业仓","一煤炼八锭");
        label(line,STORE,line.metal()+"锭入库","空手右键上方","查看库存");
    }

    static int build(ServerPlayer p) {
        var w=p.serverLevel();
        var team=Research.teamId(p);
        require(team!=null && !p.isSpectator() && p.mayBuild(),"builder must have a production team");
        var site=new Receiving();
        var lines=lanes();
        for(var line:lines) site.design(line);
        for(var pos:site.blocks.keySet())
            require(w.hasChunkAt(pos) && w.isEmptyBlock(pos),"unavailable or occupied "+pos);
        for(var entry:site.blocks.entrySet()) {
            var pos=entry.getKey();
            require(w.setBlock(pos,entry.getValue(),Block.UPDATE_CLIENTS),"placement "+pos);
            if(w.getBlockEntity(pos) instanceof Machine m) {
                m.bind(p);
                require(team.equals(m.operator) && m.authorized(),"operator or gate "+pos);
            } else if(w.getBlockEntity(pos) instanceof Warehouse.Stock stock) {
                require(stock.getContainerSize()==54 && stock.isEmpty(),"fresh warehouse "+pos);
                stock.getPersistentData().putUUID("BuilderTeam",team);
                stock.setChanged();
            }
        }
        for(var line:lines) {
            var top=warehouse(w,line.at(FURNACE).above());
            top.setItem(SLOT,new ItemStack(Items.COAL,COAL));
            top.setChanged();
            require(warehouse(w,line.at(STORE)).isEmpty(),"opening stock "+line.metal());
        }
        site.labels.forEach((pos,linesOfText)->{
            var sign=(SignBlockEntity)w.getBlockEntity(pos);
            var text=new SignText().setColor(DyeColor.WHITE).setHasGlowingText(true);
            for(int i=0;i<linesOfText.size();i++) text=text.setMessage(i,Component.literal(linesOfText.get(i)));
            sign.setText(text,true);
            sign.setWaxed(true);
            sign.setChanged();
        });
        return site.blocks.size();
    }

    private static Warehouse.Stock warehouse(ServerLevel w,BlockPos pos) {
        require(w.getBlockState(pos).is(Warehouse.BLOCK.get()) && w.getBlockEntity(pos) instanceof Warehouse.Stock stock
            && stock.getContainerSize()==54,"missing industrial warehouse "+pos);
        return (Warehouse.Stock)w.getBlockEntity(pos);
    }
    static int count(ServerLevel w) {
        int delivered=0;
        for(var line:lanes()) delivered+=warehouse(w,line.at(STORE)).countItem(line.ingot());
        return delivered;
    }

    private static int units(ItemStack stack,Item item,BlockPos pos) {
        require(stack.isEmpty() || stack.is(item),"wrong cargo "+pos);
        return stack.getCount();
    }

    /** No player identity, cached entities or writes. Works on either side of the export/reload. */
    static void check(ServerLevel w) {
        UUID team=null;
        for(var line:lanes()) {
            var output=warehouse(w,line.at(STORE));
            var fuel=warehouse(w,line.at(FURNACE).above());
            if(team==null) team=output.owner();
            require(team!=null && team.equals(output.owner()) && team.equals(fuel.owner()),"stock owner "+line.metal());
            int delivered=0;
            for(int i=0;i<54;i++) delivered+=units(output.getItem(i),line.ingot(),line.at(STORE));
            int coal=units(fuel.getItem(SLOT),Items.COAL,line.at(FURNACE).above());
            require(delivered>0 && coal>0 && coal<COAL && fuel.countItem(Items.COAL)==coal,"no receipt or fuel draw "+line.metal());
            int raw=0,finished=delivered,charge=0;
            for(int x=DRILL;x<STORE;x++) {
                var pos=line.at(x);
                require(w.getBlockState(pos).is(line.device(x)) && w.getBlockEntity(pos) instanceof Machine,"device "+pos);
                var machine=(Machine)w.getBlockEntity(pos);
                require(machine.direction()==Direction.EAST && team.equals(machine.operator)
                    && machine.authorized() && !machine.extract,"routing or operator "+pos);
                if(x<=FURNACE) raw+=units(machine.cargo,line.raw(),pos);
                else finished+=units(machine.cargo,line.ingot(),pos);
                if(x<FURNACE) raw+=units(machine.head,line.raw(),pos);
                else finished+=units(machine.head,line.ingot(),pos);
                if(x==FURNACE) {
                    require(machine instanceof Smelter,"wrong furnace "+pos);
                    charge=machine.charge;
                }
            }
            var ore=line.at(DRILL).below();
            require(w.getBlockState(ore).is(line.deposit()) && w.getBlockEntity(ore) instanceof OreCell,"deposit "+ore);
            int mined=((OreCell)w.getBlockEntity(ore)).mined;
            require(raw>0 && finished>delivered && charge>=0 && charge<=Machine.PER_COAL
                && (COAL-coal)*Machine.PER_COAL==finished+charge,"line or heat imbalance "+line.metal());
            if(!Production.get(w).infinite() && Research.infiniteLevel(w,team,
                    plan.sencly.research.InfiniteTech.Track.MINING_YIELD)==0)
                require(mined==raw+finished,"ore imbalance "+line.metal()+" "+mined+" / "+raw+" / "+finished);
        }
    }
}
