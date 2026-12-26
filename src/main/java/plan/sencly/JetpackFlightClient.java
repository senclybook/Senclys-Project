package plan.sencly;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class JetpackFlightClient {
    private static net.minecraft.client.player.LocalPlayer owner;
    private static net.minecraft.client.multiplayer.ClientLevel world;
    private static int heldTicks, soundDelay;
    private static final net.minecraft.core.particles.DustParticleOptions PLUME =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(.45F,.82F,.95F),.48F);
    private static boolean sent;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (owner != p || world != mc.level) {
            owner = p;
            soundDelay = 0;
            world = mc.level;
            sent = false;
            heldTicks = JetpackFlight.pulses = 0;
            JetpackFlight.press++;
        }
        if (p == null || mc.getConnection() == null) return;
        if (soundDelay > 0) --soundDelay;
        boolean down = mc.screen == null && mc.isWindowActive() && mc.options.keyJump.isDown()
            && JetpackFlight.allowed(p);
        heldTicks = down ? heldTicks+1 : 0;
        // Keep vanilla jumping intact. Send the initial edge, then confirm only after the hold.
        boolean active = heldTicks >= JetpackFlight.HOLD_TICKS;
        if (sent != down || (active && (heldTicks-JetpackFlight.HOLD_TICKS)%4 == 0)) {
            if (sent != down) {
                JetpackFlight.press++;
                JetpackFlight.pulses = 0;
            }
            PacketDistributor.sendToServer(new JetpackFlight.Input(JetpackFlight.press,down));
            sent = down;
        }
        // Vector Jetpack Mk.II client-smooth Hover-Build Mode (preserves WASD strafing with zero rubberband!)
        if (!down && mc.screen == null && mc.isWindowActive() && p.isShiftKeyDown() && !p.onGround()
                && JetpackFlight.allowed(p)) {
            var worn = Jetpack.equipped(p);
            if (worn.is(WorkshopGear.VECTOR_JETPACK.get()) && !WorkshopGear.wornOut(worn)
                    && new FieldKit.Battery(worn).getEnergyStored() >= WorkshopGear.VECTOR_HOVER_COST) {
                var v = p.getDeltaMovement();
                p.setDeltaMovement(v.x, Math.max(-0.012, Math.min(0.025, v.y * 0.25)), v.z);
                p.resetFallDistance();
                if (!p.isInvisible() && p.tickCount % 3 == 0) exhaust(p);
            }
        }
        // One paid pulse at most per tick. Never replay delayed thrust after releasing jump.
        if (active && JetpackFlight.pulses > 0) {
            JetpackFlight.pulses--;
            JetpackFlight.boost(p);
            if (p.getDeltaMovement().y >= 0) p.resetFallDistance();
            if (soundDelay == 0) {
                world.playLocalSound(p.getX(),p.getY(),p.getZ(),FxSounds.JET.get(),
                        net.minecraft.sounds.SoundSource.PLAYERS,.24F,1F,false);
                soundDelay = 16;
            }
            if (!p.isInvisible()) exhaust(p);
        }
    }

    private static void exhaust(net.minecraft.client.player.LocalPlayer p) {
        // JetpackLayer nozzle centres: ±3.5 pixels lateral, 4.6 behind the torso.
        double yaw = Math.toRadians(p.yBodyRot);
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double y = p.getY() + (p.isCrouching() ? .61 : .79);
        for (int side = -1; side <= 1; side += 2) {
            double x = p.getX() + (.29*sin + side*.219*cos);
            double z = p.getZ() + (-.29*cos + side*.219*sin);
            world.addParticle(PLUME,x,y,z,0,-.13,0);
            if (heldTicks % 4 == 0)
                world.addParticle(ParticleTypes.CLOUD,x,y-.12,z,0,-.16,0);
        }
    }
}
