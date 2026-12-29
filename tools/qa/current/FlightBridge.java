package plan.sencly.stellaris;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import plan.sencly.*;

/** Package-private cockpit and manifest operations stay in the flight module. */
public final class FlightBridge {
    private FlightBridge(){}
    public static void board(ServerPlayer p,StarshipEntity ship,int slot){
        for(int i=0;i<9;i++)if(p.getInventory().getItem(i).isEmpty()){p.getInventory().selected=i;break;}
        if(!ship.interact(p,InteractionHand.MAIN_HAND).consumesAction()||p.getVehicle()!=ship)
            throw new AssertionError("boarding");
        FlightChart.active(p,slot);
    }
    public static void chart(ServerPlayer p){FlightChart.open(p);}
    public static boolean targetsHome(ServerPlayer p){
        return FlightChart.target(p,WorldAtlas.get(p.server))==0;
    }
    public static boolean load(ServerPlayer player,StarshipEntity s,ItemStack sample){
        if(!s.hold.mayHandle(player))return false;
        var source=new SimpleContainer(sample.copy());
        return s.hold.loadFrom(source,0,1)==1&&source.isEmpty()&&s.hold.load()==1;
    }
    public static boolean carried(StarshipEntity s,SectorAtlas.Planet from){
        return s.hold.load()==1&&SampleOrigin.from(s.hold.getItem(0),from);
    }
    public static void unload(ServerPlayer p,StarshipEntity s){
        if(!s.hold.isEmpty()&&(CargoVolume.move(s.hold,0,p.getInventory(),1)!=1||!s.hold.isEmpty()))
            throw new AssertionError("double unload");
        p.stopRiding();
        if(p.getVehicle()!=null)throw new AssertionError("failed to dismount");
        p.setShiftKeyDown(true);
        try{
            s.interact(p,InteractionHand.MAIN_HAND);
            s.hurt(p.damageSources().playerAttack(p),1f);
            if(s.isRemoved()||p.isPassenger()||!s.hold.belongs(p))throw new AssertionError("lost parked ship");
        }finally{p.setShiftKeyDown(false);}
    }
}
