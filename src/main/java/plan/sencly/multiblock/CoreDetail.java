package plan.sencly.multiblock;

/** Client geometry budgets. Distances are measured from the effect, not the controller. */
public enum CoreDetail {
    NEAR(24), MEDIUM(12), DISTANT(0), HIDDEN(0);

    public static final int STAR_RANGE=96, PORT_RANGE=64, REACTOR_RANGE=40;
    public static final int STAR_DEPTH=4, STAR_Y=3, PORT_DEPTH=7, PORT_Y=21, WINDOW_DEPTH=1, WINDOW_Y=3;
    public static final float ORBIT_RADIUS=5.5f, ORBIT_TILT=10f;
    public final int segments;
    private final float[] x,z;

    CoreDetail(int segments){
        this.segments=segments;
        x=new float[segments+1];
        z=new float[segments+1];
        for(int i=0;i<segments;i++){
            double angle=2.0*Math.PI*i/segments;
            x[i]=(float)Math.cos(angle);
            z[i]=(float)Math.sin(angle);
        }
        x[segments]=x[0];
        z[segments]=z[0];
    }
    public float x(int vertex){return x[vertex];}
    public float z(int vertex){return z[vertex];}

    public static CoreDetail star(double squaredDistance){
        if(squaredDistance<24*24)return NEAR;
        if(squaredDistance<56*56)return MEDIUM;
        return squaredDistance<STAR_RANGE*STAR_RANGE?DISTANT:HIDDEN;
    }
}
