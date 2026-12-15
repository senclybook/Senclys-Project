package plan.sencly;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;

/** Dedicated QA only. Run on an explicitly disposable world. */
@EventBusSubscriber(modid="sencly")
public final class AuditR23MuteProbe {
    private static ServerLevel listen;
    private static BlockPos muzzle;
    private static int launchSounds;
    private static void check(boolean ok,String reason) { if(!ok) throw new AssertionError(reason); }

    @SubscribeEvent
    public static void count(PlayLevelSoundEvent.AtPosition event) {
        if(event.getLevel()==listen && event.getSound()!=null
            && event.getSound().value()==SoundEvents.BEACON_ACTIVATE
            && BlockPos.containing(event.getPosition()).equals(muzzle)) launchSounds++;
    }

    private static BlockPos mount(ServerLevel level,FakePlayer player,BlockPos machine) {
        var face=Direction.NORTH;
        player.setPos(Vec3.atCenterOf(machine.north(2)));
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FactoryMute.ITEM.get()));
        var context=new UseOnContext(player,InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(machine).add(0,0,-.5),face,machine,false));
        check(FactoryMute.ITEM.get().useOn(context).consumesAction(),"mute panel placement rejected on "+level.getBlockState(machine));
        var p=machine.north();
        check(level.getBlockState(p).is(FactoryMute.BUTTON.get()),"panel was not placed on face");
        player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        player.setShiftKeyDown(false);
        return p;
    }
    private static void click(ServerLevel level,FakePlayer player,BlockPos panel) {
        var hit=new BlockHitResult(Vec3.atCenterOf(panel),Direction.NORTH,panel,false);
        check(FactoryMute.BUTTON.get().useWithoutItem(level.getBlockState(panel),level,panel,player,hit).consumesAction(),
            "mute panel callback refused");
    }
    private static void ordinary(ServerLevel w,FakePlayer player,BlockPos machine,Block block) {
        w.setBlockAndUpdate(machine,block.defaultBlockState());
        var panel=mount(w,player,machine);
        check(!FactoryMute.muted(w,machine),"new panel didn't start audible");
        click(w,player,panel);
        check(FactoryMute.muted(w,machine),"mounted panel didn't mute");
        check(w.getBlockState(machine).is(block),"muting changed machine block");
        w.setBlockAndUpdate(panel,Blocks.AIR.defaultBlockState());
        check(!FactoryMute.muted(w,machine),"removing panel didn't restore sound");
    }
    private static void runSail(ServerLevel w,DysonSwarm.EjectorBE rail) throws Exception {
        check(rail.checkAndUpdate(w).formed()&&rail.skyClear,"rail fixture not ready");
        check(rail.insertSails(new ItemStack(DysonSwarm.SOLAR_SAIL.get())).isEmpty(),"test sail rejected");
        var tag=rail.saveWithoutMetadata(w.registryAccess());
        tag.putInt("Energy",DysonMath.EJECTOR_RATE);
        tag.putInt("Progress",DysonMath.EJECTOR_CYCLE_TICKS-1);
        rail.loadWithComponents(tag,w.registryAccess());
        int before=DysonSwarm.getActiveSails(w.getServer());
        rail.tickServer(w);
        check(DysonSwarm.getActiveSails(w.getServer())==before+1 && rail.countSails()==0 && rail.getEnergyStored()==0,
            "volume state affected rail production");
    }

    public static void run(ServerLevel w) throws Exception {
        var spawn=w.getSharedSpawnPos();
        var railPos=new BlockPos((spawn.getX()&~15)+133,287,(spawn.getZ()&~15)+7);
        w.getChunkAt(railPos);
        var player=new FakePlayer(w,new GameProfile(UUID.randomUUID(),"AuditR23Mute"));
        ordinary(w,player,railPos.east(7),ChemicalTower.REACTOR.get());
        ordinary(w,player,railPos.west(4),TieredPower.THERMAL_BLOCK.get());
        for(var slot:MultiblockBlueprint.RAIL_EJECTOR.slotsForTiers(1)) {
            var p=MultiblockHost.toBlockPos(MultiblockBlueprint.Facing.NORTH.toWorld(MultiblockHost.toPos(railPos),
                slot.lx(),slot.ly(),slot.lz()));
            w.setBlockAndUpdate(p,BuiltInRegistries.BLOCK.get(ResourceLocation.parse(slot.preferredBlockId())).defaultBlockState());
        }
        var rail=(DysonSwarm.EjectorBE)w.getBlockEntity(railPos);
        var panel=mount(w,player,railPos);
        check(!FactoryMute.muted(w,railPos),"new rail mute incorrectly active");
        listen=w;
        muzzle=MultiblockHost.toBlockPos(MultiblockBlueprint.Facing.NORTH.toWorld(MultiblockHost.toPos(railPos),0,4,1));
        launchSounds=0;
        try {
            runSail(w,rail);check(launchSounds==1,"audible rail did not play its original muzzle sound");
            click(w,player,panel);
            check(FactoryMute.muted(w,railPos),"rail panel didn't mute");
            runSail(w,rail);check(launchSounds==1,"muted rail emitted launch sound");
            click(w,player,panel);
            runSail(w,rail);check(launchSounds==2,"unmute failed to restore launch sound");
        } finally {listen=null;muzzle=null;}
        System.out.println("AUDIT_R23_FACTORY_MUTE_PASS real panel mount; thermal/chemical removal; rail audible/muted/audible while 3 sails launched");
    }
}
