package plan.sencly;

import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import plan.sencly.LogisticsTower.TowerBE;
import static plan.sencly.Fixture.*;
import static plan.sencly.LogisticsMath.Mode.*;
import static plan.sencly.LogisticsMath.Vehicle.DRONE;
import static plan.sencly.LogisticsTower.SLOT_DRONES;
import static plan.sencly.multiblock.MultiblockBlueprint.PLANETARY_TOWER;

/** Five industrial districts form a directed cycle. In every district, five senders per
 * team compete for the same five receivers in the next. Only the actual market creates
 * tickets. Every consumed item, vehicle, bank debit and circuit loss is reconciled. */
final class FleetLoad {
    private static final int N=100;
    private final MinecraftServer server;
    private final ServerLevel w;
    private final FleetTeams crew;
    private final TowerBE[] ports=new TowerBE[N];
    private final FieldLine[] lines=new FieldLine[N];
    private final RunMeter meter=new RunMeter();
    private final FreightNetwork book;
    private int built,peak,recovered,draining,tick,delivery,wait;
    private boolean cut,restored,loaded,traffic;
    private final List<ChunkPos> districts=new ArrayList<>();
    private final List<ChunkPos> claimed=new ArrayList<>();
    private int queued,seated,transfer;
    private long debits,charged,removed,departures;
    private final long[] issued=new long[4],collected=new long[4];
    private final long duration=Batch.SOAK*1000L;
    FleetLoad(MinecraftServer s,FleetTeams teams){
        server=s;w=s.overworld();crew=teams;
        book=FreightNetwork.get(s);
        require(book.count()==0&&book.nextId()==1,"unexpected freight prefix");
        require(Batch.SOAK>=90,"allow at least 90 seconds for real flights");
    }
    static BlockPos start(int i){
        int d=i/20;
        return new BlockPos(512+448*(d%2)+16*(i%20/4),244,512+208*(d/2)+16*(i%4));
    }
    boolean prepare(){
        if(districts.isEmpty()){
            // The 900 overlapping requests cover 210 distinct chunks. Give generation time
            // to finish each batch before adding another, and later return only our own tickets.
            var chunks=new LinkedHashSet<ChunkPos>();
            for(int i=0;i<N;i++){
                var p=new ChunkPos(start(i));
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)chunks.add(new ChunkPos(p.x+dx,p.z+dz));
            }
            require(chunks.size()==210,"district footprint changed");
            districts.addAll(chunks);
        }
        if(queued<districts.size()){
            for(int i=0;i<3&&queued<districts.size();i++){
                var p=districts.get(queued++);
                if(w.setChunkForced(p.x,p.z,true))claimed.add(p);
            }
            return false;
        }
        if(built<N){
            int i=built;var p=start(i);
            w.getChunkAt(p);
            if(!w.shouldTickBlocksAt(ChunkPos.asLong(p)))return false;
            built++;
            var team=crew.teams()[i%4];
            var port=ports[i]=(TowerBE)TrialSite.draw(w,p.offset(8,4+i%20,3),PLANETARY_TOWER,1,team);
            require(port.online(),"offline port "+i);
            lines[i]=new FieldLine(w,p,team,i);
            port.setItem(SLOT_DRONES,stack("logistics_drone",10));
            port.bays.rules[0].set(0,SUPPLY.ordinal(),2,64,0,16,"ore-"+i/20,"minecraft:raw_iron",false);
            for(int j=1;j<8;j++)port.bays.rules[j].set(j,DEMAND.ordinal(),j%3,64,0,16,
                "ore-"+(i/20+4)%5,"minecraft:raw_iron",false);
            port.setChanged();
            if(built%20==0)System.out.println("QA industrial district "+built/20+" ready");
            return false;
        }
        if(seated<crew.players().size()){
            if(transfer++%12==0){
                int j=seated++;
                var p=crew.players().get(j);
                var loc=start(j<2?j*20:20*(j%5)+12).offset(7,3,0);
                for(var cell:BlockPos.betweenClosed(loc.offset(-1,-1,-1),loc.offset(1,-1,1)))
                    w.setBlock(cell,Blocks.SMOOTH_STONE.defaultBlockState(),18);
                p.teleportTo(w,loc.getX()+.5,loc.getY(),loc.getZ()+.5,0,18);
                p.fallDistance=0;
                meter.attach(p);
            }
            return false;
        }
        boolean lean=Boolean.getBoolean("sencly.qa.lean");
        if(wait==200&&lean)Batch.signal("districts-ready");
        if(++wait<(lean?400:160)||lean&&!Batch.both("settled"))return false;
        for(int i=0;i<N;i++)require(ports[i].online()&&w.shouldTickBlocksAt(ChunkPos.asLong(start(i))),"inactive site "+i);
        pass("100 formed towers, 1,000 physical drones and 5,000 belts + 5,000 power cables loaded");
        return true;
    }
    private void bookings(){
        while(departures+1<book.nextId()){
            var t=book.ticket(++departures);
            require(t!=null&&t.vehicle==DRONE&&t.delivering()&&t.load.amount()>=16&&!t.external
                &&t.from.team().equals(t.to.team()),"unaccounted flight "+departures);
            debits+=DRONE.fuel(t.from.distance(t.to));
        }
    }
    private void service(){
        delivery=0;
        for(int i=0;i<N;i++){
            var t=ports[i];
            delivery+=t.tripsTotal;
            if(!cut)charged+=t.receiveEnergy(4000,false);
            int count=t.getItem(0).getCount();
            if(traffic&&count<64){
                issued[i%4]+=64-count;
                t.setItem(0,new ItemStack(Items.RAW_IRON,64));
            }
            for(int j=1;j<8;j++)if(!t.getItem(j).isEmpty()){
                var lot=t.removeItemNoUpdate(j);
                require(lot.is(Items.RAW_IRON),"wrong ore");
                collected[i%4]+=lot.getCount();t.setChanged();
            }
        }
    }
    private void audit(){
        long batteries=0;
        for(int team=0;team<4;team++){
            long ore=collected[team];int drones=0;
            for(int i=team;i<N;i+=4){
                var t=ports[i];
                drones+=t.droneCount();
                batteries+=t.energy;
                for(int j=0;j<8;j++){
                    int n=t.getItem(j).getCount();ore+=n;
                    require(n+book.pending(t.address(),j)<=64,"overbooked "+i);
                }
            }
            for(long id:book.list(crew.teams()[team])){
                var trip=book.ticket(id);
                require(trip.carrier.getCount()==1&&trip.base.team().equals(crew.teams()[team]),"foreign carrier");
                drones++;ore+=trip.load.amount();
            }
            require(ore==issued[team]&&drones==250,"imbalance "+team+" ore="+(ore-issued[team])+" drones="+drones);
        }
        long spent=debits+removed+(long)delivery*DRONE.landing();
        require(charged==spent+batteries,"tower FE discrepancy "+(charged-spent-batteries));
    }
    private void blackout(boolean enabled){
        cut=enabled;
        for(int i=0;i<N;i++){
            lines[i].connect(!cut);
            if(cut){
                var t=ports[i];removed+=t.energy;t.debit(t.energy,false);
            }
        }
        System.out.println("QA grid "+(cut?"open":"closed")+" at tick "+tick+" flights="+book.count());
    }
    boolean tick()throws Exception{
        long elapsed=meter.elapsed();
        bookings();tick++;
        if(!loaded&&elapsed>=duration/12){
            loaded=traffic=true;
            for(var line:lines)line.load();
        }
        if(loaded){
            if(!cut&&!restored&&elapsed>=duration*3/5)blackout(true);
            if(cut&&elapsed>=duration*3/5+Math.min(25000,duration/10)){blackout(false);restored=true;}
            for(var line:lines)line.power(!cut);
        }
        service();
        if(tick%20==0){
            if(loaded)for(var line:lines)line.verify(true);
            audit();
        }
        peak=Math.max(peak,book.count());
        if(restored)recovered=Math.max(recovered,book.count());
        if(peak>=1000&&!Batch.ready("loaded-field"))Batch.signal("loaded-field");
        if(elapsed<duration){
            meter.tick(server,!loaded?"idle":cut?"outage":restored?"restart":"full",book.count(),departures,delivery);
            return false;
        }
        traffic=false;
        if(++draining==1){meter.write();Batch.signal("drain");}
        require(draining<=1800,"did not settle "+book.count()+" flights");
        if(book.count()!=0||draining<80)return false;
        audit();
        long input=0,output=0,loss=0;
        for(int i=0;i<N;i++){
            var line=lines[i];line.verify(false);
            input+=line.supply;output+=line.use;loss+=line.loss;
        }
        for(var p:claimed)require(w.setChunkForced(p.x,p.z,false),"lost forced chunk "+p);
        require(departures==delivery&&departures>0&&loss>0,"no closed deliveries");
        var totals="peak="+peak+"\nreconnected_peak="+recovered+"\ntrips="+delivery+"\nreceived="+Arrays.stream(collected).sum()
            +"\nwire_input="+input+"\nwire_output="+output+"\nwire_loss="+loss+"\nstation_input="+charged
            +"\ndeparture_fe="+debits+"\nlanding_fe="+(delivery*(long)DRONE.landing())+"\nisolated_fe="+removed
            +"\nore_delta=0\ndrone_delta=0\nfe_delta=0\n";
        Files.writeString(Path.of("balance.properties"),totals);
        if(duration>=1800000)require(peak==1000&&recovered==1000,"insufficient traffic "+peak+"/"+recovered);
        pass("Reached "+peak+", recovered to "+recovered+". Settled "+delivery+" loads, balanced every party and all feeders");
        return true;
    }
}
