package plan.sencly;

import java.util.*;

public final class DysonMathTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static int watts(boolean clear,double angle,double distance,int atmosphere,boolean relay) {
        return DysonMath.optics(clear,angle,distance,atmosphere,400,true,relay,false,false).delivered(64000);
    }
    public static void main(String[] args){
        int noon=watts(true,1,1200,300,false);
        check(noon>0&&noon<=64000,"noon");
        check(watts(true,0,1200,300,false)==0,"night");
        check(watts(false,1,1200,0,true)==0,"blocked apertures");
        check(watts(true,0,1200,300,true)>0,"night relay");
        check(watts(true,1,2950,300,false)<noon,"distance");
        check(watts(true,1,1200,950,false)<noon,"atmosphere");
        var rng=new Random(8899);
        int[] served=new int[7];
        for(int k=0;k<700;k++){
            int[] one=DysonMath.split(1,new int[]{7,7,7,7,7,7,7},k);
            for(int i=0;i<7;i++)served[i]+=one[i];
        }
        for(int n:served)check(n==100,"receiver starvation");
        for(int i=0;i<3000;i++){
            var x=rng.ints(i%110,0,64001).toArray();
            int watts=rng.nextInt(4_000_001);
            int[] sent=DysonMath.split(watts,x,i);
            check(Arrays.stream(sent).sum()==Math.min(Arrays.stream(x).sum(),watts),"power split");
            for(int j=0;j<x.length;j++)check(sent[j]>=0&&sent[j]<=x[j],"receiver budget");
            var optics=DysonMath.optics(i%7!=0,rng.nextDouble(),rng.nextInt(4500),rng.nextInt(2000),i%401,
                i%2==0,i%3==0,i%4==0,i%5==0);
            int room=rng.nextInt(64001);
            int request=optics.request(room);
            check(request<=64000&&optics.delivered(request)<=room,"capacity reservation");
            var node=DysonMath.point(i,i/9.,i/10.);
            check(Math.abs(node.x()*node.x()+node.y()*node.y()+node.z()*node.z()-1)<1e-9,"sphere position");
        }
        System.out.println("Orbit optics, route geometry and bounded fair allocation");
    }
}
