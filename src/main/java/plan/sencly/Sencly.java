package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod("sencly")
public final class Sencly {
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("sencly");
    public static final DeferredItem<Item> TERMINAL=part("terminal");
    public static final DeferredItem<Item> CORE=part("star_core");
    static final DeferredItem<Item> WIRE=part("copper_wire");
    static final DeferredItem<Item> COIL=part("coil");
    static final DeferredItem<Item> FRAME=part("machine_frame");
    static final DeferredItem<Item> CIRCUIT=part("circuit");
    static final DeferredItem<Item> MOTOR=part("motor");
    static final DeferredItem<Item> MICRO=part("micro_crystal");
    static final DeferredItem<Item> PROCESSOR=part("processor");
    static final DeferredItem<Item> TURBINE=part("turbine");
    static final DeferredItem<Item> CONTAINER=part("particle_container");
    public static final DeferredItem<Item> WARPER=part("space_warper");
    static final DeferredItem<Item> VACUUM=part("vacuum_tube");
    static final DeferredItem<Item> BOARD=part("circuit_board");
    static final DeferredItem<Item> COATED=part("coated_board");

    static DeferredItem<Item> part(String id) {
        return ITEMS.registerItem(id,p->new TipItem(p,id));
    }

    public Sencly(IEventBus bus,net.neoforged.fml.ModContainer container) {
        OrbitalPreferences.register(container);
        Equipment.register(bus);
        BlueprintTool.register(bus);
        LineBuilder.register(bus);
        BeltDragTool.register(bus);
        OrbitalCollector.register(bus);
        FxSounds.register(bus);
        FactoryMute.register();
        CreativeTabs.register(bus);
        plan.sencly.research.Research.initialize(bus);
        ProcessFluids.register(bus);
        Industry.register(bus);
        IndustrialWorks.register(bus);
        plan.sencly.multiblock.MultiblockBlocks.register(bus);
        bus.addListener(plan.sencly.multiblock.MultiblockBlocks::landmarks);
        MatrixContent.register(bus);
        ChemicalTower.register(bus);
        LogisticsTower.register(bus);
        DysonSwarm.register(bus);
        Warehouse.register(bus);
        LiquidTank.register(bus);
        LiquidPipes.register();
        CoalGenerator.register(bus);
        TieredPower.register(bus);
        PowerGrid.register(bus);
        PowerLinks.register(bus);
        FieldKit.register(bus);
        WorkshopGear.register(bus);
        Jetpack.register(bus);
        JetpackFlight.register(bus);
        bus.addListener(Production::register);
        bus.addListener(AssemblyCatalog::register);
        bus.addListener(VisorScan::register);
        bus.addListener(BeltFlow::register);
        ProductionParts.init();
        ITEMS.register(bus);
        var events = NeoForge.EVENT_BUS;
        events.addListener(this::login);
        events.addListener(this::useBlock);
        events.addListener(this::useAir);
        events.addListener((PlayerInteractEvent.RightClickBlock e)->{
            if(e.isCanceled()||e.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND||
                    !(e.getEntity() instanceof ServerPlayer p)||p.isSpectator()||!e.getItemStack().isEmpty())return;
            var id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(e.getLevel().getBlockState(e.getPos()).getBlock());
            if(id.getNamespace().equals("create")&&id.getPath().equals("hand_crank")
                    &&plan.sencly.multiblock.MultiblockHost.editAllowed(p,e.getPos()))
                plan.sencly.research.Research.record(p.serverLevel(),plan.sencly.research.Research.teamId(p),"crank_visit");
        });
        events.addListener(this::tick);
        if (net.neoforged.fml.ModList.get().isLoaded("ftbquests")) DispatchTask.register(bus);
    }

    private static class TipItem extends Item {
        final String id;
        TipItem(Properties p, String id) { super(p); this.id = id; }
        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag type) {
            ItemHints.append(out, id);
        }
    }

    public static Item createItem(String path) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("create",path)).orElseThrow();
    }

    public static void give(ServerPlayer player, ItemStack stack) {
        if (!player.addItem(stack)) player.drop(stack, false);
    }

    public static int rebindTargetAssembler(ServerPlayer operator, ServerPlayer representative) {
        if (!operator.hasPermissions(2)) return 0;
        var target = operator.pick(5.0, 0.0f, false);
        if (!(target instanceof net.minecraft.world.phys.BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
                || !(operator.serverLevel().getBlockEntity(hit.getBlockPos()) instanceof Assembler
                    || operator.serverLevel().getBlockEntity(hit.getBlockPos()) instanceof Fabricator
                    || operator.serverLevel().getBlockEntity(hit.getBlockPos()) instanceof ProcessPlant)) {
            tell(operator,tr("bind.aim"));
            return 0;
        }
        var team = plan.sencly.research.Research.teamId(representative);
        if (team == null) {
            tell(operator,tr("bind.wait"));
            return 0;
        }
        var targetMachine=operator.serverLevel().getBlockEntity(hit.getBlockPos());
        boolean changed=targetMachine instanceof Assembler a ? a.rebindResearchTeam(team)
            : targetMachine instanceof ProcessPlant plant?plant.rebind(team)
                    : targetMachine instanceof Fabricator fab && fab.rebindResearchTeam(team);
        if (!changed) {
            tell(operator,tr("bind.same"));
            return 0;
        }
        tell(operator,tr("bind.change",plan.sencly.research.Research.teamName(representative)));
        return 1;
    }

    public static void tell(ServerPlayer p,String msg){tell(p,Component.literal(msg));}
    public static void tell(ServerPlayer p,Component msg){
        p.sendSystemMessage(tr("prefix").withStyle(ChatFormatting.GOLD)
            .append(Component.empty().withStyle(ChatFormatting.AQUA).append(msg)));
    }

    private void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Route route = Route.get(p.server.overworld());
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,route.production);
        if(route.enrolled.contains(p.getUUID())) {
            recovered(p);
            var outpost = SenclyHooks.outpost;
            tell(p, (outpost == null || !outpost.isHomeSet(route))
                ? tr("login") : outpost.status(route));
            return;
        }
        var arrival = SenclyHooks.arrival;
        if (arrival != null) {
            arrival.onLogin(p, route);
            return;
        }
        if (route.enrolled.add(p.getUUID())) {
            route.awaiting.remove(p.getUUID());
            route.pendingArrival.remove(p.getUUID());
            route.setDirty();
            issueStarterKit(p);
        }
    }

    public static void recovered(ServerPlayer p) {
        if(!plan.sencly.research.Research.hasEvent(p.serverLevel(),plan.sencly.research.Research.teamId(p),"black_box"))
            FreightOrders.recover(p);
        var task=p.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("sencly","salvage"));
        if(task!=null) p.getAdvancements().award(task,"recovered");
    }

    public static boolean recover(ServerPlayer p,Route route) {
        if(route.deferred || p.isSpectator() || p.level().dimension()!=Level.OVERWORLD || route.wreck==null ||
            !route.wreck.closerToCenterThan(p.position(),6) || !route.awaiting.contains(p.getUUID()) ||
            !route.enrolled.add(p.getUUID())) return false;
        route.awaiting.remove(p.getUUID());
        route.pendingArrival.remove(p.getUUID());
        route.setDirty();
        issueStarterKit(p);
        return true;
    }

    private static void issueStarterKit(ServerPlayer p) {
        recovered(p);
        give(p, new ItemStack(Items.STONE_AXE));
        give(p, new ItemStack(Items.OAK_LOG,3));
        give(p, new ItemStack(Items.BREAD,6));
        give(p, new ItemStack(Items.COAL,4));
        give(p, new ItemStack(Warehouse.ITEM.get()));
        FieldKit.issue(p);
        var reserve=new ItemStack(FieldKit.CELL.get());
        new FieldKit.Battery(reserve).receiveEnergy(2000,false);
        give(p,reserve);
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.sencly.recovered"),false);
    }

    public static final String WRECK_SALVAGE = "SenclyWreckSalvage";

    /** Container type only. A route or a generated salvage marker must identify the site. */
    public static boolean isSalvageContainer(BlockState state) {
        return state.is(Warehouse.CRATE.get()) || state.is(Blocks.BARREL);
    }

    public static boolean isWreckContainer(ServerLevel level, Route route) {
        var at=route.wreck;
        if(at==null || route.deferred || route.signalOnly || level.dimension()!=Level.OVERWORLD || !level.hasChunkAt(at)) return false;
        var state=level.getBlockState(at);
        // Original wrecks predate the marker. A player crate replacing the hatch must stay ordinary storage.
        return state.is(Blocks.BARREL) || (state.is(Warehouse.CRATE.get())
            && level.getBlockEntity(at) instanceof Warehouse.Stock stock
            && stock.getPersistentData().getBoolean(WRECK_SALVAGE));
    }

    private void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if(event.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND && event.getEntity() instanceof ServerPlayer player
            && event.getLevel().dimension()==Level.OVERWORLD && !event.isCanceled() &&
            isSalvageContainer(event.getLevel().getBlockState(event.getPos()))) {
            var r=Route.get(player.server.overworld());
            var arrival = SenclyHooks.arrival;
            if (arrival != null && event.getPos().equals(r.wreck) && isWreckContainer(player.serverLevel(),r)
                    && arrival.onBarrelClick(player, event.getPos(), r)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
        }
        if (!event.isCanceled() && event.getHand() == InteractionHand.MAIN_HAND
                && event.getEntity().isShiftKeyDown() && !event.getItemStack().isEmpty()) {
            var level = event.getLevel();
            var pos = event.getPos();
            var target = level.getBlockState(pos);
            var stack = event.getItemStack();
            if ((target.is(Industry.SORTER.get()) || target.is(Industry.PRIORITY_SPLITTER.get()))
                    && !stack.is(TERMINAL.get()) && !stack.is(FieldKit.WRENCH.get()) && !stack.is(BlueprintTool.ITEM.get())
                    && !stack.is(Industry.SORTER.get().asItem()) && !stack.is(Industry.SPLITTER.get().asItem())
                    && !stack.is(Industry.PRIORITY_SPLITTER.get().asItem())
                    && LineBuilder.kindOf(stack.getItem()) == null) {
                event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
                event.setCanceled(true);
                if (!level.isClientSide && event.getEntity() instanceof ServerPlayer sp
                        && !sp.isSpectator() && sp.mayBuild()
                        && plan.sencly.multiblock.MultiblockHost.editAllowed(sp, pos)) {
                    if (level.getBlockEntity(pos) instanceof Sorter sorter) {
                        sorter.configure(stack);
                        sorter.sync();
                        sorter.describe(sp);
                    } else if (level.getBlockEntity(pos) instanceof PrioritySplitter ps) {
                        ps.configure(stack);
                        ps.describe(sp);
                    }
                }
                return;
            }
        }
        if (event.isCanceled()||!event.getItemStack().is(TERMINAL.get())) return;
        var state=event.getLevel().getBlockState(event.getPos());
        if(state.getBlock() instanceof Warehouse.WarehouseBlock&&event.getLevel().getBlockEntity(event.getPos()) instanceof Warehouse.Stock stock&&stock.hub()){
            event.setCanceled(true);event.setCancellationResult(InteractionResult.SUCCESS);
            if(event.getEntity() instanceof ServerPlayer sp)FreightOrders.connect(sp,stock,true);
            return;
        }
        // Only the server knows whether this is a saved endpoint. Leave ordinary storage alone.
        boolean barrel = state.is(Blocks.BARREL);
        if (barrel) {
            if (event.getHand()!=InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)) return;
            var route=Route.get(player.serverLevel());
            if (!event.getPos().equals(route.home) && !event.getPos().equals(route.front)) return;
        }
        if(!barrel && !(state.getBlock() instanceof SenclyHooks.Station) &&
            !(state.getBlock() instanceof MachineBlock) &&
            !(state.getBlock() instanceof Industry.Deposit)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if(p.isSpectator()) return;
        if(state.getBlock() instanceof MachineBlock) {
            if(!plan.sencly.multiblock.MultiblockHost.editAllowed(p,event.getPos()))return;
            if(p.isShiftKeyDown() && p.level().getBlockEntity(event.getPos()) instanceof Machine device) {
                if(device.belt) device.extract=!device.extract;
                else if(device instanceof Sorter sorter) sorter.configure(p.getOffhandItem());
                else if(device instanceof PrioritySplitter ps) ps.configure(p.getOffhandItem());
                else if(device instanceof Assembler a) a.configure(p,p.getOffhandItem());
                device.sync();
                device.describe(p);
                return;
            }
            p.level().setBlockAndUpdate(event.getPos(),state.rotate(p.level(),event.getPos(),
                net.minecraft.world.level.block.Rotation.CLOCKWISE_90));
            if(p.level().getBlockEntity(event.getPos()) instanceof Machine machine) machine.describe(p);
            return;
        }
        if(state.getBlock() instanceof Industry.Deposit) {
            if(p.level().getBlockEntity(event.getPos()) instanceof OreCell cell)
                tell(p,tr("deposit",cell.display(Production.get(p.level()),p.level().getGameTime())));
            return;
        }
        if (p.level().dimension()!=Level.OVERWORLD
                && !p.level().dimension().location().toString().startsWith(SectorAtlas.PREFIX)) {
            tell(p,tr("not_home"));
            return;
        }
        var outpost = SenclyHooks.outpost;
        if (outpost != null) {
            outpost.interact(p, event.getPos().immutable(), p.isShiftKeyDown(), Route.get(p.serverLevel()));
        } else {
            tell(p,tr("no_outpost"));
        }
    }

    private void useAir(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand()!=InteractionHand.MAIN_HAND ||
            !event.getItemStack().is(TERMINAL.get())) return;
        FreightNet.open(p,null);
        Route route=Route.get(p.server.overworld());
        var outpost = SenclyHooks.outpost;
        if (outpost != null && outpost.isHomeSet(route)) tell(p, outpost.status(route));
    }

    private void tick(ServerTickEvent.Post event) {
        BeltFlow.flush(event.getServer());
        ServerLevel level=event.getServer().overworld();
        Route route = Route.get(level);
        if (level.getGameTime()%5==0) {
            var outpost = SenclyHooks.outpost;
            if (outpost != null) {
                for (ServerLevel world : event.getServer().getAllLevels()) {
                    if (world.dimension()==Level.OVERWORLD || world.dimension().location().toString().startsWith(SectorAtlas.PREFIX)) {
                        outpost.tick(world, Route.get(world));
                    }
                }
            }
        }
        if (level.getGameTime()%20==0) {
            var arrival = SenclyHooks.arrival;
            if (arrival != null) arrival.tick(level, route);
        }
    }

    static ItemStack guide() {return OpeningGuide.create();}
}
