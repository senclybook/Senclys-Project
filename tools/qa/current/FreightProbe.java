package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import plan.sencly.LogisticsTower.TowerBE;
import plan.sencly.research.Research;
import static plan.sencly.LogisticsTower.SLOT_DRONES;
import static plan.sencly.multiblock.MultiblockBlueprint.PLANETARY_TOWER;
import static plan.sencly.LogisticsMath.Mode.*;
import static plan.sencly.Fixture.*;

final class FreightProbe {
    static final BlockPos SRC=new BlockPos(6,199,3),OLD=SRC.above(16),ALT=SRC.above(32);
    static final int GAS=FreightSlots.GOODS+1;
    final ServerLevel w;
    final FreightNetwork book;
    final TowerBE sender,receiver,alternate;
    long id;
    boolean redirected,gas;

    FreightProbe(ServerLevel world,boolean resume){
        w=world;book=FreightNetwork.get(w.getServer());
        if(resume){
            sender=(TowerBE)entity(w,SRC);
            receiver=null;
            alternate=(TowerBE)entity(w,ALT);
            require(book.count()==1&&book.unreadable()==0,"in-flight record lost");
            var live=book.ticket(book.list(TEAM).iterator().next());
            require(live.delivering()&&live.load.gas()&&live.load.amount()==1000
                &&live.to.equals(alternate.address())&&book.pending(live.to,GAS)==1000,"reservation restore");
            require(sender.getItem(SLOT_DRONES).isEmpty(),"duplicate drone at restart");
            pass("Restored reservation and in-flight hydrogen with its carrier");
            return;
        }
        sender=port(SRC);receiver=port(OLD);alternate=port(ALT);
        sender.setItem(SLOT_DRONES,stack("logistics_drone",1));
        sender.setItem(0,new ItemStack(Items.RAW_IRON,28));
        sender.bays.rules[0].set(0,SUPPLY.ordinal(),3,64,12,16,"ore","minecraft:raw_iron",false);
        receiver.bays.rules[0].set(0,DEMAND.ordinal(),5,16,0,16,"ore","minecraft:raw_iron",false);
        alternate.bays.rules[0].set(0,DEMAND.ordinal(),0,16,0,16,"ore","minecraft:raw_iron",false);
        book.advertise(receiver);book.advertise(alternate);book.advertise(sender);
    }
    private TowerBE port(BlockPos pos){
        var tower=(TowerBE)TrialSite.draw(w,pos,PLANETARY_TOWER,1,TEAM);
        tower.energy=tower.maxEnergy();tower.setChanged();
        require(tower.online(),"port offline "+pos);
        return tower;
    }
    private static void balance(FreightNetwork db,TowerBE port,int retained,int moving,int missing){
        int inbound=db.approaching(port.address(),0,port.bays.rules[0]);
        var actual=port.bays.balance(0,port.bays.cargo(0),inbound);
        require(actual.equals(new SupplyBalance(16,retained,moving,missing)),"supply mismatch "+actual);
    }
    private void persistence(){
        var reg=w.registryAccess();
        var snapshot=book.save(new CompoundTag(),reg);
        var copy=FreightNetwork.read(snapshot,reg);
        require(copy.count()==1&&copy.pending(receiver.address(),0)==16&&copy.away(sender.address(),false)==1,"book reconstruction");
        var rows=snapshot.getList("Flights",Tag.TAG_COMPOUND);
        rows.add(rows.get(0).copy());rows.add(new CompoundTag());
        var partial=FreightNetwork.read(snapshot,reg);
        require(partial.count()==1&&partial.unreadable()==2&&partial.pending(receiver.address(),0)==16,"duplicate settlement");
        balance(partial,receiver,0,16,0);
        snapshot.putInt("Schema",4096);
        var future=FreightNetwork.read(snapshot,reg);
        require(!future.writable()&&snapshot.equals(future.save(new CompoundTag(),reg)),"future ledger damage");
    }
    boolean step(int tick,boolean lineDone) {
        require(tick<740,"courier timeout "+book.count()+" "+id+" "+gas);
        if(id==0){
            if(book.count()==0)return false;
            id=book.list(TEAM).iterator().next();
            var t=book.ticket(id);
            require(t.to.equals(receiver.address())&&sender.getItem(0).getCount()==12&&t.load.amount()==16,"reserve / priority");
            require(sender.getItem(SLOT_DRONES).isEmpty()&&book.list(OTHER).isEmpty(),"fleet isolation");
            require(!book.recall(w.getServer(),OTHER,id),"foreign recall");
            persistence();
            w.removeBlock(OLD,false);
            return false;
        }
        var t=book.ticket(id);
        if(!redirected){
            require(t!=null,"lost shipment was silently discarded");
            if(t.delay!=FreightTicket.Delay.LOST)return false;
            require(!book.reroute(w.getServer(),OTHER,id,alternate.address(),0),"foreign reroute");
            var old=t.to;
            require(book.reroute(w.getServer(),TEAM,id,alternate.address(),0),"same-team reroute");
            require(book.pending(old,0)==0&&book.pending(alternate.address(),0)==16,"booking transfer");
            balance(book,alternate,0,16,0);
            redirected=true;
            return false;
        }
        if(t!=null||!lineDone)return false;
        if(!gas){
            balance(book,alternate,16,0,0);
            require(sender.droneCount()==1&&alternate.getItem(0).getCount()==16&&sender.getItem(0).getCount()==12
                    &&Research.hasEvent(w,TEAM,"drone_handover"),"unbalanced item delivery");
            pass("Priority and reserve, duplicate record isolation, receiver demolition, reroute, 16 delivered, 12 held and drone back");
            sender.bays.rules[GAS].set(GAS,SUPPLY.ordinal(),2,4000,500,1000,"h2","sencly:hydrogen",false);
            alternate.bays.rules[GAS].set(GAS,DEMAND.ordinal(),2,1000,0,1000,"h2","sencly:hydrogen",false);
            sender.bays.replace(GAS,CargoLot.of(ChemistryProbe.fluid("hydrogen",1500)));
            alternate.setChanged();
            book.advertise(alternate);book.advertise(sender);
            gas=true;
            return false;
        }
        if(book.count()==0)return false;
        require(book.count()==1&&book.pending(alternate.address(),GAS)==1000&&sender.bays.cargo(GAS).amount()==500,"gas dispatch");
        pass("Saved with 1000 mB in flight and 500 mB reserved at source");
        return true;
    }
    boolean resume(int ticks){
        require(ticks<420,"return timeout");
        if(book.count()!=0)return false;
        require(sender.droneCount()==1&&sender.bays.cargo(GAS).amount()==500
            &&alternate.bays.cargo(GAS).amount()==1000&&alternate.getItem(0).getCount()==16
            &&book.pending(alternate.address(),GAS)==0&&book.away(sender.address(),false)==0
            &&Research.hasEvent(w,TEAM,"gas_delivery"),"in-flight refund mismatch");
        balance(book,alternate,16,0,0);
        var withdrawn=alternate.removeItem(0,5);
        require(withdrawn.getCount()==5&&alternate.getItem(0).getCount()==11,"withdrawal amount");
        balance(book,alternate,11,0,5);
        alternate.setItem(0,withdrawn.copyWithCount(alternate.getItem(0).getCount()+withdrawn.getCount()));
        balance(book,alternate,11,0,0);
        pass("Restart landed hydrogen and returned a drone. Withdrawal reduced net receipts and manual refill only closed the gap");
        return true;
    }
}
