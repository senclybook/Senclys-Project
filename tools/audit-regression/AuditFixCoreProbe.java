package plan.sencly;

import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.research.Research;
import plan.sencly.research.ResearchTree;

@EventBusSubscriber(modid="sencly")
public final class AuditFixCoreProbe {
    private static BlockPos origin;
    private static int waited;
    private static boolean ran;
    private static ServerLevel nether;
    private static BlockPos netherOrigin;
    private static LogisticsTower.TowerBE ilsSource, ilsA, ilsB;
    private static long ilsStart;
    private static boolean firstReceipt;
    private static final boolean LOGISTICS_RESTART = Boolean.getBoolean("sencly.auditLogisticsRestart");
    static void require(boolean b,String m) { if(!b) throw new AssertionError(m); }
    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if(!Boolean.getBoolean("sencly.auditFixProbe") && !LOGISTICS_RESTART) return;
        var l=e.getServer().overworld();
        var spawn=l.getSharedSpawnPos();
        origin=new BlockPos((spawn.getX()&~15)+7,180,(spawn.getZ()&~15)+6);
        l.setChunkForced(origin.getX()>>4,origin.getZ()>>4,true);
        l.getChunkAt(origin);
        nether=e.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        if (nether != null) {
            netherOrigin=new BlockPos(origin.getX(), 95, origin.getZ());
            nether.setChunkForced(netherOrigin.getX()>>4,netherOrigin.getZ()>>4,true);
            nether.getChunkAt(netherOrigin);
        }
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post e) {
        if(ran||origin==null) return;
        var l=e.getServer().overworld();
        try {
            if (ilsSource == null) {
                if (++waited < 8 || (waited < 150 && (!l.shouldTickBlocksAt(ChunkPos.asLong(origin))
                        || nether == null || !nether.shouldTickBlocksAt(ChunkPos.asLong(netherOrigin))))) return;
                require(nether != null && nether.shouldTickBlocksAt(ChunkPos.asLong(netherOrigin)), "nether fixture chunk not ticking");
                if (LOGISTICS_RESTART) {
                    verifySavedInterstellar(l);
                    ran=true;
                    System.out.println("AUDIT_CORE_PASS reloaded ILS dispatch budget, recipient order, private team, energy and cargo");
                    return;
                }
                require(Refiner.canStoreOutput(new ItemStack(Items.ENDER_PEARL,15),new ItemStack(Items.ENDER_PEARL)),
                    "refiner rejected final legal slot in a 16-item stack");
                require(!Refiner.canStoreOutput(new ItemStack(Items.ENDER_PEARL,16),new ItemStack(Items.ENDER_PEARL)),
                    "refiner accepted a 17th non-64-stack item");
                require(!Refiner.canStoreOutput(new ItemStack(Items.IRON_SWORD),new ItemStack(Items.IRON_SWORD)),
                    "refiner accepted a second non-stackable item");
                verifyFluidVariants(l);
                verifyAssemblerResearch(l);
                verifyBlockedFluidTarget(l);
                verifyChemicalRestart(l);
                run(l);
                verifyFactoryConservation(l);
                verifyPowerBudgets(l);
                verifyWireSelection(l);
                AuditR23MuteProbe.run(l);
                startInterstellar(l);
                return;
            }
            if (verifyInterstellar(l)) {
                ran=true;
                System.out.println("AUDIT_CORE_PASS belt, cached hatch, team gate, matrix, live cross-dimension ILS fairness and FE");
            }
        } catch(Throwable t) {
            ran=true;
            t.printStackTrace();
            System.out.println("AUDIT_CORE_FAIL "+t);
        }
    }
    static void build(ServerLevel l,BlockPos p,MultiblockBlueprint bp) {
        for(var slot:bp.slotsForTiers(1)) {
            var pos=MultiblockHost.toBlockPos(MultiblockBlueprint.Facing.NORTH.toWorld(MultiblockHost.toPos(p),slot.lx(),slot.ly(),slot.lz()));
            var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(slot.preferredBlockId()));
            l.setBlockAndUpdate(pos,block.defaultBlockState());
        }
    }
    @SuppressWarnings("unchecked") static void grant(ServerLevel l,UUID team,String node) throws Exception {
        var f=Research.class.getDeclaredMethod("ledger",MinecraftServer.class); f.setAccessible(true);
        var ledger=f.invoke(null,l.getServer());
        var get=ledger.getClass().getDeclaredMethod("entry",UUID.class); get.setAccessible(true);
        var entry=get.invoke(ledger,team);
        var known=entry.getClass().getDeclaredField("known"); known.setAccessible(true);
        var list=(Set<String>)known.get(entry);
        add(list,node);
        ((net.minecraft.world.level.saveddata.SavedData)ledger).setDirty();
    }
    static void add(Set<String> list,String node) {
        for(var parent:ResearchTree.NODES.get(node).parents()) add(list,parent);
        list.add(node);
    }
    static void run(ServerLevel l) throws Exception {
        require(l.shouldTickBlocksAt(ChunkPos.asLong(origin)),"fixture chunk not ticking");
        var towerPos=origin;
        build(l,towerPos,MultiblockBlueprint.PLANETARY_TOWER);
        var hatchPos=towerPos.below();
        l.setBlockAndUpdate(hatchPos,MultiblockBlocks.ITEM_HATCH.get().defaultBlockState());
        var tower=(LogisticsTower.TowerBE)l.getBlockEntity(towerPos);
        require(tower.checkAndUpdate(l).formed(),"PLS did not form");
        var cached=l.getCapability(Capabilities.ItemHandler.BLOCK,hatchPos,Direction.NORTH);
        require(cached!=null && cached.getSlots()==LogisticsTower.CARGO_SLOTS,"bound hatch does not expose cargo");
        tower.setItem(0,new ItemStack(Items.IRON_INGOT,2));
        tower.setItem(LogisticsTower.SLOT_DRONES,new ItemStack(LogisticsTower.DRONE.get()));
        var beltPos=towerPos.north();
        l.setBlockAndUpdate(beltPos,Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.NORTH));
        var belt=(Machine)l.getBlockEntity(beltPos);
        var pull=Machine.class.getDeclaredMethod("pull"); pull.setAccessible(true);
        pull.invoke(belt);
        require(belt.cargo.is(Items.IRON_INGOT)&&tower.getItem(0).getCount()==1,"native belt did not pull tower cargo");
        require(tower.getItem(LogisticsTower.SLOT_DRONES).is(LogisticsTower.DRONE.get()),"belt touched drone slot");
        var missing=towerPos.east().below();
        var before=l.getBlockState(missing);
        l.setBlockAndUpdate(missing,Blocks.AIR.defaultBlockState());
        require(!tower.checkAndUpdate(l).formed() && cached.getSlots()==0 && cached.extractItem(0,1,false).isEmpty(),"cached hatch retained obsolete cargo port");
        l.setBlockAndUpdate(missing,before);
        require(tower.checkAndUpdate(l).formed()&&cached.getSlots()==LogisticsTower.CARGO_SLOTS,"restored structure failed to rebind");

        verifyLogisticsDispatch(l, towerPos, tower, missing, before);
        verifyTowerRemoval(l, towerPos.above(10));

        var labPos=origin.east(5);
        build(l,labPos,MultiblockBlueprint.MATRIX_TOWER);
        var lab=(MatrixManufacturer)l.getBlockEntity(labPos);
        require(lab.checkAndUpdate(l).formed(),"research tower did not form");
        UUID owner=UUID.fromString("00000000-0000-0000-0000-000000000101");
        UUID other=UUID.fromString("00000000-0000-0000-0000-000000000102");
        var data=lab.saveWithoutMetadata(l.registryAccess());
        data.putBoolean("Manufacturing",true);
        data.putUUID("ResearchTeam",owner);
        lab.loadWithComponents(data,l.registryAccess());
        grant(l,other,"information_matrix");
        var purple=MatrixManufacturer.RECIPES.stream().filter(x->x.product().equals("sencly:matrix_purple")).findFirst().orElseThrow();
        int i=0;
        for(var input:purple.inputs().entrySet()) lab.setItem(i++,new ItemStack(MatrixManufacturer.item(input.getKey()),input.getValue()));
        int power=lab.receiveEnergy(20*purple.ticks(),false);
        require(power==20*purple.ticks(),"fixture power preload");
        lab.tick();
        require(lab.getEnergyStored()==power&&lab.getItem(8).isEmpty(),"foreign team unlocked purple matrix");
        var status=new net.minecraft.nbt.CompoundTag();
        lab.writeStatus(status);
        require(status.getString("Mode").equals("tech_locked") && status.getString("LockedProduct").equals(purple.product()),
            "locked purple materials misreported: "+status);
        var unbound=lab.saveWithoutMetadata(l.registryAccess());
        unbound.remove("ResearchTeam");
        lab.loadWithComponents(unbound,l.registryAccess());
        status=new net.minecraft.nbt.CompoundTag();
        lab.writeStatus(status);
        require(status.getString("Mode").equals("team_unbound"),"unbound old lab misreported: "+status);
        unbound.putUUID("ResearchTeam",owner);
        lab.loadWithComponents(unbound,l.registryAccess());
        grant(l,owner,"information_matrix");
        require(Research.isTeamUnlocked(l,owner,"information_matrix")&&!Research.isTeamUnlocked(l,owner,"gravity_matrix"),"wrong team ledger state");
        for(int t=0;t<purple.ticks();t++)lab.tick();
        require(lab.getItem(8).is(MatrixManufacturer.item(purple.product()))&&lab.getItem(8).getCount()==4,"owner could not manufacture unlocked matrices");
        require(lab.saveWithoutMetadata(l.registryAccess()).getUUID("ResearchTeam").equals(owner),"research owner not saved");

        i=0;
        for(var input:purple.inputs().entrySet()) lab.setItem(i++,new ItemStack(MatrixManufacturer.item(input.getKey()),input.getValue()));
        lab.receiveEnergy(power,false);
        for(int t=0;t<6;t++) lab.tick();
        var beforeRebind=lab.saveWithoutMetadata(l.registryAccess());
        UUID replacement=new UUID(0,103);
        require(!lab.rebindResearchTeam(null)&&!lab.rebindResearchTeam(owner),"invalid team rebind accepted");
        require(lab.rebindResearchTeam(replacement),"operator migration could not reassign station");
        for(int t=0;t<5;t++) lab.tick();
        var paused=lab.saveWithoutMetadata(l.registryAccess());
        require(paused.getUUID("ResearchTeam").equals(replacement)
            && paused.getInt("Progress")==beforeRebind.getInt("Progress")
            && paused.getInt("Energy")==beforeRebind.getInt("Energy")
            && paused.get("Items").equals(beforeRebind.get("Items")), "team migration lost or consumed an in-flight batch");
        grant(l,replacement,"information_matrix");
        for(int t=beforeRebind.getInt("Progress");t<purple.ticks();t++) lab.tick();
        require(lab.getItem(8).getCount()==8,"transferred lab could not resume its original batch");
        System.out.println("AUDIT_REBIND_PASS owner, buffered FE, inventory, paused and resumed batch");
        i=0;
        for (var input:purple.inputs().entrySet()) lab.setItem(i++,new ItemStack(MatrixManufacturer.item(input.getKey()),input.getValue()));
        var finishing=lab.saveWithoutMetadata(l.registryAccess());
        finishing.putInt("Energy",400);
        finishing.putString("Running",purple.product());
        finishing.putInt("Progress",purple.ticks()-1);
        finishing.putInt("ProgressCarry",1);
        lab.loadWithComponents(finishing,l.registryAccess());
        require(lab.saveWithoutMetadata(l.registryAccess()).getInt("ProgressCarry")==1,"fractional progress was lost over NBT load");
        var checkTicks=MatrixManufacturer.class.getDeclaredField("checkTicks");
        checkTicks.setAccessible(true);
        checkTicks.setInt(lab,1); // A normal periodic structure scan isn't due yet.
        var missingCasing=labPos.east().below();
        var casing=l.getBlockState(missingCasing);
        l.setBlockAndUpdate(missingCasing,Blocks.AIR.defaultBlockState());
        lab.tick();
        var pausedFinish=lab.saveWithoutMetadata(l.registryAccess());
        require(pausedFinish.get("Items").equals(finishing.get("Items"))
            &&pausedFinish.getInt("Energy")==400&&pausedFinish.getInt("Progress")==purple.ticks()-1
            &&pausedFinish.getInt("ProgressCarry")==1,"broken lab spent power/material or lost saved progress");
        l.setBlockAndUpdate(missingCasing,casing);
        require(lab.checkAndUpdate(l).formed(),"repaired matrix tower did not form");
        lab.tick();
        require(lab.getItem(8).getCount()==12&&lab.getEnergyStored()==380,"repaired matrix batch didn't finish exactly once");
        var migration=lab.saveWithoutMetadata(l.registryAccess());
        migration.putString("Running",purple.product());
        migration.remove("ProgressCarry");
        lab.loadWithComponents(migration,l.registryAccess());
        require(lab.saveWithoutMetadata(l.registryAccess()).getInt("ProgressCarry")==0,"legacy lab did not default fractional progress");
        migration.putInt("ProgressCarry",99);
        lab.loadWithComponents(migration,l.registryAccess());
        require(lab.saveWithoutMetadata(l.registryAccess()).getInt("ProgressCarry")==1,"fractional progress was not clamped");
        System.out.println("AUDIT_MATRIX_PASS fractional progress reload; broken structure pauses before output and FE; repair finishes once");
        for (int slot=0;slot<8;slot++) lab.setItem(slot,ItemStack.EMPTY);
        int fixtureSlot=0;
        for (var input:purple.inputs().entrySet()) lab.setItem(fixtureSlot++,new ItemStack(MatrixManufacturer.item(input.getKey()),input.getValue()));
        var product=MatrixManufacturer.item(purple.product());
        int cap=new ItemStack(product).getMaxStackSize();
        lab.setItem(8,new ItemStack(product,cap));
        var blocked=lab.saveWithoutMetadata(l.registryAccess());
        blocked.putInt("Energy",400);
        blocked.putString("Running",purple.product());
        blocked.putInt("Progress",purple.ticks()-1);
        blocked.putInt("ProgressCarry",1);
        lab.loadWithComponents(blocked,l.registryAccess());
        lab.toggle();
        require(lab.receiveEnergy(100,false)==0,"research mode accepted manufacturing FE");
        lab.tick();
        var research=lab.saveWithoutMetadata(l.registryAccess());
        require(!research.getBoolean("Manufacturing") && research.getInt("Energy")==400
            && research.getInt("Progress")==purple.ticks()-1 && research.getInt("ProgressCarry")==1
            && research.get("Items").equals(blocked.get("Items")), "switch to research consumed or reset an in-flight job");
        lab.loadWithComponents(research,l.registryAccess());
        lab.toggle();
        lab.tick();
        var full=lab.saveWithoutMetadata(l.registryAccess());
        require(full.getBoolean("Manufacturing") && full.getInt("Energy")==400
            && full.getInt("Progress")==purple.ticks()-1 && full.getInt("ProgressCarry")==1
            && full.get("Items").equals(blocked.get("Items")), "full output consumed or reset the restored job");
        require(lab.removeItem(8,4).is(product),"test could not remove matrix cargo");
        lab.tick();
        require(lab.getItem(8).getCount()==cap && lab.getEnergyStored()==380 && lab.getItem(0).isEmpty()
            && lab.saveWithoutMetadata(l.registryAccess()).getInt("Progress")==0,
            "clearing one batch of output space did not resume exactly one restored job");
        System.out.println("AUDIT_MATRIX_MODE_PASS research toggle and full output preserve FE/stock/progress through reload");
    }

    static void verifyTowerRemoval(ServerLevel l, BlockPos p) {
        for (var bp : java.util.List.of(MultiblockBlueprint.PLANETARY_TOWER, MultiblockBlueprint.INTERSTELLAR_TOWER)) {
            build(l,p,bp);
            var old=(LogisticsTower.TowerBE)l.getBlockEntity(p);
            var state=l.getBlockState(p);
            require(old.checkAndUpdate(l).formed(),"fixture tower did not form");
            var side=Direction.NORTH;
            var items=l.getCapability(Capabilities.ItemHandler.BLOCK,p,side);
            var power=l.getCapability(Capabilities.EnergyStorage.BLOCK,p,side);
            var stack=new ItemStack(Items.COPPER_INGOT,3);
            require(items!=null && power!=null && items.insertItem(0,stack,true).isEmpty()
                && power.receiveEnergy(25,true)==25,"live tower did not accept cargo or energy");
            l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(p,state);
            var fresh=(LogisticsTower.TowerBE)l.getBlockEntity(p);
            require(old.isRemoved() && fresh!=old && fresh.checkAndUpdate(l).formed(),"controller not replaced");
            var rest=items.insertItem(0,stack,false);
            int accepted=power.receiveEnergy(25,false);
            require(rest.getCount()==3 && accepted==0 && old.isEmpty() && fresh.isEmpty()
                && !old.canPlaceItemThroughFace(0,stack,side) && !old.canTakeItemThroughFace(0,stack,side)
                && !items.isItemValid(0,stack) && !power.canReceive(),
                "stale controller consumed cargo="+(3-rest.getCount())+" FE="+accepted);
            var current=l.getCapability(Capabilities.ItemHandler.BLOCK,p,side);
            require(current!=null && current.insertItem(0,stack,false).isEmpty()
                && fresh.getItem(0).getCount()==3 && fresh.receiveEnergy(25,false)==25,"replacement port did not recover");
            fresh.clearContent();
            l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        }
        System.out.println("AUDIT_TOWER_PASS replaced PLS and ILS reject stale cargo and energy handlers");
    }

    static void configureTower(ServerLevel l, LogisticsTower.TowerBE tower, UUID team, boolean visible,
                               LogisticsMath.Mode mode, int energy) {
        var nbt=tower.saveWithoutMetadata(l.registryAccess());
        nbt.putUUID("Team",team);
        nbt.putBoolean("PublicChannel",visible);
        nbt.putInt("Mode",mode.ordinal());
        nbt.putInt("Energy",energy);
        tower.loadWithComponents(nbt,l.registryAccess());
    }

    static void verifyLogisticsDispatch(ServerLevel l, BlockPos sourcePos, LogisticsTower.TowerBE source,
                                       BlockPos missing, net.minecraft.world.level.block.state.BlockState casing) throws Exception {
        var destPos=sourcePos.above(14);
        build(l,destPos,MultiblockBlueprint.PLANETARY_TOWER);
        var dest=(LogisticsTower.TowerBE)l.getBlockEntity(destPos);
        var a=new UUID(0,1);
        var b=new UUID(0,2);
        // Isolate reruns from any prior fixture cargo, and register without attempting a trip.
        for (int i=0;i<LogisticsTower.SIZE;i++) {
            source.setItem(i,ItemStack.EMPTY);
            dest.setItem(i,ItemStack.EMPTY);
        }
        configureTower(l,source,a,false,LogisticsMath.Mode.STORAGE,0);
        configureTower(l,dest,b,false,LogisticsMath.Mode.STORAGE,0);
        source.tickServer(l);
        dest.tickServer(l);
        configureTower(l,source,a,true,LogisticsMath.Mode.SUPPLY,0);
        configureTower(l,dest,b,false,LogisticsMath.Mode.DEMAND,10000);
        source.setItem(LogisticsTower.SLOT_DRONES,ItemStack.EMPTY);
        var tip=new net.minecraft.nbt.CompoundTag();
        dest.writeJade(tip);
        require(tip.getInt("Peers")==0,"private cross-team tower exposed as routable");
        configureTower(l,dest,b,true,LogisticsMath.Mode.DEMAND,10000);
        dest.writeJade(tip);
        require(tip.getInt("Peers")==0,"fleetless tower exposed as routable");
        source.setItem(LogisticsTower.SLOT_DRONES,new ItemStack(LogisticsTower.DRONE.get()));
        var battery=new ItemStack(TieredPower.ENERGY_CELL.get());
        TieredPower.setCellEnergy(battery,198765);
        source.setItem(0,battery);
        var sample=battery.copy();
        TieredPower.setCellEnergy(sample,TieredPower.CELL_CAP);
        dest.setItem(LogisticsTower.SLOT_FILTER,sample);
        require(source.checkAndUpdate(l).formed() && dest.checkAndUpdate(l).formed(),"two PLS fixtures did not form");
        var dispatch=LogisticsTower.TowerBE.class.getDeclaredMethod("runDemandDispatch",ServerLevel.class);
        dispatch.setAccessible(true);
        var beforeBreak=new net.minecraft.nbt.CompoundTag();
        dest.writeJade(beforeBreak);
        require(beforeBreak.getInt("Peers")==1 && dest.getItem(0).isEmpty()
            && dest.getEnergyStored()==10000 && source.getItem(0).getCount()==1,"invalid dispatch fixture: "+beforeBreak);
        l.setBlockAndUpdate(missing,Blocks.AIR.defaultBlockState());
        dispatch.invoke(dest,l);
        require(dest.getItem(0).isEmpty() && dest.getEnergyStored()==10000 && source.getItem(0).getCount()==1,
            "stale source formation changed state: source="+source.getItem(0)
                +", destination="+dest.getItem(0)+", FE="+dest.getEnergyStored());
        l.setBlockAndUpdate(missing,casing);
        require(source.checkAndUpdate(l).formed(),"supplier failed to reform");
        configureTower(l,dest,b,false,LogisticsMath.Mode.DEMAND,10000);
        dispatch.invoke(dest,l);
        require(dest.getItem(0).isEmpty() && dest.getEnergyStored()==10000,"single public endpoint shipped across teams");
        configureTower(l,dest,b,true,LogisticsMath.Mode.DEMAND,10000);
        var publicStatus=new net.minecraft.nbt.CompoundTag();
        dest.writeJade(publicStatus);
        require(publicStatus.getInt("Peers")==1,"expected public, in-range supply peer: "+publicStatus);
        dispatch.invoke(dest,l);
        require(source.getItem(0).isEmpty() && TieredPower.getCellEnergy(dest.getItem(0))==198765,
            "two public towers failed to transfer charged battery: source="+source.getItem(0)
                +", received="+dest.getItem(0)+", received FE="+TieredPower.getCellEnergy(dest.getItem(0))
                +", destination FE="+dest.getEnergyStored());
        require(dest.getEnergyStored()==10000-LogisticsMath.planetaryEnergyCost(14),"shipment did not charge exact FE once");
        var saved=dest.saveWithoutMetadata(l.registryAccess());
        require(saved.getUUID("Team").equals(b) && saved.getBoolean("PublicChannel"),"public linkage failed persistence");
        require(!dest.rebindTeam(null)&&!dest.rebindTeam(b)&&dest.rebindTeam(a),"invalid logistics ownership transfer behavior");
        var rebound=dest.saveWithoutMetadata(l.registryAccess());
        require(rebound.getUUID("Team").equals(a)&&!rebound.getBoolean("PublicChannel")
            &&rebound.getInt("Energy")==saved.getInt("Energy")&&rebound.getInt("Mode")==saved.getInt("Mode")
            &&rebound.get("Items").equals(saved.get("Items")),"logistics handover lost state or kept public access");
    }

    static ItemStack chargedSample() {
        var battery=new ItemStack(TieredPower.ENERGY_CELL.get());
        TieredPower.setCellEnergy(battery,198765);
        return battery;
    }

    static void startInterstellar(ServerLevel overworld) {
        var from=origin.above(28);
        var a=netherOrigin;
        var b=a.above(10);
        var bp=MultiblockBlueprint.INTERSTELLAR_TOWER;
        build(overworld,from,bp); build(nether,a,bp); build(nether,b,bp);
        ilsSource=(LogisticsTower.TowerBE)overworld.getBlockEntity(from);
        ilsA=(LogisticsTower.TowerBE)nether.getBlockEntity(a);
        ilsB=(LogisticsTower.TowerBE)nether.getBlockEntity(b);
        var t=new UUID(0,184);
        configureTower(overworld,ilsSource,t,false,LogisticsMath.Mode.STORAGE,40000);
        configureTower(nether,ilsA,t,false,LogisticsMath.Mode.STORAGE,0);
        configureTower(nether,ilsB,t,false,LogisticsMath.Mode.STORAGE,0);
        ilsSource.tickServer(overworld); ilsA.tickServer(nether); ilsB.tickServer(nether);
        configureTower(overworld,ilsSource,t,false,LogisticsMath.Mode.SUPPLY,40000);
        configureTower(nether,ilsA,t,false,LogisticsMath.Mode.DEMAND,0);
        configureTower(nether,ilsB,t,false,LogisticsMath.Mode.DEMAND,0);
        ilsSource.setItem(LogisticsTower.SLOT_VESSELS,new ItemStack(LogisticsTower.VESSEL.get()));
        ilsSource.setItem(0,chargedSample());
        ilsA.setItem(LogisticsTower.SLOT_FILTER,chargedSample());
        ilsB.setItem(LogisticsTower.SLOT_FILTER,chargedSample());
        require(ilsSource.checkAndUpdate(overworld).formed() && ilsA.checkAndUpdate(nether).formed()
            && ilsB.checkAndUpdate(nether).formed(),"cross-dimension ILS fixtures did not form");
        ilsStart=overworld.getGameTime();
    }

    static boolean verifyInterstellar(ServerLevel overworld) {
        require(overworld.getGameTime()-ilsStart < 100,"cross-dimension dispatch/fairness timed out");
        boolean a=!ilsA.getItem(0).isEmpty(), b=!ilsB.getItem(0).isEmpty();
        if (!firstReceipt && (a || b)) {
            require(a != b && ilsSource.getItem(0).isEmpty() && ilsSource.getEnergyStored()==28000,
                "first cross-dimension transfer did not debit the supply tower exactly 12000 FE");
            var first=a?ilsA:ilsB;
            require(TieredPower.getCellEnergy(first.getItem(0))==198765,"first cross-dimension battery lost FE");
            ilsSource.setItem(0,chargedSample());
            firstReceipt=true;
            return false;
        }
        if (!firstReceipt || ilsSource.getEnergyStored()>16000) return false;
        require(a && b && ilsSource.getItem(0).isEmpty() && ilsSource.getEnergyStored()==16000
            && TieredPower.getCellEnergy(ilsA.getItem(0))==198765
            && TieredPower.getCellEnergy(ilsB.getItem(0))==198765,
            "second vessel trip did not serve the other dimension's waiting receiver");
        var srcNbt=ilsSource.saveWithoutMetadata(overworld.registryAccess());
        var aNbt=ilsA.saveWithoutMetadata(nether.registryAccess());
        var bNbt=ilsB.saveWithoutMetadata(nether.registryAccess());
        long arrivedA=aNbt.getLong("LastArrivalTick"), arrivedB=bNbt.getLong("LastArrivalTick");
        require(arrivedA>0 && arrivedB>0 && Math.abs(arrivedA-arrivedB)>=20
            && srcNbt.getLong("LastDispatchTick")==Math.max(arrivedA,arrivedB),
            "dispatch/arrival order was not saved as world ticks");
        return true;
    }

    // Run with -Dsencly.auditLogisticsRestart=true on the SAME world after a clean stop.
    static void verifySavedInterstellar(ServerLevel overworld) {
        var source=(LogisticsTower.TowerBE)overworld.getBlockEntity(origin.above(28));
        var a=(LogisticsTower.TowerBE)nether.getBlockEntity(netherOrigin);
        var b=(LogisticsTower.TowerBE)nether.getBlockEntity(netherOrigin.above(10));
        require(source!=null && a!=null && b!=null,"prior ILS fixture not in saved world");
        var src=source.saveWithoutMetadata(overworld.registryAccess());
        var an=a.saveWithoutMetadata(nether.registryAccess());
        var bn=b.saveWithoutMetadata(nether.registryAccess());
        long aa=an.getLong("LastArrivalTick"), ba=bn.getLong("LastArrivalTick");
        long tick=src.getLong("LastDispatchTick");
        require(aa>0 && ba>0 && Math.abs(aa-ba)>=20 && tick==Math.max(aa,ba)
            && overworld.getGameTime()>=tick,"missing or invalid persisted dispatch/arrival order");
        require(!LogisticsMath.canDispatchAt(tick,tick+19) && LogisticsMath.canDispatchAt(tick,tick+20),
            "reloaded clock does not preserve supplier cooldown");
        var team=new UUID(0,184);
        require(src.getUUID("Team").equals(team) && an.getUUID("Team").equals(team)
            && bn.getUUID("Team").equals(team) && !src.getBoolean("PublicChannel")
            && !an.getBoolean("PublicChannel") && !bn.getBoolean("PublicChannel"),
            "cross-dimensional ownership/scope did not survive reboot");
        require(source.getEnergyStored()==16000 && source.getItem(0).isEmpty()
            && TieredPower.getCellEnergy(a.getItem(0))==198765
            && TieredPower.getCellEnergy(b.getItem(0))==198765,"FE or cargos lost across restart");
    }

    static void verifyFactoryConservation(ServerLevel l) {
        var assembly=origin.above(58);
        var refine=assembly.east(4);
        l.setBlockAndUpdate(assembly,Industry.ASSEMBLER.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.NORTH));
        l.setBlockAndUpdate(refine,Industry.REFINER.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.NORTH));
        var asm=(Assembler)l.getBlockEntity(assembly);
        asm.recipeId="audit_regression:plank_allocation";
        require(l.getRecipeManager().byKey(ResourceLocation.parse(asm.recipeId)).isPresent(),"regression crafting recipe not loaded");
        asm.load(new ItemStack(Items.OAK_PLANKS));
        asm.progress=35;
        asm.process(l.getGameTime());
        require(asm.cargo.isEmpty() && asm.buffered()==1,"one physical piece was reused or spent on failed matching");
        asm.load(new ItemStack(Items.BIRCH_PLANKS));
        asm.progress=35;
        asm.process(l.getGameTime());
        require(asm.cargo.is(Items.ECHO_SHARD) && asm.cargo.getCount()==1&&asm.buffered()==0,
            "general wood recipe took oak needed by the exact ingredient");
        var r=(Refiner)l.getBlockEntity(refine);
        require(Refiner.smeltable(l,new ItemStack(Items.CALCITE)),"regression smelting recipe not loaded");
        r.head=new ItemStack(Items.ENDER_PEARL,16);
        r.cargo=new ItemStack(Items.CALCITE,2);
        r.charge=2;
        r.progress=15;
        r.process(l.getGameTime());
        require(r.head.getCount()==16 && r.cargo.getCount()==2 && r.charge==2 && r.progress==15,
            "refiner did not preserve progress, fuel and stock behind full output");
        r.head.setCount(15);
        r.process(l.getGameTime());
        require(r.head.getCount()==16 && r.cargo.getCount()==1 && r.charge==1,
            "refiner didn't resume exactly one recipe when the 16-item slot had room");
        System.out.println("AUDIT_FACTORY_PASS real shaped recipe reserves exact inputs, real smelting pauses at 16 and resumes once");
    }

    static void verifyPowerBudgets(ServerLevel l) {
        // Place two banks around a synthetic source, keeping the roomy bank first
        // in the generator's per-tick rotated ordering.
        var source=origin.above(45);
        var amplePos=l.getGameTime()%2==0 ? source.below() : source.above();
        var tightPos=amplePos.equals(source.below()) ? source.above() : source.below();
        l.setBlockAndUpdate(amplePos,PowerGrid.ACCUMULATOR.get().defaultBlockState());
        l.setBlockAndUpdate(tightPos,PowerGrid.ACCUMULATOR.get().defaultBlockState());
        var ample=(PowerGrid.Bank)l.getBlockEntity(amplePos);
        var tight=(PowerGrid.Bank)l.getBlockEntity(tightPos);
        var data=tight.saveWithoutMetadata(l.registryAccess());
        data.putInt("Energy",tight.getMaxEnergyStored()-1);
        tight.loadWithComponents(data,l.registryAccess());
        require(PowerGrid.distribute(l,source,100)==100 && ample.getEnergyStored()==99
            && tight.getEnergyStored()==tight.getMaxEnergyStored(),"grid stranded spare FE behind a nearly full final sink");

        var pos=origin.above(48);
        var bankPos=pos.east();
        var otherBankPos=pos.west();
        l.setBlockAndUpdate(pos,TieredPower.EXCHANGER_BLOCK.get().defaultBlockState());
        l.setBlockAndUpdate(bankPos,PowerGrid.ACCUMULATOR.get().defaultBlockState());
        l.setBlockAndUpdate(otherBankPos,PowerGrid.ACCUMULATOR.get().defaultBlockState());
        var swap=(TieredPower.ExchangerBE)l.getBlockEntity(pos);
        var sink=(PowerGrid.Bank)l.getBlockEntity(bankPos);
        var otherSink=(PowerGrid.Bank)l.getBlockEntity(otherBankPos);
        require(swap.receiveEnergy(250,false)==250 && swap.receiveEnergy(250,true)==150
            && swap.receiveEnergy(250,false)==150 && swap.receiveEnergy(1,false)==0,"exchanger input budget not aggregate");
        var reload=swap.saveWithoutMetadata(l.registryAccess());
        swap.loadWithComponents(reload,l.registryAccess());
        require(swap.receiveEnergy(1,false)==0,"exchanger cleared input budget on NBT reload");
        swap.dischargeMode=true;
        swap.buffer=1000;
        require(swap.extractEnergy(250,false)==250,"exchanger external discharge probe");
        swap.tickServer(l);
        require(swap.getEnergyStored()==600 && sink.getEnergyStored()+otherSink.getEnergyStored()==150
            && swap.extractEnergy(1,false)==0,"exchanger passive and active output did not share budget: buffer="
                +swap.getEnergyStored()+", banks="+sink.getEnergyStored()+" + "+otherSink.getEnergyStored());
        System.out.println("AUDIT_POWER_PASS grid reallocated 99+1; hub input 250+150 and output 250+150 each capped at 400 FE/t");
    }

    static void verifyFluidVariants(ServerLevel l) throws Exception {
        var water=new net.neoforged.neoforge.fluids.capability.templates.FluidTank(1000);
        var lava=new net.neoforged.neoforge.fluids.capability.templates.FluidTank(1000);
        var sink=new net.neoforged.neoforge.fluids.capability.templates.FluidTank(1000,
            stack -> stack.getFluid()==net.minecraft.world.level.material.Fluids.LAVA);
        var execute=net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        var simulate=net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE;
        water.fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,500),execute);
        lava.fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.LAVA,900),execute);
        var stages=new java.util.ArrayList<String>();
        var source=new net.neoforged.neoforge.fluids.capability.IFluidHandler() {
            @Override public int getTanks() { return 2; }
            @Override public net.neoforged.neoforge.fluids.FluidStack getFluidInTank(int slot) {
                return (slot==0?water:lava).getFluid();
            }
            @Override public int getTankCapacity(int slot) { return 1000; }
            @Override public boolean isFluidValid(int slot,net.neoforged.neoforge.fluids.FluidStack fluid) { return true; }
            @Override public int fill(net.neoforged.neoforge.fluids.FluidStack fluid,FluidAction action) { return 0; }
            @Override public net.neoforged.neoforge.fluids.FluidStack drain(int max,FluidAction action) { return water.drain(max,action); }
            @Override public net.neoforged.neoforge.fluids.FluidStack drain(net.neoforged.neoforge.fluids.FluidStack fluid,FluidAction action) {
                if(action.execute()) stages.add("execute");
                return fluid.getFluid()==net.minecraft.world.level.material.Fluids.WATER
                    ? water.drain(fluid,action) : lava.drain(fluid,action);
            }
        };
        LiquidPipes.tryDrainOffers(source,offer -> {
            stages.add(offer.getFluid()==net.minecraft.world.level.material.Fluids.WATER?"water":"lava");
            int room=sink.fill(offer,simulate);
            if(room<=0) return false;
            sink.fill(source.drain(offer.copyWithAmount(room),execute),execute);
            return true;
        });
        require(stages.equals(java.util.List.of("water","lava","execute"))
            && water.getFluidAmount()==500 && lava.getFluidAmount()==650 && sink.getFluidAmount()==250,
            "incompatible first fluid stalled or mutated fluid before compatible offer");

        var pumpPos=origin.above(65);
        var sourcePos=pumpPos.west(); var sinkPos=pumpPos.east();
        l.setBlockAndUpdate(sourcePos,LiquidTank.TANK.get().defaultBlockState());
        l.setBlockAndUpdate(sinkPos,LiquidTank.TANK.get().defaultBlockState());
        l.setBlockAndUpdate(pumpPos,LiquidPipes.PUMP.get().defaultBlockState().setValue(LiquidPipes.FACING,Direction.EAST));
        l.setBlockAndUpdate(pumpPos.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        var cap=Capabilities.FluidHandler.BLOCK;
        var from=l.getCapability(cap,sourcePos,Direction.EAST);
        var to=l.getCapability(cap,sinkPos,Direction.WEST);
        require(from!=null&&to!=null,"placed fluid tank missing capability");
        from.fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,400),execute);
        to.fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,LiquidTank.CAPACITY-100),execute);
        var motor=(LiquidPipes.Motor)l.getBlockEntity(pumpPos);
        var pulse=LiquidPipes.Motor.class.getDeclaredMethod("pulse",net.minecraft.world.level.Level.class,BlockPos.class,Direction.class);
        pulse.setAccessible(true);
        pulse.invoke(motor,l,pumpPos,Direction.EAST);
        require(from.getFluidInTank(0).getAmount()==300 && to.getFluidInTank(0).getAmount()==LiquidTank.CAPACITY,
            "real pump lost fluid at an outlet with only 100 mB space");
        pulse.invoke(motor,l,pumpPos,Direction.EAST);
        require(from.getFluidInTank(0).getAmount()==300 && to.getFluidInTank(0).getAmount()==LiquidTank.CAPACITY,
            "real pump drained fluid with a full outlet");
        System.out.println("AUDIT_FLUID_PASS incompatible first tank did not block compatible lava; real pump preserved fluid against partial and full tanks");
    }

    static void verifyAssemblerResearch(ServerLevel l) throws Exception {
        var p=origin.above(55);
        l.setBlockAndUpdate(p,Industry.ASSEMBLER.get().defaultBlockState());
        var a=(Assembler)l.getBlockEntity(p);
        var owner=new UUID(0,801);
        var other=new UUID(0,802);
        var key=ResourceLocation.parse("sencly:energy_substrate");
        var recipe=(net.minecraft.world.item.crafting.CraftingRecipe)l.getRecipeManager().byKey(key).orElseThrow().value();
        var out=recipe.getResultItem(l.registryAccess());
        var recipeGrid=net.minecraft.world.item.crafting.CraftingInput.of(3,2,java.util.List.of(
            ItemStack.EMPTY,new ItemStack(Items.REDSTONE),ItemStack.EMPTY,
            new ItemStack(Items.COPPER_INGOT),new ItemStack(Items.GLASS),new ItemStack(Items.COPPER_INGOT)));
        var data=a.saveWithoutMetadata(l.registryAccess());
        data.putUUID("ResearchTeam",owner);
        a.loadWithComponents(data,l.registryAccess());
        grant(l,other,"energy");
        a.configure(out);
        require(!a.recipeId.equals(key.toString()) && !Research.matchesAutomation(l,recipe,recipeGrid,owner)
            && !Research.matchesAutomation(l,recipe,recipeGrid,null),"foreign or unclaimed team enabled assembler plan");
        // A saved plan can outlive the team's current research ledger; still do not debit inputs.
        a.recipeId=key.toString();
        a.input.set(0,new ItemStack(Items.REDSTONE));
        a.input.set(1,new ItemStack(Items.COPPER_INGOT,2));
        a.input.set(2,new ItemStack(Items.GLASS));
        for(int i=0;i<40/Machine.STEP;i++) a.process(l.getGameTime());
        require(a.cargo.isEmpty() && a.buffered()==4,"locked saved plan consumed inputs");
        a.recipeId="";
        grant(l,owner,"energy");
        require(Research.matchesAutomation(l,recipe,recipeGrid,owner) && !recipe.matches(recipeGrid,l),
            "explicit assembler authorization accidentally affected vanilla matches");
        a.configure(out);
        require(a.recipeId.equals(key.toString()),"unlocked owner could not select energy substrate");
        for(int i=0;i<40/Machine.STEP;i++) a.process(l.getGameTime());
        require(a.cargo.is(out.getItem()) && a.cargo.getCount()==4 && a.buffered()==0
            && a.saveWithoutMetadata(l.registryAccess()).getUUID("ResearchTeam").equals(owner),
            "owned research plan failed actual production or team persistence");

        a.cargo=ItemStack.EMPTY;
        a.input.set(0,new ItemStack(Items.REDSTONE));
        a.input.set(1,new ItemStack(Items.COPPER_INGOT,2));
        a.input.set(2,new ItemStack(Items.GLASS));
        a.progress=15;
        var original=a.saveWithoutMetadata(l.registryAccess());
        var newOwner=new UUID(0,803);
        require(!a.rebindResearchTeam(null)&&!a.rebindResearchTeam(owner)&&a.rebindResearchTeam(newOwner),
            "assembler rebind accepted an invalid UUID or rejected a different team");
        for(int i=0;i<10;i++)a.process(l.getGameTime());
        var saved=a.saveWithoutMetadata(l.registryAccess());
        require(saved.getUUID("ResearchTeam").equals(newOwner)&&a.progress==15&&a.cargo.isEmpty()
            &&saved.getString("recipe").equals(original.getString("recipe"))
            &&saved.get("input").equals(original.get("input")),"locked new team lost recipe, progress or materials");
        a.loadWithComponents(saved,l.registryAccess());
        require(a.progress==15&&a.buffered()==4,"assembler partial batch failed reload after handover");
        grant(l,newOwner,"energy");
        for(int i=0;i<(40-15)/Machine.STEP;i++)a.process(l.getGameTime());
        require(a.cargo.is(out.getItem())&&a.cargo.getCount()==4&&a.buffered()==0,
            "newly authorized assembler did not finish this exact batch once");
        System.out.println("AUDIT_ASSEMBLER_HANDOVER_PASS recipe, inventory and partial progress preserved; new FTB team gate enforced");
    }

    static void verifyWireSelection(ServerLevel l) throws Exception {
        var at=origin.above(88);
        var next=at.east(2);
        var pole=PowerLinks.POLE.get().defaultBlockState();
        l.setBlockAndUpdate(at,pole);
        l.setBlockAndUpdate(next,pole);
        var player=net.neoforged.neoforge.common.util.FakePlayerFactory.get(l,
            new com.mojang.authlib.GameProfile(UUID.randomUUID(),"AuditWireSelect"));
        player.setPos(next.getCenter());
        var edit=PowerLinks.class.getDeclaredMethod("edit",net.minecraft.server.level.ServerPlayer.class,BlockPos.class);
        edit.setAccessible(true);
        var f=PowerLinks.class.getDeclaredField("starts");
        f.setAccessible(true);
        @SuppressWarnings("unchecked")
        var starts=(java.util.Map<Object,Object>)f.get(null);
        try {
            edit.invoke(null,player,at);
            var first=starts.get(player);
            require(first!=null,"wire start selection unavailable");
            var type=first.getClass();
            var pos=type.getDeclaredMethod("pos");
            pos.setAccessible(true);
            var dimension=type.getDeclaredMethod("dimension");
            dimension.setAccessible(true);
            l.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
            edit.invoke(null,player,next);
            var replacement=starts.get(player);
            require(replacement!=null && next.equals(pos.invoke(replacement)),
                "a removed terminal blocked selecting a fresh pole");
            var ctor=type.getDeclaredConstructor(ResourceLocation.class,BlockPos.class,String.class);
            ctor.setAccessible(true);
            l.setBlockAndUpdate(at,pole);
            starts.put(player,ctor.newInstance(nether.dimension().location(),next,"sencly:power_pole"));
            edit.invoke(null,player,at);
            var changedLevel=starts.get(player);
            require(changedLevel!=null && at.equals(pos.invoke(changedLevel))
                && l.dimension().location().equals(dimension.invoke(changedLevel)),
                "a previous dimension's selection blocked the new first click");
            var unloaded=at.east(1024);
            require(!l.hasChunkAt(unloaded),"expected unloaded start in fixture");
            var dormant=ctor.newInstance(l.dimension().location(),unloaded,"sencly:power_pole");
            starts.put(player,dormant);
            edit.invoke(null,player,next);
            require(starts.get(player)==dormant && !l.hasChunkAt(unloaded),
                "temporary unload cleared the selection or forced a chunk load");
        } finally {
            starts.remove(player);
        }
        System.out.println("AUDIT_WIRE_RESELECT_PASS missing terminal and old dimension recover; unloaded start is retained without loading");
    }

    static void verifyChemicalRestart(ServerLevel l) {
        var at=origin.above(83);
        var bp=MultiblockBlueprint.CHEMICAL_TOWER;
        for(var slot:bp.slotsForTiers(2)) {
            var pos=MultiblockHost.toBlockPos(MultiblockBlueprint.Facing.NORTH.toWorld(
                MultiblockHost.toPos(at),slot.lx(),slot.ly(),slot.lz()));
            l.setBlockAndUpdate(pos,BuiltInRegistries.BLOCK.get(
                ResourceLocation.parse(slot.preferredBlockId())).defaultBlockState());
        }
        var reactor=(ChemicalTower.ReactorBE)l.getBlockEntity(at);
        require(reactor.checkAndUpdate(l).formed() && reactor.tiers==2,"chemical tower did not form at tier 2");
        reactor.setItem(0,new ItemStack(Items.COAL,2));
        reactor.setItem(1,new ItemStack(Items.SAND));
        require(reactor.receiveEnergy(4200,false)==4200,"chemical tower initial FE");
        for(int i=0;i<65;i++) reactor.tickServer(l);
        var saved=reactor.saveWithoutMetadata(l.registryAccess());
        require(saved.getInt("Progress")==97 && saved.getInt("ProgressCarry")==1 && saved.getInt("Energy")==300,
            "chemical tower did not save 97.5 ticks of coal coking");
        var legacy=saved.copy();
        legacy.remove("ProgressCarry");
        reactor.loadWithComponents(legacy,l.registryAccess());
        require(reactor.saveWithoutMetadata(l.registryAccess()).getInt("ProgressCarry")==0,
            "old chemical tower inherited stale half-step");
        reactor.loadWithComponents(saved,l.registryAccess());
        reactor.tickServer(l);
        var finishing=reactor.saveWithoutMetadata(l.registryAccess());
        require(finishing.getInt("Progress")==99 && finishing.getInt("ProgressCarry")==0,
            "chemical tower lost half a step on reload");
        var missing=at.east().below();
        var casing=l.getBlockState(missing);
        l.setBlockAndUpdate(missing,Blocks.AIR.defaultBlockState());
        reactor.tickServer(l);
        var paused=reactor.saveWithoutMetadata(l.registryAccess());
        require(paused.getInt("Energy")==240 && paused.getInt("Progress")==99
            && paused.get("Items").equals(finishing.get("Items")),
            "broken chemical tower spent final FE or changed inventory");
        l.setBlockAndUpdate(missing,casing);
        require(reactor.checkAndUpdate(l).formed(),"repaired chemical tower did not form");
        reactor.tickServer(l);
        reactor.tickServer(l);
        require(reactor.getEnergyStored()==180 && reactor.getItem(0).isEmpty() && reactor.getItem(1).isEmpty()
            && reactor.getItem(7).is(ChemicalTower.GRAPHITE.get()) && reactor.getItem(7).getCount()==2
            && reactor.getItem(8).is(ChemicalTower.SULFUR_DUST.get()) && reactor.getItem(8).getCount()==1,
            "repaired chemical tower failed to finish exactly one batch");
        System.out.println("AUDIT_CHEM_RESTART_PASS tier-2 fractional progress survives reload; casing removal pauses both outputs and final FE");
    }

    static void verifyBlockedFluidTarget(ServerLevel l) throws Exception {
        var at=origin.above(72); // Separate from the fluid-variant fixture above(65).
        var from=at.west();
        var into=at.east(2);
        l.setBlockAndUpdate(from,LiquidTank.TANK.get().defaultBlockState());
        l.setBlockAndUpdate(into,LiquidTank.TANK.get().defaultBlockState());
        l.setBlockAndUpdate(at.east(),LiquidPipes.PIPE.get().defaultBlockState());
        l.setBlockAndUpdate(at,LiquidPipes.PUMP.get().defaultBlockState().setValue(LiquidPipes.FACING,Direction.EAST));
        l.setBlockAndUpdate(at.below(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        var upstream=l.getCapability(Capabilities.FluidHandler.BLOCK,from,Direction.EAST);
        var downstream=l.getCapability(Capabilities.FluidHandler.BLOCK,into,Direction.WEST);
        require(upstream!=null && downstream!=null,"tank capabilities absent");
        var exec=net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        var water=net.minecraft.world.level.material.Fluids.WATER;
        require(upstream.fill(new net.neoforged.neoforge.fluids.FluidStack(water,500),exec)==500,
            "could not seed source tank");
        require(downstream.fill(new net.neoforged.neoforge.fluids.FluidStack(water,LiquidTank.CAPACITY),exec)
            ==LiquidTank.CAPACITY,"could not fill target tank");
        var motor=(LiquidPipes.Motor)l.getBlockEntity(at);
        var pulse=LiquidPipes.Motor.class.getDeclaredMethod("pulse",
            net.minecraft.world.level.Level.class,BlockPos.class,Direction.class);
        pulse.setAccessible(true);
        require(l.hasNeighborSignal(at),"pump is not powered in fixture");
        pulse.invoke(motor,l,at,Direction.EAST);
        require(upstream.getFluidInTank(0).getAmount()==500
            && downstream.getFluidInTank(0).getAmount()==LiquidTank.CAPACITY
            && !motor.saveWithoutMetadata(l.registryAccess()).contains("Buffer"),
            "full fluid output took material or left a phantom buffer");
        require(downstream.drain(100,exec).getAmount()==100,"could not make exactly 100 mB room");
        pulse.invoke(motor,l,at,Direction.EAST);
        require(upstream.getFluidInTank(0).getAmount()==400
            && downstream.getFluidInTank(0).getAmount()==LiquidTank.CAPACITY
            && !motor.saveWithoutMetadata(l.registryAccess()).contains("Buffer"),
            "pump did not transfer exactly the 100 mB it could deliver");
        l.setBlockAndUpdate(at.below(),Blocks.AIR.defaultBlockState());
        downstream.drain(100,exec);
        pulse.invoke(motor,l,at,Direction.EAST);
        require(upstream.getFluidInTank(0).getAmount()==400
            && downstream.getFluidInTank(0).getAmount()==LiquidTank.CAPACITY-100,
            "unpowered pump moved fluid");
        System.out.println("AUDIT_BLOCKED_FLUID_PASS full tank and redstone pause conserve fluid; 100 mB room transfers exactly 100 mB");
    }
}
