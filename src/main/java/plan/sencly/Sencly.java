package plan.sencly;

import java.util.List;
import java.util.Arrays;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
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
        FxSounds.register(bus);
        FactoryMute.register();
        CreativeTabs.register(bus);
        plan.sencly.research.Research.initialize(bus);
        ProcessFluids.register(bus);
        Industry.register(bus);
        IndustrialWorks.register(bus);
        plan.sencly.multiblock.MultiblockBlocks.register(bus);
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
        bus.addListener(VisorScan::register);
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
            tell(operator, "请在 5 格内瞄准装配台、感应炉、光刻间或轨道精装线的主控。");
            return 0;
        }
        var team = plan.sencly.research.Research.teamId(representative);
        if (team == null) {
            tell(operator, "目标玩家的队伍尚未同步，未修改主控。");
            return 0;
        }
        var targetMachine=operator.serverLevel().getBlockEntity(hit.getBlockPos());
        boolean changed=targetMachine instanceof Assembler a ? a.rebindResearchTeam(team)
            : targetMachine instanceof ProcessPlant plant?plant.rebind(team)
                    : targetMachine instanceof Fabricator fab && fab.rebindResearchTeam(team);
        if (!changed) {
            tell(operator, "该设备已绑定该队伍，未做变更。");
            return 0;
        }
        tell(operator, "该设备已绑定至 " + plan.sencly.research.Research.teamName(representative)
            + "。保留库存、配方与进度；科研配方按新队伍科技核验。");
        return 1;
    }

    public static void tell(ServerPlayer p, String msg) {
        p.sendSystemMessage(Component.literal("◆ 天书工程  ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal(msg).withStyle(ChatFormatting.AQUA)));
    }

    private void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Route route = Route.get(p.server.overworld());
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,route.production);
        if(route.enrolled.contains(p.getUUID())) {
            recovered(p);
            var outpost = SenclyHooks.outpost;
            tell(p, (outpost == null || !outpost.isHomeSet(route))
                ? "I 采运设置 · 调度器对空右键找矿，右键机器调整出口。" : outpost.status(route));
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
        give(p, new ItemStack(TERMINAL.get()));
        give(p, guide());
        FieldKit.issue(p);
        var reserve=new ItemStack(FieldKit.CELL.get());
        new FieldKit.Battery(reserve).receiveEnergy(2000,false);
        give(p,reserve);
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.sencly.recovered"),false);
    }

    private void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if(event.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND && event.getEntity() instanceof ServerPlayer player
            && event.getLevel().dimension()==Level.OVERWORLD && !event.isCanceled() &&
            event.getLevel().getBlockState(event.getPos()).is(Blocks.BARREL)) {
            var r=Route.get(player.server.overworld());
            var arrival = SenclyHooks.arrival;
            if (arrival != null && arrival.onBarrelClick(player, event.getPos(), r)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
        }
        if (!event.getItemStack().is(TERMINAL.get())) return;
        var state=event.getLevel().getBlockState(event.getPos());
        if(state.getBlock() instanceof Warehouse.WarehouseBlock&&event.getLevel().getBlockEntity(event.getPos()) instanceof Warehouse.Stock stock&&stock.hub()){
            event.setCanceled(true);event.setCancellationResult(InteractionResult.SUCCESS);
            if(event.getEntity() instanceof ServerPlayer sp)FreightOrders.connect(sp,stock,true);
            return;
        }
        if(!state.is(Blocks.BARREL) && !(state.getBlock() instanceof SenclyHooks.Station) &&
            !(state.getBlock() instanceof MachineBlock) &&
            !(state.getBlock() instanceof Industry.Deposit)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if(p.isSpectator()) return;
        if(state.getBlock() instanceof MachineBlock) {
            if(p.isShiftKeyDown() && p.level().getBlockEntity(event.getPos()) instanceof Machine device) {
                if(device.belt) device.extract=!device.extract;
                else if(device instanceof Sorter sorter) sorter.configure(p.getOffhandItem());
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
                tell(p,"本格 "+cell.display(Production.get(p.level()),p.level().getGameTime())+" · 把矿机放在正上方");
            return;
        }
        if (p.level().dimension()!=Level.OVERWORLD) {
            tell(p,"请在主世界以非旁观模式操作。");
            return;
        }
        var outpost = SenclyHooks.outpost;
        if (outpost != null) {
            outpost.interact(p, event.getPos().immutable(), p.isShiftKeyDown(), Route.get(p.serverLevel()));
        } else {
            tell(p, "前哨防守模块（sencly-outpost）未安装，当前为纯和平工厂模式。");
        }
    }

    private void useAir(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand()!=InteractionHand.MAIN_HAND ||
            !event.getItemStack().is(TERMINAL.get())) return;
        if (p.isShiftKeyDown()) {
            if (!p.getInventory().contains(guide())) give(p, guide());
            else tell(p,"背包里已有《采运手册》。想补领，先把旧书放进箱子，再拿调度器潜行对空右键。");
        } else {
            FreightNet.open(p,null);
            Route route=Route.get(p.server.overworld());
            var outpost = SenclyHooks.outpost;
            if (outpost != null && outpost.isHomeSet(route)) tell(p, outpost.status(route));
        }
    }

    private void tick(ServerTickEvent.Post event) {
        ServerLevel level=event.getServer().overworld();
        Route route = Route.get(level);
        if (level.getGameTime()%5==0) {
            var outpost = SenclyHooks.outpost;
            if (outpost != null) outpost.tick(level, route);
        }
        if (level.getGameTime()%20==0) {
            var arrival = SenclyHooks.arrival;
            if (arrival != null) arrival.tick(level, route);
        }
    }

    static ItemStack guide() {
        String[] pages = {
            "§1§l用目镜选矿§r\n\n戴好目镜，长按 F。\n扫描波会向外扩散，\n矿名和距离会标出来。\n不在前方就看屏幕边。\n轻点 F 仍然交换副手。\n\n长按右键对矿面开采。\n露天矿直接进背包，\n普通矿石要到原地捡。\n\n电量变橙？翻下一页。",
            "§1§l开采器没电了§r\n\n主手持开采器潜行右键。\n副手有电池就先用电池。\n电池空了？先把它拿开，\n再用一份红石粉补电，\n最多补两千 FE。\n\n也能用感应充电台：\n右键放入，空手取回。\n一块煤能充四千 FE。\n充满了会往箭头方向送。\n有红石信号就会暂停。",
            "§1§l矿机怎么停了§r\n\n先看底下是不是露天矿。\n调度器右键矿块看余量。\n标准模式一格一万份，\n一代矿机每秒采一份。\n\n矿机里有矿？空手右键\n拿走。暂存满六十四份，\n就得先给出口腾地方。\n\n按 I 看采运设置。缺煤\n就在机顶放装煤的木桶。",
            "§1§l带上有货，桶里却没有§r\n\n先看木桶还有空位吗？\n最后那段箭头朝向桶吗？\n两段带是不是迎头相撞？\n\n主手拿扳手，瞄准网格。\n选好橙框和箭头的格，\n再轻点右键。\n空手右键取走带上的货。\n\n一条基础运输带每秒\n最多过四件，正好能接\n四台标准模式的一代机。",
            "§1§l再铺一条线§r\n\n上排放三个铁粒。\n下一排左右各一块木板，\n中间放铜锭，能做十二段\n基础带。铜锭换成铜板，\n一批能做二十四段。\n\n要再添一台矿机，顶排摆\n铁锭、铜锭、铁锭，\n正中放安山合金，\n底排中间再放一块铁锭。",
            "§1§l自动冶炼炉§r\n\n用熔炉、两块铁锭和\n两块铜板做一台。\n把木桶放在箭头那头，\n从另一侧送粗铜进来。\n手里拿煤，右键炉子。\n\n每秒一锭，一煤炼八锭。\n换粗铁或粗金前，记得\n先清空原料和出货口。\n\n想省事？机顶放个煤桶。",
            "§1§l把铁矿挑出来§r\n\n主手拿星港调度器，\n副手放一份粗铁。\n潜行右键物品筛选器，\n看提示：右转 粗铁。\n样品还在你手上。\n\n顺主箭头看，粗铁向右，\n其余直走。右边桶满了，\n粗铁会停下来等空位。\n\n清空副手再设一次，\n所有货就都直走了。",
            "§1§l一条带接两只桶§r\n\n把分合器放在带上。\n让一条带朝它送货，\n两条带朝外，各接一桶。\n两桶都空时，轮流进货。\n\n堵一边，货从另一边走。\n另接一条出带就能三分。\n把两条出带改成朝里，\n就变成三路合一。\n\n它不看矿种。要挑粗铁，\n翻回上一页看筛选器。",
            "§1§l让带子从桶里取货§r\n\n第一段带紧贴木桶，\n箭头指向桶外。\n主手拿调度器，潜行右键\n这段带子，别点木桶。\n看见「后方取货已开启」\n往桶里放一块圆石试试。\n\n再点一次就关掉取货。\n贴着熔炉时，取的是\n底面允许取出的东西。",
            "§1§l一份粗矿出两锭§r\n\n粗矿先过辊式破碎机，\n再把两份粉碎矿送去炼。\n破碎机每秒出两份，\n一台炉子来不及炼。\n用分合器分给两台就好。\n\n试着放八份粗铜。\n破碎机用掉一块煤，\n两台炉子各用一块煤，\n最后两个桶共收十六锭。",
            "§1§l装配台怎么选配方§r\n\n装配台接电做电路板。\n第 18 页看怎么摆，\n第 20 页看怎么投料。\n\n副手拿一件成品做样品，\n主手用调度器潜行右键。\n副手空着会轮换预设。\n先看准星下显示的配方，\n再往机顶木桶放原料。\n\n成品从箭头这头出来。\n红石信号能暂停装配台。",
            "§1§l换成二代矿机§r\n\n用一代矿机做原料。\n背包里搜「采矿机」，\n指向二代按 R 看配方。\n\n标准设置下每秒两份矿。\n两台破碎机刚好接得住，\n再接四台炉，每秒四锭。\n\n如果只有一台炉，先别急\n着换矿机。带上堆满了\n粉碎矿，就先补炉子。",
            "§1§l可选的母港航线§r\n\n和平难度可以直接跳过。\n全程科研都不需要前哨。\n\n放航路基站或木桶，\n拿调度器右键设为母港。\n换空手存些铜板。\n母港附近三十二格内\n会减少敌对生物刷新。\n\n想找回母港坐标，\n拿调度器对空右键。",
            "§1§l选一处平地放前哨§r\n\n离母港水平四十八至八十\n格，放第二座航路基站。\n附近十六格尽量留平地。\n用调度器右键一次绑定。\n开仓放料时请换空手。\n\n往前哨仓里放铜板，\n守住时每四秒最多用一块\n补一点护盾，最多三点。\n前哨没料才从母港取，\n母港区块要有人加载。",
            "§1§l三波与五波§r\n\n调度器再点前哨基站。\n漏过一只扣一点护盾，\n没盾就扣耐久。\n副手持星核可选五波。\n旧木桶会直接开战。\n\n守住三波，一名附近玩家\n得到一块星核碎片。\n哨塔接电，基站侧面\n接抽取带，只出磁轨弹。\n五波胜利发三枚碎片。",
            "§1§l解绑或中止§r\n\n用调度器潜行右键母港\n或前哨，可中止防守。\n四十格内没人也会停，\n用过的铜板不退。\n\n没开战时，潜行右键前哨\n只解绑前哨。点母港，\n两站都会解绑。\n站点和存货都会保留。\n\n调度器丢了？一根木棍\n加一块铜锭就能再做。",
            "§1§l工业仓库 Mk.I§r\n\n一座仓库有 54 格。\n右键打开，Shift 点击\n可快速搬一组物品。\n\n入库：让带子朝仓库。\n出库：首段带朝外，\n调度器潜行右键带子，\n开启后方取货。\n\n比较器能读装载量。\n搬仓库前先把货取空。",
            "§1§l把液体送到另一头§r\n\n满桶右键灌入储液罐，\n空桶右键取出一桶。\n一个罐只装一种液体。\n空手右键查剩余量。\n\n源罐 → 泵 → 管 → 收罐\n让泵箭头朝向收罐，\n用拉杆给泵红石信号。\n\n没流动？检查信号、\n箭头、混液和罐容量。",
            "§1§l在空中拉一根电线§r\n\n拿接线盘点发电机，\n再点电杆。接下来把\n电杆连到充电台。\n\n单段最长 24 格，\n每 8 格用一根铜线。\n一根杆最多接四条。\n煤或木炭右键加料。\n\n潜行点端点拆一条线。\n潜行点空气取消选点。",
            "§1§l用喷气背包越个坎§r\n\n残骸补给里有背包。\n右键穿到胸甲位。\n长按空格就会起飞。\n轻点仍然是普通跳跃。\n\n满电能连喷约两秒。\n留点电提前减速，\n落太远仍会摔伤。\n\n取下后放进充电台。\n可投煤，也能接电线。"
        };
        ItemStack book=new ItemStack(Items.WRITTEN_BOOK);
        var content=Arrays.stream(OpeningGuide.prepend(pages)).map(s->Filterable.<Component>passThrough(Component.literal(s))).toList();
        book.set(DataComponents.WRITTEN_BOOK_CONTENT,new WrittenBookContent(
            Filterable.passThrough("采运手册"),"Sencly",0,content,true));
        return book;
    }
}
