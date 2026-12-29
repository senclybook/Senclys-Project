package plan.sencly;

import static net.minecraft.world.InteractionHand.*;
import static plan.sencly.Fixture.*;
import static plan.sencly.LaserWork.Mode.*;

import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Disposable survival rig, straddling a real FTB Chunks boundary above the workshop. */
public final class LaserProbe {
    private static final BlockPos AT=new BlockPos(15,305,8);
    private final ServerLevel world;
    private final Operator p;
    private BlockPos veto;
    private int denials;
    private final List<ItemStack> loot=new ArrayList<>();

    @SubscribeEvent public void gather(BlockDropsEvent e) {
        if(e.getBreaker()==p) for(var drop:e.getDrops()) loot.add(drop.getItem().copy());
    }

    static final class Operator extends ServerPlayer {
        Operator(ServerLevel level,UUID uuid,String name) {
            super(level.getServer(),level,new GameProfile(uuid,name),ClientInformation.createDefault());
            connection=new ServerGamePacketListenerImpl(level.getServer(),new Connection(PacketFlow.SERVERBOUND),
                this,CommonListenerCookie.createInitial(getGameProfile(),false)){
                @Override public void send(Packet<?> packet){}
                @Override public void send(Packet<?> packet,PacketSendListener callback){}
            };
        }
        void hold(int ticks) {
            for(int i=0;i<ticks;i++) updateUsingItem(getUseItem());
        }
    }

    private LaserProbe(ServerLevel level) {
        world=level;
        var id=UUID.fromString("e34aa836-0552-4d04-afdc-f8c977e63728");
        ((TeamManagerImpl)FTBTeamsAPI.api().getManager()).playerLoggedIn(null,id,"FieldTech");
        p=new Operator(level,id,"FieldTech");
        above();
    }

    static void inspect(ServerLevel world) {
        var probe=new LaserProbe(world);
        NeoForge.EVENT_BUS.register(probe);
        try {
            probe.heads();
            probe.harvest();
            probe.grading();
        } finally {
            NeoForge.EVENT_BUS.unregister(probe);
            probe.clear();
        }
        pass("Laser tools: survival point, 3x3 / 5x5, factory and ore guards, FTB claim, veto, FE, wear, graded cuts and paid fills");
    }

    private void above() {
        p.moveTo(AT.getX()+.5,AT.getY()+8,AT.getZ()+.5,0,90);
        p.xRotO=90;
        p.yRotO=0;
    }
    private void put(BlockPos pos,Block block) { world.setBlock(pos,block.defaultBlockState(),18); }
    private boolean is(BlockPos pos,Block block) { return world.getBlockState(pos).is(block); }
    private void clear() {
        for(var pos:BlockPos.betweenClosed(AT.offset(-3,-3,-3),AT.offset(3,4,3))) {
            if(!world.getBlockState(pos).isAir()) put(pos,Blocks.AIR);
        }
        world.getEntitiesOfClass(ItemEntity.class,new AABB(AT).inflate(5)).forEach(ItemEntity::discard);
        loot.clear();
        p.setItemInHand(OFF_HAND,ItemStack.EMPTY);
        above();
    }
    private void pad(int radius,Block block) {
        for(var pos:BlockPos.betweenClosed(AT.offset(-radius,0,-radius),AT.offset(radius,0,radius))) put(pos,block);
    }
    private ItemStack equip(FieldKit.Extractor tool,LaserWork.Mode next) {
        var stack=new ItemStack(tool);
        p.getCooldowns().removeCooldown(tool);
        p.setItemInHand(MAIN_HAND,stack);
        for(int i=0;i<next.ordinal();i++) LaserWork.cycle(p,0);
        require(LaserWork.mode(stack)==next,"wrong head selection");
        return stack;
    }
    private LaserPlot survey() {
        var stack=p.getMainHandItem();
        return LaserPlot.survey(p,(FieldKit.Extractor)stack.getItem(),LaserWork.mode(stack));
    }
    private void start(boolean expect) {
        var stack=p.getMainHandItem();
        stack.getItem().use(world,p,MAIN_HAND);
        require(p.isUsingItem()==expect,"laser start "+expect+", got "+p.isUsingItem()+" / "+survey());
    }
    private void pulse() {
        start(true);
        p.hold(LaserWork.ARM_TICKS);
        p.releaseUsingItem();
    }
    private void cost(ItemStack stack,int cells,int rate) {
        var power=new FieldKit.Battery(stack);
        require(power.getMaxEnergyStored()-power.getEnergyStored()==cells*rate && stack.getDamageValue()==cells,
            "wrong laser charge or wear for "+cells+" cells: "+power.getEnergyStored()+" / "+stack.getDamageValue());
    }

    private ItemStack upgrade(String id,ItemStack old) {
        var recipe=(ProcessRecipe)world.getRecipeManager().byKey(ResourceLocation.parse("sencly:process/"+id))
            .orElseThrow().value();
        var next=WorkshopGear.upgrade(recipe,recipe.products().getFirst(),List.of(old));
        require(new FieldKit.Battery(next).getEnergyStored()==new FieldKit.Battery(old).getEnergyStored()
            && next.getDamageValue()==old.getDamageValue() && LaserWork.mode(next)==POINT,"upgrade reset FE/wear or armed a larger head");
        return next;
    }

    private void heads() {
        clear();
        ItemStack one=equip(FieldKit.LASER.get(),POINT);
        LaserWork.cycle(p,0);
        require(LaserWork.mode(one)==POINT,"Mk.I gained area mode");
        put(AT,Blocks.IRON_ORE);
        put(AT.east(),Blocks.IRON_ORE);
        start(true);
        p.hold(1);
        p.releaseUsingItem();
        require(is(AT,Blocks.AIR) && is(AT.east(),Blocks.IRON_ORE),"point changed an adjacent block");
        cost(one,1,100);
        var two=upgrade("laser_upgrade",one);
        require(two.is(FieldKit.LASER2.get()),"Mk.II upgrade");
        p.setItemInHand(MAIN_HAND,two);
        LaserWork.cycle(p,1);
        require(LaserWork.mode(two)==POINT,"packet switched the wrong slot");
        CustomData.update(DataComponents.CUSTOM_DATA,two,n->n.putString("laser_mode","grade"));
        require(LaserWork.mode(two)==POINT,"forged grade on Mk.II");
        new FieldKit.Battery(two).set(6400);
        LaserWork.cycle(p,0);
        require(LaserWork.mode(two.copy())==AREA && new FieldKit.Battery(two).getEnergyStored()==6400,"mode lost FE");
        var cell=new ItemStack(FieldKit.CELL.get());
        new FieldKit.Battery(cell).set(400);
        p.setItemInHand(OFF_HAND,cell);
        p.setShiftKeyDown(true);
        start(false);
        p.setShiftKeyDown(false);
        require(LaserWork.mode(two)==AREA && new FieldKit.Battery(two).getEnergyStored()==6800
            && new FieldKit.Battery(cell).getEnergyStored()==0,"sneak charge changed laser mode or lost FE");
        p.setItemInHand(OFF_HAND,ItemStack.EMPTY);
        var upgraded=upgrade("pulse_upgrade",two);
        require(upgraded.is(FieldKit.LASER3.get()),"pulse upgrade");
        LaserWork.cycle(p,0);
        require(LaserWork.mode(two)==POINT,"Mk.II did not wrap to point");
        var three=equip(FieldKit.LASER3.get(),GRADE);
        LaserWork.cycle(p,0);
        require(LaserWork.mode(three)==POINT,"Mk.III did not wrap to point");
    }

    @SubscribeEvent public void refuseBreak(BlockEvent.BreakEvent e) {
        if(e.getPlayer()==p && e.getPos().equals(veto)) { denials++; e.setCanceled(true); }
    }
    @SubscribeEvent public void refuseFill(BlockEvent.EntityPlaceEvent e) {
        if(e.getEntity()==p && e.getPos().equals(veto)) { denials++; e.setCanceled(true); }
    }

    private void harvest() {
        clear();
        var two=equip(FieldKit.LASER2.get(),AREA);
        pad(2,Blocks.STONE);
        put(AT.below(),Blocks.STONE);
        require(survey().steps().size()==9,"Mk.II must select one 3x3 plane");
        float pitch=(float)Math.toDegrees(Math.atan2(p.getEyeHeight(),5));
        p.moveTo(AT.getX()+.5,AT.getY()+1,AT.getZ()-4.5,0,pitch);
        require(survey().origin().equals(AT) && survey().steps().size()==9,"shallow aim hid a visible surface");
        above();
        start(true);
        p.hold(LaserWork.ARM_TICKS-1);
        LaserWork.cycle(p,0);
        p.releaseUsingItem();
        require(LaserWork.mode(two)==AREA && is(AT,Blocks.STONE),"short press or mid-use mode change");
        start(true);
        p.hold(9);
        p.setShiftKeyDown(true);
        p.releaseUsingItem();
        p.setShiftKeyDown(false);
        require(is(AT,Blocks.STONE),"sneak cancel");
        start(true);
        p.hold(9);
        put(AT.south(),Blocks.CHEST);
        p.releaseUsingItem();
        require(is(AT,Blocks.STONE) && is(AT.south(),Blocks.CHEST),"stale preview accepted");
        put(AT.south(),Blocks.STONE);
        cost(two,0,80);

        var ownerId=UUID.fromString("5340bfd7-f2b2-42b1-94fd-e6030549cd68");
        ((TeamManagerImpl)FTBTeamsAPI.api().getManager()).playerLoggedIn(null,ownerId,"Neighbour");
        var owner=new Operator(world,ownerId,"Neighbour");
        var claim=(dev.ftb.mods.ftbchunks.data.ChunkTeamDataImpl)FTBChunksAPI.api().getManager().getOrCreateData(owner);
        // No login callback for this offline fixture. Seed its member snapshot with one claim.
        claim.setExtraClaimChunks(Math.max(0,1-claim.getMaxClaimChunks()));
        claim.addMemberData(owner,claim);
        claim.setExtraClaimChunks(0);
        claim.updateLimits();
        var next=new ChunkDimPos(world,AT.east());
        var source=owner.createCommandSourceStack();
        var result=claim.claim(source,next,false);
        require(result.isSuccess(),"neighbour claim "+result+" / quota "+claim.getMaxClaimChunks());
        try {
            start(false);
            require(is(AT,Blocks.STONE) && is(AT.east(),Blocks.STONE),"partial work across a claim");
            cost(two,0,80);
        } finally { require(claim.unclaim(source,next,false).isSuccess(),"release laser fixture claim"); }

        var battery=new FieldKit.Battery(two);
        battery.set(719);
        start(false);
        require(battery.getEnergyStored()==719 && is(AT,Blocks.STONE),"partial work on low energy");
        battery.set(12000);
        two.setDamageValue(two.getMaxDamage()-9);
        start(false);
        require(is(AT,Blocks.STONE),"partial work on low durability");
        two.setDamageValue(0);
        var state=world.getBlockState(AT);
        require(!two.getItem().canAttackBlock(state,world,AT,p),"unpowered left click");
        require(two.isCorrectToolForDrops(state) && state.canHarvestBlock(world,AT,p),"tool cannot harvest "+state);
        pulse();
        cost(two,9,80);
        require(is(AT,Blocks.AIR) && is(AT.below(),Blocks.STONE) && is(AT.east(2),Blocks.STONE),"harvest depth or width");
        // Read the actual loot event. Entity indexing can lag until the next tick in the isolated world.
        int drops=loot.stream().filter(i->i.is(Items.COBBLESTONE)).mapToInt(ItemStack::getCount).sum();
        require(drops==9,"normal stone drops "+loot);

        clear();
        var three=equip(FieldKit.LASER3.get(),AREA);
        pad(2,Blocks.IRON_ORE);
        put(AT.south(),Industry.COPPER.get());
        put(AT.north(),Blocks.CHEST);
        put(AT.west(),PowerGrid.CABLE.get());
        put(AT.east(),Blocks.STONE);
        require(survey().steps().size()==21,"ore plane included a factory or non-ore neighbour");
        pulse();
        cost(three,21,60);
        require(is(AT.south(),Industry.COPPER.get()) && is(AT.north(),Blocks.CHEST)
            && is(AT.west(),PowerGrid.CABLE.get()) && is(AT.east(),Blocks.STONE),"factory or deposit damage");
        put(AT,Industry.IRON.get());
        require(survey()==null,"deposit targeted by area mode");
        clear();
        two=equip(FieldKit.LASER2.get(),AREA);
        pad(1,Blocks.DIRT);
        veto=AT.east().south();
        pulse();
        require(denials==1 && is(veto,Blocks.DIRT),"cancelled break charged or ignored");
        cost(two,8,80);
        veto=null;
        clear();
        equip(FieldKit.LASER3.get(),AREA);
        for(int x=-2;x<=2;x++) for(int y=-2;y<=2;y++) put(AT.offset(x,y,0),Blocks.STONE);
        p.moveTo(AT.getX()+.5,AT.getY()+.5-p.getEyeHeight(),AT.getZ()-6,0,0);
        require(survey().face()==Direction.NORTH && survey().steps().size()==25,"wall footprint");
        clear();
        pad(2,Blocks.DIRT);
        p.moveTo(AT.getX()+.5,AT.getY()+1,AT.getZ()+.5,0,90);
        require(survey().steps().stream().noneMatch(step->step.pos().equals(AT)),"ground under operator");
        above();
        put(AT,Blocks.OAK_LOG);
        put(AT.east(),Blocks.OAK_LEAVES);
        put(AT.west(),Blocks.STRIPPED_OAK_LOG);
        require(survey().steps().size()==2,"timber should not include stripped logs or dirt");
    }

    private void grading() {
        clear();
        var head=equip(FieldKit.LASER3.get(),GRADE);
        pad(2,Blocks.GRASS_BLOCK);
        put(AT.west().above(),Blocks.DIRT);
        put(AT.west().above(2),Blocks.STONE);
        put(AT.east(),Blocks.AIR);
        put(AT.east().below(2),Blocks.STONE);
        put(AT.south(),Blocks.AIR); // bottomless in the working depth
        put(AT.north(),Blocks.WATER);
        put(AT.north(2).above(),Blocks.DIRT);
        put(AT.north(2).above(2),Blocks.CHEST);
        for(int i=1;i<=3;i++) put(AT.south(2).above(i),Blocks.DIRT);
        var cut=survey();
        require(cut.steps().size()==2 && cut.fills()==0,"dry pass should only cut a low mound: "+cut);
        p.setItemInHand(OFF_HAND,new ItemStack(Items.DIRT,1));
        require(survey().fills()==2,"missing shallow fill");
        start(false);
        cost(head,0,60);
        require(is(AT.west().above(),Blocks.DIRT),"understocked mixed job cut terrain");
        p.setItemInHand(OFF_HAND,new ItemStack(Items.DIRT,2));
        pulse();
        require(p.getOffhandItem().isEmpty() && is(AT.east(),Blocks.DIRT) && is(AT.east().below(),Blocks.DIRT),
            "paid fill must run bottom up");
        require(is(AT.west().above(),Blocks.AIR) && is(AT.west().above(2),Blocks.AIR)
            && is(AT.west(),Blocks.GRASS_BLOCK) && is(AT,Blocks.GRASS_BLOCK),"datum or mound height changed");
        require(is(AT.south(),Blocks.AIR) && is(AT.north(),Blocks.WATER) && is(AT.north(2).above(),Blocks.DIRT)
            && is(AT.south(2).above(),Blocks.DIRT),"protected deep hole, water, foundation or cliff changed");
        cost(head,4,60);

        clear();
        head=equip(FieldKit.LASER3.get(),GRADE);
        put(AT,Blocks.STONE);
        put(AT.east().below(),Blocks.STONE);
        p.setItemInHand(OFF_HAND,new ItemStack(Items.DIRT,3));
        veto=AT.east();
        pulse();
        require(denials==2 && is(veto,Blocks.AIR) && p.getOffhandItem().getCount()==3,"placement veto consumed dirt");
        cost(head,0,60);
        veto=null;

        clear();
        head=equip(FieldKit.LASER3.get(),GRADE);
        pad(1,Blocks.GRASS_BLOCK);
        put(AT.above(),Blocks.SHORT_GRASS);
        put(AT.north().above(),Blocks.DANDELION);
        put(AT.west().above(),Blocks.DIRT);
        put(AT.west().above(2),Blocks.FERN);
        pulse();
        require(is(AT.above(),Blocks.AIR) && is(AT.north().above(),Blocks.DANDELION)
            && is(AT.west().above(),Blocks.AIR) && is(AT,Blocks.GRASS_BLOCK),"wild cover and flower guard");
        cost(head,3,60);
    }
}
