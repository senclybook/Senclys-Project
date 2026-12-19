package plan.sencly.stellaris;

import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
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
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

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
        PlanetGenerator.register(bus);
        TitaniumOutcrop.register(bus);
        StarshipEntity.register(bus);
        ManifestMenu.MENUS.register(bus);
        bus.addListener(this::setup);
        NeoForge.EVENT_BUS.addListener(this::register);
        NeoForge.EVENT_BUS.addListener(this::onDimensionTravel);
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
            // Imported feedstock is processed in the core pressure and metallurgy stations.
            MatrixManufacturer.registerBatch(
                "sencly:routing_data", 180,
                Map.of("sencly_stellaris:titanium_alloy", 1, "sencly:nav_module", 1,
                    "sencly:silicon_wafer", 2, "sencly:plastic_sheet", 2)
            );
            MatrixManufacturer.registerBatch(
                "sencly:orbital_data", 220,
                Map.of("sencly:routing_data", 1, "sencly:graviton_lens", 1,
                    "sencly:casimir_crystal", 1, "sencly:nav_module", 1)
            );
        });
    }

    private void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if(event.getEntity() instanceof ServerPlayer sp){StarshipNet.syncPlayer(sp);PlanetWeather.apply(sp);}
    }

    private void onPlayerChangedDim(PlayerEvent.PlayerChangedDimensionEvent event) {
        if(event.getEntity() instanceof ServerPlayer sp){StarshipNet.syncPlayer(sp);PlanetWeather.apply(sp);}
    }

    /** Prevent accidental Shift-dismount during high-speed space flight, Pulse Drive, or atmospheric re-entry. */
    private void onMount(EntityMountEvent event) {
        if (!event.isDismounting()) return;
        if (!(event.getEntityMounting() instanceof ServerPlayer player)) return;
        if (!(event.getEntityBeingMounted() instanceof StarshipEntity ship)) return;
        if(!ship.isTransitioning())ship.hold.onArrival(player.serverLevel(),player);
        if (player.isCreative() || player.isSpectator() || ship.isTransitioning()) return;
        if ((ship.isInStarSpace() || ship.getReentryTicks() > 0) && ship.isFastOrReentering()) {
            event.setCanceled(true);
            FlightChart.tell(player,"safety");
        }
    }

    /** Zero-gravity EVA safety & void rescue when walking/mining asteroids on foot inside 3D star_space. */
    private void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if(player.tickCount%20==0)PlanetWeather.apply(player);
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
                    FlightChart.tell(player,"tow");
                    return;
                }
            }
            ServerLevel home = player.server.overworld();
            BlockPos sp = home.getSharedSpawnPos();
            var moved = player.changeDimension(new DimensionTransition(home,
                new Vec3(sp.getX() + 0.5, sp.getY() + 1.0, sp.getZ() + 0.5),
                Vec3.ZERO, player.getYRot(), 0.0f, DimensionTransition.DO_NOTHING));
            if (moved instanceof ServerPlayer returned && returned.serverLevel() == home) {
                FlightChart.tell(returned,"sos");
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
        if(!StarspaceMath.STAR_SPACE_ID.equals(target.toString()))return false;
        if(plan.sencly.SectorAtlas.slot(origin.toString())>0)return true;
        if(!EXTERNAL_MOD_ID.equals(origin.getNamespace()))return false;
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
        int slot=plan.sencly.SectorAtlas.slot(target.toString());
        if(slot>0){
            var atlas=plan.sencly.WorldAtlas.get(player.server);
            if(atlas==null||!atlas.active(slot)){event.setCanceled(true);FlightChart.tell(player,"unavailable");return;}
            if(atlas.slot(slot).system()==1&&!Research.isUnlocked(player,TECH_GRAVITY)){
                event.setCanceled(true);FlightChart.tell(player,"warp_locked");return;
            }
        }
        boolean offworld = slot>0||EXTERNAL_MOD_ID.equals(target.getNamespace())
            || StarspaceMath.STAR_SPACE_ID.equals(target.toString());
        if (!offworld || canEvacuateToSpace(player.serverLevel().dimension().location(), target)) return;
        if (!canDepart(player)) {
            event.setCanceled(true);
            FlightChart.tell(player,"need_flight");
        }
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
                    FlightChart.tell(player,"recovered");
                    return 1;
                }
                ctx.getSource().sendFailure(Component.translatable("flight.sencly.recover_hint"));
                return 0;
            })));
    }

    static void showPlayerChart(ServerPlayer player){FlightChart.open(player);}
    static boolean destinationLoaded(MinecraftServer server,String dimension){
        return server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(dimension)))!=null;
    }
    static void showFlightReadiness(ServerPlayer player){
        if(!player.isCreative()&&!canDepart(player)){FlightChart.tell(player,"need_flight");return;}
        var atlas=plan.sencly.WorldAtlas.get(player.server);
        if(atlas==null){FlightChart.tell(player,"invalid");return;}
        var dest=atlas.slot(FlightChart.target(player,atlas));
        if(!FlightChart.exists(player,dest)||!destinationLoaded(player.server,StarspaceMath.STAR_SPACE_ID)){
            FlightChart.tell(player,"unavailable");return;
        }
        FlightChart.tell(player,"ready",dest.code(),plan.sencly.SectorAtlas.cruiseCost(atlas.slot(0),dest)*2);
    }
    private int showAdmin(CommandSourceStack source,boolean init){
        var server=source.getServer();
        if(init)GalaxyData.usableFlightSeed(server).ifPresent(seed->plan.sencly.WorldAtlas.bind(server,seed));
        var atlas=plan.sencly.WorldAtlas.get(server);
        if(atlas==null){source.sendFailure(Component.translatable("flight.sencly.invalid"));return 0;}
        for(var body:atlas.planets()){
            var line=Component.literal(body.code()+" · ").append(Component.translatable(body.landscape().key()))
                .append(" · "+body.dimension()+" · "+body.kelvin()+" K · "+body.gravity()/1000.0+" g");
            source.sendSuccess(()->line,false);
        }
        return atlas.planets().size();
    }
}
