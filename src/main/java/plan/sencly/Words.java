package plan.sencly;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Keep translatable arguments intact until Minecraft renders them for each listener. */
public final class Words{
    private Words(){}
    public static MutableComponent tr(String key,Object... args){
        return Component.translatable("text.sencly."+key,args);
    }
}
