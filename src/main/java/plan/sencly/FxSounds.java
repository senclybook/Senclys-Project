package plan.sencly;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class FxSounds {
    private static final DeferredRegister<SoundEvent> EVENTS = DeferredRegister.create(Registries.SOUND_EVENT, "sencly");
    public static final DeferredHolder<SoundEvent, SoundEvent> JAM = add("jam");
    public static final DeferredHolder<SoundEvent, SoundEvent> SCAN = add("scan");
    public static final DeferredHolder<SoundEvent, SoundEvent> JET = add("jet");
    public static final DeferredHolder<SoundEvent, SoundEvent> WIRE = add("wire");
    public static final DeferredHolder<SoundEvent, SoundEvent> PUMP = add("pump");
    public static final DeferredHolder<SoundEvent, SoundEvent> GENERATOR = add("generator");
    public static final DeferredHolder<SoundEvent, SoundEvent> ASSEMBLE = add("assemble");

    public static final DeferredHolder<SoundEvent, SoundEvent> CRUSHER_WORK = add("crusher_work");
    public static final DeferredHolder<SoundEvent, SoundEvent> MATRIX_WORK = add("matrix_work");
    public static final DeferredHolder<SoundEvent, SoundEvent> GENERATOR_WORK = add("generator_work");

    private FxSounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> add(String name) {
        return EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath("sencly", name)));
    }

    public static void register(IEventBus bus) {
        EVENTS.register(bus);
    }
}
