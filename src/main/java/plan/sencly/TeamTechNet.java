package plan.sencly;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.personal.PersonalTech;
import plan.sencly.research.Research;
import plan.sencly.research.ResearchTree;

/** Display data only travels downstream. A request can only name an existing node in the current team. */
@EventBusSubscriber(modid="sencly")
public final class TeamTechNet {
    private TeamTechNet() {}
    private static final Map<ServerPlayer,UUID> sessions=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> lastPurchase=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> last=new WeakHashMap<>();
    static volatile Snapshot latest;
    record Request(UUID session,String team,String id) implements CustomPacketPayload {
        static final Type<Request> TYPE=new Type<>(ResourceLocation.parse("sencly:team_tech_request"));
        static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
            (b,r)->{b.writeUUID(r.session); b.writeUtf(r.team,36); b.writeUtf(r.id,48);},
            b->new Request(b.readUUID(),b.readUtf(36),b.readUtf(48)));
        @Override public Type<Request> type(){return TYPE;}
    }
    record Node(String id,String title,String parent,String detail,int row,int col,int blue,int red,int yellow,
                boolean done,boolean ready) {
        boolean affordable(Snapshot s){return s.blue>=blue && s.red>=red && s.yellow>=yellow;}
    }
    record Snapshot(UUID session,boolean open,String team,String name,int blue,int red,int yellow,
                    boolean near,List<Node> nodes,String message) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.parse("sencly:team_tech_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.ofMember(Snapshot::write,Snapshot::read);
        @Override public Type<Snapshot> type(){return TYPE;}
        private void write(RegistryFriendlyByteBuf b){
            b.writeUUID(session); b.writeBoolean(open); b.writeUtf(team,36); b.writeUtf(name);
            b.writeVarInt(blue); b.writeVarInt(red); b.writeVarInt(yellow); b.writeBoolean(near);
            b.writeByte(nodes.size());
            for(var n:nodes){
                b.writeUtf(n.id); b.writeUtf(n.title); b.writeUtf(n.parent); b.writeUtf(n.detail);
                b.writeByte(n.row); b.writeByte(n.col);
                b.writeVarInt(n.blue); b.writeVarInt(n.red); b.writeVarInt(n.yellow);
                b.writeBoolean(n.done); b.writeBoolean(n.ready);
            }
            b.writeUtf(message);
        }
        private static Snapshot read(RegistryFriendlyByteBuf b){
            UUID session=b.readUUID(); boolean open=b.readBoolean();
            String team=b.readUtf(36),name=b.readUtf();
            int blue=b.readVarInt(),red=b.readVarInt(),yellow=b.readVarInt();
            boolean near=b.readBoolean();
            List<Node> nodes=new ArrayList<>();
            for(int i=b.readUnsignedByte();i>0;i--) nodes.add(new Node(b.readUtf(),b.readUtf(),b.readUtf(),b.readUtf(),
                b.readUnsignedByte(),b.readUnsignedByte(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                b.readBoolean(),b.readBoolean()));
            return new Snapshot(session,open,team,name,blue,red,yellow,near,List.copyOf(nodes),b.readUtf());
        }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("2");
        registrar.playToClient(Snapshot.TYPE,Snapshot.CODEC,(view,ctx)->latest=view);
        registrar.playToServer(Request.TYPE,Request.CODEC,(r,ctx)->{
            if(!(ctx.player() instanceof ServerPlayer p) || !r.session.equals(sessions.get(p))) return;
            long now=p.serverLevel().getGameTime();
            var limiter=r.id.isEmpty()?last:lastPurchase;
            if(Objects.equals(limiter.get(p),now)) return;
            limiter.put(p,now);
            String msg="";
            UUID team=Research.teamId(p);
            if(!r.id.isEmpty()){
                if(team==null || !team.toString().equals(r.team)) msg="队伍已变，请重新确认";
                else if(!Research.nearLab(p)) msg="请靠近矩阵研究站";
                else {
                    boolean success=ResearchTree.NODES.containsKey(r.id) ? Research.research(p,r.id) :
                        PersonalTech.nodes().stream().anyMatch(n->n.id().equals(r.id)) && PersonalTech.unlock(p,r.id)==1;
                    msg=success?"全队已解锁":"未提交，请核对进度";
                }
            }
            send(p,r.session,false,msg);
        });
    }
    public static void open(ServerPlayer p){
        UUID token=UUID.randomUUID();
        sessions.put(p,token);
        last.remove(p);
        lastPurchase.remove(p);
        send(p,token,true,"");
    }
    private static void send(ServerPlayer p,UUID token,boolean open,String msg){
        UUID team=Research.teamId(p);
        var wallet=Research.available(p);
        var nodes=new ArrayList<Node>();
        for(var n:ResearchTree.NODES.values()){
            String title=switch(n.id()){
                case "energy"->"能量矩阵";
                case "structure"->"结构矩阵";
                default->n.label();
            };
            String detail=switch(n.id()){
                case "energy"->"用储能基片制作能量矩阵。";
                case "structure"->"解锁晶构基片和光晶格的配方。";
                case "precision"->"可制作堵料报警器，检测运输带堵塞。";
                default->n.label();
            };
            nodes.add(new Node(n.id(),title,n.parents().isEmpty()?"":n.parents().getFirst(),detail,0,nodes.size(),
                n.cost().blue(),n.cost().red(),n.cost().yellow(),team!=null && Research.isUnlocked(p,n.id()),
                team!=null && n.parents().stream().allMatch(id->Research.isUnlocked(p,id))));
        }
        // One team lookup and legacy migration check per snapshot, not per upgrade.
        var personal=team==null?null:Research.personal(p);
        for(var n:PersonalTech.nodes()){
            var t=n.track();
            int current=personal==null?-1:PersonalTech.rank(personal,t);
            int cost=n.tier().cost();
            nodes.add(new Node(n.id(),t.title+" "+n.rank(),n.rank()==1?"":t.id+"_"+(n.rank()-1),
                t.effect(n.rank()),t.ordinal()+1,n.rank()-1,
                n.tier().matrix().equals("matrix_blue")?cost:0,n.tier().matrix().equals("matrix_red")?cost:0,
                n.tier().matrix().equals("matrix_yellow")?cost:0,current>=n.rank(),current+1==n.rank()));
        }
        PacketDistributor.sendToPlayer(p,new Snapshot(token,open,team==null?"":team.toString(),
            team==null?"队伍不可用":Research.teamName(p),wallet.blue(),wallet.red(),wallet.yellow(),
            p.isAlive() && !p.isSpectator() && Research.nearLab(p),List.copyOf(nodes),msg));
    }
}
