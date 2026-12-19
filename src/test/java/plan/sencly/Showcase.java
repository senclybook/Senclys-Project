package plan.sencly;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;

/** One-shot generator for the PCL showcase test map: builds one of everything and saves the world. */
@EventBusSubscriber(modid = "sencly")
public final class Showcase {
    static final String WORLD_NAME = "Sencly全内容测试场";
    static final int BASE_Y = 200;
    static boolean launched, built, wroteDone, shot, orderShot;
    static volatile boolean done;
    static int menuWait, tick, doneDelay, settleTicks;
    static String summary = "";
    static final StringBuilder report = new StringBuilder();

    @SubscribeEvent public static void client(ClientTickEvent.Post e) {
        if (!Boolean.getBoolean("sencly.showcase")) return;
        Minecraft mc = Minecraft.getInstance();
        if (done) {
            if (++doneDelay >= 80) mc.stop();
            return;
        }
        if (mc.screen instanceof WorksScreen && !orderShot && settleTicks>=60) {
            orderShot=true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"fabricator.png",mc.getMainRenderTarget(),c->{});
        }
        if (built && !shot && settleTicks >= 20 && mc.level != null && mc.player != null && mc.screen == null) {
            shot = true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory, "showcase.png", mc.getMainRenderTarget(), c -> {});
        }
        if (mc.screen instanceof ConfirmScreen cs && mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen) {
            var btns = cs.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.Button)
                .map(c -> (net.minecraft.client.gui.components.Button) c).toList();
            if (btns.size() >= 2) btns.get(1).onPress();
            return;
        }
        if (!launched && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
            if (++menuWait < 16) return;
            launched = true;
            var settings = new LevelSettings(WORLD_NAME, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(WORLD_NAME, settings, new WorldOptions(20261218L, false, false),
                WorldPresets::createNormalWorldDimensions, mc.screen);
        }
    }

    @SubscribeEvent public static void server(ServerTickEvent.Post e) {
        if (!Boolean.getBoolean("sencly.showcase") || done) return;
        MinecraftServer server = e.getServer();
        ServerLevel level = server.overworld();
        var players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) return;
        if (built) {
            settleTicks++;
            var player=players.getFirst();
            if(settleTicks==35) {
                BlockPos origin=new BlockPos(5,BASE_Y,24);
                player.teleportTo(level,5.5,BASE_Y,21.5,0,0);
                var furnace=(Fabricator)level.getBlockEntity(origin);
                furnace.bindIfNeeded(player);
                var recipe=Fabricator.recipes(level,0).getFirst().value();
                for(int slot=0;slot<recipe.inputs().size();slot++) furnace.setItem(slot,recipe.inputs().get(slot).copy());
                for(int i=0;i<14;i++) furnace.receiveMultiblockEnergy(1000,false);
                player.openMenu(furnace);
            }
            if(settleTicks==100) {
                player.closeContainer();
                player.teleportTo(level,0.5,BASE_Y,-41.5,0,8);
            }
            if(settleTicks<120) return;
            if (!wroteDone) {
                try {
                    Files.writeString(Path.of("SHOWCASE_DONE"), report.toString());
                } catch (Exception ex) { ex.printStackTrace(); }
                wroteDone = true;
                done = true;
            }
            return;
        }
        if (++tick < 80) return;
        built = true;
        try {
            buildAll(server, level, players.getFirst());
            report.append("WORLD=").append(WORLD_NAME).append('\n');
            report.append("OK\n");
        } catch (Throwable t) {
            t.printStackTrace();
            report.append("FAIL=").append(t).append('\n');
            try { Files.writeString(Path.of("SHOWCASE_DONE"), report.toString()); } catch (Exception ignore) {}
            wroteDone = true;
            done = true;
        }
    }

    static void note(String line) { report.append(line).append('\n'); System.out.println("[SHOWCASE] " + line); }

    static BlockPos local(BlockPos origin, int lx, int ly, int lz) {
        return MultiblockHost.toBlockPos(MultiblockBlueprint.Facing.NORTH.toWorld(MultiblockHost.toPos(origin), lx, ly, lz));
    }

    static void placeBlock(ServerLevel l, BlockPos p, Block b) { l.setBlockAndUpdate(p, b.defaultBlockState()); }

    static void buildAll(MinecraftServer server, ServerLevel l, ServerPlayer sp) {
        // Force-load the showcase chunks so all blocks are built and saved even if the player is still moving.
        for (int cx = -4; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++) l.setChunkForced(cx, cz, true);
        // Large polished floor with dark border.
        for (int x = -52; x <= 52; x++) {
            for (int z = -46; z <= 42; z++) {
                Block b = (Math.abs(x) == 52 || z == -46 || z == 42) ? Blocks.POLISHED_DEEPSLATE : Blocks.POLISHED_ANDESITE;
                placeBlock(l, new BlockPos(x, BASE_Y - 1, z), b);
            }
        }
        note("floor=105x89 polished platform");

        // ---- 1) Multiblock showcase: all 10 blueprint types, including tier-4 stacks and tier-1 examples.
        int formed = 0;
        formed += buildMultiblock(l, new BlockPos(-40, BASE_Y, 8), MultiblockBlueprint.MATRIX_TOWER, 4, true);
        formed += buildMultiblock(l, new BlockPos(-31, BASE_Y, 8), MultiblockBlueprint.MATRIX_TOWER, 1, true);
        formed += buildMultiblock(l, new BlockPos(-16, BASE_Y, 8), MultiblockBlueprint.CHEMICAL_TOWER, 4, true);
        formed += buildMultiblock(l, new BlockPos(-5, BASE_Y, 8), MultiblockBlueprint.CHEMICAL_TOWER, 1, true);
        formed += buildMultiblock(l, new BlockPos(8, BASE_Y, 8), MultiblockBlueprint.PLANETARY_TOWER, 1, true);
        formed += buildMultiblock(l, new BlockPos(26, BASE_Y, 8), MultiblockBlueprint.INTERSTELLAR_TOWER, 1, true);
        formed += buildMultiblock(l, new BlockPos(-38, BASE_Y, 24), MultiblockBlueprint.RAIL_EJECTOR, 1, true);
        formed += buildMultiblock(l, new BlockPos(-22, BASE_Y, 24), MultiblockBlueprint.RAY_RECEIVER, 1, true);
        formed += buildMultiblock(l, new BlockPos(-8, BASE_Y, 24), MultiblockBlueprint.VERTICAL_SILO, 1, true);
        formed += buildMultiblock(l, new BlockPos(5, BASE_Y, 24), MultiblockBlueprint.INDUCTION_FURNACE, 1, false);
        formed += buildMultiblock(l, new BlockPos(16, BASE_Y, 24), MultiblockBlueprint.LITHOGRAPHY_ARRAY, 1, false);
        formed += buildMultiblock(l, new BlockPos(29, BASE_Y, 24), MultiblockBlueprint.ORBITAL_LINE, 1, false);
        note("multiblocks_formed=" + formed + "/12 (Matrix T4+T1, Chemical T4+T1, PLS, ILS, Rail Ejector, Ray Receiver, Vertical Silo, Furnace, Cleanroom, Orbital Line)");
        if (formed != 12) throw new AssertionError("Only formed " + formed + "/12 multiblocks");

        // Preload Dyson test modules: sails in ejector, rockets in silo, lens in receiver.
        if (l.getBlockEntity(new BlockPos(-38, BASE_Y, 24)) instanceof DysonSwarm.EjectorBE eb) {
            eb.setItem(0, new ItemStack(DysonSwarm.SOLAR_SAIL.get(), 64));
            eb.setChanged();
        }
        if (l.getBlockEntity(new BlockPos(-8, BASE_Y, 24)) instanceof DysonSwarm.SiloBE sb) {
            sb.setItem(0, new ItemStack(DysonSwarm.CARRIER_ROCKET.get(), 64));
            sb.setChanged();
        }
        if (l.getBlockEntity(new BlockPos(-22, BASE_Y, 24)) instanceof DysonSwarm.ReceiverBE rb) {
            rb.setItem(0, new ItemStack(DysonSwarm.GRAVITON_LENS.get(), 8));
            rb.setChanged();
        }

        // ---- 2) Block gallery: EVERY registered block item from sencly & sencly_stellaris.
        List<Item> allItems = new ArrayList<>();
        List<Block> allBlocks = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            String ns = id.getNamespace();
            if (!(ns.equals("sencly") || ns.equals("sencly_stellaris")) || item == Items.AIR) continue;
            allItems.add(item);
            if (item instanceof BlockItem bi) allBlocks.add(bi.getBlock());
        }
        allItems.sort(Comparator.comparing(i -> BuiltInRegistries.ITEM.getKey(i).toString()));
        allBlocks.sort(Comparator.comparing(b -> BuiltInRegistries.BLOCK.getKey(b).toString()));
        int bx0 = -44, bz0 = -22, bcols = 23, step = 4;
        int blockCount = 0;
        for (int i = 0; i < allBlocks.size(); i++) {
            int col = i % bcols, row = i / bcols;
            BlockPos p = new BlockPos(bx0 + col * step, BASE_Y, bz0 - row * step);
            placeBlock(l, p, allBlocks.get(i));
            blockCount++;
        }
        note("block_gallery=" + blockCount + " blocks (every sencly / sencly_stellaris block item)");

        // ---- 3) Item museum: chests with every sencly / sencly_stellaris item (full stacks where stackable).
        int perChest = 27, chests = 0, placedItems = 0;
        int colsPerRow = 8;
        for (int i = 0; i < allItems.size(); i += perChest) {
            int row = i / perChest;
            int cx = row % colsPerRow, cy = row / colsPerRow;
            BlockPos cp = new BlockPos(-35 + cx * 10, BASE_Y, -37 - cy * 4);
            placeBlock(l, cp, Blocks.CHEST);
            if (l.getBlockEntity(cp) instanceof ChestBlockEntity chest) {
                for (int s = 0; s < perChest && i + s < allItems.size(); s++) {
                    Item it = allItems.get(i + s);
                    int count = it.getDefaultInstance().getMaxStackSize() > 1 ? 64 : 1;
                    chest.setItem(s, new ItemStack(it, count));
                    placedItems++;
                }
                chest.setChanged();
            }
            chests++;
        }
        note("item_museum=" + placedItems + " item stacks in " + chests + " chests (all sencly / sencly_stellaris items)");

        // ---- 4) Player setup: creative peaceful world, all tech unlocked, key starter tools + fueled starship.
        sp.setGameMode(GameType.CREATIVE);
        plan.sencly.research.Research.unlockTree(sp, false);
        for (var node:plan.sencly.research.ResearchTree.NODES.values()) {
            if (plan.sencly.research.Research.isUnlocked(sp,node.id())) continue;
            var cost=node.cost();
            int[] amounts={cost.power(),cost.material(),cost.fabrication(),cost.routing(),cost.orbital()};
            String[] colors={"blue","red","yellow","purple","green"};
            for(int i=0;i<colors.length;i++) for(int left=amounts[i];left>0;left-=64)
                sp.getInventory().add(new ItemStack(MatrixManufacturer.item("sencly:matrix_"+colors[i]),Math.min(left,64)));
            if (!plan.sencly.research.Research.research(sp,node.id())) throw new AssertionError(node.id());
        }
        note("tech_tree=unlocked_all");
        int refits=0;
        for(var r:l.getRecipeManager().getRecipes())
            if(r.id().getNamespace().equals("sencly") && r.id().getPath().startsWith("refit_")) refits++;
        if(refits!=25) throw new AssertionError("refits="+refits);
        note("refit_recipes="+refits);
        String[] kit = {"sencly:terminal", "sencly:structure_projector", "sencly:extractor", "sencly:visor",
            "sencly:jetpack", "sencly:solar_sail", "sencly:graviton_lens", "sencly:carrier_rocket", "sencly:deep_space_data"};
        for (int i = 0; i < kit.length; i++) {
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(kit[i]));
            if (it != Items.AIR) sp.getInventory().setItem(i, new ItemStack(it, it.getDefaultInstance().getMaxStackSize() > 1 ? 64 : 1));
        }
        var starshipItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse("sencly_stellaris:starship"));
        if (starshipItem != Items.AIR) {
            try { sp.getInventory().setItem(9, plan.sencly.stellaris.StarshipItem.createWithFuel(7777)); }
            catch (Throwable t) {
                sp.getInventory().setItem(9, new ItemStack(starshipItem));
                note("starship_fuel_warn=" + t);
            }
        }
        // Put a spare energy cell and matrices in the hotbar for quick testing.
        String[] extras = {"sencly:energy_cell", "sencly:power_data", "sencly:material_data", "sencly:fabrication_data", "sencly:routing_data", "sencly:orbital_data", "sencly:antimatter"};
        int slot = 10;
        for (String id : extras) {
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
            if (it != Items.AIR && slot < 36) sp.getInventory().setItem(slot++, new ItemStack(it, it.getDefaultInstance().getMaxStackSize() > 1 ? 64 : 1));
        }
        l.setDayTime(6000L);
        try { l.setWeatherParameters(6000000, 0, false, false); } catch (Throwable ignore) {}
        sp.teleportTo(l, 0.5, BASE_Y, -41.5, 0.0f, 8.0f);
        l.setDefaultSpawnPos(new BlockPos(0, BASE_Y, -41), 0.0f);
        sp.sendSystemMessage(Component.literal("§b欢迎来到 Sencly 全内容测试场§r：中间展区有全部 10 种多方块（含矩阵/化工 4 层堆叠样机），北侧是全部方块展台与全物品博物馆箱子；科技树已全部解锁，背包里备好了终端/投影仪/工具/加满燃料的星舰。"));
        note("player=creative+peaceful, tech unlocked, starter kit + fueled starship, spawn (0,200,-41)");
        // Release the forced chunk tickets; the save will still keep the built chunks.
        for (int cx = -4; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++) l.setChunkForced(cx, cz, false);
    }

    static int buildMultiblock(ServerLevel l, BlockPos origin, MultiblockBlueprint bp, int tiers, boolean withHatches) {
        var all = bp.slotsForTiers(tiers);
        List<MultiblockBlueprint.Slot> hatchSlots = new ArrayList<>();
        if (withHatches) {
            for (var s : all) {
                if (s.role() == MultiblockBlueprint.Role.AIR || s.role() == MultiblockBlueprint.Role.CONTROLLER) continue;
                if (s.preferredBlockId().equals("minecraft:air") || s.preferredBlockId().equals(bp.controllerId())) continue;
                hatchSlots.add(s);
                if (hatchSlots.size() == 2) break;
            }
        }
        for (var s : all) {
            BlockPos wp = local(origin, s.lx(), s.ly(), s.lz());
            String id = s.preferredBlockId();
            if (withHatches && hatchSlots.size() == 2) {
                if (s.lx() == hatchSlots.get(0).lx() && s.ly() == hatchSlots.get(0).ly() && s.lz() == hatchSlots.get(0).lz())
                    id = "sencly:transit_power_inlet";
                else if (s.lx() == hatchSlots.get(1).lx() && s.ly() == hatchSlots.get(1).ly() && s.lz() == hatchSlots.get(1).lz())
                    id = "sencly:item_hatch";
            }
            Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
            placeBlock(l, wp, b);
        }
        if (l.getBlockEntity(origin) instanceof MultiblockHost host) {
            var res = host.checkAndUpdate(l);
            if (!res.formed()) {
                note("FORM_FAIL " + bp.id() + " tiers=" + tiers + " at " + origin + " bad=" + res.mismatches().size()
                    + " first=" + (res.mismatches().isEmpty() ? "none" : res.mismatches().get(0)));
                return 0;
            }
            note("FORM_OK " + bp.id() + " tiers=" + tiers + " at " + origin + " hatches=" + res.energyHatches().size() + "/" + res.itemHatches().size());
            return 1;
        }
        note("FORM_FAIL_NO_BE " + bp.id() + " at " + origin);
        return 0;
    }
}
