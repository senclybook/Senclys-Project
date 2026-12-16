package plan.sencly;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.reward.ItemReward;
import dev.ftb.mods.ftbquests.util.PlayerInventorySummary;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.UUID;

/**
 * Opt-in server probe: an isolated peaceful fixture exercises the live reward payout,
 * a Sencly miner and transport link, a vanilla furnace and the rewarded Create setup.
 * Uses actual crafting and FTB submission APIs; the starter pack supplies the wood.
 */
@EventBusSubscriber(modid="sencly")
public final class EarlyLineProbe {
    static ServerLevel level;
    static ServerPlayer p;
    static TeamData team;
    static BlockPos minePos, beltPos, boxPos, furnacePos, depotPos, pressPos, crankPos;
    static long start;
    static int phase, pressed;
    static final String ENABLE = "sencly.test.onboardingLine";
    static void require(boolean ok,String message) { if (!ok) throw new AssertionError(message); }
    static Item item(String id) { return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(); }
    static Block block(String id) { return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElseThrow(); }
    static Quest quest(int activity) { return quest("52",activity); }
    static Quest quest(String group,int activity) {
        return ServerQuestFile.INSTANCE.getQuest(Long.parseUnsignedLong(String.format(group+"0000000000%04d",activity),16));
    }
    static void reach(int activity) { reach(quest(activity),activity==1); }
    static void reach(Quest q,boolean salvage) {
        require(q!=null,"unknown progression checkpoint");
        require(team.areDependenciesComplete(q),"locked progression checkpoint "+q.getId());
        PlayerInventorySummary.build(p);
        // NeoForge FakePlayer uses fake advancements; the real recover method
        // already ran successfully, so seed only that synthetic advancement row.
        q.getTasks().forEach(task -> {
            if (salvage) team.markTaskCompleted(task);
            else task.submitTask(team,p);
        });
        require(team.isCompleted(q),"quest completion not recorded "+q.getId());
    }
    static void payout(int activity) { payout(quest(activity)); }
    static void payout(Quest q) {
        require(q!=null && team.isCompleted(q),"reward missing progress");
        for (var reward:q.getRewards()) {
            if (reward instanceof ItemReward ir) {
                var type=ir.getItem().getItem();
                int old=items(type);
                team.claimReward(p,reward,true);
                require(team.isRewardClaimed(p.getUUID(),reward),"claim was not recorded");
                require(items(type)>old,"no item granted "+BuiltInRegistries.ITEM.getKey(type));
                int after=items(type);
                team.claimReward(p,reward,true);
                require(items(type)==after,"duplicate item delivery "+BuiltInRegistries.ITEM.getKey(type));
            }
        }
    }
    static void consume(Item item,int count) {
        for(var stack:p.getInventory().items) if(stack.is(item)) {
            int take=Math.min(count,stack.getCount());
            stack.shrink(take);
            count-=take;
            if(count==0)return;
        }
        throw new AssertionError("missing crafting input "+BuiltInRegistries.ITEM.getKey(item));
    }
    static ItemStack craft(Item expected,int width,int height,Item... pattern) {
        var stacks=java.util.Arrays.stream(pattern).map(i->i==Items.AIR ? ItemStack.EMPTY : new ItemStack(i)).toList();
        var grid=CraftingInput.of(width,height,stacks);
        var output=level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid,level).orElseThrow()
            .value().assemble(grid,level.registryAccess());
        require(output.is(expected),"wrong craft: "+expected+" got "+output);
        for(Item input:pattern) if(input!=Items.AIR) consume(input,1);
        require(p.addItem(output.copy()),"test player inventory full");
        return output;
    }
    static int items(Item i) { return p.getInventory().countItem(i); }
    static void requiresInventory(String id,int count) { require(items(item(id))>=count,"missing "+id); }
    static void fail(Throwable t) { System.err.println("SENCLY_OPENING_FAIL "+t); t.printStackTrace(); phase=99; }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void setup(ServerStartedEvent event) {
        if(!Boolean.getBoolean(ENABLE)) return;
        try {
            var server=event.getServer();
            require(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("onboarding-probe"),"not a disposable world");
            level=server.overworld();
            server.setDifficulty(Difficulty.PEACEFUL,true);
            require(level.getDifficulty()==Difficulty.PEACEFUL,"did not enter peaceful");
            p=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"OpeningProbe"));
            BlockPos origin=level.getSharedSpawnPos().atY(level.getMaxBuildHeight()-8);
            level.getChunkAt(origin);
            level.setChunkForced(origin.getX()>>4,origin.getZ()>>4,true);
            p.setPos(origin.getCenter());
            var route=Route.get(level);
            route.wreck=origin;
            route.deferred=false;
            route.signalOnly=true;
            route.awaiting.add(p.getUUID());
            require(Sencly.recover(p,route),"initial recovery rejected");
            require(!Sencly.recover(p,route),"initial recovery duplicated");
            require(items(Items.STONE_AXE)==1 && items(Items.OAK_LOG)==3 && items(Items.BREAD)==6 && items(Items.COAL)==4,"starter kit differs");
            require(items(Sencly.TERMINAL.get())==1,"no surveying tool");
            require(p.getInventory().items.stream().filter(s->!s.isEmpty()).noneMatch(s->BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("create")),"Create was given at spawn");

            team=ServerQuestFile.INSTANCE.getOrCreateTeamData(p.getUUID());
            require(!team.canStartTasks(quest(103)),"bucket starts before its prerequisites");
            reach(1);
            for(int i=0;i<3;i++) craft(Items.OAK_PLANKS,1,1,Items.OAK_LOG);
            craft(Items.CRAFTING_TABLE,2,2,Items.OAK_PLANKS,Items.OAK_PLANKS,Items.OAK_PLANKS,Items.OAK_PLANKS);
            reach(105);
            payout(105);
            craft(Items.STICK,1,2,Items.OAK_PLANKS,Items.OAK_PLANKS);
            craft(Items.TORCH,1,2,Items.COAL,Items.STICK);
            reach(101);
            payout(101);
            craft(Items.OAK_SLAB,3,1,Items.OAK_PLANKS,Items.OAK_PLANKS,Items.OAK_PLANKS);
            craft(Items.BARREL,3,3,
                Items.OAK_PLANKS,Items.OAK_SLAB,Items.OAK_PLANKS,
                Items.OAK_PLANKS,Items.AIR,Items.OAK_PLANKS,
                Items.OAK_PLANKS,Items.OAK_SLAB,Items.OAK_PLANKS);
            reach(103);
            payout(103);
            require(!team.isCompleted(quest(102)),"optional chest should not be needed to start the mine");
            require(team.canStartTasks(quest(2)),"ore survey blocked by optional quests");
            require(quest(8).isOptional() && !team.canStartTasks(quest(8)),"optional quest ignored its own prerequisite");
            requiresInventory("sencly:miner",1);
            requiresInventory("sencly:belt",8);

            minePos=origin;
            beltPos=minePos.east();
            boxPos=beltPos.east();
            require(level.isEmptyBlock(beltPos)&&level.isEmptyBlock(boxPos),"test positions occupied");
            level.setBlockAndUpdate(beltPos.below(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(boxPos.below(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(boxPos,Blocks.BARREL.defaultBlockState());
            level.setBlockAndUpdate(beltPos,Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING, Direction.EAST));
            level.setBlockAndUpdate(minePos.below(),Industry.COPPER.get().defaultBlockState());
            level.setBlockAndUpdate(minePos,Industry.MINER.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.EAST));
            p.setPos(minePos.north().getCenter());
            start=level.getGameTime();
            phase=1;
        } catch(Throwable t) { fail(t); }
    }

    static void putInPress(DepotBlockEntity depot, Item metal) {
        consume(metal,1);
        depot.setHeldItem(new ItemStack(metal));
        start=level.getGameTime();
    }

    static void electricBudget() {
        Item sheet=item("create:copper_sheet"), ironSheet=item("create:iron_sheet"), shaft=item("create:shaft");
        Item wire=item("sencly:copper_wire"), coil=item("sencly:coil"), motor=item("sencly:motor"), blank=Items.AIR;
        for (int i=0;i<6;i++) require(craft(wire,1,1,sheet).getCount()==4,"wire count wrong");
        require(items(wire)==24,"six copper plates did not make 24 wires");
        reach(quest("62",2),false); payout(quest("62",2));
        require(items(shaft)==9,"wire reward should supply exactly nine shafts");
        for(int i=0;i<6;i++) craft(coil,3,3,blank,wire,blank,wire,shaft,wire,blank,wire,blank);
        reach(quest("62",3),false); payout(quest("62",3));
        for(int i=0;i<2;i++) craft(motor,3,3,blank,ironSheet,blank,coil,shaft,coil,blank,ironSheet,blank);
        var motors=quest("62",5);
        PlayerInventorySummary.build(p);
        motors.getTasks().forEach(task -> task.submitTask(team,p));
        require(!team.isCompleted(motors),"two motors completed a three-motor task");
        craft(motor,3,3,blank,ironSheet,blank,coil,shaft,coil,blank,ironSheet,blank);
        reach(motors,false); payout(motors);
        craft(Items.FURNACE,3,3,Items.COBBLESTONE,Items.COBBLESTONE,Items.COBBLESTONE,
            Items.COBBLESTONE,blank,Items.COBBLESTONE,Items.COBBLESTONE,Items.COBBLESTONE,Items.COBBLESTONE);
        craft(item("oritech:basic_generator_block"),3,3,Items.COPPER_INGOT,Items.COPPER_INGOT,Items.COPPER_INGOT,
            motor,Items.FURNACE,motor,Items.IRON_INGOT,Items.REDSTONE,Items.IRON_INGOT);
        reach(204); payout(204);
        require(items(motor)==1 && items(Items.IRON_INGOT)==2 && items(Items.REDSTONE)==1,
            "incorrect leftover reserves after generator");
        require(items(Items.BREAD)==6 && items(Items.COAL)>=6,"power kit payout changed");
        // Preview a separate team that did the ground order only. Keep its
        // legitimately available confirmation visible, not the unshipped warp task.
        var preview=ServerQuestFile.INSTANCE.getOrCreateTeamData(UUID.randomUUID());
        preview.setCompleted(quest(604).getId(), new java.util.Date());
        require(preview.areDependenciesComplete(quest(605))&&quest(605).isVisible(preview),"ground receipt hidden");
        require(preview.areDependenciesComplete(quest(606))&&quest(606).isVisible(preview)&&quest(606).isOptional(),"warper branch unavailable");
        System.out.println("SENCLY_OPENING_PASS kit-once, real FTB tasks/payouts, furnace and live hand press, 3-motor gate and exact generator budget");
        phase=99;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if(phase<1 || phase>6)return;
        try {
            long elapsed=level.getGameTime()-start;
            if(phase<=2) {
                var box=(BarrelBlockEntity)level.getBlockEntity(boxPos);
                require(elapsed<120,"miner and basic belt did not deliver");
                if(box.getItem(0).isEmpty())return;
                Item target=phase==1?Items.RAW_COPPER:Items.RAW_IRON;
                require(box.getItem(0).is(target)&&box.getItem(0).getCount()==1,"basic belt wrong output");
                p.addItem(box.removeItem(0,1));
                require(items(target)==1,"live ore tile did not produce the first ingot input");
                if (phase==1) {
                    for(int id:new int[]{2,3}) reach(id);
                    payout(3);
                    requiresInventory("create:depot",1);
                    requiresInventory("create:mechanical_press",1);
                    requiresInventory("create:hand_crank",1);
                    level.setBlockAndUpdate(minePos.below(),Industry.IRON.get().defaultBlockState());
                    start=level.getGameTime();
                    phase=2;
                    return;
                }
                reach(10);
                level.removeBlock(minePos,false);
                payout(10);
                furnacePos=minePos.north(2);
                requiresInventory("minecraft:furnace",1);
                consume(Items.FURNACE,1);
                level.setBlockAndUpdate(furnacePos,Blocks.FURNACE.defaultBlockState());
                var furnace=(AbstractFurnaceBlockEntity)level.getBlockEntity(furnacePos);
                consume(Items.RAW_COPPER,1);
                consume(Items.COAL,1);
                furnace.setItem(0,new ItemStack(Items.RAW_COPPER));
                furnace.setItem(1,new ItemStack(Items.COAL));
                start=level.getGameTime();
                phase=3;
                return;
            } else if(phase==3) {
                var furnace=(AbstractFurnaceBlockEntity)level.getBlockEntity(furnacePos);
                require(elapsed<280,"furnace failed to smelt the first ore");
                if(furnace.getItem(2).isEmpty())return;
                require(furnace.getItem(2).is(Items.COPPER_INGOT)&&furnace.getItem(2).getCount()==1,"wrong furnace output");
                ItemStack copper=furnace.removeItem(2,1);

                depotPos=beltPos.north();
                pressPos=depotPos.above(2);
                crankPos=pressPos.east();
                level.setBlockAndUpdate(depotPos.below(),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(depotPos,block("create:depot").defaultBlockState());
                level.setBlockAndUpdate(pressPos,block("create:mechanical_press").defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST));
                level.setBlockAndUpdate(crankPos,block("create:hand_crank").defaultBlockState()
                    .setValue(BlockStateProperties.FACING,Direction.EAST));
                ((DepotBlockEntity)level.getBlockEntity(depotPos)).setHeldItem(copper);
                p.setPos(crankPos.east().getCenter());
                start=level.getGameTime();
                phase=4;
            } else {
                var depot=(DepotBlockEntity)level.getBlockEntity(depotPos);
                var press=(MechanicalPressBlockEntity)level.getBlockEntity(pressPos);
                var cr=level.getBlockState(crankPos);
                require(elapsed<400,"press did not produce a copper sheet; speed "+press.getSpeed());
                if(elapsed%4==0) cr.useItemOn(ItemStack.EMPTY,level,p,InteractionHand.MAIN_HAND,
                    new BlockHitResult(crankPos.getCenter(),Direction.EAST,crankPos,false));
                String expected=phase==5 ? "create:iron_sheet" : "create:copper_sheet";
                if(depot.getHeldItem().is(item(expected))) {
                    require(depot.getHeldItem().getCount()==1,"press created wrong count");
                    p.addItem(depot.getHeldItem().copy());
                    depot.setHeldItem(ItemStack.EMPTY);
                    if (phase==4) {
                        reach(4); payout(4);
                        // After live first copper and iron extraction/furnace work, seed only
                        // the additional ingots representing further routine mining and smelting.
                        consume(Items.RAW_IRON,1);
                        p.addItem(new ItemStack(Items.COPPER_INGOT,6));
                        p.addItem(new ItemStack(Items.IRON_INGOT,6));
                        phase=5; pressed=0;
                        putInPress(depot,Items.IRON_INGOT);
                    } else if (phase==5 && ++pressed==6) {
                        reach(quest("62",1),false); payout(quest("62",1));
                        phase=6; pressed=0;
                        putInPress(depot,Items.COPPER_INGOT);
                    } else if (phase==6 && ++pressed==5) {
                        electricBudget();
                    } else {
                        putInPress(depot,phase==5 ? Items.IRON_INGOT : Items.COPPER_INGOT);
                    }
                }
            }
        } catch(Throwable t) { fail(t); }
    }
}
