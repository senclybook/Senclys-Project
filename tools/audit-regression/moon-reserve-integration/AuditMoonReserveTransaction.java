package plan.sencly.stellaris;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Test harness only; callers must admit only fresh-tagged disposable fixtures. */
public final class AuditMoonReserveTransaction {
    public static final int VERSION = 213;
    static final int FLAGS = 2;
    private static final AttachmentType<Integer> MARK =
        AttachmentType.builder((Supplier<Integer>)() -> 0).serialize(Codec.INT).build();

    @EventBusSubscriber(modid="sencly_stellaris", bus=EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent public static void register(RegisterEvent event) {
            event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES,
                ResourceLocation.parse("sencly_stellaris:audit_r17_reserve_fixture"), () -> MARK);
        }
    }

    static boolean moonLevel(ServerLevel moon) {
        return moon.dimension().location().equals(ResourceLocation.parse("stellaris:moon"));
    }

    public static boolean processed(ServerLevel moon) {
        if (!moonLevel(moon) || !moon.getServer().isSameThread()) return false;
        var chunk = moon.getChunkSource().getChunkNow(0, 0);
        return chunk != null && chunk.hasData(MARK) && chunk.getData(MARK) == VERSION;
    }

    private record Write(BlockPos pos, BlockState original, BlockState target) {}

    public static boolean commit(ServerLevel moon, List<BlockPos> slots, BlockPos visibleMarker,
                                 Predicate<BlockPos> access, int failAfterWrites) {
        return commit(moon, slots, visibleMarker, access, null, failAfterWrites);
    }

    public static boolean commit(ServerLevel moon, List<BlockPos> slots, BlockPos visibleMarker,
                                 Predicate<BlockPos> access, java.util.function.BooleanSupplier verifyPlaced, int failAfterWrites) {
        if (!moonLevel(moon) || !moon.getServer().isSameThread() || slots.size() > 4) return false;
        LevelChunk chunk = moon.getChunkSource().getChunkNow(0, 0);
        if (chunk == null) return false;
        // Do not call getData for an absent attachment: its default can create state.
        if (chunk.hasData(MARK)) return false;
        var ore = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("stellaris:moon_desh_ore"));
        if (ore.isEmpty()) return false;
        var all = new ArrayList<BlockPos>();
        slots.forEach(p -> all.add(p.immutable()));
        all.add(visibleMarker.immutable());
        if (new HashSet<>(all).size() != all.size()) return false;
        var changes = new ArrayList<Write>();
        for (int i = 0; i < all.size(); i++) {
            var p = all.get(i);
            if (p.getX() < 0 || p.getX() >= 16 || p.getZ() < 0 || p.getZ() >= 16
                    || !moon.isInWorldBounds(p) || !moon.getWorldBorder().isWithinBounds(p)) return false;
            BlockState original = chunk.getBlockState(p);
            if (!original.isAir()) return false;
            boolean oreSlot = i < slots.size();
            if (oreSlot && access != null && !access.test(p)) return false;
            changes.add(new Write(p, original, (oreSlot ? ore.get() : Blocks.SOUL_LANTERN).defaultBlockState()));
        }

        var attempted = new ArrayList<Write>();
        boolean committed = false;
        try {
            if (failAfterWrites == 0) return false;
            for (var write : changes) {
                if (!moon.getBlockState(write.pos()).equals(write.original())) return false;
                attempted.add(write);
                if (!moon.setBlock(write.pos(), write.target(), FLAGS)) return false;
                if (attempted.size() == failAfterWrites) return false;
            }
            for (int i = 0; i < changes.size(); i++) {
                var write = changes.get(i);
                if (!moon.getBlockState(write.pos()).equals(write.target())
                        || (i < slots.size() && access != null && !access.test(write.pos()))) return false;
            }
            if (verifyPlaced != null && !verifyPlaced.getAsBoolean()) return false;
            chunk.setData(MARK, VERSION);
            committed = true;
            chunk.setUnsaved(true);
            return true;
        } finally {
            if (!committed) {
                if (chunk.hasData(MARK)) chunk.removeData(MARK);
                for (int i = attempted.size() - 1; i >= 0; i--) {
                    var write = attempted.get(i);
                    if (!moon.getBlockState(write.pos()).equals(write.original())) {
                        moon.setBlock(write.pos(), write.original(), FLAGS);
                        if (!moon.getBlockState(write.pos()).equals(write.original()))
                            throw new AssertionError("reserve rollback failed at " + write.pos());
                    }
                }
            }
        }
    }
}
