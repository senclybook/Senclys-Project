package plan.sencly;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.LogisticsMath.Mode;
import plan.sencly.LogisticsTower.TowerBE;
import plan.sencly.SectorAtlas.GasGiant;
import plan.sencly.SectorAtlas.GasKind;
import plan.sencly.research.ProcessAccess;
import plan.sencly.research.Research;

/**
 * Gas Giant Orbital Collector (sencly:orbital_collector).
 * Deployed in 3D star_space near any Gas Giant's equator (up to 8 per giant).
 * Automatically harvests Hydrogen + Deuterium (Hydrogen Giant) or Hydrogen + Fire Ice (Ice Giant)
 * and delivers directly to Interstellar Logistics Towers with matching DEMAND bays!
 */
public final class OrbitalCollector extends Item {
    public static final int MAX_PER_GIANT = 8;
    public static final int H2_RATE_HYDRO = 250; // mB/s per collector
    public static final int D2_RATE_HYDRO = 60;  // mB/s per collector
    public static final int H2_RATE_ICE = 200;   // mB/s per collector
    public static final int FIRE_ICE_RATE = 2;   // items/s per collector

    public static final DeferredItem<OrbitalCollector> ITEM = Sencly.ITEMS.registerItem("orbital_collector",
        p -> new OrbitalCollector(p.stacksTo(8)));

    private OrbitalCollector(Properties props) { super(props); }

    static void register(IEventBus bus) {}

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
        ItemHints.append(out, "orbital_collector");
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) {
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        var server = sp.server;
        var atlas = WorldAtlas.get(server);
        UUID team = Research.teamId(sp);
        if (atlas == null || team == null) return InteractionResultHolder.fail(stack);
        Data data = Data.get(server);

        if (!level.dimension().location().toString().equals(SectorAtlas.SPACE)) {
            int total = data.totalCount(team);
            sp.displayClientMessage(Component.translatable("collector.sencly.summary", total), true);
            return InteractionResultHolder.success(stack);
        }

        double px = sp.getVehicle() != null ? sp.getVehicle().getX() : sp.getX();
        double py = sp.getVehicle() != null ? sp.getVehicle().getY() : sp.getY();
        double pz = sp.getVehicle() != null ? sp.getVehicle().getZ() : sp.getZ();
        int sys = atlas.system(SectorAtlas.SPACE, px);
        Optional<GasGiant> giantOpt = atlas.gasGiant(sys);
        if (giantOpt.isEmpty()) {
            sp.displayClientMessage(Component.translatable("collector.sencly.no_giant"), true);
            return InteractionResultHolder.fail(stack);
        }
        GasGiant giant = giantOpt.get();
        double dist = Math.hypot(Math.hypot(giant.x() - px, giant.z() - pz), giant.y() - py);
        int deployed = data.count(team, sys);
        if (dist > giant.deployRadius()) {
            sp.displayClientMessage(Component.translatable("collector.sencly.approach",
                giant.code(), Math.round(dist), giant.deployRadius(), deployed, MAX_PER_GIANT), true);
            return InteractionResultHolder.fail(stack);
        }
        if (!sp.isCreative() && !ProcessAccess.authorized(sp, "sencly:orbital_collector")) {
            return InteractionResultHolder.fail(stack);
        }
        if (deployed >= MAX_PER_GIANT) {
            sp.displayClientMessage(Component.translatable("collector.sencly.max", giant.code(), MAX_PER_GIANT), true);
            return InteractionResultHolder.fail(stack);
        }

        if (!sp.isCreative()) stack.shrink(1);
        int next = data.deploy(team, sys);
        Research.record(sp.serverLevel(), team, "orbital_collector_deployed");
        sp.serverLevel().sendParticles(ParticleTypes.END_ROD, px, py + 1.5, pz, 24, 1.5, 1.0, 1.5, 0.08);
        sp.serverLevel().playSound(null, sp.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.9f, 1.25f);
        sp.displayClientMessage(Component.translatable(
            giant.kind() == GasKind.ICE_GIANT ? "collector.sencly.deployed_ice" : "collector.sencly.deployed_hydro",
            giant.code(), next, MAX_PER_GIANT), true);
        sp.getCooldowns().addCooldown(this, 20);
        return InteractionResultHolder.success(stack);
    }

    /** Called every 20 ticks from FreightNetwork. */
    static void tick(MinecraftServer server, List<TowerBE> towers, long now) {
        var atlas = WorldAtlas.get(server);
        if (atlas == null) return;
        Data data = Data.get(server);
        if (data.entries.isEmpty()) return;

        // 1. Accrue gas giant harvests (once per second)
        for (var e : data.entries.entrySet()) {
            Data.Site site = e.getValue();
            if (site.collectors <= 0) continue;
            var giant = atlas.gasGiant(e.getKey().system()).orElse(null);
            if (giant == null) continue;
            int n = site.collectors;
            if (giant.kind() == GasKind.HYDROGEN_GIANT) {
                site.hydrogen = Math.min(n * 16_000, site.hydrogen + n * H2_RATE_HYDRO);
                site.deuterium = Math.min(n * 8_000, site.deuterium + n * D2_RATE_HYDRO);
            } else {
                site.hydrogen = Math.min(n * 16_000, site.hydrogen + n * H2_RATE_ICE);
                site.fireIce = Math.min(n * 128, site.fireIce + n * FIRE_ICE_RATE);
            }
            data.setDirty();
        }

        // 2. Deliver buffered gas/fire_ice to online Interstellar Logistics Towers with matching DEMAND bays
        if (now % 60 != 0 || towers.isEmpty()) return;
        var h2Fluid = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse("sencly:hydrogen")).orElse(null);
        var d2Fluid = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse("sencly:deuterium")).orElse(null);
        var fireIceItem = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly:fire_ice")).orElse(Items.AIR);

        for (TowerBE tower : towers) {
            if (!tower.online() || !tower.isInterstellar() || tower.vesselCount() <= 0) continue;
            if (!(tower.getLevel() instanceof ServerLevel world)) continue;
            UUID team = tower.factoryTeam();
            if (team == null) continue;
            int towerSys = WorldAtlas.system(world, tower.getBlockPos().getX());
            boolean hasWarpTech = Research.isTeamUnlocked(world, team, "gravity_matrix");
            int warpers = tower.getItem(LogisticsTower.SLOT_WARP).is(Sencly.WARPER.get())
                ? tower.getItem(LogisticsTower.SLOT_WARP).getCount() : 0;

            boolean delivered = false;
            int offset = Math.floorMod(now / 60, FreightSlots.SLOTS);
            for (int i = 0; i < FreightSlots.SLOTS && !delivered; i++) {
                int slot = (offset + i) % FreightSlots.SLOTS;
                if (!tower.bays.enabled(slot)) continue;
                var rule = tower.bays.rules[slot];
                if (rule.mode != Mode.DEMAND) continue;
                String wanted = rule.filter;
                if (wanted.isEmpty()) {
                    var cur = tower.bays.cargo(slot);
                    if (!cur.empty()) wanted = cur.id();
                }
                if (wanted.isEmpty()) continue;

                boolean wantH2 = wanted.equals("sencly:hydrogen") && slot >= FreightSlots.GOODS && h2Fluid != null;
                boolean wantD2 = wanted.equals("sencly:deuterium") && slot >= FreightSlots.GOODS && d2Fluid != null;
                boolean wantIce = wanted.equals("sencly:fire_ice") && slot < FreightSlots.GOODS && fireIceItem != Items.AIR;
                if (!wantH2 && !wantD2 && !wantIce) continue;

                // Pick best source site (prefer same system first to avoid warper cost)
                Data.Site best = null;
                int bestSys = -1;
                for (var entry : data.entries.entrySet()) {
                    if (!team.equals(entry.getKey().team())) continue;
                    int srcSys = entry.getKey().system();
                    boolean cross = srcSys != towerSys;
                    if (cross && (!hasWarpTech || warpers < 1)) continue;
                    Data.Site s = entry.getValue();
                    int avail = wantH2 ? s.hydrogen : wantD2 ? s.deuterium : s.fireIce;
                    int minNeed = wantIce ? Math.max(1, rule.minimum) : Math.max(500, rule.minimum);
                    if (avail < minNeed) continue;
                    if (best == null || (!cross && bestSys != towerSys)) {
                        best = s;
                        bestSys = srcSys;
                    }
                }
                if (best == null) continue;

                boolean cross = bestSys != towerSys;
                int energyCost = cross ? 16_000 : 8_000;
                if (tower.energy < energyCost) continue;

                if (wantH2 || wantD2) {
                    var fluid = wantH2 ? h2Fluid : d2Fluid;
                    int avail = wantH2 ? best.hydrogen : best.deuterium;
                    var sample = CargoLot.of(new FluidStack(fluid, 1));
                    int room = Math.min(tower.bays.room(slot, sample), Math.max(0, rule.target - tower.bays.cargo(slot).amount()));
                    int move = Math.min(FreightSlots.TANK, Math.min(avail, room));
                    if (move < Math.max(500, rule.minimum)) continue;
                    if (!tower.bays.put(slot, CargoLot.of(new FluidStack(fluid, move)))) continue;
                    if (wantH2) best.hydrogen -= move; else best.deuterium -= move;
                } else {
                    var sample = CargoLot.of(new ItemStack(fireIceItem, 1));
                    int room = Math.min(tower.bays.room(slot, sample), Math.max(0, rule.target - tower.bays.cargo(slot).amount()));
                    int move = Math.min(64, Math.min(best.fireIce, room));
                    if (move < Math.max(1, rule.minimum)) continue;
                    if (!tower.bays.put(slot, CargoLot.of(new ItemStack(fireIceItem, move)))) continue;
                    best.fireIce -= move;
                    FactoryTelemetry.produced(world, team, fireIceItem, move);
                }

                tower.debit(energyCost, cross);
                if (cross) tower.removeItem(LogisticsTower.SLOT_WARP, 1);
                tower.tripsTotal++;
                rule.served = now;
                tower.setChanged();
                data.setDirty();
                Research.record(world, team, "orbital_harvest");
                delivered = true;
            }
        }
    }

    public static final class Data extends SavedData {
        private static final String KEY = "sencly_orbital_collectors";
        record Key(UUID team, int system) {}
        static final class Site {
            int collectors, hydrogen, deuterium, fireIce;
        }
        final Map<Key, Site> entries = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(Data::new, Data::load), KEY);
        }

        public int count(UUID team, int system) {
            Site s = entries.get(new Key(team, system));
            return s == null ? 0 : s.collectors;
        }

        public int totalCount(UUID team) {
            int sum = 0;
            for (var e : entries.entrySet()) if (team.equals(e.getKey().team())) sum += e.getValue().collectors;
            return sum;
        }

        int deploy(UUID team, int system) {
            Site s = entries.computeIfAbsent(new Key(team, system), k -> new Site());
            s.collectors = Math.min(MAX_PER_GIANT, s.collectors + 1);
            setDirty();
            return s.collectors;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            for (var e : entries.entrySet()) {
                CompoundTag row = new CompoundTag();
                row.putUUID("Team", e.getKey().team());
                row.putInt("System", e.getKey().system());
                row.putInt("Count", e.getValue().collectors);
                row.putInt("H2", e.getValue().hydrogen);
                row.putInt("D2", e.getValue().deuterium);
                row.putInt("FireIce", e.getValue().fireIce);
                list.add(row);
            }
            tag.put("Sites", list);
            return tag;
        }

        private static Data load(CompoundTag tag, HolderLookup.Provider reg) {
            Data d = new Data();
            ListTag list = tag.getList("Sites", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag row = list.getCompound(i);
                if (!row.hasUUID("Team")) continue;
                Site s = new Site();
                s.collectors = Math.clamp(row.getInt("Count"), 0, MAX_PER_GIANT);
                s.hydrogen = Math.max(0, row.getInt("H2"));
                s.deuterium = Math.max(0, row.getInt("D2"));
                s.fireIce = Math.max(0, row.getInt("FireIce"));
                if (s.collectors > 0) d.entries.put(new Key(row.getUUID("Team"), row.getInt("System")), s);
            }
            return d;
        }
    }
}
