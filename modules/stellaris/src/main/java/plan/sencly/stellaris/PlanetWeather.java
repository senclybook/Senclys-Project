package plan.sencly.stellaris;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.*;
import plan.sencly.*;

final class PlanetWeather {
    private PlanetWeather(){}
    private static final ResourceLocation LOCAL=ResourceLocation.parse("sencly_stellaris:local_conditions");
    private static void tune(AttributeInstance instance,double scale){
        if(instance==null)return;
        var previous=instance.getModifier(LOCAL);
        if(scale==1){if(previous!=null)instance.removeModifier(LOCAL);return;}
        if(previous!=null&&previous.amount()==scale-1)return;
        instance.addOrUpdateTransientModifier(new AttributeModifier(LOCAL,scale-1,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    static void apply(ServerPlayer p){
        var planet=WorldAtlas.planet(p.serverLevel()).orElse(null);
        boolean terrestrial=planet!=null&&!planet.home()&&!p.isSpectator()&&!p.isCreative();
        boolean air=terrestrial&&!p.isPassenger()&&planet.atmosphere()<460&&!WorkshopGear.sealed(p);
        boolean hot=terrestrial&&!p.isPassenger()&&planet.kelvin()>350&&!WorkshopGear.insulated(p);
        tune(p.getAttribute(Attributes.GRAVITY),terrestrial?planet.gravity()/1000.0:1);
        tune(p.getAttribute(Attributes.BLOCK_BREAK_SPEED),air||hot?.76:1);
        if((hot||air)&&p.tickCount%1200==20)
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable(hot?"flight.sencly.heat":"flight.sencly.thin"),true);
    }
}
