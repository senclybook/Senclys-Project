package plan.sencly;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import plan.sencly.multiblock.MultiblockBlueprint.Role;

/** Four isolated feed tanks and four product tanks. Planning runs on copies before anything is consumed. */
final class ProcessTanks {
    static final int CHANNELS=4,CAPACITY=16000;
    private final ProcessPlant owner;
    private final FluidStack[] media=new FluidStack[2*CHANNELS];
    private final EnumMap<Role,IFluidHandler> ports=new EnumMap<>(Role.class);
    final IFluidHandler intake,export,recover;

    ProcessTanks(ProcessPlant owner){
        this.owner=owner;
        Arrays.fill(media,FluidStack.EMPTY);
        for(var role:Role.values())if(role.pipe())
            ports.put(role,new Face(role==Role.LIQUID_IN||role==Role.GAS_IN,
                role==Role.GAS_IN||role==Role.GAS_OUT,false,false));
        intake=new Face(true,null,true,false);
        export=new Face(false,null,true,false);
        recover=new Face(true,null,true,true);
    }
    boolean exhaustBackedUp(){
        for(int i=CHANNELS;i<media.length;i++)if(media[i].getAmount()>CAPACITY*9/10&&ProcessFluids.gas(media[i]))return true;
        return false;
    }
    boolean empty(){for(var f:media)if(!f.isEmpty())return false;return true;}
    IFluidHandler face(Role r){return ports.get(r);}
    FluidStack value(int i){return media[i];}
    private static boolean same(FluidStack a,FluidStack b){return FluidStack.isSameFluidSameComponents(a,b);}
    private static int find(FluidStack[] list,FluidStack fluid,int base,boolean insert){
        int spare=-1;
        for(int i=base;i<base+CHANNELS;i++){
            if(list[i].isEmpty()){if(spare<0)spare=i;}
            else if(same(fluid,list[i]))return i;
        }
        return insert?spare:-1;
    }
    boolean supplied(ProcessRecipe recipe,int batches){
        for(var f:recipe.feeds()){
            int i=find(media,f,0,false);
            if(i<0||media[i].getAmount()<f.getAmount()*batches)return false;
        }
        return true;
    }
    FluidStack[] simulate(ProcessRecipe recipe,int batches,boolean boost){
        if(!supplied(recipe,batches))return null;
        var next=Arrays.stream(media).map(FluidStack::copy).toArray(FluidStack[]::new);
        for(FluidStack f:recipe.feeds()){
            int i=find(next,f,0,false);
            next[i].shrink(f.getAmount()*batches);
            if(next[i].isEmpty())next[i]=FluidStack.EMPTY;
        }
        for(FluidStack f:recipe.discharges()){
            int i=find(next,f,CHANNELS,true);
            if(i<0||f.getAmount()*batches>CAPACITY-next[i].getAmount())return null;
            next[i]=f.copyWithAmount(next[i].getAmount()+f.getAmount()*batches);
        }
        if(boost){
            var cold=new FluidStack(net.minecraft.core.registries.BuiltInRegistries.FLUID.get(
                net.minecraft.resources.ResourceLocation.parse("sencly:coolant")),50*batches);
            var hot=new FluidStack(net.minecraft.core.registries.BuiltInRegistries.FLUID.get(
                net.minecraft.resources.ResourceLocation.parse("sencly:hot_coolant")),50*batches);
            int slot=find(next,cold,0,false),out=find(next,hot,CHANNELS,true);
            if(slot<0||out<0||next[slot].getAmount()<cold.getAmount()
                    ||next[out].getAmount()+hot.getAmount()>CAPACITY)return null;
            next[slot].shrink(cold.getAmount());
            if(next[slot].isEmpty())next[slot]=FluidStack.EMPTY;
            next[out]=hot.copyWithAmount(next[out].getAmount()+hot.getAmount());
        }
        return next;
    }
    void commit(FluidStack[] snapshot){
        for(int i=0;i<media.length;i++)media[i]=snapshot[i].copy();
        owner.setChanged();
    }
    void save(CompoundTag tag,HolderLookup.Provider lookup){
        for(int i=0;i<media.length;i++)if(!media[i].isEmpty())tag.put("Tank"+i,media[i].save(lookup));
    }
    void load(CompoundTag tag,HolderLookup.Provider lookup){
        for(int i=0;i<media.length;i++){
            var f=FluidStack.parseOptional(lookup,tag.getCompound("Tank"+i));
            media[i]=f.isEmpty()?FluidStack.EMPTY:f.copyWithAmount(Math.min(CAPACITY,f.getAmount()));
        }
    }
    private final class Face implements IFluidHandler{
        final boolean input,manual,emptying;
        final Boolean gas;
        final int start;
        Face(boolean input,Boolean gas,boolean manual,boolean emptying){
            this.input=input;this.gas=gas;this.manual=manual;this.emptying=emptying;
            start=input?0:CHANNELS;
        }
        boolean connected(){return !owner.isRemoved()&&(manual||owner.readyForIO());}
        boolean allowed(FluidStack f){return !f.isEmpty()&&(gas==null||gas==ProcessFluids.gas(f));}
        @Override public int getTanks(){return CHANNELS;}
        @Override public int getTankCapacity(int i){return i>=0&&i<CHANNELS?CAPACITY:0;}
        @Override public FluidStack getFluidInTank(int i){
            if(i<0||i>=CHANNELS||!connected()||!allowed(media[start+i]))return FluidStack.EMPTY;
            return media[start+i].copy();
        }
        @Override public boolean isFluidValid(int i,FluidStack f){
            return input&&!emptying&&i>=0&&i<CHANNELS&&allowed(f)&&owner.accepts(f)
                &&(media[i].isEmpty()||same(media[i],f));
        }
        @Override public int fill(FluidStack f,FluidAction action){
            if(!connected()||!input||emptying||!allowed(f)||!owner.accepts(f))return 0;
            int i=find(media,f,0,true);
            if(i<0)return 0;
            int accepted=Math.min(f.getAmount(),CAPACITY-media[i].getAmount());
            if(accepted>0&&action.execute()){
                media[i]=f.copyWithAmount(media[i].getAmount()+accepted);owner.setChanged();
            }
            return accepted;
        }
        @Override public FluidStack drain(FluidStack f,FluidAction action){
            if(!connected()||input&&!emptying||!allowed(f))return FluidStack.EMPTY;
            int i=find(media,f,start,false);
            if(i<0)return FluidStack.EMPTY;
            var take=f.copyWithAmount(Math.min(f.getAmount(),media[i].getAmount()));
            if(action.execute()){
                media[i].shrink(take.getAmount());
                if(media[i].isEmpty())media[i]=FluidStack.EMPTY;
                owner.setChanged();
            }
            return take;
        }
        @Override public FluidStack drain(int amount,FluidAction action){
            if(amount>0&&connected())for(int i=start;i<start+CHANNELS;i++)
                if(allowed(media[i]))return drain(media[i].copyWithAmount(amount),action);
            return FluidStack.EMPTY;
        }
    }
}
