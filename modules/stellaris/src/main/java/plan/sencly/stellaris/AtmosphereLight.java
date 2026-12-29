package plan.sencly.stellaris;

import plan.sencly.SectorAtlas.Landscape;
import plan.sencly.SectorAtlas.Planet;

/** Optical depth is local to the camera. All angles use the same solar elevation as the orbit renderer. */
record AtmosphereLight(int horizon, int zenith, int twilight, float density, float daylight,
                       float dusk, float stars, float sunsetX) {
    static AtmosphereLight sample(Planet planet, double angle, double altitude, float rain) {
        Landscape land = planet.landscape();
        float sun = (float)Math.cos(angle);
        float day = smooth(-.18f, .32f, sun);
        float column = 1 - (float)StarspaceMath.atmosphereFactor(altitude);
        float depth = column * Math.clamp(planet.atmosphere()/1050f, .06f, 1f);
        float dust = smooth(.10f, 1f, depth);
        float twilight = (1-smooth(.025f,.40f,Math.abs(sun))) * depth;
        float night = 1-smooth(-.28f,.10f,sun);
        float clear = 1-smooth(.12f,.68f,depth);
        float stars = (night + (1-night)*clear*.74f) * (1-.72f*rain*depth);
        int upper = switch (land) {
            case GLACIER -> 0x335a99;
            case TUNDRA -> 0x295767;
            case RIFT -> 0x69354b;
            case BASALT -> 0x403658;
            case MESA -> 0x985642;
            case SALT -> 0x237986;
            default -> 0x396bad;
        };
        int dusk = switch (land) {
            case GLACIER -> 0xb8edff;
            case TUNDRA -> 0x87f1dc;
            case RIFT -> 0xff5826;
            case BASALT -> 0xff7a31;
            case MESA -> 0xffac50;
            case SALT -> 0xffddb1;
            default -> 0xffbf83;
        };
        int tint = mix(land.sky, upper, .16f);
        int horizon = mix(0x05091a, tint, depth*(.15f+.76f*day));
        horizon = mix(horizon, dusk, twilight*.33f);
        int zenith = mix(0x030516, upper, .066f*depth + .91f*dust*day);
        zenith = mix(zenith, 0x040512, 1-column);
        return new AtmosphereLight(horizon,zenith,dusk,depth,day,twilight,stars,(float)-Math.sin(angle));
    }

    /** Continuous vertical scattering gradient, with a narrow forward lobe on the sunward horizon. */
    int color(float height, float east) {
        float h = Math.max(0,height);
        float solar = Math.max(0,east*sunsetX);
        float forward = solar*solar;
        int sky = mix(horizon,zenith,1-1/(1+h*(3.3f+3.7f*h)));
        float edge = 1-smooth(0,.27f,h);
        float lobe = edge*dusk*(.16f+.75f*forward*forward);
        int glow = mix(twilight,0xffefd0,forward*forward*edge*.73f);
        sky = mix(sky,glow,lobe);
        float airglow = density*(.17f-.04f*daylight);
        return mix(sky,twilight,airglow*(1-smooth(0,.15f,h)));
    }

    static float smooth(float low, float high, float value) {
        float x = Math.clamp((value-low)/(high-low),0f,1f);
        return x*x*(3-2*x);
    }

    static int mix(int a, int b, float t) {
        t = Math.clamp(t,0f,1f);
        int r = Math.round((a>>16 & 255)*(1-t)+(b>>16 & 255)*t);
        int g = Math.round((a>>8 & 255)*(1-t)+(b>>8 & 255)*t);
        int bl = Math.round((a & 255)*(1-t)+(b & 255)*t);
        return r<<16 | g<<8 | bl;
    }
}
