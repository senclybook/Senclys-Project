package plan.sencly;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.multiblock.MultiblockHost;

/** One read-only snapshot. Only the original operator may commit a server-validated selection. */
final class AssemblyCatalog {
    private AssemblyCatalog() {}
    private record Session(UUID token,WeakReference<Assembler> cell,String previous,long expires) {}
    private static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    record Open(UUID token, String current, List<String> jobs) implements CustomPacketPayload {
        static final Type<Open> TYPE=new Type<>(ResourceLocation.parse("sencly:assembly_catalog"));
        static final StreamCodec<RegistryFriendlyByteBuf,Open> CODEC=StreamCodec.of(
            (b,v)->{
                b.writeUUID(v.token);
                b.writeUtf(v.current);
                b.writeCollection(v.jobs,(out,id)->out.writeUtf(id));
            },
            b->new Open(b.readUUID(),b.readUtf(),b.readList(in->in.readUtf())));
        @Override public Type<Open> type(){return TYPE;}
    }
    record Choose(UUID token,ResourceLocation recipe) implements CustomPacketPayload {
        static final Type<Choose> TYPE=new Type<>(ResourceLocation.parse("sencly:assembly_choose"));
        static final StreamCodec<RegistryFriendlyByteBuf,Choose> CODEC=StreamCodec.of(
            (b,v)->{b.writeUUID(v.token);b.writeResourceLocation(v.recipe);},
            b->new Choose(b.readUUID(),b.readResourceLocation()));
        @Override public Type<Choose> type(){return TYPE;}
    }
    static void register(RegisterPayloadHandlersEvent event) {
        var registrar=event.registrar("1");
        registrar.playToClient(Open.TYPE,Open.CODEC,(m,c)->c.enqueueWork(()->AssemblyScreen.show(m)));
        registrar.playToServer(Choose.TYPE,Choose.CODEC,(m,c)->{
            if(c.player() instanceof ServerPlayer p)c.enqueueWork(()->choose(p,m));
        });
    }
    static void open(ServerPlayer p,Assembler cell) {
        if(!MultiblockHost.editAllowed(p,cell.getBlockPos())||!cell.claimFor(p))return;
        List<String> jobs=cell.catalog();
        if(jobs.isEmpty()){Sencly.tell(p,Words.tr("asm.unavailable"));return;}
        var s=new Session(UUID.randomUUID(),new WeakReference<>(cell),cell.recipeId,p.serverLevel().getGameTime()+6000);
        sessions.put(p,s);
        PacketDistributor.sendToPlayer(p,new Open(s.token,s.previous,jobs));
    }
    private static void choose(ServerPlayer p,Choose request){
        Session s=sessions.remove(p);
        if(s==null||!s.token.equals(request.token))return;
        Assembler cell=s.cell.get();
        var level=p.serverLevel();
        if(cell==null||cell.isRemoved()||cell.getLevel()!=level||level.getGameTime()>s.expires
            ||!s.previous.equals(cell.recipeId)||!level.hasChunkAt(cell.getBlockPos())
            ||level.getBlockEntity(cell.getBlockPos())!=cell||!p.canInteractWithBlock(cell.getBlockPos(),1.0)
            ||(!p.getMainHandItem().isEmpty()&&!p.getMainHandItem().is(Sencly.TERMINAL.get()))
            ||!MultiblockHost.editAllowed(p,cell.getBlockPos())
            ||!cell.claimFor(p)||!cell.choose(request.recipe)){
            Sencly.tell(p,Words.tr("asm.stale"));
            return;
        }
        cell.describe(p);
    }
}
