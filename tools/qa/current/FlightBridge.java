package plan.sencly.stellaris;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.*;
import plan.sencly.*;

/** Package-private cockpit and manifest operations stay in the flight module. */
public final class FlightBridge {
    private FlightBridge(){}
    public static StarshipEntity deploy(ServerPlayer p,BlockPos pad,ItemStack ship){
        var world=p.serverLevel();
        p.getInventory().selected=0;
        p.setItemInHand(InteractionHand.MAIN_HAND,ship);
        var clicked=new BlockHitResult(pad.getCenter().add(0,.5,0),Direction.UP,pad,false);
        var use=new UseOnContext(p,InteractionHand.MAIN_HAND,clicked);
        if(!ship.useOn(use).consumesAction()||!ship.isEmpty())throw new AssertionError("cannot deploy commissioned hull");
        var hits=world.getEntitiesOfClass(StarshipEntity.class,new AABB(pad).inflate(9));
        if(hits.size()!=1)throw new AssertionError("unexpected vessel count "+hits.size());
        return hits.getFirst();
    }
    public static void board(ServerPlayer p,StarshipEntity ship,int slot){
        if(!ship.interact(p,InteractionHand.MAIN_HAND).consumesAction()||p.getVehicle()!=ship)
            throw new AssertionError("boarding");
        FlightChart.active(p,slot);
    }
    public static void chart(ServerPlayer p){FlightChart.open(p);}
    public static boolean targetsHome(ServerPlayer p){
        return FlightChart.target(p,WorldAtlas.get(p.server))==0;
    }
    public static ItemStack packed(ServerPlayer p){
        var bag=p.getInventory();
        for(int i=0;i<bag.getContainerSize();i++)if(bag.getItem(i).is(StellarisItems.STARSHIP.get()))
            return bag.removeItemNoUpdate(i);
        throw new AssertionError("no stowed vessel");
    }
    public static boolean load(ServerPlayer player,StarshipEntity s,ItemStack sample){
        if(!s.hold.mayHandle(player))return false;
        var source=new SimpleContainer(sample.copy());
        return s.hold.loadFrom(source,0,1)==1&&source.isEmpty()&&s.hold.load()==1;
    }
    public static boolean carried(StarshipEntity s,SectorAtlas.Planet from){
        return s.hold.load()==1&&SampleOrigin.from(s.hold.getItem(0),from);
    }
    public static void unpack(ServerPlayer p,StarshipEntity s){
        if(!s.hold.isEmpty()&&(CargoVolume.move(s.hold,0,p.getInventory(),1)!=1||!s.hold.isEmpty()))
            throw new AssertionError("double unload");
        p.stopRiding();
        if(p.getVehicle()!=null)throw new AssertionError("failed to dismount");
        s.packIntoInventory(p);
        if(!s.isRemoved()||p.getInventory().countItem(StellarisItems.STARSHIP.get())!=1)throw new AssertionError("packing");
    }
}
