package plan.sencly;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Client-local detail level. Never read by generation, dispatch or energy code. */
public final class OrbitalPreferences{
    private static final ModConfigSpec.Builder BUILDER=new ModConfigSpec.Builder();
    private static final ModConfigSpec.IntValue QUALITY=BUILDER.comment(
        "Orbital structures: 0 hidden, 1 compact, 2 detailed. Also available from the orbit panel.")
        .defineInRange("orbitalDetail",2,0,2);
    private static final ModConfigSpec SPEC=BUILDER.build();
    private OrbitalPreferences(){}
    static void register(ModContainer container){container.registerConfig(ModConfig.Type.CLIENT,SPEC);}
    public static int detail(){return SPEC.isLoaded()?QUALITY.getAsInt():2;}
    static void cycle(){if(SPEC.isLoaded()){QUALITY.set((detail()+1)%3);SPEC.save();}}
}
