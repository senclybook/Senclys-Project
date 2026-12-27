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
    }
}
