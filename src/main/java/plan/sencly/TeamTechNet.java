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
                int blue,int red,int yellow,int purple,int green,boolean done,boolean ready) {
        boolean affordable(Snapshot s){return s.blue>=blue && s.red>=red && s.yellow>=yellow && s.purple>=purple && s.green>=green;}
    }

    record Snapshot(UUID session,boolean open,String team,String name,int blue,int red,int yellow,int purple,int green,
                    boolean canSubmit,boolean unlocked,List<Node> nodes,String message) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.parse("sencly:team_tech_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.ofMember(Snapshot::write,Snapshot::read);
        @Override public Type<Snapshot> type(){return TYPE;}
        private void write(RegistryFriendlyByteBuf b){
            b.writeUUID(session); b.writeBoolean(open); b.writeUtf(team,36); b.writeUtf(name);
            b.writeVarInt(blue); b.writeVarInt(red); b.writeVarInt(yellow); b.writeVarInt(purple); b.writeVarInt(green);
            b.writeBoolean(canSubmit); b.writeBoolean(unlocked);
            b.writeByte(nodes.size());
            for(var n:nodes){
                b.writeUtf(n.id); b.writeUtf(n.title);
                b.writeByte(n.parents.size());
                for(String parent:n.parents) b.writeUtf(parent);
                b.writeUtf(n.detail); b.writeUtf(n.icon); b.writeBoolean(n.personal);
                b.writeByte(n.row); b.writeByte(n.col);
                b.writeVarInt(n.blue); b.writeVarInt(n.red); b.writeVarInt(n.yellow); b.writeVarInt(n.purple); b.writeVarInt(n.green);
                b.writeBoolean(n.done); b.writeBoolean(n.ready);
            }
            b.writeUtf(message);
        }
        private static Snapshot read(RegistryFriendlyByteBuf b){
            UUID session=b.readUUID(); boolean open=b.readBoolean();
            String team=b.readUtf(36),name=b.readUtf();
            int blue=b.readVarInt(),red=b.readVarInt(),yellow=b.readVarInt(),purple=b.readVarInt(),green=b.readVarInt();
            boolean canSubmit=b.readBoolean(), unlocked=b.readBoolean();
            List<Node> nodes=new ArrayList<>();
            for(int i=b.readUnsignedByte();i>0;i--) {
                String id=b.readUtf(), title=b.readUtf();
                int pCount=b.readUnsignedByte();
                List<String> parents=new ArrayList<>(pCount);
                for(int j=0;j<pCount;j++) parents.add(b.readUtf());
                nodes.add(new Node(id,title,List.copyOf(parents),b.readUtf(),b.readUtf(),b.readBoolean(),
                    b.readUnsignedByte(),b.readUnsignedByte(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                    b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readBoolean()));
            }
            return new Snapshot(session,open,team,name,blue,red,yellow,purple,green,canSubmit,unlocked,List.copyOf(nodes),b.readUtf());
        }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("5");
        registrar.playToClient(Snapshot.TYPE,Snapshot.CODEC,(view,ctx)->latest=view);
        registrar.playToServer(OpenRequest.TYPE,OpenRequest.CODEC,(r,ctx)->{
            if(!(ctx.player() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
            long now=p.serverLevel().getGameTime();
            if(Objects.equals(lastOpen.get(p),now)) return;
            lastOpen.put(p,now);
            if(!Research.isTreeUnlocked(p) && Research.hasBlueMatrix(p)) Research.unlockTree(p,true);
            if(Research.isTreeUnlocked(p) || Research.nearLab(p)) open(p);
            else p.displayClientMessage(Component.literal("§e科技树尚未点亮：请先在矩阵研究站制造【电磁矩阵】解锁"), true);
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
                else if(!Research.canSubmit(p)) msg="请先制造电磁矩阵点亮科技树";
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
        return new int[]{index / 4, index % 4};
    }

    private static String iconForTech(String id) {
        return switch(id) {
            case "energy" -> "sencly:matrix_red";
            case "metallurgy" -> "sencly:induction_furnace";
            case "chemistry" -> "sencly:chemical_reactor";
            case "structure" -> "sencly:matrix_yellow";
            case "precision" -> "sencly:vector_motor";
            case "lithography" -> "sencly:lithography_array";
            case "orbital_survey" -> "sencly_stellaris:star_chart";
            case "interstellar_flight" -> "sencly_stellaris:starship";
            case "titanium_metallurgy" -> "sencly_stellaris:titanium_alloy";
            case "orbital_fabrication" -> "sencly:orbital_line";
            case "planetary_logistics" -> "sencly:planetary_tower";
            case "information_matrix" -> "sencly:matrix_purple";
            case "interstellar_logistics" -> "sencly:interstellar_tower";
            case "gravity_matrix" -> "sencly:matrix_green";
            case "stellar_materials" -> "sencly:phase_coil";
            case "dyson_swarm" -> "sencly:carrier_rocket";
            case "antimatter_engineering" -> "sencly:antimatter";
            case "annihilation_containment" -> "sencly:antimatter_fuel_rod";
            case "universe_matrix" -> "sencly:matrix_white";
            case "artificial_star" -> "sencly:artificial_star_core";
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
            String title=n.label();
            String detail=switch(n.id()){
                case "energy"->"把储能基片送进矩阵塔。先留出电力做能量矩阵，再并行准备化工和冶金。";
                case "metallurgy"->"用八个感应线圈围出炉膛，炼合金钢与硅晶棒。第二个能源仓允许双批并行。";
                case "chemistry"->"焦化供石墨，分硫制酸。先制塑料和硅晶圆，再把晶棒交给化工塔批量切片。";
                case "structure"->"让合金钢、塑料和光晶格在晶构基片上汇合。结构矩阵是精密加工与勘测的共同门槛。";
                case "precision"->"密封机架承压，矢量电机控制推力。用这两类部件改造母星工厂。";
                case "lithography"->"为光刻间接电，等洁净度达到 100%。把晶圆与光刻胶做成逻辑芯粒，再封装飞控计算机。";
                case "orbital_survey"->"用星图选定第一站。登月前检查燃料、氧气和返程空间，钛留到出发之后。";
                case "interstellar_flight"->"用矢量驱动和飞控装配轨道推进器。远辰星舰和传统火箭都能完成首航。";
                case "titanium_metallurgy"->"粗钛可直炼或酸浸增产。先拿到钛合金板，再回到母星炉旁搭下一代机架。";
                case "orbital_fabrication"->"从钛骨架、磁悬浮电机与光子核心起步。把制造设备接成长线，批量装配无人机和舰船。";
                case "planetary_logistics"->"先组装一对行星物流塔，装入运输机，跑通本地供需。保持旧产线供料。";
                case "information_matrix"->"以光子核心制造紫矩阵。解锁引力透镜与太阳帆，开始准备星际运输船。";
                case "interstellar_logistics"->"升级行星塔，在线上装配运输船。用供需两端把异星钛和满电电池送回母港。";
                case "gravity_matrix"->"用引力透镜生产绿矩阵。量产空间翘曲器后，星舰按 B 跃迁。";
                case "stellar_materials"->"将感应炉的八个线圈全部换成相位线圈。高温合金、量子核心和超导环用于建造恒星级设备。";
                case "dyson_swarm"->"架设电磁轨道、聚光碟与垂直发射井。帆供短期发电，火箭建造永久节点，在轨道观测站检查成形进度。";
                case "antimatter_engineering"->"终局第一阶：解锁反物质工程。化工厂用奇异物质与引力矩阵制反物质，再以引力透镜与信息矩阵采集临界光子。";
                case "annihilation_containment"->"终局第二阶：解锁湮灭约束球与反物质燃料棒，把反物质稳定封装成可用能源。";
                case "universe_matrix"->"终局第三阶：解锁宇宙矩阵。矩阵研究站制造模式消耗五色矩阵 + 反物质 + 临界光子合成宇宙矩阵。";
                case "artificial_star"->"终局第四阶：解锁人造恒星核心装配，集齐宇宙矩阵、反物质燃料棒、晶体电路与宇宙阶机壳，完成天书工程的最终目标。";
                default->n.label();
            };
            int[] pos=layout(n.id(), idx++);
            nodes.add(new Node(n.id(),title,n.parents(),detail,iconForTech(n.id()),false,pos[0],pos[1],
                n.cost().blue(),n.cost().red(),n.cost().yellow(),n.cost().purple(),n.cost().green(),
                team!=null && Research.isUnlocked(p,n.id()),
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
                n.tier().matrix().equals("matrix_yellow")?cost:0,0,0,current>=n.rank(),current+1==n.rank()));
        }
        PacketDistributor.sendToPlayer(p,new Snapshot(token,open,team==null?"":team.toString(),
            team==null?"队伍不可用":Research.teamName(p),wallet.blue(),wallet.red(),wallet.yellow(),wallet.purple(),wallet.green(),
            canSubmit,unlocked,List.copyOf(nodes),msg));
    }
}
