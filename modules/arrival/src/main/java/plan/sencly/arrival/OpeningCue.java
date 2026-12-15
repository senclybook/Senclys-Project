package plan.sencly.arrival;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.Route;

/** One arrival per player. The camera flies toward the actual recovery site. */
public record OpeningCue(BlockPos wreck) implements CustomPacketPayload {
    public static volatile boolean pending;
    public static volatile BlockPos target=BlockPos.ZERO;
    static final Type<OpeningCue> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sencly","opening"));
    @Override public Type<OpeningCue> type() { return TYPE; }
    record Ready() implements CustomPacketPayload {
        static final Type<Ready> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sencly","terrain_ready"));
        @Override public Type<Ready> type() { return TYPE; }
    }
    record Finished() implements CustomPacketPayload {
        static final Type<Finished> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sencly","landed"));
        @Override public Type<Finished> type() { return TYPE; }
    }
    static void register(RegisterPayloadHandlersEvent e) {
        e.registrar("3").playToServer(Ready.TYPE,StreamCodec.<RegistryFriendlyByteBuf,Ready>unit(new Ready()),(msg,ctx)->{
            if(!(ctx.player() instanceof net.minecraft.server.level.ServerPlayer p) ||
                    p.level().dimension()!=net.minecraft.world.level.Level.OVERWORLD) return;
            Route r=Route.get(p.server.overworld());
            if(!r.deferred || r.wreck==null || !r.awaiting.contains(p.getUUID()) ||
                !r.pendingArrival.contains(p.getUUID()) ||
                r.watching.putIfAbsent(p.getUUID(),p.server.overworld().getGameTime()+600L)!=null) return;
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,new OpeningCue(r.wreck));
        });
        e.registrar("3").playToServer(Finished.TYPE,StreamCodec.<RegistryFriendlyByteBuf,Finished>unit(new Finished()),(msg,ctx)->{
            if(!(ctx.player() instanceof net.minecraft.server.level.ServerPlayer p)) return;
            var level=p.server.overworld();
            Route r=Route.get(level);
            if(r.watching.remove(p.getUUID())==null || !r.pendingArrival.remove(p.getUUID())) return;
            r.setDirty();
            Wreck.land(level,r);
        });
        e.registrar("3").playToClient(TYPE,StreamCodec.of((b,cue)->b.writeBlockPos(cue.wreck()),b->new OpeningCue(b.readBlockPos())),
            (cue,ctx)->{ target=cue.wreck(); pending=true; });
    }
}
