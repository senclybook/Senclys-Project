package plan.sencly;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import org.lwjgl.glfw.GLFW;
import plan.sencly.research.Research;
import plan.sencly.research.StudyOrders;
import static plan.sencly.Fixture.*;

/** Single-player playthrough with normal production, input handlers, queue packets and live snapshots. */
final class ResearchTrial {
    private static int phase, age;
    private static BlockPos pos;
    private static CompletableFuture<Boolean> pending;

    private static boolean server(Minecraft mc, Predicate<ServerPlayer> action) {
        if (pending == null) {
            var server = mc.getSingleplayerServer();
            require(server != null && !server.isPublished(), "private research world");
            pending = server.submit(() -> {
                try {
                    require(java.nio.file.Files.isSameFile(server.getWorldPath(LevelResource.ROOT),
                        Path.of("saves", ConsoleTrial.WORLD)), "unexpected research world");
                } catch (java.io.IOException missing) {
                    throw new java.io.UncheckedIOException(missing);
                }
                return action.test(server.getPlayerList().getPlayers().getFirst());
            });
            return false;
        }
        if (!pending.isDone()) return false;
        boolean result = pending.join();
        pending = null;
        return result;
    }

    private static MatrixManufacturer lab(ServerPlayer p) {
        return (MatrixManufacturer) p.serverLevel().getBlockEntity(pos);
    }

    private static void toggle(ServerPlayer p) {
        var level = p.serverLevel();
        var hit = new BlockHitResult(pos.getCenter(), Direction.WEST, pos, false);
        p.setShiftKeyDown(true);
        try {
            MatrixContent.LAB.get().useWithoutItem(level.getBlockState(pos), level, pos, p, hit);
        } finally {
            p.setShiftKeyDown(false);
        }
    }

    private static boolean start(ServerPlayer p) {
        var level = p.serverLevel();
        pos = p.blockPosition().above(4);
        require(level.isEmptyBlock(pos), "expected air at lab site");
        level.setBlockAndUpdate(pos, MatrixContent.LAB.get().defaultBlockState());
        var lab = lab(p);
        lab.bindResearchTeam(p);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        toggle(p);
        require(lab.manufacturing && !lab.formed && lab.receiveEnergy(9600, false) == 9600, "initial lab mode");
        int slot = 0;
        for (var input : StudyOrders.ALL.getFirst().inputs().entrySet()) {
            var stack = new ItemStack(MatrixManufacturer.item(input.getKey()), input.getValue() * 4);
            require(lab.canPlaceItemThroughFace(slot, stack, Direction.UP), "bench input");
            lab.setItem(slot++, stack);
        }
        return true;
    }

    private static boolean collect(ServerPlayer p) {
        var lab = lab(p);
        if (lab.getItem(8).getCount() < 16) return false;
        require(lab.getEnergyStored() == 0 && lab.getItem(8).is(Research.matrixItem(0)), "bench production balance");
        p.setItemInHand(InteractionHand.MAIN_HAND, lab.removeItem(8, 16));
        require(Research.hasPowerSample(p), "held first four batches");
        return true;
    }

    private static boolean changeMode(ServerPlayer p) {
        var held = p.getMainHandItem();
        require(held.getCount() == 16 && held.is(Research.matrixItem(0)), "queue must not debit backpack");
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        toggle(p);
        p.setItemInHand(InteractionHand.MAIN_HAND, held);
        require(!lab(p).manufacturing, "switch bench back to research");
        return true;
    }

    private static boolean feed(ServerPlayer p) {
        var level = p.serverLevel();
        var hit = new BlockHitResult(pos.getCenter(), Direction.WEST, pos, false);
        MatrixContent.LAB.get().useItemOn(p.getMainHandItem(), level.getBlockState(pos), level,
            pos, p, InteractionHand.MAIN_HAND, hit);
        require(p.getMainHandItem().isEmpty() && lab(p).getItem(0).getCount() == 16, "hand delivery");
        return true;
    }

    private static TeamTechNet.Snapshot view(Minecraft mc) throws ReflectiveOperationException {
        var field = TeamTechScreen.class.getDeclaredField("view");
        field.setAccessible(true);
        return (TeamTechNet.Snapshot) field.get(mc.screen);
    }

    private static void checkInfiniteFit(Minecraft mc) throws ReflectiveOperationException {
        var width = TeamTechScreen.class.getDeclaredMethod("expectedVpWidth");
        var zoom = TeamTechScreen.class.getDeclaredField("zoom");
        width.setAccessible(true);
        zoom.setAccessible(true);
        int span = TeamTechScreen.TreeLayout.INF_W + TeamTechScreen.TreeLayout.INF_COL_STEP;
        require(span * zoom.getFloat(mc.screen) <= (int) width.invoke(mc.screen),
            "both columns must fit beside the details drawer");
    }

    private static void advance() { phase++; age = 0; }
    private static void shot(String name) {
        ConsoleTrial.preview("research-" + name, 1, 1);
        advance();
    }

    static boolean tick(Minecraft mc) throws Exception {
        if (++age > 850) throw new AssertionError("research phase " + phase + " timed out");
        switch (phase) {
            case 0 -> { if (server(mc, ResearchTrial::start)) advance(); }
            case 1 -> { if (age > 420 && server(mc, ResearchTrial::collect)) advance(); }
            case 2 -> {
                if (age < 28) break;
                require(TeamTechScreen.OPEN.matches(GLFW.GLFW_KEY_T, 0), "T mapping");
                KeyMapping.click(TeamTechScreen.OPEN.getKey());
                advance();
            }
            case 3 -> {
                if (!(mc.screen instanceof TeamTechScreen) || age < 24) break;
                var n = view(mc).nodes().getFirst();
                require(n.ready() && n.id().equals("energy") && n.req()[0] == 16, "first project");
                shot("ready");
            }
            case 4 -> {
                require(mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0), "queue selected project");
                advance();
            }
            case 5 -> {
                var v = view(mc);
                if (age > 52 && v.nodes().getFirst().active() && v.onlineLabs() == 0) shot("mode");
            }
            case 6 -> { if (server(mc, ResearchTrial::changeMode)) advance(); }
            case 7 -> {
                var v = view(mc);
                if (age > 20 && v.onlineLabs() == 1 && v.poweredLabs() == 0) shot("power");
            }
            case 8 -> { if (server(mc, p -> lab(p).receiveEnergy(9600, false) == 9600)) advance(); }
            case 9 -> {
                var v = view(mc);
                if (age > 20 && v.poweredLabs() == 1 && v.waitingMatrixMask() == 1) shot("supply");
            }
            case 10 -> { if (server(mc, ResearchTrial::feed)) advance(); }
            case 11 -> {
                var v = view(mc);
                if (v.activeLabs() == 1 && v.nodes().getFirst().progressPermille() >= 230) {
                    require(v.colorRateTenths()[0] == 400 && v.activeEtaSeconds() > 0, "bench ETA and rate");
                    shot("running");
                }
            }
            case 12 -> {
                if (view(mc).nodes().getFirst().done()) shot("complete");
            }
            case 13 -> {
                if (!server(mc, p -> {
                    var lab = lab(p);
                    require(lab.getEnergyStored() == 0 && lab.isEmpty() && Research.isUnlocked(p, "energy"),
                        "four production batches plus single research debit");
                    var stack = new ItemStack(Research.matrixItem(0), 64);
                    require(lab.insertMatrixHand(stack) == 64 && stack.isEmpty(), "first color fills one slot");
                    var extra = new ItemStack(Research.matrixItem(0), 4);
                    require(lab.insertMatrixHand(extra) == 0 && extra.getCount() == 4, "overflow kept in hand");
                    var red = new ItemStack(Research.matrixItem(1), 4);
                    require(lab.canPlaceItemThroughFace(1, red, Direction.WEST), "next color fits from a belt");
                    return true;
                })) break;
                pass("Science: four real bench batches, T and Enter, mode/power/input, 16 matrices, 19200 FE, belt space");
                advance();
            }
            case 14 -> {
                // Only after proving the fresh start, grant prerequisites for a six-row
                // layout check. Use the normal server queue and downstream UI packet.
                if (server(mc, p -> {
                    plan.sencly.research.TeamSeed.prepare(p.serverLevel(), Research.teamId(p),
                        "universe_matrix", "parallel_lab");
                    require("tech.sencly.started".equals(Research.queueTarget(p, "artificial_star", false)),
                        "start six-color project");
                    lab(p).receiveEnergy(32000, false);
                    TeamTechNet.open(p);
                    return true;
                })) advance();
            }
            case 15 -> {
                var v = view(mc);
                if (age < 30 || v.waitingMatrixMask() != 62) break;
                require(v.nodes().stream().anyMatch(n -> n.id().equals("artificial_star") && n.active()
                    && n.deepSpace() == 144 && n.power() == 1600), "late-project cost snapshot");
                shot("six-colors");
            }
            case 16 -> {
                var window = mc.getWindow();
                window.setWidth(1440);
                window.setHeight(900);
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
                advance();
            }
            case 17 -> {
                if (age < 24) break;
                require(mc.screen.width == 480 && mc.screen.height == 300, "scale 3 science layout");
                shot("six-colors-scale3");
            }
            case 18, 20 -> {
                require(mc.screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0), "change research tab");
                advance();
            }
            case 19 -> { if (age >= 24) shot("perks"); }
            case 21 -> {
                if (age < 24) break;
                var tracks = view(mc).nodes().stream().filter(TeamTechNet.Node::infinite).toList();
                require(tracks.size() == 4 && tracks.stream().allMatch(n -> n.ready() && n.deepSpace() == 80),
                    "first infinite costs");
                checkInfiniteFit(mc);
                shot("infinite");
            }
            case 22 -> {
                mc.getWindow().setWidth(1120);
                mc.getWindow().setHeight(684);
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
                advance();
            }
            case 23 -> {
                if (age < 20) break;
                require(mc.screen.width == 560 && mc.screen.height == 342, "scale 2 science layout");
                checkInfiniteFit(mc);
                shot("infinite-scale2");
            }
            case 24 -> {
                pass("Science: late fixture, mixed supply, six-color costs, perks and four infinite tracks");
                return true;
            }
            default -> throw new AssertionError("bad research phase");
        }
        return false;
    }
}
