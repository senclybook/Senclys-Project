package plan.sencly;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid="sencly")
public final class JeiMetalProbe {
    private static <T> T fake(Class<T> type, InvocationHandler fn) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},fn));
    }
    private static void require(boolean ok,String reason) {
        if(!ok) throw new AssertionError(reason);
    }

    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if(!Boolean.getBoolean("sencly.auditJeiMetal")) return;
        try {
            Map<Object,Object[]> categories=new HashMap<>();
            MatrixJei.registerMetalCatalysts(fake(IRecipeCatalystRegistration.class,(obj,method,args)->{
                if(method.getName().equals("addRecipeCatalysts")) categories.put(args[0],(Object[])args[1]);
                return null;
            }));
            Object[] normal=categories.get(RecipeTypes.SMELTING);
            require(normal!=null && normal.length==1 && normal[0]==Industry.REFINER.get(),
                "vanilla smelting must be linked to the real generalist Refiner only");
            Object[] smelter=categories.get(MatrixJei.METAL_SMELTING_TYPE);
            require(smelter!=null && smelter.length==1 && smelter[0]==Industry.SMELTER.get(),"no Auto Smelter category");
            Object[] crusher=categories.get(MatrixJei.CRUSH_TYPE);
            require(crusher!=null && crusher.length==1 && crusher[0]==Industry.CRUSHER.get(),"no Crusher category");
            Map<Object,List<?>> recipes=new HashMap<>();
            MatrixJei.registerMetalRecipes(fake(IRecipeRegistration.class,(obj,method,args)->{
                if(method.getName().equals("addRecipes")) recipes.put(args[0],(List<?>)args[1]);
                return null;
            }));
            require(recipes.get(MatrixJei.METAL_SMELTING_TYPE).size()==6
                && recipes.get(MatrixJei.CRUSH_TYPE).size()==3,"wrong smelter/crusher recipe count");
            for(boolean isCrusher:new boolean[]{false,true}) {
                for(Object value:recipes.get(isCrusher ? MatrixJei.CRUSH_TYPE : MatrixJei.METAL_SMELTING_TYPE)) {
                    var row=(MatrixJei.MetalRecipe)value;
                    require(row.output()==Smelter.result(new ItemStack(row.input()),isCrusher)
                        && row.count()==(isCrusher?2:1),"display and machine disagree");
                }
            }
            require(Smelter.result(new ItemStack(Items.SAND),false)==Items.AIR,"unsupported sand entered the ore-only process");
            System.out.println("AUDIT_R24_JEI_PASS registered metal recipes: smelter 6, crusher 3, general smelting Refiner only");
        } catch(Throwable t) {
            t.printStackTrace();
            System.out.println("AUDIT_R24_JEI_FAIL "+t);
        }
    }
}
