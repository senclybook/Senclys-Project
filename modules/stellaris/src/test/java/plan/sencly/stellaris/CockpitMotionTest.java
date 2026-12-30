package plan.sencly.stellaris;

public final class CockpitMotionTest {
    public static void main(String[] args){
        var motion=new CockpitMotion();
        motion.update(10,0,0,0,false);
        motion.update(11,-12,4,20,false);
        assert motion.lean>0 && motion.roll<0 && motion.x<0;
        float x=motion.x,y=motion.y;
        motion.update(11,20,0,-40,true);
        assert x==motion.x && y==motion.y : "paused frame changed";
        motion.update(12,9,0,-25,false);
        assert motion.lean<0;
        for(int i=1;i<=240;i++){
            motion.update(12+i/6.,i%2==0?89:-90,i%2==0?12:0,50,true);
            assert Math.abs(motion.x)<.031 && Math.abs(motion.y)<.061 && Math.abs(motion.roll)<2.2;
        }
        motion.update(53,0,0,0,false);
        for(int i=54;i<100;i++)motion.update(i,0,0,0,false);
        assert Math.abs(motion.x)<.0001 && Math.abs(motion.y)<.0001;
        motion.update(2,55,90,3,true);
        assert motion.x==0 && motion.y==0 && motion.lean==0 && motion.roll==0;

        // Heading compass wrap, shortest signed delta, yaw conversion, and world bearing checks
        assert StarshipClient.Heading.wrap(0f)==0f;
        assert StarshipClient.Heading.wrap(-0.0f)==0f;
        assert StarshipClient.Heading.wrap(360f)==0f;
        assert StarshipClient.Heading.wrap(-90f)==270f;
        assert Math.abs(StarshipClient.Heading.wrap(725.5f)-5.5f)<1e-4f;
        assert Math.abs(StarshipClient.Heading.wrap(-725.5f)-354.5f)<1e-4f;
        assert StarshipClient.Heading.wrap(Float.NaN)==0f;
        assert StarshipClient.Heading.wrap(Float.POSITIVE_INFINITY)==0f;

        assert Math.abs(StarshipClient.Heading.delta(10f,350f)-20f)<1e-4f;
        assert Math.abs(StarshipClient.Heading.delta(350f,10f)+20f)<1e-4f;
        assert Math.abs(StarshipClient.Heading.delta(180f,0f)-180f)<1e-4f;
        assert Math.abs(StarshipClient.Heading.delta(0f,180f)-180f)<1e-4f;
        assert StarshipClient.Heading.delta(45f,45f)==0f;
        for(int a=-540;a<=540;a+=17)for(int b=-540;b<=540;b+=29){
            float d=StarshipClient.Heading.delta(a,b);
            assert d>-180f && d<=180f : "delta out of range: "+d;
        }

        assert StarshipClient.Heading.fromYaw(180f)==0f;
        assert StarshipClient.Heading.fromYaw(-180f)==0f;
        assert StarshipClient.Heading.fromYaw(-90f)==90f;
        assert StarshipClient.Heading.fromYaw(270f)==90f;
        assert StarshipClient.Heading.fromYaw(0f)==180f;
        assert StarshipClient.Heading.fromYaw(90f)==270f;

        assert Math.abs(StarshipClient.Heading.bearing(0,-10)-0f)<1e-4f;
        assert Math.abs(StarshipClient.Heading.bearing(10,0)-90f)<1e-4f;
        assert Math.abs(StarshipClient.Heading.bearing(0,10)-180f)<1e-4f;
        assert Math.abs(StarshipClient.Heading.bearing(-10,0)-270f)<1e-4f;
        assert Math.abs(StarshipClient.Heading.bearing(10,-10)-45f)<1e-3f;
        assert "N".equals(StarshipClient.Heading.cardinalLabel(0));
        assert "E".equals(StarshipClient.Heading.cardinalLabel(90));
        assert "S".equals(StarshipClient.Heading.cardinalLabel(180));
        assert "W".equals(StarshipClient.Heading.cardinalLabel(270));
        assert "NW".equals(StarshipClient.Heading.cardinalLabel(-45));
        assert StarshipClient.Heading.cardinalLabel(15)==null;

        // Canopy holographic HUD mode colors, pitch ladder clamping, roll rotation, and crosshair keepout
        assert FlightDeck.Projection.modeRgb(false,0,0f)==0x3CE6F2;
        assert FlightDeck.Projection.modeRgb(true,0,0f)==0xCCFFF8;
        assert FlightDeck.Projection.modeRgb(false,12,0f)==0xA8B8FF;
        assert FlightDeck.Projection.modeRgb(true,-4,0f)==0xA8B8FF;
        assert FlightDeck.Projection.modeRgb(true,20,.5f)==0xFF7A28;

        assert FlightDeck.Projection.pitchOffsetY(0f,0f,.0135f)==0f;
        assert FlightDeck.Projection.pitchOffsetY(15f,-15f,.0135f)==0f;
        assert FlightDeck.Projection.pitchOffsetY(-15f,15f,.0135f)==0f;
        assert FlightDeck.Projection.pitchOffsetY(30f,0f,.0135f)>0f;
        assert FlightDeck.Projection.pitchOffsetY(-30f,0f,.0135f)<0f;
        assert FlightDeck.Projection.pitchOffsetY(90f,90f,.02f)==1.2f;
        assert FlightDeck.Projection.pitchOffsetY(-90f,-90f,.02f)==-1.2f;

        assert FlightDeck.Projection.rungAlpha(-.60f,-.585f,.275f,.13f)==0f;
        assert FlightDeck.Projection.rungAlpha(.30f,-.585f,.275f,.13f)==0f;
        assert FlightDeck.Projection.rungAlpha(-.15f,-.585f,.275f,.13f)==1f;
        float prevA=0f;
        for(int i=0;i<=20;i++){
            float rungY=-.585f+.13f*(i/20f);
            float a=FlightDeck.Projection.rungAlpha(rungY,-.585f,.275f,.13f);
            assert a>=prevA && a>=0f && a<=1f : "non-monotone pitch rung fade";
            prevA=a;
        }

        float rx=FlightDeck.Projection.rotateX(.2f,0f,(float)(Math.PI/2));
        float ry=FlightDeck.Projection.rotateY(.2f,0f,(float)(Math.PI/2));
        assert Math.abs(rx)<1e-5f && Math.abs(ry-.2f)<1e-5f;
        assert FlightDeck.Projection.centerKeepout(0f,0f,.122f,.162f)==0f;
        assert FlightDeck.Projection.centerKeepout(.10f,0f,.122f,.162f)==0f;
        assert FlightDeck.Projection.centerKeepout(.20f,0f,.122f,.162f)==1f;
        float midK=FlightDeck.Projection.centerKeepout(.142f,0f,.122f,.162f);
        assert midK>0f && midK<1f;
    }
}
