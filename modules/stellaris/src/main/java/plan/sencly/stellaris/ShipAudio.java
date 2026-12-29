package plan.sencly.stellaris;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import plan.sencly.FxSounds;

/** A pilot can travel farther than the sound attenuation radius in just a few frames. */
final class ShipAudio {
    private static Plasma stream;
    private ShipAudio() {}

    private static SoundInstance onboard(SoundEvent cue, float volume) {
        return new SimpleSoundInstance(cue.getLocation(), SoundSource.PLAYERS, volume, 1f,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
    }

    static void warp() {
        var audio = Minecraft.getInstance().getSoundManager();
        audio.play(onboard(FxSounds.SHIP_WARP_CHARGE.get(), .49f));
        audio.playDelayed(onboard(FxSounds.SHIP_WARP_BOOM.get(), .58f), 13);
    }

    static void engine(StarshipEntity ship) {
        if (ship == null && stream == null) return;
        var game = Minecraft.getInstance();
        var audio = game.getSoundManager();
        if (game.options.getSoundSourceVolume(SoundSource.PLAYERS) == 0
                || game.options.getSoundSourceVolume(SoundSource.MASTER) == 0) ship = null;
        if (stream != null && (ship != stream.ship || stream.isStopped())) {
            audio.stop(stream);
            stream = null;
        }
        if (ship != null && ship.isPulseActive() && (stream == null || !audio.isActive(stream))) {
            stream = new Plasma(ship);
            audio.play(stream);
        }
    }

    private static final class Plasma extends AbstractTickableSoundInstance {
        final StarshipEntity ship;
        Plasma(StarshipEntity ship) {
            super(FxSounds.SHIP_PULSE.get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.ship = ship;
            looping = relative = true;
            attenuation = Attenuation.NONE;
            volume = .025f;
        }
        @Override public void tick() {
            var player = Minecraft.getInstance().player;
            if (player == null || player.getVehicle() != ship || ship.isRemoved()) { stop(); return; }
            if (ship.isPulseActive()) volume = Math.min(.37f, volume + .05f);
            else if ((volume *= .62f) < .01f) stop();
            pitch += (.92f + .012f * Math.min(11f, ship.getDisplaySpeed()) - pitch) * .14f;
        }
    }
}
