package plan.sencly.stellaris;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;
import plan.sencly.*;

@EventBusSubscriber(modid="sencly_stellaris",value=Dist.CLIENT)
public final class PlanetSky extends DimensionSpecialEffects {
    PlanetSky(){super(Float.NaN,false,SkyType.NONE,false,true);}
    private static SectorAtlas.Planet profile(){
        var level=Minecraft.getInstance().level;
        int slot=level==null?-1:SectorAtlas.slot(level.dimension().location().toString());
        var atlas=WorldAtlas.client();return slot>0&&atlas!=null?atlas.slot(slot):null;
    }
    @Override public Vec3 getBrightnessDependentFogColor(Vec3 source,float sunlight){
        var p=profile();if(p==null)return source;
        return Vec3.fromRGB24(p.landscape().sky).scale(.055+sunlight*.69);
    }
    @SubscribeEvent public static void atmosphere(ViewportEvent.ComputeFogColor e){
        var planet=profile();if(planet==null)return;
        var level=Minecraft.getInstance().level;
        if(level==null||e.getCamera().getFluidInCamera()!=net.minecraft.world.level.material.FogType.NONE)return;
        double day=level.getSunAngle((float)e.getPartialTick());
        double light=.055+.59*Math.clamp(Math.cos(day)+.2,0,1);
        double thickness=Math.clamp(planet.atmosphere()/950.0,.16,1);
        double fade=1-StarspaceMath.atmosphereFactor(e.getCamera().getPosition().y);
        Vec3 sky=Vec3.fromRGB24(planet.landscape().sky).scale(light*thickness*fade);
        e.setRed((float)sky.x);e.setGreen((float)sky.y);e.setBlue((float)sky.z);
    }
    @Override public boolean isFoggyAt(int x,int z){return false;}
}
