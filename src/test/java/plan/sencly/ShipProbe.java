package plan.sencly;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import plan.sencly.stellaris.StarshipEntity;

/** Live integrated-client probe: spawn ship, screenshot it, board via interact, press W and verify real input moves it. */
@EventBusSubscriber(modid = "sencly")
public final class ShipProbe {
    static boolean launched, spawned, boarded, shot;
    static volatile boolean done;
    static int menuWait, tick, phaseTicks, doneDelay;
    static StarshipEntity ship;
    static ServerPlayer pilot;
    static BlockPos startPos, afterW, afterUp;
    static final StringBuilder report = new StringBuilder();
    static volatile boolean holdForward, holdJump;
    static boolean clientBoardedLogged;
    static volatile boolean clientReady;
    static int readyFrames;
    static boolean sawOpening, cockpitShot;

    @SubscribeEvent public static void client(ClientTickEvent.Post e) {
        if (!Boolean.getBoolean("sencly.shipprobe")) return;
        Minecraft mc = Minecraft.getInstance();
        if (done) {
            mc.options.keyUp.setDown(false);
            mc.options.keyJump.setDown(false);
            if (++doneDelay >= 60) mc.stop();
            return;
        }
        if (mc.level != null && mc.player != null && mc.screen == null && mc.getOverlay() == null) {
            if (plan.sencly.arrival.Opening.elapsed() >= 0) {
                sawOpening = true;
                plan.sencly.arrival.OpeningCue.pending = true;
                plan.sencly.arrival.Opening.key(new net.neoforged.neoforge.client.event.InputEvent.Key(87, 0, 1, 0));
            } else if (sawOpening && !plan.sencly.arrival.OpeningCue.pending) {
                if (++readyFrames >= 20) clientReady = true;
            }
        }
        if (!launched && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
            if (++menuWait < 16) return;
            launched = true;
            var settings = new LevelSettings("ShipProbe", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("ShipProbe", settings, new WorldOptions(5150L, false, false),
                WorldPresets::createNormalWorldDimensions, mc.screen);
        }
        mc.options.keyUp.setDown(holdForward);
        mc.options.keyJump.setDown(holdJump);
        if (holdForward && mc.player != null && mc.player.getVehicle() instanceof StarshipEntity && !clientBoardedLogged) {
            clientBoardedLogged = true;
            System.out.println("[SHIPPROBE] client sees vehicle=" + mc.player.getVehicle());
            report.append("client_vehicle=").append(mc.player.getVehicle()).append('\n');
        }
        if (boarded && !cockpitShot && mc.player != null && mc.player.getVehicle() instanceof StarshipEntity
                && mc.screen == null && phaseTicks >= 90) {
            cockpitShot = true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory, "shipprobe_cockpit.png", mc.getMainRenderTarget(), c -> {});
        }
        if (spawned && !shot && mc.level != null && mc.player != null && mc.screen == null && mc.getOverlay() == null
                && phaseTicks >= 70) {
            shot = true;
            System.out.println("[SHIPPROBE] client shot player=" + mc.player.position() + " onGround=" + mc.player.onGround()
                + " below=" + mc.level.getBlockState(mc.player.blockPosition().below()) + " yaw=" + mc.player.getYRot()
                + " pitch=" + mc.player.getXRot() + " cam=" + mc.gameRenderer.getMainCamera().getPosition());
            net.minecraft.client.Screenshot.grab(mc.gameDirectory, "shipprobe_view.png", mc.getMainRenderTarget(), c -> {});
        }
    }

    @SubscribeEvent public static void server(ServerTickEvent.Post e) {
        if (!Boolean.getBoolean("sencly.shipprobe") || done) return;
        MinecraftServerHolder.server = e.getServer();
        ServerLevel l = e.getServer().overworld();
        var players = e.getServer().getPlayerList().getPlayers();
        if (players.isEmpty()) return;
        if (!clientReady) return;
        if (++tick < 20) return;
        ServerPlayer sp = players.getFirst();
        if (!spawned) {
            spawned = true;
            pilot = sp;
            for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 2; cz++) l.setChunkForced(cx, cz, true);
            for (int x = -12; x <= 12; x++) for (int z = -4; z <= 22; z++)
                l.setBlockAndUpdate(new BlockPos(x, 199, z), Blocks.POLISHED_ANDESITE.defaultBlockState());
            for (int x = -12; x <= 12; x++) for (int z = -4; z <= 22; z++) for (int y = 200; y <= 210; y++)
                l.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
            sp.teleportTo(l, 0.5, 200.0, 0.5, 0f, 8f);
            sp.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ship = new StarshipEntity(l, 0.5, 200.05, 10.5, 180.0f, 7777);
            l.addFreshEntity(ship);
            report.append("spawned=").append(ship.position()).append(" bbox=").append(ship.getBoundingBox())
                .append(" floor=").append(l.getBlockState(new BlockPos(0, 199, 0))).append('\n');
            note("spawned at " + ship.position() + " floor=" + l.getBlockState(new BlockPos(0, 199, 0)) + " player=" + sp.position());
            return;
        }
        phaseTicks++;
        if (!boarded && phaseTicks >= 85) {
            var res = ship.interact(sp, InteractionHand.MAIN_HAND);
            boarded = sp.getVehicle() == ship;
            report.append("interact=").append(res).append(" boarded=").append(boarded)
                .append(" vehicle=").append(sp.getVehicle()).append('\n');
            note("interact -> " + res + " boarded=" + boarded);
            if (boarded) { startPos = ship.blockPosition(); holdForward = true;
                System.out.println("[SHIPPROBE] server board player=" + sp.position() + " onGround=" + sp.onGround() + " riding=" + (sp.getVehicle() == ship)); }
            return;
        }
        if (boarded) {
            if (afterW == null && phaseTicks >= 215) {
                holdForward = false;
                afterW = ship.blockPosition();
                report.append("after_W=").append(ship.position()).append(" start=").append(startPos)
                    .append(" moved=").append(ship.position().distanceTo(new net.minecraft.world.phys.Vec3(0.5, 200.0, 10.5)))
                    .append(" speed=").append(ship.getDisplaySpeed()).append(" still_riding=").append(sp.getVehicle() == ship).append('\n');
                note("after 130 ticks W: pos=" + ship.position() + " speed=" + ship.getDisplaySpeed() + " riding=" + (sp.getVehicle() == ship));
                holdJump = true;
            }
            if (afterW != null && afterUp == null && phaseTicks >= 275) {
                holdJump = false;
                afterUp = ship.blockPosition();
                report.append("after_Space=").append(ship.position()).append(" riding=").append(sp.getVehicle() == ship).append('\n');
                note("after 60 ticks Space: pos=" + ship.position() + " riding=" + (sp.getVehicle() == ship));
                holdForward = false; holdJump = false;
                try { Files.writeString(Path.of("SHIPPROBE_DONE"), report.toString()); } catch (Exception ignore) {}
                done = true;
            }
        } else if (phaseTicks > 400) {
            try { Files.writeString(Path.of("SHIPPROBE_DONE"), report + "BOARD_FAILED\n"); } catch (Exception ignore) {}
            done = true;
        }
    }

    static final class MinecraftServerHolder { static net.minecraft.server.MinecraftServer server; }
    static void note(String s) { System.out.println("[SHIPPROBE] " + s); }
}
