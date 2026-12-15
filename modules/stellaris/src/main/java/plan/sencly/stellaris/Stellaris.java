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
import net.minecraft.world.damagesource.DamageTypes;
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
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import plan.sencly.ChemicalTower;
import plan.sencly.MatrixManufacturer;
import plan.sencly.Sencly;
import plan.sencly.research.Research;

@Mod("sencly_stellaris")
public final class Stellaris {
    public static final String EXTERNAL_MOD_ID = "stellaris";
    public static final String TECH_SURVEY = "orbital_survey";
    public static final String TECH_FLIGHT = "interstellar_flight";
    public static final String TECH_TITANIUM = "titanium_metallurgy";
    public static final String TECH_INFO = "information_matrix";
    public static final String TECH_GRAVITY = "gravity_matrix";
    public static final String TECH_DYSON = "dyson_swarm";

    public Stellaris(IEventBus bus) {
        StellarisItems.register(bus);
        StarshipEntity.register(bus);
        bus.addListener(this::setup);
        NeoForge.EVENT_BUS.addListener(this::register);
        NeoForge.EVENT_BUS.addListener(this::onDimensionTravel);
        NeoForge.EVENT_BUS.addListener(this::onBlockDrops);
        NeoForge.EVENT_BUS.addListener(this::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLogin);
        NeoForge.EVENT_BUS.addListener(this::onPlayerChangedDim);
        NeoForge.EVENT_BUS.addListener(this::onMount);
        NeoForge.EVENT_BUS.addListener(this::onPlayerTick);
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
                // Automated rocket/starship fuel synthesis from the Pre-Titanium Chemical Reaction Tower.
                ChemicalTower.registerReaction(
                    "rocket_fuel_synthesis", 100,
                    Map.of("sencly:refined_fuel", 4, "minecraft:bucket", 1),
                    "stellaris:fuel_bucket", 1, "", 0
                );
            }
            // Mid-game Purple Information Matrix & Green Gravity Matrix synthesis in the GTNH Matrix Tower.
            MatrixManufacturer.registerBatch(
                "sencly:matrix_purple", 180,
                Map.of("sencly_stellaris:titanium_alloy", 1, "sencly:processor", 1,
                    "sencly:silicon_wafer", 2, "sencly:plastic_sheet", 2)
            );
            MatrixManufacturer.registerBatch(
                "sencly:matrix_green", 220,
                Map.of("sencly:matrix_purple", 1, "sencly:graviton_lens", 1,
                    "sencly:particle_container", 1, "sencly_stellaris:titanium_alloy", 1)
            );
        });
    }

    private void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) StarshipNet.syncPlayer(sp);
    }

    private void onPlayerChangedDim(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) StarshipNet.syncPlayer(sp);
    }

    /** Prevent accidental Shift-dismount during high-speed space flight, Pulse Drive, or atmospheric re-entry. */
    private void onMount(EntityMountEvent event) {
        if (!event.isDismounting()) return;
        if (!(event.getEntityMounting() instanceof ServerPlayer player)) return;
        if (!(event.getEntityBeingMounted() instanceof StarshipEntity ship)) return;
        if (player.isCreative() || player.isSpectator()) return;
        if ((ship.isInStarSpace() || ship.getReentryTicks() > 0) && ship.isFastOrReentering()) {
            event.setCanceled(true);
            Sencly.tell(player, "飞行安全锁：请先按 S 减速停稳（或待再入完成）后再按 Shift 出舱！");
        }
    }

    /** Zero-gravity EVA safety & void rescue when walking/mining asteroids on foot inside 3D star_space. */
    private void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!player.serverLevel().dimension().equals(StarshipEntity.STAR_SPACE_KEY)) return;
        // Periodically sync active Dyson Swarm sail count so orbiting 3D Sun Ring grows live!
        if (player.tickCount % 100 == 0) StarshipNet.syncPlayer(player);
        if (player.isPassenger() || player.isCreative() || player.isSpectator()) return;
        player.fallDistance = 0.0f;
        // Micro-gravity EVA slow-falling & safe hover damping so players can mine asteroids without plummeting
        if (player.tickCount % 15 == 0) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 35, 0, true, false, false));
        }
        Vec3 motion = player.getDeltaMovement();
        if (motion.y < -0.14) {
            player.setDeltaMovement(motion.x, -0.14, motion.z);
            player.hurtMarked = true;
        }
        // Emergency void rescue: return adrift EVA player to nearest starship or Homeworld spawn
        if (player.getY() < StarspaceMath.MIN_SPACE_Y - 15.0) {
            var nearbyShips = player.serverLevel().getEntitiesOfClass(StarshipEntity.class,
                player.getBoundingBox().inflate(256.0));
            if (!nearbyShips.isEmpty()) {
                StarshipEntity ship = nearbyShips.getFirst();
                player.teleportTo(ship.getX(), ship.getY() + 1.5, ship.getZ());
                player.startRiding(ship, true);
                Sencly.tell(player, "紧急空间牵引：已将漂移出舱的宇航员安全回收至星舰驾驶舱！");
            } else {
                ServerLevel home = player.server.overworld();
                BlockPos sp = home.getSharedSpawnPos();
                player.changeDimension(new DimensionTransition(home,
                    new Vec3(sp.getX() + 0.5, sp.getY() + 1.0, sp.getZ() + 0.5),
                    Vec3.ZERO, player.getYRot(), 0.0f, DimensionTransition.DO_NOTHING));
                Sencly.tell(player, "紧急返航信标已触发：已将失联宇航员安全送回母星出生点！");
            }
        }
    }

    /** Pressurized starship cockpit shields pilots from fall damage and vacuum oxygen damage. */
    private void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.getVehicle() instanceof StarshipEntity)) return;
        var src = event.getSource();
        if (src.is(DamageTypes.FALL) || src.is(DamageTypes.FLY_INTO_WALL)
                || src.getMsgId().contains("oxygen") || src.getMsgId().contains("suffocat")) {
            event.setCanceled(true);
        }
    }

    /** Block leaving Overworld to any external Stellaris planet/orbit or 3D star_space until interstellar_flight is unlocked. */
    private void onDimensionTravel(EntityTravelToDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.isCreative() || player.isSpectator()) return;
        ResourceLocation target = event.getDimension().location();
        boolean offworld = EXTERNAL_MOD_ID.equals(target.getNamespace())
            || StarspaceMath.STAR_SPACE_ID.equals(target.toString());
        if (!offworld) return;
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
        StarshipNet.syncPlayer(player);
        StarterGalaxy.Planet first = plan.bodies().get(1);
        int titanium = first.sites().stream()
            .filter(s -> s.material() == StarterGalaxy.Resource.TITANIUM)
            .mapToInt(StarterGalaxy.Site::units).sum();
        Sencly.tell(player, "【恒星系星图】本存档随机恒星系已锁定，共 " + plan.bodies().size() + " 颗行星：");
        for (var body : plan.bodies()) {
            String tag = body.id().equals("home") ? "（当前母星 · 主世界）"
                : body.id().equals("first") ? "（隔壁首航星 · 对应月球勘采 · 钛保底 " + titanium + " · 3D 空域脉冲引擎直飞）"
                : "（外围行星 · 可由星舰脉冲航行抵达）";
            Sencly.tell(player, "  · " + body.label() + " [" + body.id() + "] 轨道 " + body.orbit()
                + " · 方位 " + body.angle() + "° " + tag);
        }
        Sencly.tell(player, "深空实景飞行：✓ 已启用 3D 恒星系空域（驾驶星际飞船冲破 Y=380 直入太空，脉冲引擎飞向 3D 星球再入着陆）");
        Sencly.tell(player, "外部星球框架：" + (hasExternalStellaris()
            ? "✓ Stellaris 已接入（月球/火星/金星/水星真实地形、氧气与粗钛伴生矿脉）"
            : "○ 未检测到外部 Stellaris，当前仅开放 3D 空域巡航"));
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
        boolean hasShip = player.getInventory().countItem(StellarisItems.STARSHIP.get()) > 0
            || player.getVehicle() instanceof StarshipEntity;
        boolean hasThruster = player.getInventory().countItem(StellarisItems.ORBITAL_THRUSTER.get()) > 0;
        boolean titaniumTech = canProcessTitanium(player);
        Sencly.tell(player, "【无人深空式起飞检核】首航邻星：" + first.label() + "（月球 · 富集异星粗钛）");
        Sencly.tell(player, "  1. 队伍科技「星际航行」：✓ 已解除轨道封锁");
        Sencly.tell(player, "  2. 个人星际飞船（推荐）：" + (hasShip ? "✓ 已就绪" : "○ 请合成 sencly_stellaris:starship")
            + "（右键部署登舱，拉升过 Y=380 无弹窗冲入 3D 太空，按 G 启动脉冲引擎飞向月球再入着陆！）");
        Sencly.tell(player, "  3. 传统火箭备选：" + (hasThruster ? "✓ 已备星际推进模块" : "○ 亦可合成星际推进模块组装 Stellaris 火箭"));
        Sencly.tell(player, "  4. 燃料与维生：精炼合成燃油/燃油桶/工业蓄电池均可给飞船加油；出舱采矿前请穿好满氧航天服。");
        Sencly.tell(player, "  5. 异星钛冶金：" + (titaniumTech ? "✓ 已解锁钛合金板" : "○ 推荐同步解锁「异星钛冶金」")
            + " · 月球戴斯矿直接伴生粗钛，进化工塔酸浸可 3 倍出钛粉！");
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
        source.sendSuccess(() -> Component.literal("初始恒星系规划（3D 实景空域已就绪，外部 Stellaris："
            + (hasExternalStellaris() ? "已接入" : "未安装") + "）"), false);
        for (var body : plan.bodies()) {
            var resources = body.sites().stream().map(s -> s.material() + "×" + s.units())
                .collect(Collectors.joining("、"));
            source.sendSuccess(() -> Component.literal(body.label() + " [" + body.id() + "] 轨道 "
                + body.orbit() + "，方位 " + body.angle() + "°：" + resources), false);
        }
        return 1;
    }
}
