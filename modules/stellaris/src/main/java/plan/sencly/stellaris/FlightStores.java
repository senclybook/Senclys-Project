package plan.sencly.stellaris;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import plan.sencly.*;

final class FlightStores {
    static final int FE_PER_UNIT=50;
    private FlightStores(){}
    private static int value(String id){
        return switch(id){
            case "stellaris:fuel_bucket" -> 10000;
            case "sencly:refined_fuel" -> 2500;
            case "sencly:fuel_pellet" -> 3600;
            case "sencly:graphite" -> 380;
            case "minecraft:coal_block" -> 240;
            default -> 0;
        };
    }
    static boolean refuel(StarshipEntity ship,ServerPlayer player,InteractionHand hand){
        var item=player.getItemInHand(hand);
        if(item.isEmpty())return false;
        String id=BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
        boolean cell=id.equals("sencly:energy_cell");
        var vessel=id.equals("sencly:liquid_drum")?FluidUtil.getFluidHandler(item.copyWithCount(1)).orElse(null):null;
        int maxFuel=ship.maxFuel();
        int room=maxFuel-ship.getFuel();
        int stored=cell?TieredPower.getCellEnergy(item):0;
        int supplied=cell?stored/FE_PER_UNIT:value(id);
        if(vessel!=null){
            var liquid=vessel.drain(Math.max(1,room),FluidAction.SIMULATE);
            if(liquid.isEmpty()||!BuiltInRegistries.FLUID.getKey(liquid.getFluid()).toString().equals("sencly:propellant")){
                FlightChart.tell(player,"only_propellant");return true;
            }
            supplied=liquid.getAmount();
        }
        if(!cell&&supplied==0)return false;
        if(room<=0){FlightChart.tell(player,"tank_full");return true;}
        if(cell&&supplied<=0){FlightChart.tell(player,"low_cell",FE_PER_UNIT);return true;}
        if(!cell&&supplied>room&&!player.isCreative()&&!player.isShiftKeyDown()){
            FlightChart.tell(player,"vent",room,supplied-room);return true;
        }
        int accepted=Math.min(room,supplied);
        if(!player.isCreative()){
            if(vessel!=null){
                if(vessel.drain(accepted,FluidAction.EXECUTE).getAmount()!=accepted)return true;
                player.setItemInHand(hand,vessel.getContainer());
            }else if(cell){
                TieredPower.setCellEnergy(item,stored-accepted*FE_PER_UNIT);
            }else{
                item.shrink(1);
                if(id.equals("stellaris:fuel_bucket"))Sencly.give(player,new ItemStack(Items.BUCKET));
            }
            player.getInventory().setChanged();
        }
        ship.setFuel(ship.getFuel()+accepted);
        player.serverLevel().playSound(null,ship.blockPosition(),SoundEvents.BUCKET_EMPTY,SoundSource.PLAYERS,.8f,1.2f);
        FlightChart.tell(player,"fuel",accepted,ship.getFuel(),maxFuel);
        return true;
    }
}
