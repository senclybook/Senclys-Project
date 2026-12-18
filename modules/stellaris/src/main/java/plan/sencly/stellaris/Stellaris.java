package plan.sencly.stellaris;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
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
import net.minecraft.world.level.block.Block;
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
        TitaniumOutcrop.register(bus);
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
            // GTNH sulfuric-acid leaching in the notched-vessel Chemical Tower: 3x titanium dust + sulfur recovery.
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
                Map.of("sencly_stellaris:titanium_alloy", 1, "sencly:circuit_ev", 1,
                    "sencly:silicon_wafer", 2, "sencly:plastic_sheet", 2)
            );
            MatrixManufacturer.registerBatch(
                "sencly:matrix_green", 220,
                Map.of("sencly:matrix_purple", 1, "sencly:graviton_lens", 1,
                    "sencly:casimir_crystal", 1, "sencly:circuit_ev", 1)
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
        if (player.isCreative() || player.isSpectator() || ship.isTransitioning()) return;
        if ((ship.isInStarSpace() || ship.getReentryTicks() > 0) && ship.isFastOrReentering()) {
            event.setCanceled(true);
            Sencly.tell(player, "飞行安全锁：请先按 S 减速停稳（或待再入完成）后再按 Shift 出舱！");
        }
    }

    /** Zero-gravity EVA safety & void rescue when walking/mining asteroids on foot inside 3D star_space. */
    private void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!player.serverLevel().dimension().equals(StarshipEntity.STAR_SPACE_KEY)) return;
        // Periodically sync active Dyson Swarm sails & Dyson Sphere nodes so 3D megastructure grows live!
        if (player.tickCount % 40 == 0) StarshipNet.syncPlayer(player);
        // Materialize the physical Solar Orbital Observation Deck once a player approaches it in star_space
        if (player.tickCount % 20 == 0 && player.distanceToSqr(StarspaceMath.DECK_X, StarspaceMath.DECK_Y, StarspaceMath.DECK_Z) <= 320.0 * 320.0) {
            StarshipEntity.ensureObservationDeck(player.serverLevel());
        }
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
            StarshipEntity ship = findRescueShip(player);
            if (ship != null) {
                player.teleportTo(ship.getX(), ship.getY() + 1.5, ship.getZ());
                if (player.startRiding(ship) && player.getVehicle() == ship) {
                    Sencly.tell(player, "紧急空间牵引：已将漂移出舱的宇航员安全回收至星舰驾驶舱！");
                    return;
                }
            }
            ServerLevel home = player.server.overworld();
            BlockPos sp = home.getSharedSpawnPos();
            var moved = player.changeDimension(new DimensionTransition(home,
                new Vec3(sp.getX() + 0.5, sp.getY() + 1.0, sp.getZ() + 0.5),
                Vec3.ZERO, player.getYRot(), 0.0f, DimensionTransition.DO_NOTHING));
            if (moved instanceof ServerPlayer returned && returned.serverLevel() == home) {
                Sencly.tell(returned, "紧急返航信标已触发：已将失联宇航员安全送回母星出生点！");
            }
        }
    }

    static StarshipEntity findRescueShip(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(StarshipEntity.class,
            player.getBoundingBox().inflate(256.0)).stream()
            .filter(ship -> ship.isAlive() && !ship.isVehicle() && player.distanceToSqr(ship) <= 256 * 256)
            .min(java.util.Comparator.comparingDouble(player::distanceToSqr))
            .orElse(null);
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

    static boolean canEvacuateToSpace(ResourceLocation origin, ResourceLocation target) {
        if (!StarspaceMath.STAR_SPACE_ID.equals(target.toString()) || !EXTERNAL_MOD_ID.equals(origin.getNamespace())) return false;
        return switch (origin.getPath()) {
            case "moon", "mars", "venus", "mercury" -> true;
            default -> false;
        };
    }

    /** Block new external destinations before interstellar_flight, but allow evacuation from an already reached planet. */
    private void onDimensionTravel(EntityTravelToDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.isCreative() || player.isSpectator()) return;
        ResourceLocation target = event.getDimension().location();
        boolean offworld = EXTERNAL_MOD_ID.equals(target.getNamespace())
            || StarspaceMath.STAR_SPACE_ID.equals(target.toString());
        if (!offworld || canEvacuateToSpace(player.serverLevel().dimension().location(), target)) return;
        if (!canDepart(player)) {
            event.setCanceled(true);
            Sencly.tell(player, "轨道封锁：队伍尚未解锁「星际航行」科技（按 T 提交研究），禁止离开母星前往 " + target + "！");
        }
    }

    /** Only processed ore yields a by-product; intact ore and empty loot do not. */
    static <T> int companionTitanium(Block host, Iterable<T> drops, Function<T, ItemStack> stackOf) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(host);
        if (!EXTERNAL_MOD_ID.equals(blockId.getNamespace())) return 0;
        int baseCount = switch (blockId.getPath()) {
            case "moon_desh_ore" -> 1;
            case "mars_ostrum_ore", "mars_tharsite_ore" -> 2;
            default -> 0;
        };
        if (baseCount == 0) return 0;
        boolean converted = false;
        for (T drop : drops) {
            ItemStack stack = stackOf.apply(drop);
            if (stack.isEmpty()) continue;
            if (stack.is(host.asItem())) return 0;
            converted = true;
        }
        return converted ? baseCount : 0;
    }

    private void onBlockDrops(BlockDropsEvent event) {
        if (!hasExternalStellaris()) return;
        int baseCount = companionTitanium(event.getState().getBlock(), event.getDrops(), ItemEntity::getItem);
        if (baseCount <= 0) return;

        ServerLevel level = event.getLevel();
        ItemStack tool = event.getTool();
        if (tool.isEmpty() || !tool.isCorrectToolForDrops(event.getState())) return;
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
                .executes(ctx -> { showFlightReadiness(ctx.getSource().getPlayerOrException()); return 1; }))
            .then(Commands.literal("return").executes(ctx -> {
                var player = ctx.getSource().getPlayerOrException();
                if (player.getVehicle() instanceof StarshipEntity ship && ship.recoverHome(player)) {
                    Sencly.tell(player, "紧急返航已接通母星。航图文件未更改，请从备份恢复。");
                    return 1;
                }
                ctx.getSource().sendFailure(Component.literal("仅航图无法读取且正在离开母星的星舰内可紧急返航。若落点被占，原舰和燃料仍保留。"));
                return 0;
            })));
    }

    static void showPlayerChart(ServerPlayer player) {
        if (!canSurvey(player)) {
            Sencly.tell(player, "尚未解锁「恒星系勘测」科技。请先按 T 在科技树提交研究（电磁矩阵×16、能量矩阵×12、结构矩阵×4）。");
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
        var flightBodies = StarshipNet.serverBodies(player.server);
        Sencly.tell(player, "【恒星系星图】驾驶舱实际航图（坐标单位：格）：");
        for (var body : flightBodies) {
            if (!body.landable()) continue;
            boolean available = destinationLoaded(player.server, body.dimensionId());
            Sencly.tell(player, "  · " + body.label() + " [" + Math.round(body.x()) + ", "
                + Math.round(body.y()) + ", " + Math.round(body.z()) + "] "
                + (available ? "· " + body.resourceNote() : "· 维度未加载，不可着陆"));
        }
        Sencly.tell(player, "  · ✦ 恒星轨道观测站 [" + Math.round(StarspaceMath.DECK_X) + ", "
            + Math.round(StarspaceMath.DECK_Y) + ", " + Math.round(StarspaceMath.DECK_Z)
            + "] · 太空停机坪与观景栈桥（直面远辰恒星与 3D 戴森球巨构）");
        Sencly.tell(player, destinationLoaded(player.server, StarspaceMath.STAR_SPACE_ID)
            ? "深空实景飞行：✓ 已加载 3D 恒星系空域（驾驶星际飞船冲破 Y=380，飞向已加载的星球再入着陆）"
            : "深空实景飞行：3D 空域未加载，暂不可进入。");
        Sencly.tell(player, "外部星球框架：" + (hasExternalStellaris()
            ? "✓ Stellaris 已安装，可着陆维度以上方星图为准"
            : "○ 未检测到外部 Stellaris；外部星球不可着陆"));
        Sencly.tell(player, "科技状态：恒星系勘测 ✓ | 星际航行 " + (canDepart(player) ? "✓" : "✗")
            + " | 异星钛冶金 " + (canProcessTitanium(player) ? "✓" : "✗"));
    }

    static boolean destinationLoaded(MinecraftServer server, String dimension) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dimension))) != null;
    }

    static String firstFlightStatus(MinecraftServer server, String label, String dimension) {
        if (!destinationLoaded(server, StarspaceMath.STAR_SPACE_ID)) return label + "：3D 空域未加载，无法按本航线起飞。";
        return destinationLoaded(server, dimension)
            ? label + "（月球 · 紫色露天钛矿 / 戴斯矿伴生粗钛）"
            : label + "（月球维度未加载，不可着陆）";
    }

    static void showFlightReadiness(ServerPlayer player) {
        if (!canDepart(player)) {
            Sencly.tell(player, "尚未解锁「星际航行」科技，禁止离开母星。请先完成「精密工程」与「恒星系勘测」，再按 T 提交「星际航行」（电磁矩阵×24、能量矩阵×16、结构矩阵×12）。");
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
        String moon = "stellaris:moon";
        boolean moonReady = destinationLoaded(player.server, moon);
        boolean spaceReady = destinationLoaded(player.server, StarspaceMath.STAR_SPACE_ID);
        Sencly.tell(player, "【无人深空式起飞检核】首航邻星：" + firstFlightStatus(player.server, first.label(), moon));
        Sencly.tell(player, "  1. 队伍科技「星际航行」：✓ 已解除轨道封锁");
        Sencly.tell(player, "  2. 个人星际飞船（推荐）：" + (hasShip ? "✓ 已就绪" : "○ 请合成 sencly_stellaris:starship")
            + (spaceReady ? "（右键部署登舱，拉升过 Y=380 进入 3D 太空"
                + (moonReady ? "，按 G 启动脉冲引擎飞向月球再入着陆）" : "；月球未加载，请勿尝试再入。）") : ""));
        Sencly.tell(player, "  3. 传统火箭备选：" + (!hasExternalStellaris() ? "外部 Stellaris 未安装"
            : !moonReady ? "月球维度未加载，暂不可前往"
            : hasThruster ? "✓ 已备星际推进模块" : "○ 亦可合成星际推进模块组装 Stellaris 火箭"));
        Sencly.tell(player, "  4. 燃料与维生：精炼合成燃油/燃油桶/工业蓄电池均可给飞船加油；出舱采矿前请穿好满氧航天服。");
        Sencly.tell(player, "  5. 异星钛冶金：" + (titaniumTech ? "✓ 已解锁钛合金板工作台配方" : "○ 推荐同步解锁「异星钛冶金」")
            + (moonReady ? " · 带上目镜、开采器和矿机。戴航天头盔也能长按 F 寻找露天钛矿，化工塔酸浸可得 3 倍钛粉。" : ""));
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
        source.sendSuccess(() -> Component.literal("初始恒星系规划草图（下列材料仅为规划值，未生成或校验实际矿藏；实际航图见 /sencly_stellaris chart）"), false);
        for (var body : plan.bodies()) {
            var resources = body.sites().stream().map(s -> s.material() + "×" + s.units())
                .collect(Collectors.joining("、"));
            source.sendSuccess(() -> Component.literal(body.label() + " [" + body.id() + "] 轨道 "
                + body.orbit() + "，方位 " + body.angle() + "°：" + resources), false);
        }
        return 1;
    }
}
