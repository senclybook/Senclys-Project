package plan.sencly;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import plan.sencly.research.ProcessAccess;

/** A fixed menu of supported contracts, with batch sizes and main products taken from the loaded process. */
record ShuttleSpec(int index,String recipe,String station,String research,Item raw,int input,Item product,int output){
    static final ShuttleSpec IRON=smelting(0,Items.RAW_IRON,Items.IRON_INGOT);
    static final ShuttleSpec COPPER=smelting(1,Items.RAW_COPPER,Items.COPPER_INGOT);
    private static final List<String> ORDERS=List.of("banded_dry","banded_wash","nickel_dry","sulfide_wash",
        "gold_dry","gold_wash","gold_spin","iron_wash","copper_wash","coking","sand_drysort","titanium_wash",
        "!raw_titanium_sort","prism_grind","prism_wash");
    static final int COUNT=ORDERS.size()+2;
    private static ShuttleSpec smelting(int i,Item raw,Item product){
        return new ShuttleSpec(i,"","smelter","",raw,1,product,1);
    }
    static ShuttleSpec at(Level world,int index){
        if(index==0)return IRON;
        if(index==1)return COPPER;
        if(index<0||index>=COUNT||world==null)return null;
        String name=ORDERS.get(index-2);
        String key=name.startsWith("!")?"sencly_stellaris:process/"+name.substring(1):"sencly:process/"+name;
        var holder=world.getRecipeManager().byKey(ResourceLocation.parse(key)).orElse(null);
        if(holder==null||!(holder.value() instanceof ProcessRecipe p)||p.inputs().size()!=1||p.products().isEmpty())return null;
        var raw=p.inputs().getFirst();var main=p.products().getFirst();
        if(raw.isEmpty()||main.isEmpty()||raw.getCount()>raw.getMaxStackSize()||main.getCount()>main.getMaxStackSize())return null;
        return new ShuttleSpec(index,key,p.station(),p.requires(),raw.getItem(),raw.getCount(),main.getItem(),main.getCount());
    }
    boolean available(ServerLevel level,UUID team){
        return ProcessAccess.allowed(level,team,station,research)&&
            ProcessAccess.allowed(level,team,BuiltInRegistries.ITEM.getKey(product).toString(),"");
    }
    boolean mill(){return !recipe.isEmpty();}
    boolean sameProcess(String order){return recipe.equals(order);}
    int maximum(boolean remote){
        return Math.min(64,remote?raw.getDefaultInstance().getMaxStackSize()/input:product.getDefaultInstance().getMaxStackSize()/output);
    }
    static ShuttleSpec next(Level world,ShuttleSpec old,int dir){
        for(int n=1;n<=COUNT;n++){
            var spec=at(world,Math.floorMod(old.index+dir*n,COUNT));
            if(spec!=null)return spec;
        }
        return IRON;
    }
    void write(CompoundTag t){
        t.putInt("Material",index);
        for(String key:List.of("Process","Station","Research","Raw","Product","Inputs","Outputs"))t.remove(key);
        if(index<2)return;
        t.putString("Process",recipe);t.putString("Station",station);t.putString("Research",research);
        t.putString("Raw",BuiltInRegistries.ITEM.getKey(raw).toString());
        t.putString("Product",BuiltInRegistries.ITEM.getKey(product).toString());
        t.putInt("Inputs",input);t.putInt("Outputs",output);
    }
    static ShuttleSpec read(CompoundTag t){
        int id=t.getInt("Material");
        if(id==0)return IRON;
        if(id==1)return COPPER;
        var source=ResourceLocation.tryParse(t.getString("Raw"));
        var finished=ResourceLocation.tryParse(t.getString("Product"));
        int count=t.getInt("Inputs"),result=t.getInt("Outputs");
        if(source==null||finished==null||id<2||id>=COUNT||count<1||result<1||count>64||result>64)return null;
        Item feed=BuiltInRegistries.ITEM.get(source),goods=BuiltInRegistries.ITEM.get(finished);
        if(feed==Items.AIR||goods==Items.AIR)return null;
        return new ShuttleSpec(id,t.getString("Process"),t.getString("Station"),t.getString("Research"),feed,count,goods,result);
    }
}
