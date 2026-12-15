package plan.sencly;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;

@EventBusSubscriber(modid="sencly")
public final class WorkshopProbe {
    private static int generatorSounds;
    @SubscribeEvent public static void sound(PlayLevelSoundEvent.AtPosition event) {
        if(Boolean.getBoolean("sencly.workshopProbe")
                && event.getSound()!=null && event.getSound().value()==FxSounds.GENERATOR_WORK.get()) generatorSounds++;
    }
    private static void check(boolean b,String why) { if(!b) throw new AssertionError(why); }
    private static void state(ServerLevel l,BlockPos p,boolean b) {
        check(l.getBlockState(p).getValue(WorkshopVisual.WORKING)==b, "wrong work indicator "+p+" expected "+b);
    }
    @SubscribeEvent public static void run(ServerStartedEvent e) {
        if(!Boolean.getBoolean("sencly.workshopProbe")) return;
        try {
            var l=e.getServer().overworld();
            for(String id:new String[]{"thermal_generator","solar_panel","energy_cell","energy_exchanger"}) {
                var recipe=e.getServer().getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("sencly",id));
                check(recipe.isPresent(),"missing existing energy recipe "+id);
                check(net.minecraft.core.registries.BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.get().value().getSerializer()).toString().equals("sencly:research_shaped"),"still research gated "+id);
            }
            var p=new BlockPos(12,140,12);
            var c=p;var m=p.above(4);var g=p.above(8);
            l.getChunkAt(p);
            l.setBlockAndUpdate(c,Industry.CRUSHER.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.WEST));
            l.setBlockAndUpdate(m,MatrixContent.LAB.get().defaultBlockState());
            l.setBlockAndUpdate(g,CoalGenerator.BLOCK.get().defaultBlockState());
            for(var x:new BlockPos[]{c,m,g}) state(l,x,false);
            check(!Industry.MINER.get().defaultBlockState().hasProperty(WorkshopVisual.WORKING),"property leaked to legacy nodes");

            var crusher=(Smelter) l.getBlockEntity(c);
            crusher.cargo=new ItemStack(Items.RAW_IRON,2);
            crusher.process(0);state(l,c,false);
            crusher.charge=2;
            crusher.process(5);state(l,c,true);
            check(crusher==l.getBlockEntity(c)&&crusher.cargo.getCount()==2
                &&l.getBlockState(c).getValue(MachineBlock.FACING)==Direction.WEST,"crusher data lost");
            for(int i=2;i<=4;i++) crusher.process(i*5);
            check(crusher.cargo.getCount()==1 && crusher.head.getCount()==2,"crusher output changed");
            crusher.head.setCount(64);
            crusher.process(25);state(l,c,false);
            check(crusher.cargo.getCount()==1&&crusher.charge==1,"blocked crusher consumed stock");

            var lab=(MatrixManufacturer) l.getBlockEntity(m);
            lab.setItem(0,new ItemStack(Items.GLASS,2));
            lab.setItem(1,new ItemStack(Items.REDSTONE));
            lab.setItem(2,new ItemStack(Sencly.COIL.get()));
            lab.toggle();
            lab.tick();state(l,m,false);
            check(lab.receiveEnergy(1200,false)==1200,"lab FE input");
            lab.tick();state(l,m,true);
            lab.toggle();state(l,m,false);
            check(lab==l.getBlockEntity(m)&&lab.getItem(0).getCount()==2&&lab.getEnergyStored()==1180,"toggle changed lab stock");
            lab.toggle();
            for(int i=1;i<60;i++)lab.tick();
            check(lab.getItem(8).getCount()==4 && lab.getEnergyStored()==0,"blue matrix recipe changed");
            lab.tick();state(l,m,false);

            var engine=(CoalGenerator.Engine)l.getBlockEntity(g);
            var tick=engine.getClass().getDeclaredMethod("tick",ServerLevel.class);tick.setAccessible(true);
            tick.invoke(engine,l);state(l,g,false);
            engine.insertItem(0,new ItemStack(Items.COAL,1),false);
            tick.invoke(engine,l);state(l,g,true);
            check(engine==l.getBlockEntity(g)&&engine.getEnergyStored()==40,"generation or state transition changed");
            l.setBlockAndUpdate(g.east(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            tick.invoke(engine,l);state(l,g,false);
            check(engine.getEnergyStored()==40,"stopped generator consumed fuel or added energy");

            // Install and use a real mute button. Running and visual state must remain independent.
            var fake=FakePlayerFactory.get(l,new GameProfile(UUID.randomUUID(),"WorkshopCheck"));
            fake.moveTo(g.getX()+.5,g.getY(),g.getZ()+2,0,0);
            var panel=g.south();
            var block=FactoryMute.BUTTON.get();
            var hit=new BlockHitResult(Vec3.atCenterOf(panel),Direction.SOUTH,panel,false);
            var facing=block.defaultBlockState().getProperties().stream().filter(x->x.getName().equals("facing")).findFirst().orElseThrow();
            @SuppressWarnings("unchecked") var direction=(net.minecraft.world.level.block.state.properties.Property<Direction>) facing;
            l.setBlockAndUpdate(panel,block.defaultBlockState().setValue(direction,Direction.SOUTH));
            FactoryMute.sound(l,g,FxSounds.GENERATOR_WORK.get(),.18f,1f);
            check(generatorSounds==1,"unmuted sample did not reach the level sound event");
            block.useWithoutItem(l.getBlockState(panel),l,panel,fake,hit);
            check(FactoryMute.muted(l,g),"real mute panel did not register");
            FactoryMute.sound(l,g,FxSounds.GENERATOR_WORK.get(),.18f,1f);
            check(generatorSounds==1,"muted sample reached the level sound event");
            l.setBlockAndUpdate(g.east(),Blocks.AIR.defaultBlockState());
            tick.invoke(engine,l);state(l,g,true);
            check(engine.getEnergyStored()==80&&FactoryMute.muted(l,g),"muted generator lost work or panel on transition");
            for(var event:new net.minecraft.sounds.SoundEvent[]{FxSounds.CRUSHER_WORK.get(),FxSounds.MATRIX_WORK.get(),FxSounds.GENERATOR_WORK.get()})
                check(event.getLocation().getPath().endsWith("_work"),"unregistered sound");
            System.out.println("WORKSHOP_PROBE_PASS three machines, same inventories, power/feed/full/redstone/mute gates");
        } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("WORKSHOP_PROBE_FAIL "+t);
        }
    }
}
