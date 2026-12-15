package plan.sencly;

import java.util.*;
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
    private static final Map<ServerPlayer,Long> lastOpen=new WeakHashMap<>();
    static volatile Snapshot latest;

    record OpenRequest() implements CustomPacketPayload {
        static final Type<OpenRequest> TYPE=new Type<>(ResourceLocation.parse("sencly:team_tech_open"));
        static final StreamCodec<RegistryFriendlyByteBuf,OpenRequest> CODEC=StreamCodec.unit(new OpenRequest());
        @Override public Type<OpenRequest> type(){return TYPE;}
    }

    record Request(UUID session,String team,String id) implements CustomPacketPayload {
        static final Type<Request> TYPE=new Type<>(ResourceLocation.parse("sencly:team_tech_request"));
        static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
            (b,r)->{b.writeUUID(r.session); b.writeUtf(r.team,36); b.writeUtf(r.id,48);},
            b->new Request(b.readUUID(),b.readUtf(36),b.readUtf(48)));
        @Override public Type<Request> type(){return TYPE;}
    }

    record Node(String id,String title,List<String> parents,String detail,String icon,boolean personal,int row,int col,
                int blue,int red,int yellow,boolean done,boolean ready) {
        boolean affordable(Snapshot s){return s.blue>=blue && s.red>=red && s.yellow>=yellow;}
    }

    record Snapshot(UUID session,boolean open,String team,String name,int blue,int red,int yellow,
                    boolean canSubmit,boolean unlocked,List<Node> nodes,String message) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.parse("sencly:team_tech_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.ofMember(Snapshot::write,Snapshot::read);
        @Override public Type<Snapshot> type(){return TYPE;}
        private void write(RegistryFriendlyByteBuf b){
            b.writeUUID(session); b.writeBoolean(open); b.writeUtf(team,36); b.writeUtf(name);
            b.writeVarInt(blue); b.writeVarInt(red); b.writeVarInt(yellow);
            b.writeBoolean(canSubmit); b.writeBoolean(unlocked);
            b.writeByte(nodes.size());
            for(var n:nodes){
                b.writeUtf(n.id); b.writeUtf(n.title);
                b.writeByte(n.parents.size());
                for(String parent:n.parents) b.writeUtf(parent);
                b.writeUtf(n.detail); b.writeUtf(n.icon); b.writeBoolean(n.personal);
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
            boolean canSubmit=b.readBoolean(), unlocked=b.readBoolean();
            List<Node> nodes=new ArrayList<>();
            for(int i=b.readUnsignedByte();i>0;i--) {
                String id=b.readUtf(), title=b.readUtf();
                int pCount=b.readUnsignedByte();
                List<String> parents=new ArrayList<>(pCount);
                for(int j=0;j<pCount;j++) parents.add(b.readUtf());
                nodes.add(new Node(id,title,List.copyOf(parents),b.readUtf(),b.readUtf(),b.readBoolean(),
                    b.readUnsignedByte(),b.readUnsignedByte(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                    b.readBoolean(),b.readBoolean()));
            }
            return new Snapshot(session,open,team,name,blue,red,yellow,canSubmit,unlocked,List.copyOf(nodes),b.readUtf());
        }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("4");
        registrar.playToClient(Snapshot.TYPE,Snapshot.CODEC,(view,ctx)->latest=view);
        registrar.playToServer(OpenRequest.TYPE,OpenRequest.CODEC,(r,ctx)->{
            if(!(ctx.player() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
            long now=p.serverLevel().getGameTime();
            if(Objects.equals(lastOpen.get(p),now)) return;
            lastOpen.put(p,now);
            if(!Research.isTreeUnlocked(p) && Research.hasBlueMatrix(p)) Research.unlockTree(p,true);
            if(Research.isTreeUnlocked(p) || Research.nearLab(p)) open(p);
            else p.displayClientMessage(Component.literal("§e科技树尚未点亮：请先在矩阵研究站制造【蓝·电磁矩阵】解锁"), true);
        });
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
                else if(!Research.canSubmit(p)) msg="请先制造蓝矩阵点亮科技树";
                else {
                    boolean success=ResearchTree.NODES.containsKey(r.id) ? Research.research(p,r.id) :
                        PersonalTech.nodes().stream().anyMatch(n->n.id().equals(r.id)) && PersonalTech.unlock(p,r.id)==1;
                    msg=success?"全队已解锁":"未提交，请核对前置或矩阵";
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

    private static int[] layout(String id, int index) {
        return switch(id) {
            case "energy" -> new int[]{0, 0};
            case "chemistry" -> new int[]{0, 1};
            case "structure" -> new int[]{0, 2};
            case "precision" -> new int[]{0, 3};
            case "orbital_survey" -> new int[]{1, 0};
            case "interstellar_flight" -> new int[]{1, 1};
            case "titanium_metallurgy" -> new int[]{1, 2};
            case "planetary_logistics" -> new int[]{2, 0};
            case "interstellar_logistics" -> new int[]{2, 1};
            default -> new int[]{index / 4, index % 4};
        };
    }

    private static String iconForTech(String id) {
        return switch(id) {
            case "energy" -> "sencly:matrix_red";
            case "chemistry" -> "sencly:chemical_reactor";
            case "structure" -> "sencly:matrix_yellow";
            case "precision" -> "sencly:jam_alarm";
            case "orbital_survey" -> "sencly_stellaris:star_chart";
            case "interstellar_flight" -> "sencly_stellaris:starship";
            case "titanium_metallurgy" -> "sencly_stellaris:titanium_alloy";
            case "planetary_logistics" -> "sencly:planetary_tower";
            case "interstellar_logistics" -> "sencly:interstellar_tower";
            default -> "sencly:matrix_blue";
        };
    }

    private static String iconForPersonal(PersonalTech.Track track) {
        return switch(track) {
            case STRIDE -> "sencly:jetpack";
            case DIG -> "sencly:extractor";
            case REACH -> "sencly:wrench";
        };
    }

    private static void send(ServerPlayer p,UUID token,boolean open,String msg){
        UUID team=Research.teamId(p);
        if(!Research.isTreeUnlocked(p) && Research.hasBlueMatrix(p)) Research.unlockTree(p,true);
        boolean unlocked=Research.isTreeUnlocked(p);
        boolean canSubmit=p.isAlive() && !p.isSpectator() && (unlocked || Research.nearLab(p));
        var wallet=Research.available(p);
        var nodes=new ArrayList<Node>();
        int idx=0;
        for(var n:ResearchTree.NODES.values()){
            String title=switch(n.id()){
                case "energy"->"能量矩阵";
                case "structure"->"结构矩阵";
                default->n.label();
            };
            String detail=switch(n.id()){
                case "energy"->"解锁储能基片、太阳能板与高阶热能发电机，进入第二章制造能量矩阵（红）。";
                case "chemistry"->"解锁多方块化工反应塔，开启高纯石墨、硫粉、硫酸、精炼燃油、塑料片与硅晶圆化工线（钛前化工）。";
                case "structure"->"解锁光晶格、晶构基片与能量枢纽/蓄电池（跨星运电），进入第三章制造结构矩阵（黄）。";
                case "precision"->"解锁堵料报警器，完善母星自动化产线监控。";
                case "orbital_survey"->"解锁恒星系星图与 /sencly_stellaris chart，定位隔壁首航星与钛矿。";
                case "interstellar_flight"->"解锁远辰星际飞船、轨道推进器与离母星许可，可无缝冲出大气层遨游 3D 恒星系空域。";
                case "titanium_metallurgy"->"解锁隔壁星粗钛提炼与钛合金板加工，迈入跨星系重工业。";
                case "planetary_logistics"->"钛后物流起点：解锁 3×3×5 多方块行星物流塔（PLS）与无人机，支持同星球多频道自动调货。";
                case "interstellar_logistics"->"跨星大动脉：解锁 5×5×7 多方块星际物流塔（ILS）与运输船，跨维度自动互运钛矿与满电工业蓄电池！";
                default->n.label();
            };
            int[] pos=layout(n.id(), idx++);
            nodes.add(new Node(n.id(),title,n.parents(),detail,iconForTech(n.id()),false,pos[0],pos[1],
                n.cost().blue(),n.cost().red(),n.cost().yellow(),team!=null && Research.isUnlocked(p,n.id()),
                team!=null && n.parents().stream().allMatch(id->Research.isUnlocked(p,id))));
        }
        // One team lookup and legacy migration check per snapshot, not per upgrade.
        var personal=team==null?null:Research.personal(p);
        for(var n:PersonalTech.nodes()){
            var t=n.track();
            int current=personal==null?-1:PersonalTech.rank(personal,t);
            int cost=n.tier().cost();
            List<String> parents=n.rank()==1?List.of():List.of(t.id+"_"+(n.rank()-1));
            nodes.add(new Node(n.id(),t.title+" "+n.rank(),parents,
                t.effect(n.rank()),iconForPersonal(t),true,t.ordinal(),n.rank()-1,
                n.tier().matrix().equals("matrix_blue")?cost:0,n.tier().matrix().equals("matrix_red")?cost:0,
                n.tier().matrix().equals("matrix_yellow")?cost:0,current>=n.rank(),current+1==n.rank()));
        }
        PacketDistributor.sendToPlayer(p,new Snapshot(token,open,team==null?"":team.toString(),
            team==null?"队伍不可用":Research.teamName(p),wallet.blue(),wallet.red(),wallet.yellow(),
            canSubmit,unlocked,List.copyOf(nodes),msg));
    }
}
