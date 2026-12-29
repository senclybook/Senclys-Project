package plan.sencly.stellaris;

/** Presentation only. All displacements are fractions of the viewport and never feed pilot input. */
final class CockpitMotion {
    private double last = Double.NaN;
    private float pitch, speed, side, heave, bank, surge, thrust;
    float x, y, roll, lean;

    void update(double ticks, float angle, float velocity, float tilt, boolean pulse) {
        if (!Double.isFinite(last) || ticks < last || ticks-last > 4) {
            last=ticks;
            pitch=angle; speed=velocity;
            side=heave=bank=surge=thrust=x=y=roll=lean=0;
            return;
        }
        float dt=(float)(ticks-last);
        if (dt<=0) return;
        float a=(float)-Math.expm1(-dt*.36), b=(float)-Math.expm1(-dt*.21);
        float turn=Math.clamp(tilt/25f,-1f,1f);
        float climb=Math.clamp((pitch-angle)/Math.max(.06f,dt)*.08f,-1f,1f);
        float accel=Math.clamp((velocity-speed)/Math.max(.06f,dt)*.72f,-1f,1f);
        side+=(-.028f*turn-side)*b;
        heave+=(.026f*climb-heave)*a;
        bank+=(-2.1f*turn-bank)*b;
        surge+=(accel-surge)*a;
        thrust+=((pulse?1:0)-thrust)*a;
        x=side+thrust*.0016f*(float)Math.sin(ticks*2.68);
        y=heave-.031f*surge+thrust*.0027f*(float)Math.sin(ticks*3.73);
        roll=bank;
        lean=2.5f*surge+.56f*thrust;
        last=ticks;pitch=angle;speed=velocity;
    }
}
