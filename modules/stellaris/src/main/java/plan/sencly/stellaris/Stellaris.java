package plan.sencly.stellaris;

import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import plan.sencly.ChemicalTower;
import plan.sencly.Sencly;
import plan.sencly.research.Research;

@Mod("sencly_stellaris")
public final class Stellaris {
    public static final String EXTERNAL_MOD_ID = "stellaris";
    public static final String TECH_SURVEY = "orbital_survey";
    public static final String TECH_FLIGHT = "interstellar_flight";
    public static final String TECH_TITANIUM = "titanium_metallurgy";

    public Stellaris(IEventBus bus) {
        StellarisItems.register(bus);
        bus.addListener(this::setup);
        NeoForge.EVENT_BUS.addListener(this::register);
        NeoForge.EVENT_BUS.addListener(this::onDimensionTravel);
        NeoForge.EVENT_BUS.addListener(this::onBlockDrops);
    }

    public static boolean hasExternalStellaris() {
        return ModList.get().isLoaded(EXTERNAL_MOD_ID);
    }

    public static boolean canSurvey(ServerPlayer player) {
        return Research.isUnlocked(player, TECH_SURVEY);
    }

    public static boolean canDepart(ServerPlayer player) {
        return Research.isUnlocked(player, TECH_FLIGHT);
    }

    public static boolean canProcessTitanium(ServerPlayer player) {
        return Research.isUnlocked(player, TECH_TITANIUM);
    }

    private void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            // GTNH sulfuric-acid leaching in the 3x3x3 Chemical Reaction Tower: 3x titanium dust + sulfur recovery.
            ChemicalTower.registerReaction(
                "titanium_acid_leach", 120,
                Map.of("sencly_stellaris:raw_titanium", 1, "sencly:sulfuric_acid", 1),
                "sencly_stellaris:titanium_dust", 3, "sencly:sulfur_dust", 1
            );
            if (hasExternalStellaris()) {
                // Co-process Moon Desh raw ore with sulfuric acid into refined titanium dust + Desh ingot.
                ChemicalTower.registerReaction(
                    "desh_titanium_leach", 120,
                    Map.of("stellaris:raw_desh_ingot", 2, "sencly:sulfuric_acid", 1),
                    "sencly_stellaris:titanium_dust", 2, "stellaris:desh_ingot", 1
                );
                // Automated rocket fuel synthesis from the Pre-Titanium Chemical Reaction Tower.
                ChemicalTower.registerReaction(
                    "rocket_fuel_synthesis", 100,
                    Map.of("sencly:refined_fuel", 4, "minecraft:bucket", 1),
                    "stellaris:fuel_bucket", 1, "", 0
                );
            }
        });
    }

    /** Block leaving Overworld to any external Stellaris planet/orbit until team unlocks interstellar_flight. */
    private void onDimensionTravel(EntityTravelToDimensionEvent event) {
        if (!hasExternalStellaris()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.isCreative() || player.isSpectator()) return;
        ResourceLocation target = event.getDimension().location();
        if (!EXTERNAL_MOD_ID.equals(target.getNamespace())) return;
        if (!canDepart(player)) {
            event.setCanceled(true);
            Sencly.tell(player, "轨道封锁：队伍尚未解锁「星际航行」科技（按 T 提交研究），禁止离开母星前往 " + target + "！");
        }
    }

    /** Co-drop raw titanium when mining neighboring-planet ores (Moon Desh, Mars Ostrum/Tharsite) without Silk Touch. */
    private void onBlockDrops(BlockDropsEvent event) {
        if (!hasExternalStellaris()) return;
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(event.getState().getBlock());
        if (!EXTERNAL_MOD_ID.equals(blockId.getNamespace())) return;
        int baseCount = switch (blockId.getPath()) {
            case "moon_desh_ore" -> 1;
            case "mars_ostrum_ore", "mars_tharsite_ore" -> 2;
            default -> 0;
        };
        if (baseCount <= 0) return;

        ServerLevel level = event.getLevel();
        ItemStack tool = event.getTool();
        var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        if (!tool.isEmpty()) {
            var silkTouch = enchantments.getOrThrow(Enchantments.SILK_TOUCH);
            if (EnchantmentHelper.getItemEnchantmentLevel(silkTouch, tool) > 0) return;
        }
        int count = baseCount;
        if (!tool.isEmpty()) {
            var fortune = enchantments.getOrThrow(Enchantments.FORTUNE);
            int fortuneLevel = EnchantmentHelper.getItemEnchantmentLevel(fortune, tool);
            if (fortuneLevel > 0) {
                int extra = level.random.nextInt(fortuneLevel + 2) - 1;
                if (extra > 0) count = Math.min(8, count * (extra + 1));
            }
        }
        BlockPos pos = event.getPos();
        ItemEntity bonus = new ItemEntity(
            level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
            new ItemStack(StellarisItems.RAW_TITANIUM.get(), count)
        );
        bonus.setDefaultPickUpDelay();
        event.getDrops().add(bonus);
    }

    private void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("sencly_stellaris")
            .then(Commands.literal("preview").requires(source -> source.hasPermission(2))
                .executes(ctx -> showAdmin(ctx.getSource(), false)))
            .then(Commands.literal("init").requires(source -> source.hasPermission(2))
                .executes(ctx -> showAdmin(ctx.getSource(), true)))
            .then(Commands.literal("chart")
                .executes(ctx -> { showPlayerChart(ctx.getSource().getPlayerOrException()); return 1; }))
            .then(Commands.literal("flight")
                .executes(ctx -> { showFlightReadiness(ctx.getSource().getPlayerOrException()); return 1; })));
    }

    static void showPlayerChart(ServerPlayer player) {
        if (!canSurvey(player)) {
            Sencly.tell(player, "尚未解锁「恒星系勘测」科技。请先按 T 在科技树提交研究（蓝×16 红×12 黄×4）。");
            return;
        }
        StarterGalaxy.SystemPlan plan;
        try {
            plan = GalaxyData.lookup(player.server, true).orElse(null);
        } catch (IllegalStateException ex) {
            Sencly.tell(player, "星系数据不可读或不兼容，已停止。请检查存档备份。");
            return;
        }
        if (plan == null) return;
        StarterGalaxy.Planet first = plan.bodies().get(1);
        int titanium = first.sites().stream()
            .filter(s -> s.material() == StarterGalaxy.Resource.TITANIUM)
            .mapToInt(StarterGalaxy.Site::units).sum();
        Sencly.tell(player, "【恒星系星图】本存档随机恒星系已锁定，共 " + plan.bodies().size() + " 颗行星：");
        for (var body : plan.bodies()) {
            String tag = body.id().equals("home") ? "（当前母星 · 主世界）"
                : body.id().equals("first") ? "（隔壁首航星 · 对应 Stellaris 月球/火星勘采 · 钛保底 " + titanium + " · 免翘曲器直飞）"
                : "（外围行星 · 需后续远航科技）";
            Sencly.tell(player, "  · " + body.label() + " [" + body.id() + "] 轨道 " + body.orbit()
                + " · 方位 " + body.angle() + "° " + tag);
        }
        Sencly.tell(player, "外部太空框架：" + (hasExternalStellaris()
            ? "✓ Stellaris 已接入（火箭直飞月球 stellaris:moon 采月球戴斯矿伴生异星粗钛）"
            : "○ 未检测到外部 Stellaris，当前以纯星图规划模式运行"));
        Sencly.tell(player, "科技状态：恒星系勘测 ✓ | 星际航行 " + (canDepart(player) ? "✓" : "✗")
            + " | 异星钛冶金 " + (canProcessTitanium(player) ? "✓" : "✗"));
    }

    static void showFlightReadiness(ServerPlayer player) {
        if (!canDepart(player)) {
            Sencly.tell(player, "尚未解锁「星际航行」科技，禁止离开母星。请先完成「精密工程」与「恒星系勘测」，再按 T 提交「星际航行」（蓝×24 红×16 黄×12）。");
            return;
        }
        StarterGalaxy.SystemPlan plan;
        try {
            plan = GalaxyData.lookup(player.server, true).orElse(null);
        } catch (IllegalStateException ex) {
            Sencly.tell(player, "星系数据不可读或不兼容，已停止。");
            return;
        }
        if (plan == null) return;
        StarterGalaxy.Planet first = plan.bodies().get(1);
        boolean routeOk = plan.canFlyBeforeWarp("home", "first");
        boolean hasThruster = player.getInventory().countItem(StellarisItems.ORBITAL_THRUSTER.get()) > 0;
        boolean titaniumTech = canProcessTitanium(player);
        Sencly.tell(player, "【离母星航行检核】目标隔壁星：" + first.label() + "（轨道 " + first.orbit() + "，直飞航线 "
            + (routeOk ? "可用" : "不可用") + "）");
        Sencly.tell(player, "  1. 队伍科技「星际航行」：✓ 已解除轨道封锁，可前往 Stellaris 星球维度");
        Sencly.tell(player, "  2. 推进核心与火箭：" + (hasThruster ? "✓ 已备星际推进模块" : "○ 请先合成 sencly_stellaris:orbital_thruster")
            + " → 合成火箭引擎、火箭组装站与 3×3 火箭发射平台");
        Sencly.tell(player, "  3. 燃料与维生：用化工塔 4×精炼合成燃油 + 铁桶制燃油桶，备齐航天服与氧气罐（水电解分离器制氧）");
        Sencly.tell(player, "  4. 异星钛冶金：" + (titaniumTech ? "✓ 已解锁钛合金板" : "○ 推荐同步解锁「异星钛冶金」")
            + " · 登月采月球戴斯矿直接伴生粗钛，进化工塔酸浸可 3 倍出钛粉！");
    }

    private int showAdmin(CommandSourceStack source, boolean init) {
        StarterGalaxy.SystemPlan plan;
        try {
            plan = GalaxyData.lookup(source.getServer(), init).orElse(null);
        } catch (IllegalStateException ex) {
            source.sendFailure(Component.literal("星系数据不可读或不兼容，已停止。请检查存档备份。"));
            return 0;
        }
        if (plan == null) {
            source.sendFailure(Component.literal("此存档尚无星系规划。使用 /sencly_stellaris init 初始化。"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("初始恒星系规划（已衔接外部 Stellaris："
            + (hasExternalStellaris() ? "是" : "否") + "）"), false);
        for (var body : plan.bodies()) {
            var resources = body.sites().stream().map(s -> s.material() + "×" + s.units())
                .collect(Collectors.joining("、"));
            source.sendSuccess(() -> Component.literal(body.label() + " [" + body.id() + "] 轨道 "
                + body.orbit() + "，方位 " + body.angle() + "°：" + resources), false);
        }
        return 1;
    }
}
