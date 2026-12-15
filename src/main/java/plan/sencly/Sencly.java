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
    public static final DeferredItem<Item> TERMINAL = ITEMS.registerItem("terminal", p -> new TipItem(p,
        "I 调节采运难度 · J 任务书", "对空右键勘探 · 右键机器转向", "右键木桶设置航线 · 再点前哨启动", "潜行点站撤销 · 潜行对空补书"));
    public static final DeferredItem<Item> CORE = ITEMS.registerItem("star_core", p -> new TipItem(p,
        "辊压获得 12 安山合金", "加线换 8 传送带 · 加金锭换 2 精密构件"));

    static final DeferredItem<Item> WIRE=part("copper_wire","开荒由铜板分线 4 根 · 通电后铸造机 2 铜锭产 6 根");
    static final DeferredItem<Item> COIL=part("coil","开荒绕制 1 个 · 通电后铸造机铜线配铁锭产 2 个");
    static final DeferredItem<Item> FRAME=part("machine_frame","开荒由铁板与安山合金合成 · 通电后铸造机钢铁量产");
    static final DeferredItem<Item> CIRCUIT=part("circuit","Oritech 电动装配机蚀刻 · 装配台、二级矿机与处理器核心");
    static final DeferredItem<Item> MOTOR=part("motor","开荒双线圈驱动 · 通电后铸造机线圈配钢锭量产");
    static final DeferredItem<Item> MICRO=part("micro_crystal","Oritech 电动装配机封装 · 真空管、玻璃、红石与铜线");
    static final DeferredItem<Item> PROCESSOR=part("processor","Oritech 电动装配机组装 · 星港首航控制核心");
    static final DeferredItem<Item> TURBINE=part("turbine","电磁涡轮 · 线圈与电动机驱动，粒子容器的动力核心");
    static final DeferredItem<Item> CONTAINER=part("particle_container","粒子容器 · 组装空间翘曲器的外壳");
    static final DeferredItem<Item> WARPER=part("space_warper","空间翘曲器 · 远航预留导航核心");
    static final DeferredItem<Item> VACUUM=part("vacuum_tube","Oritech 电动装配机封制 · 玻璃、铜线与铜锭");
    static final DeferredItem<Item> BOARD=part("circuit_board","Oritech 电动装配机压合 · 纸与黏土球的绝缘基板");
    static final DeferredItem<Item> COATED=part("coated_board","基板压上铜线，进电动装配机配红石与玻璃制成电路板");

    static DeferredItem<Item> part(String id,String tip) {
        return ITEMS.registerItem(id,p->new TipItem(p,tip));
    }

    public Sencly(IEventBus bus) {
        Industry.register(bus);
        FieldKit.register(bus);
        bus.addListener(Production::register);
        ITEMS.register(bus);
        var events = NeoForge.EVENT_BUS;
        events.addListener(this::login);
        events.addListener(this::useBlock);
        events.addListener(this::useAir);
        events.addListener(this::tick);
    }

    private static class TipItem extends Item {
        final String[] lines;
        TipItem(Properties p, String... lines) { super(p); this.lines = lines; }
        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag type) {
            for (String s: lines) out.add(Component.literal(s).withStyle(ChatFormatting.AQUA));
        }
    }

    public static Item createItem(String path) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("create",path)).orElseThrow();
    }

    public static void give(ServerPlayer player, ItemStack stack) {
        if (!player.addItem(stack)) player.drop(stack, false);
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
        // Fallback when sencly-arrival is omitted: issue the starter kit directly.
        if (route.enrolled.add(p.getUUID())) {
            route.awaiting.remove(p.getUUID());
            route.pendingArrival.remove(p.getUUID());
            route.setDirty();
            issueStarterKit(p);
        }
    }

    public static void recovered(ServerPlayer p) {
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
        tell(p,"舱锁已解除。货单上，你的名字旁多了一行小字。先活下来，再把这颗星球连上航线。");
        give(p, new ItemStack(TERMINAL.get()));
        give(p, guide());
        give(p, new ItemStack(Industry.MINER.get()));
        give(p, new ItemStack(Industry.BELT.get(),16));
        give(p, new ItemStack(Items.BARREL,4));
        give(p, new ItemStack(Items.COAL,8));
        give(p, new ItemStack(Items.FURNACE));
        give(p, new ItemStack(Items.COPPER_INGOT,12));
        for (String id: List.of("mechanical_press","depot","hand_crank","water_wheel"))
            give(p, new ItemStack(createItem(id)));
        give(p, new ItemStack(createItem("shaft"),8));
        give(p, new ItemStack(createItem("belt_connector"),2));
        give(p, new ItemStack(createItem("andesite_funnel"),2));
        give(p, new ItemStack(Items.BREAD,8));
        FieldKit.issue(p);
        tell(p,"I 采运设置 · J 任务书 · M 地图 · N 标记。手持调度器对空右键找矿。");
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
        if(!state.is(Blocks.BARREL) && !(state.getBlock() instanceof MachineBlock) &&
            !(state.getBlock() instanceof Industry.Deposit)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if(p.isSpectator()) return;
        if(state.getBlock() instanceof MachineBlock) {
            if(p.isShiftKeyDown() && p.level().getBlockEntity(event.getPos()) instanceof Machine device) {
                if(device.belt) device.extract=!device.extract;
                else if(device instanceof Sorter sorter) sorter.configure(p.getOffhandItem());
                else if(device instanceof Assembler a) a.configure(p.getOffhandItem());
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
            else tell(p,"《采运手册》已经在背包中。");
        } else {
            Industry.survey(p);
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
            "§1§l天书工程§r\n§8第一条采矿线§r\n\n调度器对空右键找矿，\n先找露天铜矿。\n右键矿块查看余量。\n\n在矿面上摆采矿机，\n顺着顶面箭头方向接\n基础运输带和木桶。\n三者底部要在同一层。\n标准模式自动开采。",
            "§1§l外勤装备§r\n\n戴上目镜，长按 F\n滚轮选矿，松开导航。\n轻点仍可交换副手。\n\n扳手右键调整出口，\n潜行右键反向转。\n\n开采器按住右键采矿，\n潜行右键消耗红石粉\n充电。用 JEI 查看\n二级装备的升级配方。",
            "§1§l外勤补给§r\n\n充电台右键放入设备，\n空手右键取回。\n每块煤提供4000 FE，\n装在机顶桶可自动取。\n\n充满后沿出口送出。\n红石信号暂停机器。\n\n副手放电池，主手持\n开采器潜行右键补电。\n空电池可反复使用。",
            "§1§l每格一台矿机§r\n\n标准模式每格一万份。\n矿机只采正下方一格，\n每秒一份，无需加煤。\n机内可暂存64份，\n空手右键可收取。\n\n按 I 调节采运难度，\n可开启无限矿或再生。\n开启耗煤后可在机顶\n放木桶自动续煤。",
            "§1§l基础运输带§r\n\n放置时朝向你的视线。\n调度器右键旋转机器，\n每秒最多通过4件。\n四台标准矿机可合流。\n箭头朝下一个方块。\n\n末端接箱子或木桶，\n也可接装好煤的熔炉。\n堵住时货物停在带上，\n空手右键可取回。\n合成配方请查 JEI。",
            "§1§l扩建车间§r\n\n用3铁锭、1铜锭和\n1安山合金做矿机。\n铜锭配3铁粒、2木板\n做12段基础带。\n\n先把铜锭压成铜板，\n同样的铁粒和木板\n就能做24段带。\n用铜板还可一次造\n两台矿机。按R查配方。",
            "§1§l自动冶炼炉§r\n\n用熔炉、2铁锭和\n2铜板做冶炼炉。\n从侧面送入粗铁、\n粗铜或粗金，箭头\n一端接带或木桶。\n\n煤炭或木炭供8锭，\n每秒出1锭。可右键\n加煤、机顶放煤桶，\n或接单独的供煤带。",
            "§1§l物品筛选器§r\n\n分合器加基础电路板合成。\n背面和左侧进货。\n主手持调度器，副手\n拿样品，潜行右键。\n同类右转，其余直行。\n出口堵塞时等待。\n\n副手留空再操作，\n清除样品，全部直行。",
            "§1§l传送带分合器§r\n\n在运输带上放置。\n四面带子朝内进货，\n其余带子轮流出货。\n\n一进可分两路或三路，\n多进可合成一路。\n堵一路就跳过，\n全堵时原地等待。\n\n直连容器或机器时，\n按机顶两个箭头出货。",
            "§1§l从仓库出货§r\n\n把基础带紧贴木桶、\n箱子或原版熔炉类方块。\n箭头背向容器。\n\n主手持调度器，潜行\n右键第一段运输带，\n开关后方取货。熔炉\n只从底部取出物品。\n\n准星指向机器查状态。",
            "§1§l动力与电力接班§r\n\n压出第一块铜板后，\n按 J 选第二章做首批\n铜线、线圈和电动机。\n\n在纪元 I 造出 Oritech\n基础发电机、输电管与\n铸造机，即可告别冲压。\n电子件改由电动装配机\n加工，按 R 查最新配方。",
            "§1§l一矿两锭§r\n\n矿机出粗矿，送入\n辊式破碎机，每秒\n得到两份粉碎矿。\n接分合器，分别送到\n两台自动冶炼炉。\n\n每加工八份原矿，\n破碎用一块煤，\n冶炼另用两块煤。\n挑战模式还要给矿机\n单独供煤。",
            "§1§l装配台 Mk.I§r\n\n对标工作台，认全部\n3×3以内的合成配方。\n机顶可放原料木桶，\n或让传送带直接投料，\n也能手持原料右键放入。\n\n调度器潜行右键切换\n预设，副手放成品\n可直接选择配方。\n箭头方向接成品桶，\n给红石信号可暂停。",
            "§1§l二代采矿机§r\n\n一代矿机可直接升级。\n二代采速是一代两倍，\n上限每秒四份。\n标准模式每秒两份。\n\n用一台二代矿机接\n两台破碎机、四台炉，\n正常每秒可得四锭，\n刚好装满一条主带。",
            "§1§l可选 · 一号前哨§r\n\n采矿无需开战。\n要开辟前哨时，先在\n主世界另放一个木桶。\n调度器右键设为母港。\n\n周围32格抑制自然\n刷怪，别忘了围好墙。\n普通右键木桶时，\n手中请换别的物品。",
            "§1§l开动生产线§r\n§8铜锭 → 铜板§r\n\n地上摆置物台，正上方\n空一格，装动力冲压机。\n侧面的轴接手摇曲柄。\n把铜锭放到置物台，\n按住右键转动曲柄。\n\n先压出 9 块铜板，\n存进母港木桶。",
            "§1§l让水流做工§r\n\n把曲柄换成水车，\n用水流带动轮缘。\n\n辊压自动化要使用\n机械动力的传送带，\n配安山漏斗接母港。\n\n鼠标指向机械动力\n物品时，按住 W 查看\n对应的动画教程。",
            "§1§l开辟前哨§r\n\n往平地走 48～80 格。\n放下第二个木桶，\n用调度器右键绑定。\n周围留 16 格空地。\n\n再点一次前哨才开战。\n开战后，每 4 秒至多\n消耗 1 铜板补 1 护盾，\n优先从前哨取货，\n再从母港调运。",
            "§1§l守住三波§r\n\n敌群只向前哨移动。\n每漏过一只扣 1 护盾，\n护盾耗尽后扣耐久。\n可拦截，也可筑墙。\n\n守住后获得星核碎片。\n辊压可得安山合金，\n配线做传送带，配金锭\n做精密构件。\n返程扩产后可再挑战。",
            "§1§l调度器备忘§r\n\n对空右键查看航线。\n潜行对空右键补领书。\n铜锭加木棍可补做\n调度器。\n\n潜行点站可中止防守，\n空闲时用于解除绑定。\n不破坏木桶和工厂。\n离开前哨 40 格或退出\n会结束本轮，已用铜板\n不返还。"
        };
        ItemStack book=new ItemStack(Items.WRITTEN_BOOK);
        var content=Arrays.stream(pages).map(s->Filterable.<Component>passThrough(Component.literal(s))).toList();
        book.set(DataComponents.WRITTEN_BOOK_CONTENT,new WrittenBookContent(
            Filterable.passThrough("采运手册"),"Sencly",0,content,true));
        return book;
    }
}
