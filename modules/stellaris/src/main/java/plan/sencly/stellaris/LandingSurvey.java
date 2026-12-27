package plan.sencly.stellaris;

import java.util.Arrays;

/** A 5.2-wide hull centered on a block occupies seven columns. Reserve one more for egress. */
final class LandingSurvey {
    private static final int RADIUS=16, EDGE=4, SIZE=(RADIUS+EDGE)*2+1;
    static final int UNSAFE=Integer.MIN_VALUE;
    record Site(int x,int y,int z){}
    @FunctionalInterface interface Terrain { int floor(int x,int z); }
    @FunctionalInterface interface Approach { boolean clear(Site site); }
    private LandingSurvey(){}

    static int floor(int height,boolean sturdy,boolean wet,boolean dangerous,boolean headroom){
        return sturdy&&!wet&&!dangerous&&headroom?height:UNSAFE;
    }

    // Probe the saved pad first, then nearby dry alternatives. Samples are shared only within this scan.
    static Site find(int x,int z,Terrain terrain,Approach approach){
        int[] cache=new int[SIZE*SIZE];
        Arrays.fill(cache,Integer.MAX_VALUE);
        Terrain cached=(a,b)->{
            int index=(a-x+SIZE/2)*SIZE+(b-z+SIZE/2);
            if(cache[index]==Integer.MAX_VALUE)cache[index]=terrain.floor(a,b);
            return cache[index];
        };
        for(int radius=0;radius<=RADIUS;radius++){
            for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++){
                if(Math.max(Math.abs(i),Math.abs(j))!=radius)continue;
                int cx=x+i,cz=z+j;
                int y=cached.floor(cx,cz);
                if(y==UNSAFE)continue;
                int low=y,high=y;
                boolean safe=true;
                check:for(int a=-EDGE;a<=EDGE;a++)for(int b=-EDGE;b<=EDGE;b++){
                    int base=cached.floor(cx+a,cz+b);
                    if(base==UNSAFE||Math.abs(base-y)>1){safe=false;break check;}
                    low=Math.min(low,base);
                    high=Math.max(high,base);
                    if(high-low>1){safe=false;break check;}
                }
                if(safe){
                    var site=new Site(cx,high+1,cz);
                    if(approach.clear(site))return site;
                }
            }
        }
        return null;
    }
}
