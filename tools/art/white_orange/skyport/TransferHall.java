package plan.sencly;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static net.minecraft.world.level.block.Blocks.*;

/** An original walk-in freight desk and a physical, signposted route. Only used by the map builder. */
final class TransferHall {
    static final BlockPos START = new BlockPos(-2,169,-26);
    static final BlockPos PICKUP = new BlockPos(-5,170,-22);
    private static final Direction[] DIRS = {Direction.EAST,Direction.WEST,Direction.NORTH,Direction.SOUTH};
    private final ServerLevel world;
    private int count;

    private TransferHall(ServerLevel world) { this.world=world; }

    private void put(int x,int y,int z,Block block) {
        var at=new BlockPos(x,y,z);
        if (!world.isEmptyBlock(at) || !world.setBlock(at,block.defaultBlockState(),18))
            throw new IllegalStateException("Freight desk occupied at "+at);
        count++;
    }

    private void directions(int x,int z,String... lines) {
        put(x,169,z,POLISHED_DEEPSLATE);
        put(x,170,z,ORANGE_CONCRETE);
        var at=new BlockPos(x,171,z);
        var state=DARK_OAK_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16,8);
        if (!world.isEmptyBlock(at) || !world.setBlock(at,state,18))
            throw new IllegalStateException("No room for route marker at "+at);
        var sign=(SignBlockEntity)world.getBlockEntity(at);
        var text=new SignText().setColor(DyeColor.WHITE).setHasGlowingText(true);
        for(int i=0;i<lines.length;i++)text=text.setMessage(i,Component.literal(lines[i]));
        sign.setText(text,true);
        sign.setText(text,false);
        sign.setWaxed(true);
        count++;
    }

    static int build(ServerLevel w) {
        var desk=new TransferHall(w);
        for (int x=-6;x<=-4;x++) {
            desk.put(x,169,-22,x==-5?POLISHED_DEEPSLATE:SMOOTH_QUARTZ);
            for(int y=169;y<=172;y++)
                desk.put(x,y,-21,y==170?GRAY_CONCRETE:x==-5?CYAN_CONCRETE:POLISHED_ANDESITE);
            desk.put(x,172,-22,x==-5?SEA_LANTERN:ORANGE_CONCRETE);
            if (x!=-5) desk.put(x,170,-22,ORANGE_CONCRETE);
        }
        desk.put(PICKUP.getX(),PICKUP.getY(),PICKUP.getZ(),Warehouse.CRATE.get());
        var stock=(Warehouse.Stock)w.getBlockEntity(PICKUP);
        stock.getPersistentData().putBoolean(Sencly.WRECK_SALVAGE,true);
        stock.setChanged();
        // The visitor's own claim uses the normal game receipt and the normal per-player lock.
        var route=Route.get(w);
        route.wreck=PICKUP;
        route.deferred=false;
        route.signalOnly=false;
        route.pendingArrival.clear();
        route.watching.clear();
        route.awaiting.clear();
        route.enrolled.clear();
        route.setDirty();
        desk.directions(1,-22,"天书 · 云港","右侧签收装备","前行至十字路","左试用 右收货");
        desk.directions(1,-10,"东桥去装备站","西廊看铜铁线","直行至母港","南桥通向防区");
        desk.directions(-7,10,"左看星际港","右看恒星组","沿西侧廊道","穿过南桥");
        desk.directions(-8,31,"南桥 · 防区","在桥头取物资","手动开战","可随时返程");
        return desk.count;
    }

    /** Require a two-block-high route, with a real deck under foot. No creative flight shortcuts. */
    static int walk(ServerLevel w) {
        var queue=new ArrayDeque<BlockPos>();
        Set<BlockPos> seen=new HashSet<>();
        queue.add(START);
        while(!queue.isEmpty()) {
            var pos=queue.removeFirst();
            if (pos.getX() < -38 || pos.getX()>69 || pos.getZ() < -28 || pos.getZ()>80 || !seen.add(pos))
                continue;
            if (!w.isEmptyBlock(pos) || !w.isEmptyBlock(pos.above())
                    || !w.getBlockState(pos.below()).isCollisionShapeFullBlock(w,pos.below())) {
                seen.remove(pos);
                continue;
            }
            for(var direction:DIRS)queue.addLast(pos.relative(direction));
        }
        for(var pos:new BlockPos[]{PICKUP.north().below(), new BlockPos(-24,169,-12),
                new BlockPos(51,169,-12), new BlockPos(12,169,13),
                new BlockPos(-7,169,27), new BlockPos(-2,169,38),
                new BlockPos(-6,169,43),new BlockPos(-4,169,58)}) {
            if (!seen.contains(pos))throw new IllegalStateException("Walkway unavailable at "+pos);
        }
        return seen.size();
    }
}
