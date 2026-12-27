package plan.sencly;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import plan.sencly.stellaris.*;
import static plan.sencly.Fixture.*;

final class FlightTrial {
    private static int chart,ticks,leg,wait,systemTicks;
    private static boolean ramp,outward,remote,returning,second,finished,course,atHome;
    static void tick(Minecraft mc)throws Exception{
        if(finished||!Batch.ready("ramp"))return;
        if(!ramp){
            if(++ticks<42||mc.screen!=null)return;
            ClientProbe.shot("ramp");Batch.report("ramp");ramp=true;
        }
        if(!(mc.player.getVehicle() instanceof StarshipEntity ship))return;
        if(mc.screen!=null){
            if(mc.screen.getClass().getSimpleName().equals("ChartScreen")){
                var screen=mc.screen;
                if(++chart==10&&leg==2){
                    // Star count varies by seed. Click inside the first tab, never the second star.
                    var atlas=WorldAtlas.client();
                    require(atlas!=null&&!atlas.stars().isEmpty(),"no chart on return");
                    int first=128+Math.max(32,180/atlas.stars().size())/2;
                    require(screen.mouseClicked((screen.width-312)/2+first,(screen.height-222)/2+13,0),
                        "no tab for home system");
                }
                if(chart>=25){
                    ClientProbe.shot("chart-"+leg);
                    require(screen.mouseClicked((screen.width-312)/2+240,(screen.height-222)/2+203,0),"course unavailable");
                    if(leg==2)Batch.report("home-course");
                    chart=0;course=true;wait=0;
                }
            }
            return;
        }
        if(!course){
            if(leg<2&&++ticks%40==0)PilotKeys.chart();
            return;
        }
        int vertical=0;boolean pulse=false;
        if(ship.isInStarSpace()){
            var atlas=WorldAtlas.client();
            require(atlas!=null,"missing synchronized atlas");
            boolean far=ship.getX()>SectorAtlas.SYSTEM_GAP*.5;
            var dest=atlas.slot(leg==1?5:leg==2||returning?0:Batch.ACTOR+1);
            if(far!=(dest.system()==1)){
                look(mc,ship,dest.x(),dest.y(),dest.z());
                if(++systemTicks%100==24)PilotKeys.jump();
            }else if(leg==1){
                if(++wait>=25){ClientProbe.shot("warped");leg=2;course=false;systemTicks=0;wait=0;Batch.report("outpost");}
            }else{
                if(++wait==18)ClientProbe.shot(returning||leg==2?"homebound-"+leg:"orbit");
                steer(mc,ship,atlas,dest);
                pulse=wait>22;
            }
        }else if(mc.level.dimension()==Level.OVERWORLD){
            if(!returning&&leg!=2)vertical=1;
            else{
                vertical=-1;
                if(ship.getY()<=ShipProbe.PAD_HEIGHT+1.2){
                    if(!atHome){atHome=true;wait=0;}
                    if(++wait>=26){
                        ClientProbe.shot(leg==0?"returned":"jump-returned");
                        Batch.report(leg==0?"home":"jump-home");
                        course=false;vertical=0;atHome=false;
                        if(leg==0&&Batch.ACTOR==0){leg=1;returning=false;systemTicks=0;}
                        else finished=true;
                    }
                }
            }
        }else{
            require(mc.level.dimension().location().toString().equals(SectorAtlas.dimension(Batch.ACTOR+1)),"unexpected dimension");
            if(!remote){remote=true;wait=0;}
            if(ship.getY()<PlanetSurface.LANDING_Y+2&&!outward&&++wait>=24){
                ClientProbe.shot("planet");Batch.report("surface");outward=true;
            }
            if(outward&&Batch.ready("loaded."+Batch.ACTOR)){
                if(!returning)wait=0;
                returning=true;
            }
            vertical=returning?1:-1;
        }
        PilotKeys.thrust(mc,vertical,pulse);
    }
    private static void look(Minecraft mc,StarshipEntity ship,double x,double y,double z){
        double dx=x-ship.getX(),dz=z-ship.getZ(),dy=y-ship.getY();
        mc.player.setYRot((float)Math.toDegrees(Math.atan2(-dx,dz)));
        mc.player.setXRot((float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));
    }
    private static void steer(Minecraft mc,StarshipEntity ship,SectorAtlas chart,SectorAtlas.Planet dest){
        double x=ship.getX(),y=ship.getY(),z=ship.getZ();
        double dx=dest.x()-x,dy=dest.y()-y,dz=dest.z()-z;
        double d2=dx*dx+dy*dy+dz*dz;
        // Clear the corona and other atmospheres, then aim for the actual target disc.
        for(var body:StarspaceMath.layout(chart)){
            if(dest.dimension().equals(body.dimensionId()))continue;
            double bx=body.x()-x,by=body.y()-y,bz=body.z()-z;
            double along=(bx*dx+by*dy+bz*dz)/d2;
            if(along<=0||along>=1)continue;
            double dist=Math.sqrt(Math.pow(bx-along*dx,2)+Math.pow(by-along*dy,2)+Math.pow(bz-along*dz,2));
            if(dist<body.atmoRadius()+40){
                double side=(bx*dz-bz*dx<0?1:-1)*(body.atmoRadius()+118)/Math.max(1,Math.hypot(dx,dz));
                look(mc,ship,body.x()+side*dz,body.y()+20,body.z()-side*dx);return;
            }
        }
        look(mc,ship,dest.x(),dest.y(),dest.z());
    }
}
