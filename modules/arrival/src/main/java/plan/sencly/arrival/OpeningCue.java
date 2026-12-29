package plan.sencly.arrival;

import java.util.List;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.Route;

/** One flight per survivor. Only the server can announce a site or confirm receipt. */
public record OpeningCue(BlockPos wreck) implements CustomPacketPayload {
    public static volatile boolean pending;
    public static volatile BlockPos target=BlockPos.ZERO;

    record Caption(float from, float to, Component text) {}
    static final List<Caption> CAPTIONS=List.of(
        new Caption(.35f,2.10f,Component.translatable("arrival.sencly.airlock")),
        new Caption(2.25f,4.10f,Component.translatable("arrival.sencly.escape")),
        new Caption(4.25f,6.05f,Component.translatable("arrival.sencly.silence")),
        new Caption(6.65f,8.20f,Component.translatable("arrival.sencly.contact"))
    );
    static final Component SKIP=Component.translatable("arrival.sencly.skip");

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

    enum Stage { HATCH, SIGNAL, RECEIVED, WAITING }
    record Beacon(BlockPos site, Stage stage) implements CustomPacketPayload {
        static final Type<Beacon> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sencly_arrival","beacon"));
        static final StreamCodec<RegistryFriendlyByteBuf,Beacon> CODEC=StreamCodec.of(
            (buf,msg)->{buf.writeBlockPos(msg.site());buf.writeEnum(msg.stage());},
            buf->new Beacon(buf.readBlockPos(),buf.readEnum(Stage.class)));
        @Override public Type<Beacon> type() { return TYPE; }
    }
    record Guide(Beacon beacon,long received) {}
    static volatile Guide guide;

    static void register(RegisterPayloadHandlersEvent e) {
        var network=e.registrar("3");
        network.playToServer(Ready.TYPE,StreamCodec.<RegistryFriendlyByteBuf,Ready>unit(new Ready()),(msg,ctx)->{
            if(!(ctx.player() instanceof ServerPlayer p) || p.level().dimension()!=Level.OVERWORLD) return;
            Route r=Route.get(p.server.overworld());
            if(r.wreck==null || !r.awaiting.contains(p.getUUID())) return;
            if(!r.deferred) {
                Wreck.guide(p,r);
                return;
            }
            if(!r.pendingArrival.contains(p.getUUID()) ||
                r.watching.putIfAbsent(p.getUUID(),p.server.overworld().getGameTime()+600L)!=null) return;
            PacketDistributor.sendToPlayer(p,new OpeningCue(r.wreck));
        });
        network.playToServer(Finished.TYPE,StreamCodec.<RegistryFriendlyByteBuf,Finished>unit(new Finished()),(msg,ctx)->{
            if(!(ctx.player() instanceof ServerPlayer p)) return;
            var level=p.server.overworld();
            Route r=Route.get(level);
            if(r.watching.remove(p.getUUID())==null || !r.pendingArrival.remove(p.getUUID())) return;
            r.setDirty();
            Wreck.land(level,r);
        });
        network.playToClient(TYPE,StreamCodec.of((b,cue)->b.writeBlockPos(cue.wreck()),b->new OpeningCue(b.readBlockPos())),
            (cue,ctx)->{ guide=null; target=cue.wreck(); pending=true; });
        network.playToClient(Beacon.TYPE,Beacon.CODEC,(msg,ctx)->guide=new Guide(msg,Util.getMillis()));
    }
}
