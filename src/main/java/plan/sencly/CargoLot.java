package plan.sencly;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/** A booking contains one item stack or one medium with all components preserved. */
record CargoLot(ItemStack item,FluidStack fluid){
    static final CargoLot EMPTY=new CargoLot(ItemStack.EMPTY,FluidStack.EMPTY);
    static CargoLot of(ItemStack v){return v.isEmpty()?EMPTY:new CargoLot(v.copy(),FluidStack.EMPTY);}
    static CargoLot of(FluidStack v){return v.isEmpty()?EMPTY:new CargoLot(ItemStack.EMPTY,v.copy());}
    int amount(){return liquid()?fluid.getAmount():item.getCount();}
    boolean liquid(){return !fluid.isEmpty();}
    boolean empty(){return !liquid()&&item.isEmpty();}
    boolean gas(){return liquid()&&ProcessFluids.gas(fluid);}
    int limit(){return liquid()?FreightSlots.TANK:item.isEmpty()?64:item.getMaxStackSize();}
    Component title(){return liquid()?fluid.getHoverName():item.getHoverName();}
    String id(){
        if(empty())return "";
        return liquid()?BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString():
            BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
    }
    CargoLot count(int n){
        if(n<=0||empty())return EMPTY;
        return liquid()?of(fluid.copyWithAmount(n)):of(item.copyWithCount(n));
    }
    boolean same(CargoLot other){
        if(empty()||other.empty()||liquid()!=other.liquid())return false;
        return liquid()?FluidStack.isSameFluidSameComponents(fluid,other.fluid):
            ItemStack.isSameItemSameComponents(item,other.item);
    }
    CompoundTag save(HolderLookup.Provider provider){
        var t=new CompoundTag();
        if(liquid())t.put("Fluid",fluid.save(provider));
        else if(!empty())t.put("Item",item.save(provider));
        return t;
    }
    static CargoLot load(HolderLookup.Provider provider,CompoundTag t){
        if(t.contains("Fluid"))return of(FluidStack.parseOptional(provider,t.getCompound("Fluid")));
        if(t.contains("Item"))return of(ItemStack.parseOptional(provider,t.getCompound("Item")));
        return EMPTY;
    }
}
