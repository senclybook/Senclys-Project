package plan.sencly.research;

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
    private static final List<ResourceLocation> MATRICES = List.of(
        ResourceLocation.parse("sencly:power_data"),
        ResourceLocation.parse("sencly:material_data"),
        ResourceLocation.parse("sencly:fabrication_data"),
        ResourceLocation.parse("sencly:routing_data"),
        ResourceLocation.parse("sencly:orbital_data"),
        ResourceLocation.parse("sencly:deep_space_data"));
    private final Set<String> known = new TreeSet<>();
    private boolean valid = true;
    private Research() {}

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
        if (hasBlueMatrix(p)) unlockTree(p, true);
    }

    public static boolean hasBlueMatrix(ServerPlayer p) {
        Item blue = BuiltInRegistries.ITEM.getOptional(MATRICES.get(0)).orElse(null);
        if (blue == null) return false;
        var inv = p.getInventory();
        for (var section : List.of(inv.items, inv.offhand))
            for (var stack : section)
                if (!stack.isEmpty() && stack.is(blue)) return true;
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
        entry.treeUnlocked = true;
        state.setDirty();
        if (announce) {
            var server = p.serverLevel().getServer();
            var banner = Component.literal("§b★ 科技树已点亮！§f已掌握【动力样本】，按 §e[T] §f可随时打开全队科技树与个人强化面板。");
            for (var member : server.getPlayerList().getPlayers()) {
                if (key.equals(teamId(member))) {
                    member.sendSystemMessage(banner);
                    member.displayClientMessage(Component.literal("§b★ 科技树已点亮 · 按 [T] 打开"), true);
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
        if (!isTreeUnlocked(p) && hasBlueMatrix(p)) unlockTree(p, true);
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
                .executes(ctx -> research(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx,"id")) ? 1 : 0)))));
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
            tell(p, "没有可导入的旧科研，或已由其他队伍导入。");
            return 0;
        }
        refreshTeamCrafting(p.serverLevel().getServer(), key);
        tell(p, "旧版全服科研已归入队伍：" + teamName(p));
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
        return scope == null ? "等待队伍同步" : scope.name();
    }

    public static CompoundTag personal(ServerPlayer p) {
        UUID key = teamId(p);
        var state = ledger(p);
        return key == null || state == null || !state.migrate(p.getUUID(), key, p.getPersistentData())
                ? null : state.entry(key).personal;
    }

    public static void personalChanged(ServerPlayer p) {
        var state = ledger(p);
        UUID key = teamId(p);
        if (state != null) {
            if (key != null) state.entry(key).treeUnlocked = true;
            state.setDirty();
        }
    }
    public static boolean isUnlocked(ServerPlayer p, String id) {
        UUID key = teamId(p);
        var state = ledger(p);
        return key != null && state != null && NODES.containsKey(id) && state.entry(key).known.contains(id);
    }

    /** Authorization for the Sencly assembler. Vanilla player/crafter matching stays unchanged. */
    public static boolean canAutomate(Level level, net.minecraft.world.item.crafting.CraftingRecipe recipe, UUID team) {
        String key=recipe instanceof ResearchShaped gated ? gated.requiredResearch()
            : recipe instanceof plan.sencly.AssemblyRecipe job ? job.requiredResearch() : "";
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

    private static void tell(ServerPlayer p, String text) { p.sendSystemMessage(Component.literal(text)); }
    public static void interact(ServerPlayer p, ItemStack held) {
        if (hasBlueMatrix(p)) unlockTree(p, true);
        plan.sencly.TeamTechNet.open(p);
    }
    private static int show(ServerPlayer p) {
        var data = ledger(p);
        UUID key = teamId(p);
        if (data == null || key == null) { tell(p, "队伍科研数据不可用，未扣除矩阵。"); return 0; }
        tell(p, "队伍科技树 | 背包与副手：" + new Wallet(p).available.label()
            + (data.entry(key).treeUnlocked ? " | 科技树已点亮 [T]" : " | 待点亮（制作动力样本解锁）"));
        tell(p, "点亮科技树后按 [T] 可随时打开面板并提交研究，或在矩阵研究站旁输入命令研究。");
        for (var node : NODES.values()) {
            boolean done = data.entry(key).known.contains(node.id());
            boolean ready = !done && data.entry(key).known.containsAll(node.parents());
            var text = Component.literal((done ? "✓ " : ready ? "[研究] " : "[未开放] ") + node.id() + " · "
                + node.label() + " | " + node.cost().label()
                + (node.parents().isEmpty() ? "" : " | 前置 " + String.join("、",node.parents())));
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

    public static String evidence(ServerPlayer p, Node node) {
        var db=ledger(p);
        UUID key=teamId(p);
        if (db==null || key==null) return "";
        var e=db.entry(key);
        if(e.known.contains(node.id())) return "";
        if(e.work.containsKey(node.id())) return "#"+((e.work.get(node.id())+19)/20);
        return node.missing(e.facts,e.known);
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

    public static boolean research(ServerPlayer p, String id, boolean queue) {
        var server = p.serverLevel().getServer();
        if (!server.isSameThread()) return false;
        var data = ledger(p);
        UUID key = teamId(p);
        if (data == null || key == null) { tell(p, "队伍科研数据不可用，未扣除矩阵。"); return false; }
        if (!prepareSubmission(p)) {
            tell(p, "请先获得【动力样本】点亮科技树，或站在科研模式矩阵研究站 4 格内提交。");
            return false;
        }
        var wallet = new Wallet(p);
        var node = NODES.get(id);
        var entry = data.entry(key);
        if (node == null || entry.known.contains(id) || entry.work.containsKey(id)) return false;
        if (!entry.known.containsAll(node.parents())) {
            tell(p, "需要先研究 " + String.join("、",node.parents()));
            return false;
        }
        String missing = node.missing(entry.facts,entry.known);
        if (!missing.isEmpty()) {
            p.sendSystemMessage(Component.translatable("message.sencly.evidence",Component.translatable("proof.sencly."+missing)));
            return false;
        }
        if (queue) {
            Cost quote=node.cost().labCost();
            if(!entry.known.contains("parallel_lab") || entry.work.size()>=8 || !wallet.available.covers(quote)) return false;
            wallet.pay(quote);
            entry.work.put(id,100+Arrays.stream(quote.quantities()).sum()*2);
            data.setDirty();
            p.getInventory().setChanged();
            p.containerMenu.broadcastChanges();
            p.sendSystemMessage(Component.translatable("message.sencly.queue"));
            return true;
        }
        switch (unlock(entry.known, id, wallet.available, wallet::pay)) {
            case UNKNOWN -> tell(p, "没有此科技。输入 /sencly research 查看。");
            case DONE -> tell(p, "已研究，未重复扣费。");
            case LOCKED -> tell(p, "需要先研究：" + String.join("、", node.parents()));
            case SHORT -> tell(p, "需要 " + node.cost().label() + "，当前 " + wallet.available.label());
            case PAID -> {
                data.entry(key).treeUnlocked = true;
                data.setDirty();
                p.getInventory().setChanged();
                p.containerMenu.broadcastChanges();
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.15f);
                refreshTeamCrafting(server, key);
                tell(p, "队伍解锁：" + node.label() + "，扣除 " + node.cost().label());
                return true;
            }
        }
        return false;
    }
}
