package plan.sencly.research;

import static plan.sencly.Words.tr;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import static plan.sencly.research.ResearchTree.*;

public final class Research extends SavedData {
    private static final String KEY = "sencly_research";
    /** One color channel keeps up with one production tower making the fastest matrix. */
    public static final int TICKS_PER_MATRIX = 15;
    public static final int WORK_UNIT = TICKS_PER_MATRIX * 200;
    public static final List<ResourceLocation> MATRICES = List.of(
        ResourceLocation.parse("sencly:power_data"),
        ResourceLocation.parse("sencly:material_data"),
        ResourceLocation.parse("sencly:fabrication_data"),
        ResourceLocation.parse("sencly:routing_data"),
        ResourceLocation.parse("sencly:orbital_data"),
        ResourceLocation.parse("sencly:deep_space_data"));
    private final Set<String> known = new TreeSet<>();
    private boolean valid = true;
    private Research() {}

    private static final int[] BASE_RATES = MATRICES.stream().mapToInt(key -> StudyOrders.ALL.stream()
        .filter(order -> order.product().equals(key.toString())).findFirst().orElseThrow().perMinuteTenths()).toArray();

    public static int baselineRateTenths(int index) { return BASE_RATES[index]; }

    public static int matrixIndex(Item item) {
        if (item == null) return -1;
        return MATRICES.indexOf(BuiltInRegistries.ITEM.getKey(item));
    }

    public static Item matrixItem(int index) {
        if (index < 0 || index >= MATRICES.size()) return null;
        return BuiltInRegistries.ITEM.getOptional(MATRICES.get(index)).orElse(null);
    }

    public static int queueCapacity(Set<String> known) {
        return known.contains("parallel_lab") ? 8 : 3;
    }

    public static void initialize(IEventBus bus) {
        DeferredRegister<RecipeSerializer<?>> types = DeferredRegister.create(Registries.RECIPE_SERIALIZER, "sencly");
        types.register("research_shaped", () -> ResearchShaped.SERIALIZER);
        types.register("assembly", () -> plan.sencly.AssemblyRecipe.SERIALIZER);
        types.register("process",()->plan.sencly.ProcessRecipe.SERIALIZER);
        types.register("fabrication", () -> plan.sencly.FabricationRecipe.SERIALIZER);
        types.register(bus);
        DeferredRegister<net.minecraft.world.item.crafting.RecipeType<?>> machines =
            DeferredRegister.create(Registries.RECIPE_TYPE, "sencly");
        machines.register("assembly", () -> plan.sencly.AssemblyRecipe.TYPE);
        machines.register("process",()->plan.sencly.ProcessRecipe.TYPE);
        machines.register("fabrication", () -> plan.sencly.FabricationRecipe.TYPE);
        machines.register(bus);
        NeoForge.EVENT_BUS.addListener(Research::commands);
        NeoForge.EVENT_BUS.addListener(Research::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(ProcessAccess::onPlace);
        TeamScope.init();
    }

    private static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (!p.isAlive() || p.isSpectator() || isTreeUnlocked(p)) return;
        if (hasPowerSample(p)) unlockTree(p, true);
    }

    public static boolean hasPowerSample(ServerPlayer p) {
        Item sample = BuiltInRegistries.ITEM.getOptional(MATRICES.getFirst()).orElse(null);
        if (sample == null) return false;
        var inv = p.getInventory();
        for (var section : List.of(inv.items, inv.offhand))
            for (var stack : section)
                if (!stack.isEmpty() && stack.is(sample)) return true;
        return false;
    }

    public static boolean isTreeUnlocked(ServerPlayer p) {
        UUID key = teamId(p);
        var state = ledger(p);
        return key != null && state != null && state.entry(key).treeUnlocked;
    }

    public static boolean unlockTree(ServerPlayer p, boolean announce) {
        UUID key = teamId(p);
        var state = ledger(p);
        if (key == null || state == null) return false;
        var entry = state.entry(key);
        if (entry.treeUnlocked) return false;
        // A teammate may hand over the first batch before the quest book reaches this task.
        if (hasPowerSample(p)) entry.facts.add("power_data");
        entry.treeUnlocked = true;
        state.setDirty();
        if (announce) {
            var server = p.serverLevel().getServer();
            var banner = tr("tech.banner",Component.keybind("key.sencly.tech_tree"));
            for (var member : server.getPlayerList().getPlayers()) {
                if (key.equals(teamId(member))) {
                    member.sendSystemMessage(banner);
                    member.displayClientMessage(tr("tech.start",Component.keybind("key.sencly.tech_tree")),true);
                    member.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.0f);
                }
            }
        }
        return true;
    }

    public static boolean canSubmit(ServerPlayer p) {
        return isTreeUnlocked(p) || nearLab(p);
    }

    /** Commands can arrive before the next one-second inventory poll. Match the GUI open path. */
    public static boolean prepareSubmission(ServerPlayer p) {
        if (!p.serverLevel().getServer().isSameThread() || !p.isAlive() || p.isSpectator()) return false;
        if (!isTreeUnlocked(p) && hasPowerSample(p)) unlockTree(p, true);
        return canSubmit(p);
    }

    private static void commands(RegisterCommandsEvent e) {
        Command<CommandSourceStack> list = ctx ->
            show(ctx.getSource().getPlayerOrException());
        e.getDispatcher().register(Commands.literal("sencly").then(Commands.literal("research")
            .executes(list).then(Commands.literal("list").executes(list)).then(Commands.literal("status").executes(list))
            .then(Commands.literal("import_legacy").requires(src -> src.hasPermission(2))
                .executes(ctx -> adopt(ctx.getSource().getPlayerOrException())))
            .then(Commands.literal("rebind_assembler").requires(src -> src.hasPermission(2))
                .executes(ctx -> {
                    var operator = ctx.getSource().getPlayerOrException();
                    return plan.sencly.Sencly.rebindTargetAssembler(operator, operator);
                })
                .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                    .executes(ctx -> plan.sencly.Sencly.rebindTargetAssembler(ctx.getSource().getPlayerOrException(),
                        net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player")))))
            .then(Commands.literal("rebind_lab").requires(src -> src.hasPermission(2))
                .executes(ctx -> {
                    var operator = ctx.getSource().getPlayerOrException();
                    return plan.sencly.MatrixContent.rebindTargetLab(operator, operator);
                })
                .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                    .executes(ctx -> plan.sencly.MatrixContent.rebindTargetLab(ctx.getSource().getPlayerOrException(),
                        net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player")))))
            .then(Commands.literal("unlock_tree").requires(src -> src.hasPermission(2))
                .executes(ctx -> unlockTree(ctx.getSource().getPlayerOrException(), true) ? 1 : 0))
            .then(Commands.literal("unlock").then(Commands.argument("id", StringArgumentType.word())
                .suggests((ctx,builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(NODES.keySet(), builder))
                .executes(ctx -> research(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx,"id")) ? 1 : 0)))
            .then(Commands.literal("infinite").then(Commands.argument("track", StringArgumentType.word())
                .suggests((ctx,builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                    InfiniteTech.all().stream().map(t -> t.id), builder))
                .executes(ctx -> upgradeInfinite(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx,"track")) ? 1 : 0)))));
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        if (!valid) throw new IllegalStateException("Invalid research file");
        var ids = new ListTag();
        for (var id : known) ids.add(StringTag.valueOf(id));
        tag.putInt("Version", 1);
        tag.put("Known", ids);
        return tag;
    }
    private static Research read(CompoundTag tag, HolderLookup.Provider lookup) {
        var data = new Research();
        data.valid = tag.getInt("Version") == 1 && tag.get("Known") instanceof ListTag;
        if (data.valid) for (var id : (ListTag)tag.get("Known")) {
            if (!(id instanceof StringTag)) { data.valid = false; break; }
            data.known.add(id.getAsString());
        }
        if (data.valid) importPrerequisites(data.known);
        for (var node : NODES.values())
            if (data.known.contains(node.id()) && !data.known.containsAll(node.parents())) data.valid = false;
        return data;
    }
    private static Research data(MinecraftServer server) {
        if (!server.isSameThread()) return null;
        var storage = server.overworld().getDataStorage();
        var data = storage.get(new Factory<>(Research::new, Research::read), KEY);
        if (data == null) {
            var file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(KEY + ".dat");
            if (!Files.notExists(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return null;
            data = new Research();
            storage.set(KEY, data);
        }
        return data.valid ? data : null;
    }
    private static TeamProgress ledger(ServerPlayer p) {
        return ledger(p.serverLevel().getServer());
    }

    /** Read a machine owner's persisted team without requiring a player to be online. */
    public static boolean isTeamUnlocked(ServerLevel level, UUID key, String id) {
        if (key == null || !NODES.containsKey(id)) return false;
        var state = ledger(level.getServer());
        var entry = state == null ? null : state.teams.get(key);
        return entry != null && entry.known.contains(id);
    }

    private static TeamProgress ledger(MinecraftServer server) {
        if (!server.isSameThread()) return null;
        String key = "sencly_team_tech";
        var storage = server.overworld().getDataStorage();
        var data = storage.get(new Factory<>(TeamProgress::new, TeamProgress::read), key);
        if (data == null) {
            var file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(key + ".dat");
            if (!Files.notExists(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return null;
            data = new TeamProgress();
            storage.set(key, data);
        }
        return data.valid ? data : null;
    }

    private static int adopt(ServerPlayer p) {
        UUID key = teamId(p);
        var state = ledger(p);
        var old = data(p.serverLevel().getServer());
        if (key == null || state == null || old == null || !state.adopt(key, old.known)) {
            tell(p,tr("tech.no_legacy"));
            return 0;
        }
        refreshTeamCrafting(p.serverLevel().getServer(), key);
        tell(p,tr("tech.imported",teamName(p)));
        return 1;
    }

    private static void refreshTeamCrafting(MinecraftServer server, UUID key) {
        for (var member : server.getPlayerList().getPlayers()) {
            if (key.equals(teamId(member)) && member.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu menu) {
                menu.slotsChanged(menu.getSlot(1).container);
            }
        }
    }

    public static UUID teamId(ServerPlayer p) {
        var scope = TeamScope.resolve(p);
        return scope == null ? null : scope.id();
    }

    public static String teamName(ServerPlayer p) {
        var scope = TeamScope.resolve(p);
        return scope==null?"":scope.name();
    }

    public static CompoundTag personal(ServerPlayer p) {
        UUID key = teamId(p);
        var state = ledger(p);
        return key == null || state == null || !state.migrate(p.getUUID(), key, p.getPersistentData())
                ? null : state.entry(key).personal;
    }

    /** Commands and machines draw down the same per-team investment, including paused work. */
    public static int personalDue(ServerPlayer p, plan.sencly.personal.PersonalTech.Node node) {
        UUID key = teamId(p);
        var state = ledger(p);
        int cost = node.tier().cost();
        if (state == null || key == null) return cost;
        var paid = state.entry(key).invested.get("perk:" + node.id());
        return paid == null ? cost : Math.max(0, cost - paid[node.rank() - 1]);
    }

    public static void personalChanged(ServerPlayer p, String node) {
        var state = ledger(p);
        UUID key = teamId(p);
        if (state != null) {
            if (key != null) {
                state.entry(key).treeUnlocked = true;
                state.entry(key).settle("perk:" + node);
            }
            state.setDirty();
        }
    }
    public static boolean isUnlocked(ServerPlayer p, String id) {
        UUID key = teamId(p);
        var state = ledger(p);
        return key != null && state != null && NODES.containsKey(id) && state.entry(key).known.contains(id);
    }

    public static String declaredGate(net.minecraft.world.item.crafting.CraftingRecipe recipe) {
        return recipe instanceof ResearchShaped gated ? gated.requiredResearch()
            : recipe instanceof plan.sencly.AssemblyRecipe job ? job.requiredResearch() : "";
    }

    /** Authorization for the Sencly assembler. Vanilla player/crafter matching stays unchanged. */
    public static boolean canAutomate(Level level, net.minecraft.world.item.crafting.CraftingRecipe recipe, UUID team) {
        String key=declaredGate(recipe);
        return level instanceof ServerLevel world && world.getServer().isSameThread()
            && ProcessAccess.allowed(world,team,recipe.getResultItem(world.registryAccess()),key);
    }

    public static boolean matchesAutomation(Level level, net.minecraft.world.item.crafting.CraftingRecipe recipe,
                                            CraftingInput input, UUID team) {
        return canAutomate(level, recipe, team) && (recipe instanceof ResearchShaped gated
            ? gated.matchesAuthorizedInput(input, level) : recipe.matches(input, level));
    }

    // 1.21.1 CraftingContainer.asCraftInput crops empty borders but retains the actual
    // ItemStack objects. Never infer an owner from equal stacks or nearby players.
    static boolean matchesOwner(Level level, CraftingInput input, String id) {
        if (!(level instanceof ServerLevel world) || !world.getServer().isSameThread()) return false;
        for (ServerPlayer player : world.players()) {
            var menu = player.containerMenu;
            if (!(menu instanceof net.minecraft.world.inventory.CraftingMenu) && menu != player.inventoryMenu) continue;
            if (!(menu.getSlot(1).container instanceof net.minecraft.world.inventory.CraftingContainer grid)) continue;
            CraftingInput actual = grid.asCraftInput();
            if (actual.width() != input.width() || actual.height() != input.height() || actual.isEmpty()) continue;
            boolean match = true;
            for (int i=0; i<input.size(); i++)
                if (actual.getItem(i) != input.getItem(i)) { match = false; break; }
            if (match) return isUnlocked(player, id);
        }
        return false;
    }

    public static Cost available(ServerPlayer p) { return new Wallet(p).available; }

    public static boolean nearLab(ServerPlayer p) {
        var world = p.serverLevel();
        for (var pos : BlockPos.betweenClosed(p.blockPosition().offset(-4,-4,-4),p.blockPosition().offset(4,4,4)))
            if (pos.closerToCenterThan(p.position(), 4) && world.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                && plan.sencly.MatrixContent.isResearchMode(world, pos)) return true;
        return false;
    }

    private static final class Wallet {
        final List<List<ItemStack>> stacks = List.of(
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        final Cost available;
        Wallet(ServerPlayer p) {
            int[] counts = new int[MATRICES.size()];
            var inv = p.getInventory();
            for (var section : List.of(inv.items, inv.offhand)) for (var stack : section) {
                if (stack.isEmpty()) continue;
                int index = MATRICES.indexOf(BuiltInRegistries.ITEM.getKey(stack.getItem()));
                if (index >= 0) {
                    stacks.get(index).add(stack);
                    counts[index] += stack.getCount();
                }
            }
            available = new Cost(counts[0], counts[1], counts[2], counts[3], counts[4], counts[5]);
        }
        // No events or async tasks between counting and shrinking these same live slots.
        void pay(Cost c) {
            int[] left = c.quantities();
            for (int i=0; i<left.length; i++) for (var stack : stacks.get(i)) {
                if (left[i] == 0) break;
                int n = Math.min(stack.getCount(), left[i]);
                stack.shrink(n);
                left[i] -= n;
            }
        }
    }

    private static void tell(ServerPlayer p, Component text) { p.sendSystemMessage(text); }
    private static Component costLabel(Cost cost) {
        var result=Component.empty();
        var counts=cost.quantities();
        for(int i=0;i<counts.length;i++)if(counts[i]>0) {
            if(!result.getSiblings().isEmpty())result.append("  ");
            result.append(tr("tech.currency."+i)).append(" ×"+counts[i]);
        }
        return result;
    }
    private static Component parents(Node node) {
        var result=Component.empty();
        for(var id:node.parents()){
            if(!result.getSiblings().isEmpty())result.append(" + ");
            result.append(Component.translatable(NODES.get(id).titleKey()));
        }
        return result;
    }
    public static void interact(ServerPlayer p, ItemStack held) {
        if (hasPowerSample(p)) unlockTree(p, true);
        plan.sencly.TeamTechNet.open(p);
    }
    private static int show(ServerPlayer p) {
        var data = ledger(p);
        UUID key = teamId(p);
        if (data == null || key == null) { tell(p,tr("tech.unavailable")); return 0; }
        var entry=data.entry(key);
        tell(p,tr("tech.wallet",costLabel(new Wallet(p).available)));
        tell(p,tr(entry.treeUnlocked?"tech.start":"tech.awaken",Component.keybind("key.sencly.tech_tree")));
        for (var node : NODES.values()) {
            boolean done = data.entry(key).known.contains(node.id());
            boolean pending=entry.work.containsKey(node.id()) || entry.queue.contains(node.id());
            String need=node.missing(entry.facts,entry.known);
            boolean ready=!done && !pending && need.isEmpty() && entry.known.containsAll(node.parents());
            var text=tr(done?"tech.done":pending?"tech.running":ready?"tech.submit":"tech.locked")
                .append(" · "+node.id()+" · ").append(Component.translatable(node.titleKey()));
            if(!done && !pending) {
                text.append("  /  ").append(costLabel(node.cost().remaining(entry.invested.get(node.id()))));
                if(!node.parents().isEmpty())text.append("  /  ").append(tr("tech.prereq",parents(node)));
                if(!need.isBlank())text.append("  /  ").append(Component.translatable("proof.sencly."+need));
            }
            if (ready) text.withStyle(s -> s.withColor(net.minecraft.ChatFormatting.AQUA).withClickEvent(
                new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/sencly research unlock " + node.id())));
            p.sendSystemMessage(text);
        }
        return 1;
    }

    public static boolean research(ServerPlayer p, String id) {
        return research(p,id,false);
    }

    /** Idempotent evidence comes exclusively from server-side completions. */
    public static boolean record(ServerLevel level, UUID team, String event) {
        if (team==null || !level.getServer().isSameThread()) return false;
        var db=ledger(level.getServer());
        if (db==null) return false;
        if (db.entry(team).facts.add(event)) db.setDirty();
        return true;
    }

    public static void produced(ServerLevel level, UUID team, ItemStack stack) {
        if (stack.isEmpty() || team==null) return;
        var item=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (item.getNamespace().startsWith("sencly")) record(level,team,item.getPath());
    }

    public static boolean proves(ServerLevel level,UUID team,plan.sencly.DispatchProof condition){
        var db=ledger(level.getServer());
        var row=db==null?null:db.teams.get(team);
        return row!=null&&condition.complete(row.facts::contains,row.known::contains);
    }

    public static boolean hasEvent(ServerLevel level, UUID team, String event) {
        var db=ledger(level.getServer());
        var record=db==null ? null : db.teams.get(team);
        return record!=null && record.facts.contains(event);
    }

    /** Live per-color snapshot of a team's belt-fed research labs, factory production rates, and bottleneck ETA. */
    public record ResearchTelemetry(int onlineLabs, int activeLabs, int poweredLabs,
            int[] colorRateTenths, int[] colorProdPerMin, int potentialRatePerMinTenths,
            int waitingMatrixMask, String activeTarget, int activeEtaSeconds, int bottleneckColor) {
        public static final ResearchTelemetry EMPTY = new ResearchTelemetry(
            0, 0, 0, new int[6], new int[6], 0, 0, "", -1, -1);
    }

    /** Resolve the team once per panel update rather than once per edge. */
    public record Overview(Set<String> known, Set<String> facts, Map<String,Integer> work,
            List<String> queue, Map<String,int[]> invested, Map<String,int[]> colorWork,
            ResearchTelemetry telemetry) {
        public String evidence(Node node) {
            if(known.contains(node.id()))return "";
            if(work.containsKey(node.id()))return "#"+((work.get(node.id())+19)/20);
            return node.missing(facts,known);
        }
        public int[] paidFor(String targetId) {
            int[] arr = invested.get(targetId);
            return arr == null ? new int[6] : arr.clone();
        }
        public int queueIndex(String targetId) {
            return queue.indexOf(targetId);
        }
        /** Equal-weight average progress across all required matrix colors (0..1000). */
        public int progressPermille(String targetId, int[] cost) {
            int[] paid = invested.get(targetId);
            int[] sub = colorWork.get(targetId);
            int colors = 0;
            double sumFrac = 0.0;
            for (int i = 0; i < 6; i++) {
                if (cost[i] <= 0) continue;
                colors++;
                long p = paid == null ? 0L : Math.min(paid[i], cost[i]);
                long w = (p >= cost[i] || sub == null) ? 0L : Math.clamp(sub[i], 0, WORK_UNIT - 1);
                sumFrac += Math.min(1.0, (p * (double) WORK_UNIT + w) / (cost[i] * (double) WORK_UNIT));
            }
            if (colors == 0) return 0;
            return (int) Math.clamp(Math.round(sumFrac / colors * 1000.0), 0L, 1000L);
        }
    }

    private static plan.sencly.personal.PersonalTech.Node findPersonalNode(String id) {
        for (var n : plan.sencly.personal.PersonalTech.nodes()) if (n.id().equals(id)) return n;
        return null;
    }

    private static int[] targetCost(TeamProgress.Entry entry, String target) {
        if (target == null || target.isEmpty()) return null;
        if (target.startsWith("perk:")) {
            var pn = findPersonalNode(target.substring(5));
            if (pn == null) return null;
            int[] arr = new int[6];
            int idx = MATRICES.indexOf(ResourceLocation.fromNamespaceAndPath("sencly", pn.tier().matrix()));
            if (idx < 0) return null;
            arr[idx] = pn.tier().cost();
            return arr;
        }
        if (target.startsWith("inf:")) {
            var track = InfiniteTech.byId(target.substring(4));
            if (track == null) return null;
            int lvl = entry.infinite.getOrDefault(track.id, 0);
            return track.nextCost(lvl).quantities();
        }
        var node = NODES.get(target);
        return node == null ? null : node.cost().quantities();
    }

    private static boolean isTargetDone(TeamProgress.Entry entry, String target) {
        if (target.startsWith("perk:")) {
            var pn = findPersonalNode(target.substring(5));
            return pn != null && plan.sencly.personal.PersonalTech.rank(entry.personal, pn.track()) >= pn.rank();
        }
        if (target.startsWith("inf:")) {
            var track = InfiniteTech.byId(target.substring(4));
            return track == null || entry.infinite.getOrDefault(track.id, 0) >= InfiniteTech.MAX_LEVEL;
        }
        return entry.known.contains(target);
    }

    private static boolean isTargetReady(TeamProgress.Entry entry, String target) {
        if (target == null || target.isEmpty() || isTargetDone(entry, target)) return false;
        if (target.startsWith("perk:")) {
            var pn = findPersonalNode(target.substring(5));
            return pn != null && plan.sencly.personal.PersonalTech.rank(entry.personal, pn.track()) + 1 == pn.rank();
        }
        if (target.startsWith("inf:")) {
            var track = InfiniteTech.byId(target.substring(4));
            return track != null && entry.known.contains(InfiniteTech.GATE)
                && entry.infinite.getOrDefault(track.id, 0) < InfiniteTech.MAX_LEVEL;
        }
        var node = NODES.get(target);
        return node != null && !entry.work.containsKey(target)
            && entry.known.containsAll(node.parents()) && node.missing(entry.facts, entry.known).isEmpty();
    }

    public static Component targetTitle(String target) {
        if (target.startsWith("perk:")) {
            var pn = findPersonalNode(target.substring(5));
            return pn == null ? Component.literal(target) : pn.track().title(pn.rank());
        }
        if (target.startsWith("inf:")) {
            var track = InfiniteTech.byId(target.substring(4));
            return track == null ? Component.literal(target) : Component.translatable(track.titleKey());
        }
        var node = NODES.get(target);
        return node == null ? Component.literal(target) : Component.translatable(node.titleKey());
    }

    private static void pruneQueue(TeamProgress.Entry entry) {
        entry.queue.removeIf(t -> targetCost(entry, t) == null || isTargetDone(entry, t));
    }

    private static String firstRunnableTarget(TeamProgress.Entry entry) {
        for (String target : entry.queue) {
            if (isTargetReady(entry, target)) return target;
        }
        return "";
    }

    private static ResearchTelemetry computeTelemetry(ServerLevel level, UUID team, TeamProgress.Entry entry, long now) {
        entry.labPulses.entrySet().removeIf(e -> now - e.getValue().tick() > 40);
        int online = 0, active = 0, powered = 0;
        long potentialStepSum = 0;
        long[] activeColorSteps = new long[6];
        String current = firstRunnableTarget(entry);
        for (var pulse : entry.labPulses.values()) {
            online++;
            if (!pulse.powered()) continue;
            powered++;
            potentialStepSum += pulse.step();
            if (pulse.active() && pulse.target().equals(current)) {
                active++;
                for (int c = 0; c < 6; c++) {
                    if ((pulse.activeColorMask() & (1 << c)) != 0) activeColorSteps[c] += pulse.step();
                }
            }
        }
        int[] colorRates = new int[6];
        int[] colorProd = new int[6];
        for (int c = 0; c < 6; c++) {
            colorRates[c] = (int) Math.min(Integer.MAX_VALUE, activeColorSteps[c] * 12000L / WORK_UNIT);
            colorProd[c] = plan.sencly.FactoryTelemetry.producedPerMin(level, team, MATRICES.get(c).toString());
        }
        int waitingMask = 0;
        int etaSec = -1;
        int bottleneck = -1;
        if (!current.isEmpty()) {
            int[] req = targetCost(entry, current);
            int[] paid = entry.invested.get(current);
            int[] sub = entry.colorWork.get(current);
            if (req != null) {
                int maxColorEta = 0;
                boolean blocked = false;
                for (int c = 0; c < 6; c++) {
                    int rem = Math.max(0, req[c] - (paid == null ? 0 : paid[c]));
                    if (rem <= 0) continue;
                    if (activeColorSteps[c] <= 0) {
                        if (!blocked) bottleneck = c;
                        blocked = true;
                        waitingMask |= (1 << c);
                    } else {
                        long remWork = Math.max(0L, (long) rem * WORK_UNIT - (sub == null ? 0 : sub[c]));
                        long ticksLeft = (remWork + activeColorSteps[c] - 1) / activeColorSteps[c];
                        int cEta = (int) Math.max(1L, (ticksLeft + 19) / 20);
                        if (cEta >= maxColorEta) {
                            maxColorEta = cEta;
                            if (!blocked) bottleneck = c;
                        }
                    }
                }
                if (!blocked && maxColorEta > 0) etaSec = maxColorEta;
            }
        }
        int potTenths = (int) Math.min(Integer.MAX_VALUE, potentialStepSum * 12000L / WORK_UNIT);
        return new ResearchTelemetry(online, active, powered, colorRates, colorProd, potTenths, waitingMask, current, etaSec, bottleneck);
    }

    public static Overview overview(ServerPlayer p,UUID key) {
        var db=ledger(p);
        if(db==null||key==null||!key.equals(teamId(p)))
            return new Overview(Set.of(),Set.of(),Map.of(),List.of(),Map.of(),Map.of(),ResearchTelemetry.EMPTY);
        var row=db.entry(key);
        pruneQueue(row);
        var invCopy = new LinkedHashMap<String, int[]>();
        row.invested.forEach((k, v) -> invCopy.put(k, v.clone()));
        var cwCopy = new LinkedHashMap<String, int[]>();
        row.colorWork.forEach((k, v) -> cwCopy.put(k, v.clone()));
        long now = p.serverLevel().getServer().overworld().getGameTime();
        return new Overview(Set.copyOf(row.known),Set.copyOf(row.facts),Map.copyOf(row.work),
            List.copyOf(row.queue),Collections.unmodifiableMap(invCopy),Collections.unmodifiableMap(cwCopy),
            computeTelemetry(p.serverLevel(), key, row, now));
    }

    /** Remote DSP-style queue management from the Holographic Tech Tree UI. Never deducts player inventory. */
    public static String queueTarget(ServerPlayer p, String target, boolean prioritize) {
        var server = p.serverLevel().getServer();
        if (!server.isSameThread()) return "tech.sencly.pending";
        var db = ledger(server);
        UUID key = teamId(p);
        if (db == null || key == null) return "text.sencly.tech.unavailable";
        if (!prepareSubmission(p)) return "text.sencly.tech.needed";
        var entry = db.entry(key);
        pruneQueue(entry);
        if (targetCost(entry, target) == null) return "text.sencly.tech.unknown";
        if (isTargetDone(entry, target)) return "text.sencly.tech.repeat";
        if (!isTargetReady(entry, target)) return "tech.sencly.pending";
        int existing = entry.queue.indexOf(target);
        if (existing >= 0) {
            if (prioritize && existing > 0) {
                entry.queue.remove(existing);
                entry.queue.add(0, target);
                db.setDirty();
                return "tech.sencly.prioritized";
            }
            return "tech.sencly.already_queued";
        }
        if (entry.queue.size() >= queueCapacity(entry.known)) return "tech.sencly.queue_full";
        if (prioritize || entry.queue.isEmpty()) entry.queue.add(0, target);
        else entry.queue.add(target);
        entry.treeUnlocked = true;
        db.setDirty();
        p.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.55f, 1.35f);
        return (prioritize || entry.queue.size() == 1) ? "tech.sencly.started" : "tech.sencly.queued";
    }

    /** Remove a target from the research queue while preserving all matrices already consumed for it. */
    public static String cancelTarget(ServerPlayer p, String target) {
        var server = p.serverLevel().getServer();
        if (!server.isSameThread()) return "tech.sencly.pending";
        var db = ledger(server);
        UUID key = teamId(p);
        if (db == null || key == null) return "text.sencly.tech.unavailable";
        var entry = db.entry(key);
        if (!entry.queue.remove(target)) return "tech.sencly.pending";
        db.setDirty();
        p.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5f, 0.85f);
        return "tech.sencly.dequeued";
    }

    /** Supplied colors progress independently. Unpaid colors wait without blocking the others. */
    public static boolean researchLabTick(
            ServerLevel world, UUID team, BlockPos pos,
            boolean formed, int tiers, boolean hasPower,
            net.minecraft.core.NonNullList<ItemStack> slots, int inputSlots,
            Runnable onConsumeEnergy, Runnable onMatrixConsumed) {
        if (team == null || !world.getServer().isSameThread()) return false;
        var db = ledger(world.getServer());
        if (db == null) return false;
        var entry = db.entry(team);
        long now = world.getServer().overworld().getGameTime();
        if (now >= entry.nextLabSweep) {
            entry.labPulses.values().removeIf(pulse -> now - pulse.tick() > 40);
            entry.nextLabSweep = now + 200;
            pruneQueue(entry);
        }
        long labKey = pos.asLong() ^ ((long) world.dimension().location().hashCode() << 32);

        // Unified 1:1 speed with MatrixManufacturer: unformed bench = 0.5x (40/min/color), 1-tier = 1.0x (80/min), 4-tier = 2.5x (200/min).
        int baseMult = formed ? plan.sencly.multiblock.MultiblockBlueprint.speedNumerator(tiers) : 1;
        int bonus = InfiniteTech.Track.LAB_OVERCLOCK.bonusPercent(
            entry.infinite.getOrDefault(InfiniteTech.Track.LAB_OVERCLOCK.id, 0));
        int step = baseMult * (100 + bonus);

        String active = firstRunnableTarget(entry);
        int[] req = active.isEmpty() ? null : targetCost(entry, active);
        if (req == null || !hasPower) {
            var last = entry.labPulses.get(labKey);
            if (last == null || last.active() || last.powered() != hasPower || last.step() != step || now - last.tick() >= 20)
                entry.labPulses.put(labKey, new TeamProgress.LabPulse(now, step, 0, active, hasPower));
            return false;
        }
        int[] paid = entry.invested.computeIfAbsent(active, k -> new int[6]);
        int[] cw = entry.colorWork.computeIfAbsent(active, k -> new int[6]);

        // A preview save can already cover the rebalanced price. Commit the paid project
        // once, without taking a second matrix or requiring a dummy item in an empty lab.
        if (allPaid(req, paid)) {
            completeQueuedTarget(world.getServer(), team, entry, active);
            entry.labPulses.put(labKey, new TeamProgress.LabPulse(now, step, 0, "", true));
            db.setDirty();
            return false;
        }
        int storedMask = maskOf(slots, inputSlots);
        int runnableColorMask = 0;
        for (int c = 0; c < 6; c++) {
            if (req[c] > paid[c] && (storedMask & (1 << c)) != 0) runnableColorMask |= (1 << c);
        }
        entry.labPulses.put(labKey, new TeamProgress.LabPulse(now, step, runnableColorMask, active, true));
        if (runnableColorMask == 0) return false;
        onConsumeEnergy.run();
        boolean anyConsumed = false;
        for (int c = 0; c < 6; c++) {
            if ((runnableColorMask & (1 << c)) == 0) continue;
            cw[c] += step;
            while (cw[c] >= WORK_UNIT && paid[c] < req[c]) {
                if (!consumeOneMatrix(slots, inputSlots, c)) {
                    cw[c] = WORK_UNIT - 1;
                    break;
                }
                paid[c]++;
                cw[c] -= WORK_UNIT;
                anyConsumed = true;
                Item matItem = matrixItem(c);
                if (matItem != null) plan.sencly.FactoryTelemetry.consumed(world, team, matItem, 1);
            }
            if (paid[c] >= req[c]) cw[c] = 0;
        }
        if (anyConsumed) onMatrixConsumed.run();
        if (allPaid(req, paid)) {
            completeQueuedTarget(world.getServer(), team, entry, active);
        }
        db.setDirty();
        return true;
    }

    private static int maskOf(net.minecraft.core.NonNullList<ItemStack> slots, int inputSlots) {
        int mask = 0;
        for (int s = 0; s < inputSlots; s++) {
            ItemStack st = slots.get(s);
            if (!st.isEmpty()) {
                int idx = matrixIndex(st.getItem());
                if (idx >= 0) mask |= (1 << idx);
            }
        }
        return mask;
    }

    private static boolean consumeOneMatrix(net.minecraft.core.NonNullList<ItemStack> slots, int inputSlots, int idx) {
        Item wanted = matrixItem(idx);
        if (wanted == null) return false;
        for (int s = 0; s < inputSlots; s++) {
            ItemStack st = slots.get(s);
            if (!st.isEmpty() && st.is(wanted)) {
                st.shrink(1);
                if (st.isEmpty()) slots.set(s, ItemStack.EMPTY);
                return true;
            }
        }
        return false;
    }

    private static boolean allPaid(int[] req, int[] paid) {
        for (int i = 0; i < 6; i++) if (paid[i] < req[i]) return false;
        return true;
    }

    private static void completeQueuedTarget(MinecraftServer server, UUID team, TeamProgress.Entry entry, String target) {
        entry.settle(target);
        entry.treeUnlocked = true;
        entry.facts.add("lab_run");
        Component title = targetTitle(target);
        if (target.startsWith("perk:")) {
            var pn = findPersonalNode(target.substring(5));
            if (pn != null) {
                plan.sencly.personal.PersonalTech.save(entry.personal, pn);
                for (var member : server.getPlayerList().getPlayers()) {
                    if (team.equals(teamId(member))) {
                        plan.sencly.personal.PersonalTech.restore(member);
                        member.sendSystemMessage(tr("perk.done", pn.track().title(pn.rank()), pn.track().effect(pn.rank())));
                        member.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.75f, 1.15f);
                    }
                }
            }
        } else if (target.startsWith("inf:")) {
            var track = InfiniteTech.byId(target.substring(4));
            if (track != null) {
                int next = entry.infinite.getOrDefault(track.id, 0) + 1;
                entry.infinite.put(track.id, next);
                entry.facts.add("infinite_research");
                for (var member : server.getPlayerList().getPlayers()) {
                    if (team.equals(teamId(member))) {
                        member.sendSystemMessage(Component.translatable("infinite.sencly.done",
                            Component.translatable(track.titleKey()), next, track.bonusPercent(next)));
                        member.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.75f, 1.25f);
                    }
                }
            }
        } else {
            entry.known.add(target);
            refreshTeamCrafting(server, team);
            for (var member : server.getPlayerList().getPlayers()) {
                if (team.equals(teamId(member))) {
                    member.sendSystemMessage(Component.translatable("message.sencly.queued_done", title));
                    member.displayClientMessage(Component.translatable("message.sencly.queued_done", title), true);
                    member.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.1f);
                }
            }
        }
    }

    /** Fill live research-mode status fields for Jade without exposing private inventories. */
    public static void writeLabResearchStatus(ServerLevel world, UUID team, CompoundTag data) {
        if (team == null || !world.getServer().isSameThread()) return;
        var db = ledger(world.getServer());
        if (db == null) return;
        var entry = db.entry(team);
        pruneQueue(entry);
        var tel = computeTelemetry(world, team, entry, world.getServer().overworld().getGameTime());
        if (tel.activeTarget().isEmpty()) return;
        int[] req = targetCost(entry, tel.activeTarget());
        if (req == null) return;
        int[] paid = entry.invested.get(tel.activeTarget());
        int[] sub = entry.colorWork.get(tel.activeTarget());
        int colors = 0;
        double sumFrac = 0.0;
        for (int i = 0; i < 6; i++) {
            if (req[i] <= 0) continue;
            colors++;
            long p = paid == null ? 0L : Math.min(paid[i], req[i]);
            long w = (p >= req[i] || sub == null) ? 0L : Math.clamp(sub[i], 0, WORK_UNIT - 1);
            sumFrac += Math.min(1.0, (p * (double) WORK_UNIT + w) / (req[i] * (double) WORK_UNIT));
        }
        int pct = colors <= 0 ? 0 : (int) Math.clamp(Math.round(sumFrac / colors * 100.0), 0L, 100L);
        data.putString("TargetId", tel.activeTarget());
        data.putInt("ResearchMissing", tel.waitingMatrixMask());
        data.putInt("ResearchPct", pct);
        data.putInt("ResearchEta", tel.activeEtaSeconds());
        data.putBoolean("ResearchActive", tel.activeLabs() > 0 && tel.waitingMatrixMask() == 0);
    }

    /** One lab tier services one paid job per tick. Multiple labs cannot accelerate the same job twice. */
    public static int labTick(ServerLevel world, UUID team, int lanes) {
        if(team==null || lanes<=0) return 0;
        var db=ledger(world.getServer());
        if(db==null) return 0;
        var e=db.teams.get(team);
        if(e==null || e.work.isEmpty() || !e.known.contains("parallel_lab")) return 0;
        long now=world.getServer().overworld().getGameTime();
        int ran=0;
        for(var it=e.work.entrySet().iterator();it.hasNext()&&ran<lanes;){
            var job=it.next();
            String id=job.getKey();
            Node node=NODES.get(id);
            if(node==null || !e.known.containsAll(node.parents()) || Objects.equals(e.advanced.get(id),now)) continue;
            e.advanced.put(id,now);
            ran++;
            int left=job.getValue()-1;
            if(left>0) { job.setValue(left); continue; }
            it.remove();
            e.advanced.remove(id);
            e.known.add(id);
            e.facts.add("lab_run");
            var server=world.getServer();
            refreshTeamCrafting(server,team);
            for(var p:server.getPlayerList().getPlayers()) if(team.equals(teamId(p)))
                p.sendSystemMessage(Component.translatable("message.sencly.queued_done",Component.translatable("research.sencly."+id)));
        }
        if(ran>0) db.setDirty();
        return ran;
    }

    public static int infiniteLevel(ServerLevel level, UUID key, InfiniteTech.Track track) {
        if (key == null || track == null || level == null) return 0;
        var state = ledger(level.getServer());
        var entry = state == null ? null : state.teams.get(key);
        return entry == null ? 0 : entry.infinite.getOrDefault(track.id, 0);
    }

    public static Map<String, Integer> infiniteLevels(ServerPlayer p, UUID key) {
        var db = ledger(p);
        if (db == null || key == null || !key.equals(teamId(p))) return Map.of();
        return Map.copyOf(db.entry(key).infinite);
    }

    public static boolean upgradeInfinite(ServerPlayer p, String trackId) {
        var server = p.serverLevel().getServer();
        if (!server.isSameThread()) return false;
        var track = InfiniteTech.byId(trackId);
        if (track == null) { tell(p, tr("tech.unknown")); return false; }
        var data = ledger(p);
        UUID key = teamId(p);
        if (data == null || key == null) { tell(p, tr("tech.unavailable")); return false; }
        if (!prepareSubmission(p)) { tell(p, tr("tech.required")); return false; }
        var entry = data.entry(key);
        if (!entry.known.contains(InfiniteTech.GATE)) {
            tell(p, tr("tech.prereq", Component.translatable(NODES.get(InfiniteTech.GATE).titleKey())));
            return false;
        }
        int current = entry.infinite.getOrDefault(track.id, 0);
        if (current >= InfiniteTech.MAX_LEVEL) { tell(p, tr("tech.repeat")); return false; }
        String target = "inf:" + track.id;
        var cost = track.nextCost(current).remaining(entry.invested.get(target));
        var wallet = new Wallet(p);
        if (!wallet.available.covers(cost)) {
            tell(p, tr("tech.short", costLabel(cost), costLabel(wallet.available)));
            return false;
        }
        wallet.pay(cost);
        entry.settle(target);
        int next = current + 1;
        entry.infinite.put(track.id, next);
        entry.facts.add("infinite_research");
        data.setDirty();
        p.getInventory().setChanged();
        p.containerMenu.broadcastChanges();
        p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.85f, 1.3f);
        tell(p, Component.translatable("infinite.sencly.done",
            Component.translatable(track.titleKey()), next, track.bonusPercent(next)));
        return true;
    }

    public static boolean research(ServerPlayer p, String id, boolean queue) {
        var server = p.serverLevel().getServer();
        if (!server.isSameThread()) return false;
        var data = ledger(p);
        UUID key = teamId(p);
        if (data == null || key == null) { tell(p,tr("tech.unavailable")); return false; }
        if (!prepareSubmission(p)) {
            tell(p,tr("tech.required"));
            return false;
        }
        var wallet = new Wallet(p);
        var node = NODES.get(id);
        var entry = data.entry(key);
        if (node==null){ tell(p,tr("tech.unknown"));return false; }
        if(entry.known.contains(id)){ tell(p,tr("tech.repeat"));return false; }
        if(entry.work.containsKey(id)){ tell(p,tr("tech.running"));return false; }
        if (!entry.known.containsAll(node.parents())) {
            tell(p,tr("tech.prereq",parents(node)));
            return false;
        }
        String missing = node.missing(entry.facts,entry.known);
        if (!missing.isEmpty()) {
            p.sendSystemMessage(Component.translatable("message.sencly.evidence",Component.translatable("proof.sencly."+missing)));
            return false;
        }
        if (queue) {
            Cost quote=node.cost().labCost().remaining(entry.invested.get(id));
            if(!entry.known.contains("parallel_lab")) {tell(p,tr("tech.lab_first"));return false;}
            if(entry.work.size()>=8) {tell(p,tr("tech.full"));return false;}
            if(!wallet.available.covers(quote)){tell(p,tr("tech.short",costLabel(quote),costLabel(wallet.available)));return false;}
            wallet.pay(quote);
            entry.settle(id);
            entry.work.put(id,100+Arrays.stream(quote.quantities()).sum()*2);
            data.setDirty();
            p.getInventory().setChanged();
            p.containerMenu.broadcastChanges();
            p.sendSystemMessage(Component.translatable("message.sencly.queue"));
            return true;
        }
        var paid = entry.invested.get(id);
        Cost due = node.cost().remaining(paid);
        switch (unlock(entry.known,entry.facts,id,wallet.available,paid,wallet::pay)) {
            case UNKNOWN -> tell(p,tr("tech.unknown"));
            case DONE -> tell(p,tr("tech.repeat"));
            case LOCKED -> tell(p,tr("tech.prereq",parents(node)));
            case SHORT -> tell(p,tr("tech.short",costLabel(due),costLabel(wallet.available)));
            case PAID -> {
                entry.settle(id);
                entry.treeUnlocked = true;
                data.setDirty();
                p.getInventory().setChanged();
                p.containerMenu.broadcastChanges();
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.15f);
                refreshTeamCrafting(server, key);
                tell(p,tr("tech.paid",Component.translatable(node.titleKey()),costLabel(due)));
                return true;
            }
        }
        return false;
    }
}
