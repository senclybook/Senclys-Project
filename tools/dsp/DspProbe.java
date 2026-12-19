package plan.sencly;

import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.research.Research;
import plan.sencly.personal.PersonalTech;

/** Compile ONLY into an isolated test jar. Writes to a disposable world called dsp-probe. */
@EventBusSubscriber(modid = "sencly")
public final class DspProbe {
    static final String[] COLORS = {"power_data","material_data","fabrication_data"};
    static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }
    static ResourceLocation id(String s) { return ResourceLocation.fromNamespaceAndPath("sencly", s); }
    static Item item(String s) { return BuiltInRegistries.ITEM.getOptional(id(s)).orElseThrow(); }
    static void stock(ServerPlayer p, int... counts) {
        p.getInventory().clearContent();
        for (int i=0; i<3; i++) p.getInventory().setItem(i, new ItemStack(item(COLORS[i]),counts[i]));
    }
    static void wallet(ServerPlayer p, int... counts) {
        for (int i=0; i<3; i++) check(p.getInventory().countItem(item(COLORS[i])) == counts[i],
            COLORS[i] + " expected " + counts[i] + " got " + p.getInventory().countItem(item(COLORS[i])));
    }
    static void command(ServerPlayer p, String cmd, int result) throws Exception {
        int n = p.serverLevel().getServer().getCommands().getDispatcher().execute(cmd,p.createCommandSourceStack());
        check(n == result,cmd+" expected "+result+" got "+n);
    }
    static void craft(ServerPlayer p, String key, boolean allowed, int count) {
        var level = p.serverLevel();
        Recipe<?> recipe = level.getRecipeManager().byKey(id(key)).orElseThrow().value();
        check(recipe instanceof ShapedRecipe, "not shaped: " + key);
        var shaped = (ShapedRecipe)recipe;
        var grid = CraftingInput.of(shaped.getWidth(),shaped.getHeight(),shaped.getIngredients().stream()
            .map(i -> i.isEmpty() ? ItemStack.EMPTY : i.getItems()[0].copy()).toList());
        boolean gated = id("research_shaped").equals(BuiltInRegistries.RECIPE_SERIALIZER.getKey(shaped.getSerializer()));
        check(shaped.matches(grid,level) == !gated, "unowned recipe gate: " + key);
        var old = p.containerMenu;
        var menu = new net.minecraft.world.inventory.CraftingMenu(17,p.getInventory());
        p.containerMenu = menu;
        boolean added = !level.players().contains(p);
        if (added) level.players().add(p);
        try {
            for (int y=0; y<grid.height(); y++) for (int x=0; x<grid.width(); x++)
                menu.getSlot(1 + y*3 + x).set(grid.getItem(x,y).copy());
            var live = ((net.minecraft.world.inventory.CraftingContainer)menu.getSlot(1).container).asCraftInput();
            check(shaped.matches(live,level) == allowed, "live recipe gate: "+key);
            check(shaped.matches(grid,level) == !gated, "copied stack owner leak: "+key);
        } finally {
            p.containerMenu = old;
            if (added) level.players().remove(p);
        }
        var potential = net.minecraft.world.level.block.CrafterBlock.getPotentialResults(level,grid);
        check(!gated ? potential.isPresent() && potential.get().id().equals(id(key)) : potential.isEmpty(),
              "vanilla crafter wrong gate: "+key);
        if (allowed) {
            ItemStack output = shaped.assemble(grid,level.registryAccess());
            check(output.is(item(key)) && output.getCount()==count, "bad result: " + key);
        }
    }
    static void personal(ServerPlayer a, ServerPlayer b) throws Exception {
        String cmd = "sencly_personal unlock ";
        stock(a,3,24,24);
        command(a,cmd+"stride_2",0);
        command(a,cmd+"stride_1",0);
        wallet(a,3,24,24);
        stock(a,12,24,24);
        for (String track : List.of("stride","dig","reach")) {
            for (int n=1; n<=3; n++) {
                command(a,cmd+track+"_"+n,1);
                command(a,cmd+track+"_"+n,0);
            }
        }
        wallet(a,0,0,0);
        PersonalTech.login(new PlayerEvent.PlayerLoggedInEvent(a));
        PersonalTech.login(new PlayerEvent.PlayerLoggedInEvent(a));
        var attrs = List.of(Attributes.MOVEMENT_SPEED,Attributes.BLOCK_BREAK_SPEED,Attributes.BLOCK_INTERACTION_RANGE);
        for (int i=0; i<3; i++) {
            var attr = attrs.get(i);
            double base = b.getAttributeBaseValue(attr);
            double expected = i==2 ? base+3 : base*(i==0 ? 1.15 : 1.45);
            check(Math.abs(b.getAttributeValue(attr)-base)<1e-6, "personal leak "+attr);
            check(Math.abs(a.getAttributeValue(attr)-expected)<1e-6, "wrong personal effect "+attr);
        }
    }
    static void equipment(ServerLevel level, ServerPlayer a, BlockPos pos) {
        var top = pos.above();
        check(level.isEmptyBlock(pos) && level.isEmptyBlock(top),"occupied probe position");
        level.setBlockAndUpdate(pos,Industry.BELT.get().defaultBlockState());
        level.setBlockAndUpdate(top,Equipment.ALARM.get().defaultBlockState());
        var belt = (Machine)level.getBlockEntity(pos);
        belt.blocked = true;
        belt.cargo = new ItemStack(Items.DIAMOND);
        var direction = belt.direction();
        a.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item("line_probe")));
        var click = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
            a,InteractionHand.MAIN_HAND,pos,new BlockHitResult(pos.getCenter(),Direction.UP,pos,false));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(click);
        check(click.isCanceled() && belt.cargo.is(Items.DIAMOND) && belt.cargo.getCount()==1
            && belt.head.isEmpty() && belt.direction()==direction,"line probe changed belt");
        belt.cargo=ItemStack.EMPTY;
        for (int expected : new int[]{15,0}) {
            Equipment.ALARM.get().tick(level.getBlockState(top),level,top,level.random);
            check(level.getBlockState(top).getValue(BlockStateProperties.LIT)==(expected==15)
                && level.getSignal(top,Direction.SOUTH)==expected, "alarm signal "+expected);
            if (expected==15) level.removeBlock(pos,false);
        }
        level.removeBlock(top,false);
    }
    static void testMatrixLine(ServerLevel level, BlockPos pos, MatrixManufacturer lab) throws Exception {
        // Red has already drawn 1,980 FE. Newly arriving glass must not preempt the last tick.
        var fe = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, pos, Direction.DOWN);
        var port = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, pos, Direction.UP);
        check(fe != null && port != null && fe.receiveEnergy(2000, false) == 2000, "lab FE");
        var parts = List.of(item("energy_substrate"), item("circuit"), item("coil"), item("vacuum_tube"), Items.REDSTONE, Items.GLASS);
        for (int i=0;i<parts.size();i++) {
            if (i==5) for (int tick=0;tick<99;tick++) lab.tick();
            check(port.insertItem(i, new ItemStack(parts.get(i), i==2 || i==5 ? 2 : 1), false).isEmpty(), "lab feed " + i);
        }
        lab.tick();
        check(fe.getEnergyStored()==0 && lab.getItem(8).is(item("material_data")) && lab.getItem(8).getCount()==4, "red job preempted by blue");
        var beltPos=pos.north();
        check(level.isEmptyBlock(beltPos),"occupied belt position");
        level.setBlockAndUpdate(beltPos,Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.NORTH));
        var belt=(Machine)level.getBlockEntity(beltPos);
        belt.extract=true;
        var pull=Machine.class.getDeclaredMethod("pull");
        pull.setAccessible(true);
        lab.toggle();
        pull.invoke(belt);
        check(belt.cargo.isEmpty() && lab.getItem(8).getCount()==4,"belt pulled during research");
        lab.toggle();
        pull.invoke(belt);
        check(belt.cargo.is(item("material_data")) && belt.cargo.getCount()==1 && lab.getItem(8).getCount()==3, "belt output");
        check(lab.getItem(2).getCount()==1 && lab.getItem(4).getCount()==1 && lab.getItem(5).getCount()==2,"inputs corrupted");
        belt.cargo=ItemStack.EMPTY;
        level.removeBlock(beltPos,false);
        lab.clearContent();
    }

    @SubscribeEvent public static void start(ServerStartedEvent event) {
        String mode=System.getProperty("sencly.dspProbe","");
        if (mode.isBlank()) return;
        try {
            var server=event.getServer();
            check(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("dsp-probe"),
                "refusing non-test world");
            var level=server.overworld();
            var a=FakePlayerFactory.get(level,new GameProfile(new UUID(101,101),"MatrixA"));
            var b=FakePlayerFactory.get(level,new GameProfile(new UUID(102,102),"MatrixB"));
            var manager = (dev.ftb.mods.ftbteams.data.TeamManagerImpl) dev.ftb.mods.ftbteams.api.FTBTeamsAPI.api().getManager();
            for (ServerPlayer player : List.of(a,b)) manager.playerLoggedIn(player,player.getUUID(),player.getGameProfile().getName());
            check(Research.teamId(a)!=null && !Research.teamId(a).equals(Research.teamId(b)), "FTB solo keys");
            var pos=level.getSharedSpawnPos().atY(level.getMaxBuildHeight()-6);
            level.getChunkAt(pos);
            a.setPos(pos.east().getCenter()); b.setPos(pos.west().getCenter());
            craft(a,"matrix_lab",true,1);
            if (mode.equals("fresh")) {
                var party = manager.createParty(a,"MatrixLab").getRight();
                check(!Research.isUnlocked(a,"energy"),"not a fresh world");
                craft(a,"energy_substrate",false,4);
                craft(a,"line_probe",false,1);
                craft(a,"crystal_lattice",false,2);
                craft(a,"structure_substrate",false,4);
                craft(a,"jam_alarm",false,1);
                String cmd="sencly research unlock ";
                stock(a,36,20,8);
                command(a,cmd+"energy",0);
                wallet(a,36,20,8);
                check(level.isEmptyBlock(pos),"occupied lab position");
                level.setBlockAndUpdate(pos,BuiltInRegistries.BLOCK.getOptional(id("matrix_lab")).orElseThrow().defaultBlockState());
                var lab = (MatrixManufacturer)level.getBlockEntity(pos);
                check(Research.nearLab(a),"default research mode");
                lab.toggle();
                check(!Research.nearLab(a),"manufacturing counted for research");
                testMatrixLine(level,pos,lab);
                command(a,cmd+"energy",0);
                command(a,"sencly_personal unlock stride_1",0);
                wallet(a,36,20,8);
                lab.toggle();
                check(level.getBlockState(pos).useWithoutItem(level,a,
                    new BlockHitResult(pos.getCenter(),Direction.UP,pos,false)).consumesAction(),"lab click");
                command(a,cmd+"structure",0);
                wallet(a,36,20,8);
                stock(b,7,0,0);
                command(b,cmd+"energy",0);
                wallet(b,7,0,0);
                craft(a,"energy_substrate",false,4);
                command(a,cmd+"energy",1);
                wallet(a,28,20,8);
                craft(a,"energy_substrate",true,4);
                craft(a,"structure_substrate",false,4);
                craft(b,"energy_substrate",false,4);
                party.invite(a,List.of(b.getGameProfile()));
                party.join(b);
                check(Research.teamId(a).equals(Research.teamId(b)), "FTB join");
                craft(b,"energy_substrate",true,4);
                stock(b,8,0,0);
                command(b,cmd+"energy",0);
                wallet(b,8,0,0);
                command(a,cmd+"structure",1);
                wallet(a,16,12,8);
                craft(a,"structure_substrate",true,4);
                craft(a,"jam_alarm",false,1);
                command(a,cmd+"precision",1);
                wallet(a,0,0,0);
                party.leave(b.getUUID());
                check(!Research.isUnlocked(b,"precision"),"left team leak");
                personal(a,b);
                party.invite(a,List.of(b.getGameProfile()));
                party.join(b);
                PersonalTech.login(new PlayerEvent.PlayerLoggedInEvent(b));
                check(PersonalTech.rank(b,PersonalTech.Track.DIG)==3,"joined rank");
                check(b.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) > b.getAttributeBaseValue(Attributes.BLOCK_BREAK_SPEED),"joined effect");
                stock(b,4,0,0);
                command(b,"sencly_personal unlock stride_1",0);
                wallet(b,4,0,0);
                party.leave(b.getUUID());
                PersonalTech.login(new PlayerEvent.PlayerLoggedInEvent(b));
                check(PersonalTech.rank(b,PersonalTech.Track.DIG)==0,"left rank");
                check(b.getAttributeValue(Attributes.BLOCK_BREAK_SPEED)==b.getAttributeBaseValue(Attributes.BLOCK_BREAK_SPEED),"left effect");
                level.removeBlock(pos,false);
                equipment(level,a,pos.east(3));
            } else check(mode.equals("resume"),"unknown probe mode");
            check(!Research.isUnlocked(b,"energy") && PersonalTech.rank(a,PersonalTech.Track.DIG)==3,"isolation and ranks");
            for (String key: List.of("energy","structure","precision"))
                check(Research.isUnlocked(a,key),"missing research "+key);
            craft(a,"energy_substrate",true,4);
            craft(a,"structure_substrate",true,4);
            craft(a,"line_probe",true,1);
            craft(a,"crystal_lattice",true,2);
            craft(a,"jam_alarm",true,1);
            System.out.println("DSP_PROBE_PASS "+mode);
        } catch (Throwable t) {
            System.err.println("DSP_PROBE_FAIL "+mode+": "+t);
            t.printStackTrace();
        }
    }
}
