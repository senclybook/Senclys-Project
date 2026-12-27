package plan.sencly.multiblock;

import java.util.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;

/** Local z points towards the main entrance until projected into the site's coordinate frame. */
final class PortShapes {
    private PortShapes(){}
    private static final Role[] KIT={LOGISTICS_CASING,BEAM,LIFT,GLASS,DECK,GUIDE,CONVEYOR,PIPE_RACK,BUS,CONTROLLER};
    private static boolean ring(int r,int sum,int n,int inset){return r<=n&&sum<=2*n-inset;}

    static MultiblockBlueprint station(boolean large){
        String name=large?"interstellar_tower":"planetary_tower";
        return MultiblockBlueprint.design(name,name,large?3:1,tier->draw(name,large,tier));
    }
    private static List<Slot> draw(String id,boolean large,int tier){
        int radius=large?7:4,span=large?17:4,height=large?23:13;
        List<Slot> blocks=new ArrayList<>();
        for(int y=0;y<height;y++)for(int x=-span;x<=span;x++)for(int z=-radius;z<=radius;z++) {
            int a=Math.abs(x),b=Math.abs(z);
            int t=body(large,x,y,z);
            boolean landing=large
                ? y>=14&&y<=20&&Math.abs(a-11)<=5&&b<=5
                : y>=10&&y<=11&&a>=3&&b<=1;
            if(t<0&&!landing)continue;
            Role role=landing?AIR:KIT[t];
            if(y==1&&z==radius&&a==2)role=x<0?INLET:OUTLET;
            if(y==1&&z==-radius&&a==2)role=x<0?INLET:OUTLET;
            if(y==1&&a==radius&&b==1)role=x<0?(z<0?GAS_IN:GAS_OUT):(z<0?LIQUID_IN:LIQUID_OUT);
            if(large&&y==1&&a==radius&&b==3)role=x<0?(z<0?LIQUID_IN:LIQUID_OUT):(z<0?GAS_IN:GAS_OUT);
            if(y==0&&b==radius&&x==0)role=POWER_PORT;
            if(y==1&&x==1&&z==radius)role=SERVICE;
            String material=switch(role){
                case CONTROLLER -> "sencly:"+id;
                case POWER_PORT -> MultiblockBlueprint.POWER.get(2);
                default -> role.material;
            };
            blocks.add(new Slot(x,y-1,radius-z,role,material));
        }
        // Paired freight halls below the flight deck. A narrow link leaves the old pipe faces clear.
        for(int stage=2;stage<=tier;stage++)for(int side:new int[]{-1,1}){
            int mid=10+4*(stage-2);
            for(int y=-1;y<=1;y++)blocks.add(new Slot(side*(mid-2),y,7,y==0?CONVEYOR:BEAM));
            for(int y=-1;y<=2;y++)for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                Role role=switch(y){
                    case -1 -> dx==0&&dz==-1?POWER_PORT:DECK;
                    case 0 -> dz==0?CONVEYOR:dx==0&&dz==-1?(side<0?INLET:OUTLET):LOGISTICS_CASING;
                    case 1 -> dx==0&&dz==0?LIFT:Math.abs(dx)+Math.abs(dz)==1?GLASS:BEAM;
                    default -> dx==0&&dz==0?GUIDE:LOGISTICS_CASING;
                };
                blocks.add(new Slot(side*(mid+dx),y,7+dz,role,
                    role==POWER_PORT?MultiblockBlueprint.POWER.get(2):role.material));
            }
        }
        return blocks;
    }
    private static int body(boolean large,int x,int y,int z){
        int a=Math.abs(x),b=Math.abs(z),r=Math.max(a,b),sum=a+b;
        boolean axis=a==0||b==0;
        int t=-1;
        if(!large){
          if(y==0&&ring(r,sum,4,2))t=r==4?1:4;
          if(y==1&&ring(r,sum,4,2))t=r==4?0:1;
          if(y>=2&&y<=3&&ring(r,sum,3,1))t=sum==5?1:r==3&&y==3?3:0;
          if(y==4&&ring(r,sum,3,1))t=r==3?1:0;
          if(y>=5&&y<=7&&ring(r,sum,2,1))t=r==2?(axis?3:1):0;
          if(y>=5&&y<=7&&r==3&&axis)t=2;
          if(y==8&&ring(r,sum,3,2))t=1;
          if(y==9&&ring(r,sum,4,2))t=r==4&&axis?5:r==4?1:4;
          if(y==10&&ring(r,sum,2,1))t=r==2?3:0;
          if(y==10&&r==4&&sum==6&&x*z>0)t=5;
          if(y==11&&r<=1)t=0;
          if(y==12&&r==0)t=5;
          if(y==1&&b==4&&a==2)t=6;
          if(y==1&&a==4&&b==1)t=x>0?7:8;
          if(y==1&&z==4&&x==0)t=9;
          if(y==2&&a==3&&b==1)t=6;
          if(y==1&&((a==2&&b<=3)||(b==0&&a<=2)))t=6;
          if(y==1&&b==1&&a>=1)t=x>0?7:8;
          if(y>1&&y<9&&a==1&&b==1)t=x>0?7:8;
          if(y>1&&y<5&&b==2&&a<=2)t=6;
        }else{
          if(y==0&&ring(r,sum,7,3))t=r==7?1:4;
          if((y==1||y==2)&&ring(r,sum,7,3))t=sum==11?1:r==7&&y==2?3:0;
          if(y>=3&&y<=5&&ring(r,sum,6,3))t=sum==9?1:r==6&&y==4?3:0;
          if(y>=3&&y<=5&&a>=4&&a<=5&&b<=5)t=b==5?1:0;
          if(y==6&&ring(r,sum,6,3))t=1;
          if(y>=7&&y<=11&&ring(r,sum,3,2))t=r==3?(axis?2:3):1;
          if(y>=7&&y<=11&&a>=4&&a<=5&&b<=1)t=b==1?1:2;
          if(y>=7&&y<=10&&a==6&&b==0)t=0;
          if(y>=7&&y<=11&&a>=3&&a<=5&&b==2&&(y==7||y==10||y==11))t=1;
          if(y>=7&&y<=11&&a>=5&&a<=7+2*(y-7)&&b>=1&&b<=2)t=a>=5+2*(y-7)?1:0;
          if(y==11&&a>=4&&a<=13&&b<=4)t=b==4?1:0;
          int padX=Math.abs(a-11);
          if(y==12&&(ring(r,sum,4,2)||(a>=3&&a<=15&&b<=5&&padX+b<=10)))t=b==5||a==15?1:4;
          if(y==12&&b==0&&a<=14)t=6;
          if(y==12&&b==1&&a<=14)t=z>0?7:8;
          if(y==13&&a>=2&&a<=5&&b<=3)t=1;
          if(y==13&&a>=5&&a<=17&&padX+b<=11)t=(padX==6&&b%3==0)||(b==7&&padX==3)?5:padX==6||b==7?1:4;
          if(y>=13&&y<=16&&ring(r,sum,2,1))t=r==2?(axis?2:0):1;
          if(y==14&&a==17&&b==4)t=5;
          if(y==17&&ring(r,sum,3,2))t=1;
          if(y==18&&ring(r,sum,4,3))t=r==4?0:1;
          if(y==19&&ring(r,sum,4,3))t=r>=3?3:0;
          if(y==20&&ring(r,sum,3,2))t=0;
          if(y==21&&r<=1)t=1;
          if(y==22&&r==0)t=5;
          if(y==1&&b==7&&(a==2||a==3))t=6;
          if(y==1&&a==7&&b>=1&&b<=3)t=z>0?7:8;
          if(y==1&&x==0&&z==7)t=9;
          if(y==3&&b==6&&(a==2||a==3))t=6;
          if(y==1&&((a==2||a==3)&&b<=6||b==0&&a<=3))t=6;
          if(y==1&&b>=1&&b<=3&&a>=1&&a<=6)t=z>0?7:8;
          if(y>=2&&y<=5&&a<=3&&b>=4&&b<=5)t=6;
          if(y>=2&&y<12&&a==1&&b==1)t=z>0?7:8;
          if(y>=2&&y<=5&&a>=3&&a<=4&&b>=1&&b<=2)t=z>0?7:8;
          if(y>=2&&y<12&&b==0&&a>=1&&a<=4)t=6;
        }
        if(t>=0&&r==0&&y>0&&y<(large?18:10))t=2;
        return t;
    }
}
