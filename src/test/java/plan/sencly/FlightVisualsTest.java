package plan.sencly;

import java.util.*;
import static plan.sencly.FreightNet.Arc;

/** No client, registries or game world required. */
public final class FlightVisualsTest {
    private static void check(boolean condition){
        if(!condition)throw new AssertionError();
    }
    private static void close(double value,double expected){
        if(!(Math.abs(value-expected)<1e-6))throw new AssertionError(value+" != "+expected);
    }
    private static Arc.Point at(int stage,double time){
        return Arc.at(stage,10,20,-30,110,40,70,100,200,time);
    }
    public static void main(String[] args){
        var near=new FreightNet.Nearest<Integer>();
        near.offer(160*160+1,1000,1000);
        near.offer(Double.NaN,1001,1001);
        check(near.sorted().isEmpty());
        near.offer(160*160,101,101);
        check(near.sorted().equals(List.of(101)));
        for(int i=100;i>=1;i--)near.offer(i*i,i,i);
        check(near.sorted().equals(java.util.stream.IntStream.rangeClosed(1,32).boxed().toList()));
        var equal=new FreightNet.Nearest<Integer>();
        for(int i=100;i>0;i--)equal.offer(9,i,i);
        check(near.sorted().equals(equal.sorted()));

        for(int stage=0;stage<4;stage++){
            var from=at(stage,99);var to=at(stage,201);
            close(from.x(),10);close(from.y(),20);close(from.z(),-30);
            close(to.x(),110);close(to.y(),40);close(to.z(),70);
            double last=from.x();
            for(int i=0;i<=400;i++){
                var p=at(stage,100+i/4.);
                check(p.x()>=last&&p.x()<=110&&p.y()>=19.999&&Double.isFinite(p.z()));
                last=p.x();
            }
        }
        check(Arc.stage(true,100,200,150)==0&&Arc.stage(false,100,200,121.9)==1);
        check(Arc.stage(false,100,200,122)==3&&Arc.stage(false,100,200,178)==2);
        close(at(1,122).y(),40);close(at(2,178).y(),20);
        close(at(3,122).y(),20);close(at(3,178).y(),40);close(at(3,150).y(),68);
        close(at(0,150).x(),60);check(at(0,150).y()>40);
        close(Arc.at(0,0,1,0,0,3,0,100,100,100).y(),3);
        System.out.println("Flight visuals: nearest 32, 160-block boundary, ties, four paths and partial ticks");
    }
}
