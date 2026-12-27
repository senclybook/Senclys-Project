package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.multiblock.BuildPlanner.*;
import plan.sencly.multiblock.Construction.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockHost.*;

/** Send only a palette, relative positions and per-cell survey state. The server holds the actual quote. */
@EventBusSubscriber(modid="sencly")
public final class MultiblockNet {
    private MultiblockNet(){}
    static volatile Hologram latest;
    static volatile long receivedAtMs;
    public static void clearPreview(){latest=null;}

    public record Ghost(BlockPos pos,Role role,State state,String expected,String old){}
    public record Bill(String id,int need,int available,int giveBack){}
    public record Hologram(ResourceLocation dimension,BlockPos origin,long session,String blueprint,int version,
            int tiers,Facing facing,int layer,boolean whole,int crates,boolean canBuild,String fault,String gate,
            List<Ghost> ghosts,List<Bill> bills,boolean open,SitePalette choices,boolean history,boolean canDismantle,
            int baseTier,int anchor) implements CustomPacketPayload {
        static final Type<Hologram> TYPE=new Type<>(ResourceLocation.parse("sencly:multiblock_hologram"));
        static final StreamCodec<RegistryFriendlyByteBuf,Hologram> CODEC=StreamCodec.ofMember(Hologram::write,Hologram::read);
        @Override public Type<Hologram> type(){return TYPE;}
        MultiblockBlueprint design(){
            var bp=MultiblockBlueprint.byId(blueprint);
            return version==1?bp.historic():bp.anchored(anchor);
        }
        boolean delta(){return baseTier>0&&baseTier<tiers;}
        private void write(RegistryFriendlyByteBuf b){
            b.writeResourceLocation(dimension);b.writeBlockPos(origin);b.writeLong(session);
            b.writeUtf(blueprint,80);b.writeByte(version);b.writeByte(tiers);b.writeEnum(facing);b.writeByte(layer);
            b.writeBoolean(whole);b.writeByte(crates);b.writeBoolean(canBuild);b.writeUtf(fault,64);b.writeUtf(gate,80);b.writeBoolean(open);b.writeVarInt(choices.code());b.writeBoolean(history);b.writeBoolean(canDismantle);
            b.writeByte(baseTier);b.writeByte(anchor);
            Map<String,Integer> palette=new LinkedHashMap<>();
            for(Ghost g:ghosts){
                palette.computeIfAbsent(g.expected,k->palette.size());
                palette.computeIfAbsent(g.old,k->palette.size());
            }
            b.writeVarInt(palette.size());
            for(String name:palette.keySet())b.writeUtf(name,256);
            b.writeVarInt(ghosts.size());
            for(Ghost g:ghosts){
                b.writeByte(g.pos.getX()-origin.getX());b.writeByte(g.pos.getY()-origin.getY());b.writeByte(g.pos.getZ()-origin.getZ());
                b.writeEnum(g.role);b.writeEnum(g.state);b.writeVarInt(palette.get(g.expected));b.writeVarInt(palette.get(g.old));
            }
            b.writeVarInt(bills.size());
            for(Bill bill:bills){
                b.writeUtf(bill.id,256);b.writeVarInt(bill.need);b.writeVarInt(bill.available);b.writeVarInt(bill.giveBack);
            }
        }
        private static int size(RegistryFriendlyByteBuf b,int max){
            int n=b.readVarInt();if(n<0||n>max)throw new IllegalArgumentException("Invalid survey length "+n);return n;
        }
        private static Hologram read(RegistryFriendlyByteBuf b){
            var dim=b.readResourceLocation();var origin=b.readBlockPos();long session=b.readLong();
            String id=b.readUtf(80);int version=b.readByte(),tiers=b.readByte();
            Facing facing=b.readEnum(Facing.class);int layer=b.readByte();
            boolean all=b.readBoolean();int crates=b.readByte();boolean ready=b.readBoolean();
            String fault=b.readUtf(64),gate=b.readUtf(80);boolean open=b.readBoolean();
            SitePalette choices=new SitePalette(b.readVarInt());boolean history=b.readBoolean();boolean canDismantle=b.readBoolean();
            int base=b.readUnsignedByte(),anchor=b.readUnsignedByte();
            String[] palette=new String[size(b,8192)];
            for(int i=0;i<palette.length;i++)palette[i]=b.readUtf(256);
            List<Ghost> ghosts=new ArrayList<>();
            for(int i=size(b,8192);i>0;i--){
                BlockPos pos=origin.offset(b.readByte(),b.readByte(),b.readByte());
                ghosts.add(new Ghost(pos,b.readEnum(Role.class),b.readEnum(State.class),palette[b.readVarInt()],palette[b.readVarInt()]));
            }
            List<Bill> bills=new ArrayList<>();
            for(int i=size(b,256);i>0;i--)bills.add(new Bill(b.readUtf(256),b.readVarInt(),b.readVarInt(),b.readVarInt()));
            return new Hologram(dim,origin,session,id,version,tiers,facing,layer,all,crates,ready,fault,gate,List.copyOf(ghosts),List.copyOf(bills),open,choices,history,canDismantle,base,anchor);
        }
    }
    public record Request(long session,int version,int tiers,Facing facing,int layer,boolean whole,boolean build,SitePalette choices,boolean dismantle)
            implements CustomPacketPayload {
        public Request(long session,int version,int tiers,Facing facing,int layer,boolean whole,boolean build,SitePalette choices){
            this(session,version,tiers,facing,layer,whole,build,choices,false);
        }
        static final Type<Request> TYPE=new Type<>(ResourceLocation.parse("sencly:site_options"));
        static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of((b,r)->{
            b.writeLong(r.session);b.writeByte(r.version);b.writeByte(r.tiers);b.writeEnum(r.facing);
            b.writeByte(r.layer);b.writeBoolean(r.whole);b.writeBoolean(r.build);b.writeVarInt(r.choices.code());b.writeBoolean(r.dismantle);
        },b->new Request(b.readLong(),b.readByte(),b.readByte(),b.readEnum(Facing.class),b.readByte(),b.readBoolean(),b.readBoolean(),new SitePalette(b.readVarInt()),b.readBoolean()));
        @Override public Type<Request> type(){return TYPE;}
    }
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("6");
        registrar.playToClient(Hologram.TYPE,Hologram.CODEC,(msg,ctx)->{
            latest=msg;receivedAtMs=System.currentTimeMillis();
            if(msg.open)SiteScreen.open(msg);
        });
        registrar.playToServer(Request.TYPE,Request.CODEC,(request,ctx)->{
            if(!(ctx.player() instanceof ServerPlayer p)||!Construction.equipped(p))return;
            var s=SESSIONS.get(p.getUUID());
            if(s==null||!s.valid(p)){
                p.displayClientMessage(Component.translatable("build.sencly.target"),true);
                return;
            }
            if(request.session!=s.token||s.at==p.serverLevel().getGameTime())return;
            if(!(p.serverLevel().getBlockEntity(s.origin) instanceof MultiblockHost host)){
                p.displayClientMessage(Component.translatable("build.sencly.target"),true);
                return;
            }
            if(request.dismantle){
                if(s.quote.baseTier()>0)return;
                SESSIONS.remove(p.getUUID());
                if(Construction.dismantle(p,s.origin,host,s.quote.options()))inspect(p,s.origin,host,false);
                else open(p,s.origin,host,s.quote.options(),true);
                return;
            }
            if(request.build){confirm(p,s.origin,host);return;}
            int rev=request.version==1&&version(host)!=2&&host.blueprint().historic()!=null?1:2;
            var bp=rev==1?host.blueprint().historic():host.blueprint();
            if(request.tiers<1||request.tiers>bp.maxTiers()||!request.choices.valid(bp,request.tiers))return;
            open(p,s.origin,host,new Options(rev,request.tiers,request.facing,request.layer,request.whole,request.choices),true);
        });
    }
    private static final Map<UUID,Session> SESSIONS=new HashMap<>();
    private record Session(long token,ResourceLocation level,BlockPos origin,long at,Quote quote){
        boolean valid(ServerPlayer p){
            var world=p.serverLevel();
            return p.isAlive()&&!p.isSpectator()&&world.dimension().location().equals(level)
                &&p.blockPosition().closerThan(origin,Construction.RANGE)&&world.hasChunkAt(origin)
                &&world.getGameTime()>=at&&world.getGameTime()-at<2400;
        }
    }
    @SubscribeEvent public static void logout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer p)SESSIONS.remove(p.getUUID());
    }
    static void showControls(ServerPlayer p){
        Session s=SESSIONS.get(p.getUUID());
        if(s!=null&&s.valid(p)&&p.serverLevel().getBlockEntity(s.origin) instanceof MultiblockHost h)
            open(p,s.origin,h,s.quote.options(),true);
        else p.displayClientMessage(Component.translatable("build.sencly.target"),true);
    }
    static void confirm(ServerPlayer p,BlockPos origin,MultiblockHost host){
        var s=SESSIONS.remove(p.getUUID());
        if(s==null||!s.origin.equals(origin)||!s.valid(p)||!s.quote.bp().controllerId().equals(host.blueprint().controllerId())){
            inspect(p,origin,host,true);return;
        }
        if(s.quote.buildable()&&Construction.commit(p,origin,host,s.quote))inspect(p,origin,host,false);
        else open(p,origin,host,s.quote.options(),true);
    }
    static void inspect(ServerPlayer p,BlockPos origin,MultiblockHost host,boolean controls){
        var check=host.refreshNow(p.serverLevel());
        var bp=activeDesign(host);
        var s=SESSIONS.get(p.getUUID());
        if(controls&&s!=null&&s.valid(p)&&s.origin.equals(origin)&&s.quote.bp()==bp){
            open(p,origin,host,s.quote.options(),true,check);return;
        }
        Facing face=check.facing();
        if(check.mismatches().size()>=bp.slotsForTiers(1).stream().filter(Slot::material).count())
            face=host.preferredFacing();
        int first=bp.layers(check.tiers()).getFirst();
        if(!check.mismatches().isEmpty()){
            var issue=check.mismatches().stream().filter(Mismatch::occupied).findFirst().orElse(check.mismatches().getFirst());
            first=issue.pos().y()-origin.getY();
        }
        open(p,origin,host,new Options(bp.version(),check.tiers(),face,first,true),controls,check);
    }
    private static void open(ServerPlayer p,BlockPos origin,MultiblockHost host,Options req,boolean gui){
        open(p,origin,host,req,gui,host.refreshNow(p.serverLevel()));
    }
    private static void open(ServerPlayer p,BlockPos origin,MultiblockHost host,Options req,boolean gui,CheckResult check){
        var world=p.serverLevel();
        if(!world.hasChunkAt(origin)||!p.blockPosition().closerThan(origin,Construction.RANGE))return;
        var quote=Construction.survey(p,origin,host,req,check);
        var op=quote.options();
        if(!gui&&!check.formed()){
            var issue=quote.plan().lines().stream().filter(l->l.state()!=State.PRESENT)
                .min(Comparator.comparingInt(l->PreviewRules.priority(l.state()))).orElse(null);
            if(issue!=null)p.displayClientMessage(Component.translatable("build.sencly.point",
                Component.translatable(PreviewRules.hint(issue.role(),issue.state())),toBlockPos(issue.pos()).toShortString()),true);
        }
        long id=world.random.nextLong();
        SESSIONS.put(p.getUUID(),new Session(id,world.dimension().location(),origin.immutable(),world.getGameTime(),quote));
        var cells=new ArrayList<Ghost>();
        var totals=new LinkedHashSet<String>();
        for(var line:quote.plan().lines()){
            if(line.role()==Role.AIR&&line.state()==State.PRESENT)continue;
            cells.add(new Ghost(toBlockPos(line.pos()),line.role(),line.state(),line.chosen(),line.old()));
            if(line.role()!=Role.CONTROLLER&&line.role()!=Role.AIR)totals.add(line.chosen());
        }
        totals.addAll(quote.plan().excess().keySet());
        var bills=new ArrayList<Bill>();
        var stock=quote.supply().available();
        for(String material:totals)bills.add(new Bill(material,quote.plan().required().getOrDefault(material,0),
                stock.getOrDefault(material,0),quote.plan().excess().getOrDefault(material,0)));
        boolean canDismantle=host.canDismantle()&&quote.plan().lines().stream().anyMatch(l->l.role()!=Role.CONTROLLER&&l.role()!=Role.AIR&&l.state()==State.PRESENT);
        PacketDistributor.sendToPlayer(p,new Hologram(world.dimension().location(),origin,id,quote.bp().id(),
                op.version(),op.tiers(),op.facing(),op.layer(),op.whole(),quote.supply().crateCount(),quote.buildable(),
                quote.fault(),quote.gate(),cells,bills,gui,op.palette(),version(host)!=2&&host.blueprint().historic()!=null,
                canDismantle,quote.baseTier(),quote.bp().anchor()));
    }
}
