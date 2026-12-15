package plan.sencly.stellaris;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Dev-only terrain sample matching the existing first-descent footprint. */
@EventBusSubscriber(modid="sencly_stellaris")
public final class AuditMoonSurfaceProbe {
    @SubscribeEvent
    public static void sample(ServerStartedEvent event) {
        if(!Boolean.getBoolean("sencly.auditMoonSurface"))return;
        try {
            var server=event.getServer();
            var first=StarshipNet.serverBodies(server).stream().filter(b->b.id().equals("first")).findFirst().orElseThrow();
            var moon=server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(first.dimensionId())));
            var ore=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("stellaris:moon_desh_ore"));
            if(moon==null||ore==Blocks.AIR||!first.dimensionId().equals("stellaris:moon"))
                throw new AssertionError("locked first-flight Moon or Desh is unavailable");
            int step=(int)Math.floor(first.atmoRadius()*1.4/(16*Math.sqrt(2)));
            int edge=(int)Math.floor(first.atmoRadius()*1.4/16);
            int[][] footprint={{0,0},{edge,0},{-edge,0},{0,edge},{0,-edge},{step,step},{-step,step},{step,-step},{-step,-step}};
            MoonWalkProbe.verify(moon,ore,footprint,server.overworld().getSeed());
        }catch(Throwable t){
            t.printStackTrace();
            System.out.println("AUDIT_MOON_WALK_SAMPLE_FAIL "+t);
        }
    }
}
