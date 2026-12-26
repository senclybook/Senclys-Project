package plan.sencly;

import static plan.sencly.Words.tr;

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
import plan.sencly.research.InfiniteTech;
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

    static final int CAT_TECH = 0, CAT_PERSONAL = 1, CAT_INFINITE = 2;

    record Node(String id,String title,List<String> parents,String detail,String icon,int category,int rank,int row,int col,
                int power,int material,int fabrication,int routing,int orbital,int deepSpace,boolean done,boolean ready) {
        boolean personal(){ return category == CAT_PERSONAL; }
        boolean infinite(){ return category == CAT_INFINITE; }
        boolean affordable(Snapshot s){return s.power>=power && s.material>=material && s.fabrication>=fabrication && s.routing>=routing && s.orbital>=orbital && s.deepSpace>=deepSpace;}
        String localTitle(){
            if(personal()) return tr("perk."+title,col+1).getString();
            if(infinite()) return Component.translatable(title).getString()+"  Lv."+rank;
            return Component.translatable(title).getString();
        }
        String localDetail(){
            if(personal()) return tr("perk."+title+".effect",detail).getString();
            if(infinite()) return Component.translatable(title+".detail",detail).getString();
            String text=Component.translatable(title+".detail").getString();
            if(detail.isEmpty()) return text;
            String wait=detail.startsWith("#") ?
                Component.translatable("proof.sencly.queue",detail.substring(1)).getString():
                Component.translatable("proof.sencly."+detail).getString();
            return wait+"  /  "+text;
        }
        boolean queueCost(Snapshot s){
            var c=ResearchTree.NODES.get(id);
            return c!=null && new ResearchTree.Cost(s.power,s.material,s.fabrication,s.routing,s.orbital,s.deepSpace).covers(c.cost().labCost());
        }
    }

    record Snapshot(UUID session,boolean open,String team,String name,int power,int material,int fabrication,int routing,int orbital,int deepSpace,
                    boolean canSubmit,boolean unlocked,List<Node> nodes,String message) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.parse("sencly:team_tech_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.ofMember(Snapshot::write,Snapshot::read);
        @Override public Type<Snapshot> type(){return TYPE;}
        private void write(RegistryFriendlyByteBuf b){
            b.writeUUID(session); b.writeBoolean(open); b.writeUtf(team,36); b.writeUtf(name);
            b.writeVarInt(power); b.writeVarInt(material); b.writeVarInt(fabrication); b.writeVarInt(routing); b.writeVarInt(orbital); b.writeVarInt(deepSpace);
            b.writeBoolean(canSubmit); b.writeBoolean(unlocked);
            b.writeByte(nodes.size());
            for(var n:nodes){
                b.writeUtf(n.id); b.writeUtf(n.title);
                b.writeByte(n.parents.size());
                for(String parent:n.parents) b.writeUtf(parent);
                b.writeUtf(n.detail); b.writeUtf(n.icon); b.writeByte(n.category); b.writeVarInt(n.rank);
                b.writeByte(n.row); b.writeByte(n.col);
                b.writeVarInt(n.power); b.writeVarInt(n.material); b.writeVarInt(n.fabrication); b.writeVarInt(n.routing); b.writeVarInt(n.orbital); b.writeVarInt(n.deepSpace);
                b.writeBoolean(n.done); b.writeBoolean(n.ready);
            }
            b.writeUtf(message);
        }
        private static Snapshot read(RegistryFriendlyByteBuf b){
            UUID session=b.readUUID(); boolean open=b.readBoolean();
            String team=b.readUtf(36),name=b.readUtf();
            int power=b.readVarInt(),material=b.readVarInt(),fabrication=b.readVarInt(),routing=b.readVarInt(),orbital=b.readVarInt(),deepSpace=b.readVarInt();
            boolean canSubmit=b.readBoolean(), unlocked=b.readBoolean();
            List<Node> nodes=new ArrayList<>();
            for(int i=b.readUnsignedByte();i>0;i--) {
                String id=b.readUtf(), title=b.readUtf();
                int pCount=b.readUnsignedByte();
                List<String> parents=new ArrayList<>(pCount);
                for(int j=0;j<pCount;j++) parents.add(b.readUtf());
                nodes.add(new Node(id,title,List.copyOf(parents),b.readUtf(),b.readUtf(),b.readUnsignedByte(),b.readVarInt(),
                    b.readUnsignedByte(),b.readUnsignedByte(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                    b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readBoolean()));
            }
            return new Snapshot(session,open,team,name,power,material,fabrication,routing,orbital,deepSpace,canSubmit,unlocked,List.copyOf(nodes),b.readUtf());
        }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("8");
        registrar.playToClient(Snapshot.TYPE,Snapshot.CODEC,(view,ctx)->latest=view);
        registrar.playToServer(OpenRequest.TYPE,OpenRequest.CODEC,(r,ctx)->{
            if(!(ctx.player() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
            long now=p.serverLevel().getGameTime();
            if(Objects.equals(lastOpen.get(p),now)) return;
            lastOpen.put(p,now);
            if(!Research.isTreeUnlocked(p) && Research.hasPowerSample(p)) Research.unlockTree(p,true);
            if(Research.isTreeUnlocked(p) || Research.nearLab(p)) open(p);
            else p.displayClientMessage(tr("tech.awaken",Component.keybind("key.sencly.tech_tree")),true);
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
                if(team==null || !team.toString().equals(r.team)) msg="text.sencly.tech.changed";
                else if(!Research.canSubmit(p)) msg="text.sencly.tech.needed";
                else if(r.id.startsWith("inf:")){
                    String trackId=r.id.substring(4);
                    boolean success=Research.upgradeInfinite(p,trackId);
                    msg=success?"tech.sencly.unlocked":"tech.sencly.pending";
                } else {
                    boolean queued=r.id.startsWith("+");
                    String target=queued?r.id.substring(1):r.id;
                    boolean success=ResearchTree.NODES.containsKey(target) ? Research.research(p,target,queued) :
                        PersonalTech.nodes().stream().anyMatch(n->n.id().equals(r.id)) && PersonalTech.unlock(p,r.id)==1;
                    msg=success?(queued?"message.sencly.queue":"tech.sencly.unlocked"):"tech.sencly.pending";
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

    private static String iconForPersonal(PersonalTech.Track track) {
        return switch(track) {
            case STRIDE -> "sencly:jetpack";
            case DIG -> "sencly:extractor";
            case REACH -> "sencly:wrench";
            case ARMOR -> "sencly:eva_chest";
            case SAFE_FALL -> "sencly:eva_boots";
        };
    }

    private static void send(ServerPlayer p,UUID token,boolean open,String msg){
        UUID team=Research.teamId(p);
        if(!Research.isTreeUnlocked(p) && Research.hasPowerSample(p)) Research.unlockTree(p,true);
        boolean unlocked=Research.isTreeUnlocked(p);
        boolean canSubmit=p.isAlive() && !p.isSpectator() && (unlocked || Research.nearLab(p));
        var wallet=Research.available(p);
        var nodes=new ArrayList<Node>();
        var overview=Research.overview(p,team);
        int idx=0;
        for(var n:ResearchTree.NODES.values()){
            String title=n.titleKey();
            String detail=overview.evidence(n);
            int[] pos=layout(n.id(), idx++);
            nodes.add(new Node(n.id(),title,n.parents(),detail,n.icon(),CAT_TECH,0,pos[0],pos[1],
                n.cost().power(),n.cost().material(),n.cost().fabrication(),n.cost().routing(),n.cost().orbital(),n.cost().deepSpace(),
                team!=null && overview.known().contains(n.id()),
                team!=null && detail.isEmpty() && overview.known().containsAll(n.parents())));
        }
        // One team lookup and legacy migration check per snapshot, not per upgrade.
        var personal=team==null?null:Research.personal(p);
        for(var n:PersonalTech.nodes()){
            var t=n.track();
            int current=personal==null?-1:PersonalTech.rank(personal,t);
            int cost=n.tier().cost();
            String mat=n.tier().matrix();
            List<String> parents=n.rank()==1?List.of():List.of(t.id+"_"+(n.rank()-1));
            nodes.add(new Node(n.id(),t.id,parents,
                Integer.toString(t.step*n.rank()),iconForPersonal(t),CAT_PERSONAL,n.rank(),t.ordinal(),n.rank()-1,
                mat.equals("power_data")?cost:0,mat.equals("material_data")?cost:0,
                mat.equals("fabrication_data")?cost:0,mat.equals("routing_data")?cost:0,
                mat.equals("orbital_data")?cost:0,mat.equals("deep_space_data")?cost:0,
                current>=n.rank(),current+1==n.rank()));
        }
        // Infinite deep-space research tracks (gated on universe_matrix).
        var infLevels=Research.infiniteLevels(p,team);
        boolean infReady=team!=null && overview.known().contains(InfiniteTech.GATE);
        int infIdx=0;
        for(var track:InfiniteTech.all()){
            int lvl=infLevels.getOrDefault(track.id,0);
            int nextCost=track.nextDeepSpaceCost(lvl);
            String bonusText="+"+track.bonusPercent(lvl)+"% → +"+track.bonusPercent(lvl+1)+"%";
            nodes.add(new Node("inf:"+track.id,track.titleKey(),List.of(InfiniteTech.GATE),bonusText,track.icon,
                CAT_INFINITE,lvl,infIdx/2,infIdx%2,0,0,0,0,0,nextCost,false,infReady && lvl<InfiniteTech.MAX_LEVEL));
            infIdx++;
        }
        PacketDistributor.sendToPlayer(p,new Snapshot(token,open,team==null?"":team.toString(),
            team==null?"":Research.teamName(p),wallet.power(),wallet.material(),wallet.fabrication(),wallet.routing(),wallet.orbital(),wallet.deepSpace(),
            canSubmit,unlocked,List.copyOf(nodes),msg));
    }
}
