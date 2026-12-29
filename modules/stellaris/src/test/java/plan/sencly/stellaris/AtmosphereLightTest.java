package plan.sencly.stellaris;

import java.util.EnumSet;
import java.util.HashSet;
import plan.sencly.SectorAtlas;
import plan.sencly.SectorAtlas.Landscape;
import static plan.sencly.stellaris.AtmosphereLight.sample;

/** Checks the same optical curves used to colour the sky and the terrain fog, without launching a client. */
public final class AtmosphereLightTest {
    public static void main(String[] args) {
        var climates=EnumSet.noneOf(Landscape.class);
        var slots=new HashSet<Integer>();
        var sunsets=new HashSet<Integer>();
        int thin=0, dense=0;
        for (int seed=0;seed<64;seed++) {
            var atlas=new SectorAtlas(SectorAtlas.mix(seed));
            for (int slot=1;slot<=SectorAtlas.SLOTS;slot++) {
                var planet=atlas.slot(slot);
                climates.add(planet.landscape());
                slots.add(planet.slot());
                var day=sample(planet,0,85,0);
                var night=sample(planet,Math.PI,85,0);
                var evening=sample(planet,Math.PI/2,85,0);
                var dawn=sample(planet,Math.PI*1.5,85,0);
                sunsets.add(evening.twilight());
                assert day.daylight()==1 && night.daylight()==0;
                assert evening.dusk()>0 && day.dusk()==0 && night.dusk()==0;
                assert day.color(0,-1)==day.color(0,1);
                assert night.color(.5f,-1)==night.color(.5f,1);
                assert day.stars() < evening.stars() && evening.stars() < night.stars();
                assert night.stars()>.99f && night.zenith()!=0 && night.horizon()!=night.zenith();
                assert day.zenith()!=night.zenith();
                if (planet.atmosphere()<450) {assert day.stars()>.23f; thin++;}
                if (planet.atmosphere()>800) {assert day.stars()==0; dense++;}
                assert evening.color(.02f,-1)!=evening.color(.02f,1);
                assert evening.color(.02f,-1)==dawn.color(.02f,1);
                assert sample(planet,Math.PI,85,1).stars()<night.stars();
                var high=sample(planet,0,StarspaceMath.EXIT_ALTITUDE,0);
                assert high.density()==0 && high.stars()>=day.stars();
                float density=day.density();
                for (int y=(int)StarspaceMath.ATMO_FADE_START;y<=StarspaceMath.EXIT_ALTITUDE;y++) {
                    var up=sample(planet,0,y,0);
                    assert up.density()<=density && up.density()>=0;
                    assert up.stars()>=day.stars();
                    density=up.density();
                }
                float previous=day.stars();
                for (int i=1;i<=128;i++) {
                    var frame=sample(planet,Math.PI*i/128,85,0);
                    assert frame.stars()>=previous && frame.stars()-previous<.12f;
                    assert frame.stars()>=0 && frame.stars()<=1;
                    previous=frame.stars();
                }
            }
        }
        assert slots.size()==14 && climates.size()==6 && !climates.contains(Landscape.HOME);
        assert thin>0 && dense>0 && sunsets.size()==6;
        System.out.println("PASS: 14 slots, six sky palettes, twilight symmetry, day/night and thin-air visibility");
    }
}
