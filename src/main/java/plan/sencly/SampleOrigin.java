package plan.sencly;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** The survey stamp stays on physical feedstock. Moving an unmarked stack cannot mint a field sample. */
public final class SampleOrigin {
    private SampleOrigin(){}
    public static final String SOURCE="SenclyProspect";
    private static boolean eligible(ItemStack s){
        if(s.isEmpty())return false;
        return switch(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()){
            case "sencly_stellaris:raw_titanium","sencly:titaniferous_sand","sencly:titanium_concentrate" -> true;
            default -> false;
        };
    }
    public static String code(ItemStack stack){
        CustomData data=stack.get(DataComponents.CUSTOM_DATA);
        return data==null||!eligible(stack)?"":data.copyTag().getString(SOURCE);
    }
    private static ItemStack mark(ItemStack original,String code){
        var result=original.copy();
        CustomData.update(DataComponents.CUSTOM_DATA,result,tag->tag.putString(SOURCE,code));
        return result;
    }
    static ItemStack harvest(ServerLevel level,OreCell cell,ItemStack product){
        if(cell==null||!eligible(product))return product;
        var p=WorldAtlas.planet(level).orElse(null);
        if(p==null||p.home()||!p.titanium())return product;
        var pos=cell.getBlockPos();
        var vein=PlanetSurface.vein(p,pos.getX(),pos.getZ());
        if(vein==null||!vein.block().equals(BuiltInRegistries.BLOCK.getKey(cell.getBlockState().getBlock()).toString())
                ||pos.getY()!=PlanetSurface.height(p,pos.getX(),pos.getZ())+1)return product;
        return mark(product,p.code());
    }
    static ItemStack process(ProcessPlant plant,ProcessRecipe recipe,ItemStack result,List<ItemStack> consumed,int batch){
        if(!eligible(result)||!(plant.getLevel() instanceof ServerLevel world))return result;
        if(!recipe.deposit().isEmpty())return harvest(world,plant.work.deposit(world,recipe,batch),result);
        String source="";
        for(var in:consumed){
            if(!eligible(in))continue;
            var code=code(in);
            if(code.isEmpty()||!source.isEmpty()&&!source.equals(code))return result;
            source=code;
        }
        return source.isEmpty()?result:mark(result,source);
    }
    public static boolean from(ItemStack stack,SectorAtlas.Planet planet){
        return !planet.home()&&planet.code().equals(code(stack));
    }
}
