package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/** Streams compact 3D multiblock ghost hologram previews from server to client. */
@EventBusSubscriber(modid = "sencly")
public final class MultiblockNet {
    private MultiblockNet() {}

    static volatile Hologram latest;
    static volatile long receivedAtMs;

    public static void clearPreview() { latest = null; }

    public record Ghost(BlockPos pos, byte kind, String expectedBlockId, String controllerId) {}

    public record Hologram(ResourceLocation dimension, BlockPos origin, List<Ghost> ghosts) implements CustomPacketPayload {
        public static final Type<Hologram> TYPE = new Type<>(ResourceLocation.parse("sencly:multiblock_hologram"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Hologram> CODEC = StreamCodec.ofMember(Hologram::write, Hologram::read);

        @Override public Type<Hologram> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf b) {
            b.writeResourceLocation(dimension);
            b.writeBlockPos(origin);
            b.writeVarInt(ghosts.size());
            for (Ghost g : ghosts) {
                b.writeBlockPos(g.pos);
                b.writeByte(g.kind);
                b.writeUtf(g.expectedBlockId, 64);
                b.writeUtf(g.controllerId(), 64);
            }
        }

        private static Hologram read(RegistryFriendlyByteBuf b) {
            ResourceLocation dim = b.readResourceLocation();
            BlockPos origin = b.readBlockPos();
            int n = Math.min(256, b.readVarInt());
            List<Ghost> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                list.add(new Ghost(b.readBlockPos(), b.readByte(), b.readUtf(64), b.readUtf(64)));
            }
            return new Hologram(dim, origin, List.copyOf(list));
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(Hologram.TYPE, Hologram.CODEC, (msg, ctx) -> {
            latest = msg;
            receivedAtMs = System.currentTimeMillis();
        });
    }

    private static byte kindForRole(Role role) {
        return switch (role) {
            case GLASS -> (byte) 2;
            case BASE_CASING -> (byte) 4;
            case CHEM_CASING -> (byte) 5;
            case LOGISTICS_CASING -> (byte) 6;
            case LOGISTICS_BASE -> (byte) 7;
            case DYSON_CASING -> (byte) 8;
            case DYSON_BASE -> (byte) 9;
            default -> (byte) 1;
        };
    }

    /** Sends every mismatch slot (or next stack ring preview if formed) to the player for 20s 3D hologram display. */
    public static void sendPreview(ServerPlayer player, BlockPos origin, CheckResult res, MultiblockBlueprint bp) {
        List<Ghost> ghosts = new ArrayList<>();
        if (!res.formed()) {
            for (Mismatch m : res.mismatches()) {
                byte kind = m.occupied() ? (byte) 3 : switch (m.expected()) {
                    case AIR -> (byte) 3;
                    default -> kindForRole(m.expected());
                };
                ghosts.add(new Ghost(MultiblockHost.toBlockPos(m.pos()), kind, m.preferredBlockId(), bp.controllerId()));
            }
        } else if (res.tiers() < bp.maxTiers()) {
            // Show soft expansion ghost for next stackable tier!
            int nextTier = res.tiers() + 1;
            for (Slot s : bp.slotsForTiers(nextTier)) {
                if (s.ly() >= res.tiers() && s.role() != Role.AIR) {
                    BlockPos wp = MultiblockHost.toBlockPos(res.facing().toWorld(MultiblockHost.toPos(origin), s.lx(), s.ly(), s.lz()));
                    ghosts.add(new Ghost(wp, kindForRole(s.role()), s.preferredBlockId(), bp.controllerId()));
                }
            }
        }
        PacketDistributor.sendToPlayer(player, new Hologram(player.serverLevel().dimension().location(), origin, ghosts));
    }
}
