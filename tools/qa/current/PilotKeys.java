package plan.sencly.stellaris;

import net.minecraft.client.Minecraft;

/** Drive the installed key mappings; client tick and the usual network handler handle thrust. */
public final class PilotKeys {
    private PilotKeys(){}
    public static void chart(){net.minecraft.client.KeyMapping.click(StarshipClient.KEY_CHART.getKey());}
    public static void jump(){net.minecraft.client.KeyMapping.click(StarshipClient.KEY_WARP.getKey());}
    public static void thrust(Minecraft mc,int direction,boolean pulse){
        mc.options.keyJump.setDown(direction>0);
        mc.options.keySprint.setDown(direction<0);
        StarshipClient.KEY_PULSE.setDown(pulse);
    }
}
