package plan.sencly.research;

import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.BlockEvent;

/** A recipe can impose additional requirements. No recipe or automation may lower the product minimum. */
public final class ProcessAccess {
    private ProcessAccess() {}
    public static String minimum(String target) { return ProductionPolicy.minimum(target); }

    public static boolean allowed(ServerLevel level,UUID team,String target,String declared) {
        String gate=minimum(target);
        return (gate.isEmpty() || Research.isTeamUnlocked(level,team,gate))
            && (declared==null || declared.isEmpty() || declared.equals(gate) || Research.isTeamUnlocked(level,team,declared));
    }
    public static boolean allowed(ServerLevel world,UUID team,ItemStack out,String declared) {
        return !out.isEmpty() && allowed(world,team,BuiltInRegistries.ITEM.getKey(out.getItem()).toString(),declared);
    }
    public static boolean authorized(ServerPlayer p,String target) {
        String gate=minimum(target);
        if(gate.isEmpty() || p.isCreative() || Research.isUnlocked(p,gate)) return true;
        p.displayClientMessage(Component.translatable("message.sencly.gate",Component.translatable("research.sencly."+gate)),true);
        return false;
    }
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if(!(event.getLevel() instanceof ServerLevel world)||world.restoringBlockSnapshots)return;
        BlockState state=event.getPlacedBlock();
        var target=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if(!minimum(target).isEmpty()&&(!(event.getEntity() instanceof ServerPlayer p)||!authorized(p,target))){
            event.setCanceled(true);return;
        }
        if(event.getLevel().getBlockEntity(event.getPos()) instanceof plan.sencly.multiblock.MultiblockHost host
                && plan.sencly.multiblock.MultiblockHost.version(host)==0)
            plan.sencly.multiblock.MultiblockHost.stamp(host,plan.sencly.multiblock.MultiblockBlueprint.VERSION);
    }
}
