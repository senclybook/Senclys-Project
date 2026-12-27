package plan.sencly;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import plan.sencly.multiblock.MultiblockBlocks.EnergyHatchBE;

/** Permanent equipment for the commissioned star. Power, cooling and production run on normal tickers. */
final class StarFeed {
    private static final BlockPos HOT=new BlockPos(-14,170,16), REACTOR=new BlockPos(-10,170,-5);
    private static final BlockPos STEP=new BlockPos(-12,169,15), BANK=new BlockPos(-10,173,14);
    private static final BlockPos POLE=new BlockPos(-6,173,-9), INLET=REACTOR.below();
    private static final int CRYSTALS=64;

    private static void require(boolean ok,String detail) {
        if(!ok) throw new IllegalStateException("Skyport power / "+detail);
    }

    private static Map<BlockPos,BlockState> layout() {
        var plan=new LinkedHashMap<BlockPos,BlockState>();
        // The tower's front power outlet is under the controller. Keep its fuel port accessible.
        for(int x=-18;x<=-13;x++) plan.put(new BlockPos(x,169,15),PowerGrid.TRANSIT.get().defaultBlockState());
        for(int x=-18;x<=-15;x++) {
            plan.put(new BlockPos(x,169,14),PowerGrid.TRANSIT_CELL.get().defaultBlockState());
            if(x< -15) plan.put(new BlockPos(x,170,15),PowerGrid.TRANSIT_CELL.get().defaultBlockState());
        }
        plan.put(STEP,Substation.TRANSFORMER.get().defaultBlockState()
            .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST));
        plan.put(STEP.east(),PowerGrid.GRID.get().defaultBlockState());
        plan.put(STEP.east().north(),PowerGrid.GRID.get().defaultBlockState());
        for(int i=1;i<=4;i++) plan.put(BANK.below(i),PowerGrid.GRID.get().defaultBlockState());
        plan.put(BANK,PowerGrid.GRID_CELL.get().defaultBlockState());
        for(var top:new BlockPos[]{BANK.south(),POLE}) {
            plan.put(top.below(4),Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            plan.put(top.below(3),Blocks.ORANGE_CONCRETE.defaultBlockState());
            plan.put(top.below(2),Blocks.POLISHED_ANDESITE.defaultBlockState());
            plan.put(top.below(),Blocks.SMOOTH_QUARTZ.defaultBlockState());
        }
        plan.put(BANK.south(),Blocks.SEA_LANTERN.defaultBlockState());
        plan.put(POLE,PowerLinks.POLE.get().defaultBlockState());
        var stop=Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.WALL)
            .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH);
        plan.put(HOT.north(),stop);
        plan.put(REACTOR.north(),stop);
        return plan;
    }

    // The spool records persistent server edges, checks range and permissions, and sends its normal previews.
    private static void click(ServerPlayer p,ItemStack spool,BlockPos pos) {
        p.setPos(pos.getX()+.5,169,pos.getZ()-1.5);
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.NORTH,pos,false);
        spool.getItem().onItemUseFirst(spool,new UseOnContext(p,InteractionHand.MAIN_HAND,hit));
    }

    static int build(ServerPlayer p) {
        var w=p.serverLevel();
        require(p.isCreative() && w.getServer().isSameThread(),"creative builder required");
        require(w.getBlockEntity(HOT) instanceof Substation.StarUnit s && s.formed && s.getEnergyStored()==0
            && s.multiblockItems().getStackInSlot(0).getCount()==1,"build immediately after the star");
        require(w.getBlockEntity(HOT.below()) instanceof EnergyHatchBE source && source.powerTier()==3
            && source.canExtract(),"unbound generator outlet");
        require(w.getBlockEntity(INLET) instanceof EnergyHatchBE sink && sink.powerTier()==2 && sink.canReceive()
            && sink.getEnergyStored()==0,"wrong chemical tower inlet");
        var reactor=(ProcessPlant.Structure)w.getBlockEntity(REACTOR);
        require(reactor!=null && reactor.verify(w) && reactor.getEnergyStored()==0 && reactor.isEmpty(),"fresh reactor");
        var plan=layout();
        for(var pos:plan.keySet()) require(w.hasChunkAt(pos) && w.isEmptyBlock(pos),"occupied "+pos);
        // Put devices first so cable geometry sees both terminals.
        for(boolean wiring:new boolean[]{false,true}) for(var e:plan.entrySet()) {
            var pos=e.getKey();
            var state=e.getValue();
            if((state.getBlock() instanceof PowerGrid.Cable)!=wiring) continue;
            if(state.getBlock() instanceof PowerGrid.Cable wire) state=wire.stateFor(w,pos);
            require(state.canSurvive(w,pos) && w.setBlockAndUpdate(pos,state),"installation "+pos);
        }

        var oldPos=p.position();
        var oldHand=p.getMainHandItem();
        boolean sneak=p.isShiftKeyDown();
        try {
            p.setShiftKeyDown(false);
            p.setPos(STEP.getX()+.5,169,12.5);
            var transformer=(Substation.Unit)w.getBlockEntity(STEP);
            require(transformer.claim(p),"transformer owner");
            transformer.mode=5; // Same dial setting as 8,000 V -> 2,000 V in the player's menu.
            transformer.setChanged();
            GridRouter.invalidate(w,STEP);
            var spool=new ItemStack(PowerLinks.SPOOL.get());
            p.setItemInHand(InteractionHand.MAIN_HAND,spool);
            click(p,spool,BANK);
            click(p,spool,POLE);
            click(p,spool,POLE);
            click(p,spool,INLET);
            require(PowerLinks.reachable(w,BANK).contains(INLET),"spool route");
            // Preserve enough operating time for visitors. Only the initial stack is supplied.
            if(reactor.work.parallel) require(reactor.work.control(p,6),"serial operation");
            var crystals=new ItemStack(ProductionParts.item("spiniform_crystal"),CRYSTALS);
            require(reactor.multiblockItems().insertItem(0,crystals,false).isEmpty(),"chemical feed");
        } finally {
            p.setItemInHand(InteractionHand.MAIN_HAND,oldHand);
            p.setShiftKeyDown(sneak);
            p.setPos(oldPos.x,oldPos.y,oldPos.z);
        }
        return plan.size();
    }

    static void check(ServerLevel w) {
        var star=(Substation.StarUnit)w.getBlockEntity(HOT);
        var step=(Substation.Unit)w.getBlockEntity(STEP);
        var bank=(PowerGrid.Bank)w.getBlockEntity(BANK);
        var reactor=(ProcessPlant.Structure)w.getBlockEntity(REACTOR);
        require(star.formed && star.burn>0 && star.burn<1800 && star.multiblockItems().getStackInSlot(0).isEmpty(),
            "star did not consume the initial rod");
        require(step.inputTier()==3 && step.outputTier()==2 && step.out()==Direction.EAST
            && bank.tier==2 && bank.getEnergyStored()>0,"no step-down charge");
        require(PowerLinks.reachable(w,BANK).contains(INLET),"open overhead line");
        long reserve=0;
        for(var entry:layout().entrySet()) {
            var pos=entry.getKey();
            require(w.getBlockState(pos).is(entry.getValue().getBlock()),"missing equipment "+pos);
            if(entry.getValue().is(PowerGrid.TRANSIT_CELL.get()))
                reserve+=((PowerGrid.Bank)w.getBlockEntity(pos)).getEnergyStored();
        }
        int left=reactor.countItem(ProductionParts.item("spiniform_crystal"));
        int tubes=reactor.countItem(ProductionParts.item("carbon_nanotube"));
        require(reserve>0 && reactor.readyForIO() && reactor.getEnergyStored()>0 && tubes>0
            && tubes==3*(CRYSTALS-left),"chemical delivery / "+reserve+" FE held, "+left+" input, "+tubes+" output");
        System.out.println("[Skyport] Star reserve "+reserve+" FE, step-down storage "+bank.getEnergyStored()
            +" FE, chemical tower "+reactor.getEnergyStored()+" FE, "+tubes+" nanotubes, "+left+" crystals remaining");
    }
}
