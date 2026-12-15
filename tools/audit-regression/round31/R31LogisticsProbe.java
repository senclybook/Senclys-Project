package plan.sencly;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Standalone only; observe regular server ticks without advancing any belt by hand. */
@EventBusSubscriber(modid="sencly")
public final class R31LogisticsProbe {
    static BlockPos hub;
    static int waited, age;
    static boolean done;
    static final ItemStack[] samples = new ItemStack[1];
    static void check(boolean b, String why) { if (!b) throw new AssertionError(why); }
    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if (!Boolean.getBoolean("sencly.r31.logistics")) return;
        var l=e.getServer().overworld();
        var spawn=l.getSharedSpawnPos();
        hub=new BlockPos((spawn.getX()&~15)+8,215,(spawn.getZ()&~15)+7);
        l.setChunkForced(hub.getX()>>4,hub.getZ()>>4,true);
        l.getChunkAt(hub);
    }
    static Container box(ServerLevel l,BlockPos p) { return (Container) l.getBlockEntity(p); }
    static Machine belt(ServerLevel l,BlockPos p) { return (Machine) l.getBlockEntity(p); }
    static void click(ServerLevel l,BlockPos p,ItemStack sample) {
        var who=FakePlayerFactory.get(l,new com.mojang.authlib.GameProfile(
            UUID.fromString("e4d326ee-c84a-4ef1-90ee-dae316aa42dd"),"R31Logistics"));
        who.setPos(p.above().getCenter());
        who.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Sencly.TERMINAL.get()));
        who.setItemInHand(InteractionHand.OFF_HAND,sample);
        who.setShiftKeyDown(true);
        var event=new PlayerInteractEvent.RightClickBlock(who,InteractionHand.MAIN_HAND,p,
            new BlockHitResult(p.getCenter(),Direction.UP,p,false));
        NeoForge.EVENT_BUS.post(event);
        check(event.isCanceled(),"terminal click not handled");
        check(who.getOffhandItem().getCount()==(sample.isEmpty()?0:3),"sample consumed");
    }
    static int signal(ServerLevel l) {
        var p=hub.west().above();
        var state=l.getBlockState(p);
        int target=state.getValue(BlockStateProperties.LIT)?15:0;
        for(var dir:Direction.values()) check(l.getSignal(p,dir)==target,"alarm lamp/signal mismatch");
        return target;
    }
    static void setup(ServerLevel l) {
        for(var p:new BlockPos[]{hub.west(3),hub.east()}) l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());
        l.setBlockAndUpdate(hub,Industry.SORTER.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.EAST));
        for(var p:new BlockPos[]{hub.west(2),hub.west()})
            l.setBlockAndUpdate(p,Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.EAST));
        l.setBlockAndUpdate(hub.west().above(),Equipment.ALARM.get().defaultBlockState());
        check(signal(l)==0,"idle alarm");
        var sample=new ItemStack(Items.IRON_INGOT,3);
        sample.set(DataComponents.CUSTOM_NAME,Component.literal("Filter sample"));
        click(l,hub,sample);
        check(sample.getCount()==3 && ((Sorter)belt(l,hub)).filter==Items.IRON_INGOT,"sample setup");
        click(l,hub.west(2),ItemStack.EMPTY);
        check(belt(l,hub.west(2)).extract,"belt pull not active");
        var cargo=new ItemStack(Items.IRON_INGOT,6);
        cargo.set(DataComponents.CUSTOM_NAME,Component.literal("Shipment"));
        samples[0]=cargo.copy();
        box(l,hub.west(3)).setItem(0,cargo);
        box(l,hub.west(3)).setItem(1,new ItemStack(Items.COPPER_INGOT,4));
    }
    static void jam(ServerLevel l) {
        var scan=BeltSurvey.trace(hub.west(2),p->{
            if (l.getBlockEntity(p) instanceof Machine m && m.belt)
                return new BeltSurvey.Segment<>(p.relative(m.direction()),m.blocked);
            return new BeltSurvey.Segment<>(null,false);
        });
        check(scan.count()==2 && scan.end()==BeltSurvey.End.TERMINAL && hub.west().equals(scan.lastJam()),"downstream jam "+scan);
        check(signal(l)==15 && belt(l,hub.west(2)).blocked && box(l,hub.east()).isEmpty(),"backpressure or wrong exit");
        var sorter=(Sorter)belt(l,hub);
        check(sorter.blocked && sorter.head.is(Items.IRON_INGOT) && sorter.cargo.is(Items.IRON_INGOT),"missing blocked queue");
        var saved=sorter.saveWithoutMetadata(l.registryAccess());
        var copy=new Sorter(hub,sorter.getBlockState());
        copy.loadWithComponents(saved,l.registryAccess());
        check(copy.blocked && copy.filter==Items.IRON_INGOT && ItemStack.matches(copy.head,sorter.head)
            && ItemStack.matches(copy.cargo,sorter.cargo),"filter/queue NBT");
        l.setBlockAndUpdate(hub.south(),Blocks.BARREL.defaultBlockState());
    }
    static void drained(ServerLevel l) {
        check(signal(l)==0 && box(l,hub.west(3)).isEmpty(),"recovery alarm or source not drained");
        var right=box(l,hub.south());
        var straight=box(l,hub.east());
        check(ItemStack.matches(right.getItem(0),samples[0]) && straight.getItem(0).is(Items.COPPER_INGOT)
            && straight.getItem(0).getCount()==4,"routing/count or identity lost");
        for(int i=1;i<right.getContainerSize();i++) check(right.getItem(i).isEmpty() && straight.getItem(i).isEmpty(),"extra shipment");
        for(int i=0;i<=2;i++) {
            var m=belt(l,hub.west(i));
            check(!m.blocked && m.cargo.isEmpty() && m.head.isEmpty(),"queue did not drain");
        }
        click(l,hub,ItemStack.EMPTY);
        check(((Sorter)belt(l,hub)).filter==Items.AIR,"empty offhand did not clear filter");
        box(l,hub.west(3)).setItem(0,new ItemStack(Items.IRON_INGOT,2));
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post e) {
        if(done || hub==null) return;
        var l=e.getServer().overworld();
        try {
            check(++waited<400,"timeout");
            if(!l.shouldTickBlocksAt(ChunkPos.asLong(hub))) return;
            switch(++age) {
                case 1 -> setup(l);
                case 61 -> jam(l);
                case 151 -> drained(l);
                case 201 -> {
                    check(signal(l)==0 && box(l,hub.east()).countItem(Items.IRON_INGOT)==2
                        && box(l,hub.south()).countItem(Items.IRON_INGOT)==6,"filter clear test failed");
                    done=true;
                    System.out.println("R31_LOGISTICS_PASS alarm=0,15,0 all6 survey=2 downstream=lastBelt filterNBT=2 right=namedIron6 straight=copper4 clearedStraight=iron2");
                }
            }
        } catch(Throwable t) { done=true;System.out.println("R31_LOGISTICS_FAIL "+t);t.printStackTrace(); }
    }
}
