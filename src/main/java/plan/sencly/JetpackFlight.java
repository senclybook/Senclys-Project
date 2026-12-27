package plan.sencly;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class JetpackFlight {
    // Input never specifies velocity, cost, target player or number of pulses.
    record Input(int press, boolean held) implements CustomPacketPayload {
        static final Type<Input> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("sencly","jet_input"));
        static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.of(
            (b,r) -> b.writeInt(r.press).writeBoolean(r.held), b -> new Input(b.readInt(), b.readBoolean()));
        public Type<Input> type() { return TYPE; }
    }
    record Pulse(int press) implements CustomPacketPayload {
        static final Type<Pulse> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("sencly","jet_pulse"));
        static final StreamCodec<RegistryFriendlyByteBuf, Pulse> CODEC = StreamCodec.of(
            (b,r) -> b.writeInt(r.press), b -> new Pulse(b.readInt()));
        public Type<Pulse> type() { return TYPE; }
    }

    static final int HOLD_TICKS = 6;
    private record Hold(int press, int start, int tick, ResourceLocation dimension, ItemStack pack,
                        boolean confirmed, boolean launched) {
        boolean valid(ServerPlayer p) {
            return p.tickCount-tick < 9 && !p.isChangingDimension() && allowed(p)
                && dimension.equals(p.level().dimension().location()) && pack == Jetpack.equipped(p);
        }
    }
    private static final Map<ServerPlayer,Hold> held = new WeakHashMap<>();
    // An expired or invalidated press must not be armed again by its periodic keepalive.
    private static final Map<ServerPlayer,Integer> ended = new WeakHashMap<>();

    private static void end(ServerPlayer player, Hold hold) {
        held.remove(player);
        ended.put(player,hold.press);
    }

    // Only touched on the client main thread, including on an integrated server.
    static int press, pulses;

    static void register(IEventBus bus) {
        bus.addListener(JetpackFlight::payload);
        NeoForge.EVENT_BUS.addListener(JetpackFlight::tick);
    }

    private static void payload(RegisterPayloadHandlersEvent event) {
        var reg = event.registrar("2");
        reg.playToServer(Input.TYPE, Input.CODEC, (input,ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            Hold old = held.get(p);
            if (!input.held) {
                if (old != null) end(p,old);
                return;
            }
            if (!allowed(p)) {
                held.remove(p);
                ended.put(p,input.press);
                return;
            }
            if (Integer.valueOf(input.press).equals(ended.get(p))) return;
            if (old != null && old.press == input.press) {
                if (!old.valid(p)) {
                    end(p,old);
                    return;
                }
                held.put(p,new Hold(old.press,old.start,p.tickCount,old.dimension,old.pack,true,old.launched));
            } else {
                ended.remove(p);
                held.put(p,new Hold(input.press,p.tickCount,p.tickCount,p.level().dimension().location(),
                    Jetpack.equipped(p),false,false));
            }
        });
        reg.playToClient(Pulse.TYPE, Pulse.CODEC, (pulse,ctx) -> {
            if (pulse.press == press) pulses = Math.min(4,pulses+1);
        });
    }

    static boolean allowed(Player p) {
        return p.isAlive() && !p.isRemoved() && !p.isSpectator() && !p.getAbilities().flying
            && !p.isPassenger() && !p.isSleeping() && !p.isFallFlying() && !p.isInLiquid()
            && !p.isInWaterOrBubble() && !p.isSwimming() && !p.onClimbable()
            && !Jetpack.equipped(p).isEmpty();
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        // Vector Jetpack Mk.II Hover-Build Mode: sneak in mid-air without holding jump to stabilize altitude!
        ItemStack worn = Jetpack.equipped(p);
        Hold h = held.get(p);
        if (h == null && worn.is(WorkshopGear.VECTOR_JETPACK.get()) && p.isShiftKeyDown() && !p.onGround()
                && allowed(p)) {
            if (WorkshopGear.wornOut(worn)) {
                if (p.tickCount % 40 == 0)
                    p.displayClientMessage(net.minecraft.network.chat.Component.translatable("gear.sencly.worn"), true);
                return;
            }
            if (new FieldKit.Battery(worn).spend(WorkshopGear.VECTOR_HOVER_COST)) {
                p.resetFallDistance();
                if (p.tickCount % 4 == 0) {
                    p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME,
                        p.getX(), p.getY() + 0.4, p.getZ(), 2, 0.18, 0.05, 0.18, 0.01);
                }
                plan.sencly.research.Research.record(p.serverLevel(), plan.sencly.research.Research.teamId(p), "vector_flight");
            } else if (p.tickCount % 40 == 0) {
                p.displayClientMessage(net.minecraft.network.chat.Component.translatable("gear.sencly.low_power"), true);
            }
            return;
        }
        if (h == null) return;
        if (!h.valid(p)) {
            end(p,h);
            return;
        }
        // First input only arms the pack. A tap never sends the confirmation.
        if (!h.confirmed || p.tickCount-h.start < HOLD_TICKS-1) return;
        if (p.onGround() && h.launched) return;
        if (WorkshopGear.wornOut(h.pack)) {
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("gear.sencly.worn"),true);
            end(p,h);
            return;
        }
        boolean vector = h.pack.is(WorkshopGear.VECTOR_JETPACK.get());
        int cost = vector ? WorkshopGear.VECTOR_COST : h.pack.is(WorkshopGear.CHEST.get()) ? WorkshopGear.RIG_COST : Jetpack.COST;
        if (!new FieldKit.Battery(h.pack).spend(cost)) {
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("gear.sencly.low_power"), true);
            end(p,h);
            return;
        }
        if(!h.launched){
            var team=plan.sencly.research.Research.teamId(p);
            plan.sencly.research.Research.record(p.serverLevel(),team,"powered_lift");
            if(vector)plan.sencly.research.Research.record(p.serverLevel(),team,"vector_flight");
            if(WorkshopGear.sealed(p))plan.sencly.research.Research.record(p.serverLevel(),team,"eva_test");
        }
        if(!h.launched||Math.floorMod(p.tickCount-h.start,20)==0)WorkshopGear.wear(h.pack,p);
        if (!h.launched)
            held.put(p,new Hold(h.press,h.start,h.tick,h.dimension,h.pack,true,true));
        // ServerPlayer travel velocity alone does not represent a remote player's fall.
        // A pulse high above the ground must not instantly cancel accumulated fall damage.
        double actualY = p.getKnownMovement().y;
        if (actualY >= -0.08) p.resetFallDistance();
        boost(p);
        if (vector && p.tickCount % 3 == 0) {
            p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME,
                p.getX(), p.getY() + 0.35, p.getZ(), 3, 0.22, 0.08, 0.22, 0.02);
        }
        PacketDistributor.sendToPlayer(p,new Pulse(h.press));
    }

    static double lift(double y, boolean vector) {
        double cap = vector ? 0.42 : 0.31;
        double step = vector ? 0.175 : 0.145;
        return Math.max(y, Math.min(cap, y + step));
    }

    static double lift(double y) { return lift(y, false); }

    static void boost(Player p) {
        boolean vector = Jetpack.equipped(p).is(WorkshopGear.VECTOR_JETPACK.get());
        var v = p.getDeltaMovement();
        double vy = p.onGround() ? Math.max(vector ? 0.42 : 0.31, v.y) : lift(v.y, vector);
        double hx = vector ? Math.clamp(v.x * 1.08, -0.72, 0.72) : v.x;
        double hz = vector ? Math.clamp(v.z * 1.08, -0.72, 0.72) : v.z;
        p.setDeltaMovement(hx, vy, hz);
    }
}
