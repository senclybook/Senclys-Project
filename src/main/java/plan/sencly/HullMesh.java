package plan.sencly;

import java.util.ArrayList;
import java.util.List;
import static java.lang.Math.*;

/** Farstar flight hardware. +Z is the bow, Y=0 is the deck.
 * Bake the sections and their normals once, outside the entity render loop. */
final class HullMesh {
    static final int PLATE=0, STEEL=1, CARBON=2, ORANGE=3, FINS=4, FOIL=5, GLASS=6, CHROME=7,
            HATCH=8, REGISTRY=9, NOZZLE=10, HALO=11, DISPLAY=12, CAUTION=13, PIPES=14, FLAT=15;
    static final int PANEL=16, ENAMEL=17, ARROW=18, STANDBY=19, SHIELD=20, PORTS=21, RADIATOR=22, SLOT=23, IONS=24;
    static final int CYAN=0xff63e4f7, WHITE=0xfff0fbff, ICE=0xffccfff8;
    static final int[] SIGNS={-1,1};
    record V(float x,float y,float z) {
        V minus(V v){return new V(x-v.x,y-v.y,z-v.z);}
        V mul(float s){return new V(x*s,y*s,z*s);}
        V cross(V v){return new V(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
        V unit(){
            float norm=(float)sqrt(x*x+y*y+z*z);
            if(!(norm>1e-7f))throw new IllegalArgumentException("Degenerate hull face");
            return mul(1/norm);
        }
    }
    record Point(V pos,float u,float v) {}
    record Face(Point a, Point b, Point c, Point d, V normal, int color, int stage) {}
    final Face[] skin, lamps, feet;
    final Face[][] stages=new Face[7][];
    HullMesh(int detail){
        var b=new Builder(detail);
        b.keel();
        b.tanks();
        b.bridge();
        b.drives();
        b.reactor();
        b.armour();
        b.systems();
        for(int i=0;i<stages.length;i++)stages[i]=b.surface.bake(b.skin,i);
        skin=stages[6];
        lamps=b.lamps.toArray(Face[]::new);
        feet=b.feet.toArray(Face[]::new);
    }

    static float u(int tile,float x){return ((tile%5)*64+.18f+63.64f*x)/320;}
    static float t(int tile,float y){return ((tile/5)*64+.18f+63.64f*y)/320;}
    private static Point pt(V p,int tile,float x,float y){return new Point(p,u(tile,x),t(tile,y));}

    // Dimensions are in workshop pixels (16 per block). The cross section changes at frame
    // stations rather than on a smooth cylinder. Keep small repairs on the same grid as the hull.
    private static final class Builder {
        final HullSurface surface=new HullSurface();
        final List<Face> skin=new ArrayList<>(),lamps=new ArrayList<>(),feet=new ArrayList<>();
        final boolean near,fine;
        int stage,side=1;
        List<Face> dest=skin;
        Builder(int detail){fine=detail>=2;near=detail>0;}
        V p(float x,float y,float z){return new V(side*x/16,y/16,z/16);}
        void face(int tile,V a,V b,V c,V d){face(tile,-1,a,b,c,d);}
        void face(int tile,int color,V a,V b,V c,V d){
            V w=b.minus(a),h=d.minus(a);
            V normal=w.cross(h).unit().mul(side);
            boolean sheet=tile<=ORANGE||tile==CHROME||tile==FOIL;
            float x=sheet?extent(w):1, y=sheet?extent(h):1;
            // The hull number and direction markings read from bow to stern on both sides.
            boolean flip=side<0&&tile==REGISTRY;
            Point first=pt(a,tile,flip?x:0,y),second=pt(b,tile,flip?0:x,y);
            Point third=pt(c,tile,flip?0:x,0),last=pt(d,tile,flip?x:0,0);
            dest.add(side==1?new Face(first,second,third,last,normal,color,stage)
                            :new Face(second,first,last,third,normal,color,stage));
        }
        float extent(V d){return min(1,max(abs(d.x),max(abs(d.y),abs(d.z)))*.25f);}

        void block(int tile,int x,int y,int z,int X,int Y,int Z){
            slope(tile,x,y,z,X,Y,Z,Y);
        }
        // Top line goes from (z,back) to (Z,bow). Side cheeks remain vertical.
        void slope(int tile,int x,int y,int z,int X,int back,int Z,int bow){
            if(dest==skin)surface.fill(side>0?x:-X,y,z,side>0?X:-x,min(back,bow),Z,stage);
            V a=p(x,y,z),b=p(X,y,z),c=p(X,y,Z),d=p(x,y,Z);
            V e=p(x,back,z),f=p(X,back,z),g=p(X,bow,Z),h=p(x,bow,Z);
            face(tile,a,b,c,d);
            face(tile,h,g,f,e);
            face(tile,b,a,e,f);
            face(tile,d,c,g,h);
            face(tile,c,b,f,g);
            face(tile,a,d,h,e);
        }
        void aft(int tile,int x,int y,int X,int Y,float z){
            face(tile,p(X,y,z),p(x,y,z),p(x,Y,z),p(X,Y,z));
        }
        void bow(int tile,int x,int y,int X,int Y,float z){
            face(tile,p(x,y,z),p(X,y,z),p(X,Y,z),p(x,Y,z));
        }
        void flank(int tile,float x,int y,int z,int Y,int Z){
            face(tile,p(x,y,Z),p(x,y,z),p(x,Y,z),p(x,Y,Z));
        }
        void top(int tile,int x,float y,int z,int X,int Z){
            face(tile,p(x,y,Z),p(X,y,Z),p(X,y,z),p(x,y,z));
        }
        void glow(int color,int x,int y,int X,int Y,float z){
            dest=lamps;
            face(FLAT,color,p(x,y,z),p(X,y,z),p(X,Y,z),p(x,Y,z));
            dest=skin;
        }
        void keel(){
            stage=0;
            block(CARBON,-14,11,-51,14,22,66);
            block(STEEL,-11,8,-42,11,13,54);
            for(int s:SIGNS){
                side=s;
                block(STEEL,12,13,-52,17,19,60);
                block(CARBON,16,12,-42,19,18,46);
                for(int z:new int[]{-43,-9,12,38}){
                    block(near?CHROME:STEEL,8,12,z,22,23,z+5);
                }
                if(!near)continue;
                // Two articulated landing struts per side with broad, stepped magnetic shoes.
                dest=feet;
                for(int z:new int[]{-36,35}){
                    block(CARBON,13,9,z-6,25,16,z+6);
                    block(CHROME,17,4,z-3,22,11,z+3);
                    block(ORANGE,16,3,z-4,23,6,z+4);
                    block(CARBON,13,0,z-8,26,3,z+8);
                    if(fine){
                        block(STEEL,13,2,z-6,27,4,z+6);
                        block(STEEL,17,3,z-8,22,8,z-6);
                        flank(CAUTION,27.1f,2,z-5,4,z+5);
                    }
                }
                dest=skin;
            }
            side=1;
        }
        void tanks(){
            stage=1;
            block(CARBON,-17,19,-49,17,37,49);
            for(int s:SIGNS){
                side=s;
                for(int z:new int[]{-42,-7}){
                    block(STEEL,16,17,z,26,31,z+31);
                    if(!near)continue;
                    block(FOIL,18,20,z+2,27,28,z+29);
                    block(CHROME,19,29,z+2,24,32,z+29);
                    for(int band:new int[]{z+4,z+23}){
                        block(CARBON,17,16,band,28,33,band+4);
                        if(fine)block(STEEL,18,18,band+1,29,34,band+3);
                    }
                }
                for(int z:new int[]{-45,-14,10}){
                    block(CARBON,15,21,z,38,32,z+10);
                    if(near){
                        block(STEEL,17,31,z+1,34,34,z+9);
                        block(ORANGE,22,32,z+2,29,35,z+8);
                    }
                }
            }
            side=1;
        }

        void bridge(){
            stage=2;
            block(CARBON,-19,21,8,19,40,52);
            block(CARBON,-15,34,5,15,51,39);
            slope(GLASS,-15,36,39,15,51,52,38);
            block(PLATE,-16,49,8,16,53,39);
            block(PLATE,-13,52,10,13,55,35);
            block(CARBON,-10,18,51,10,34,72);
            block(PLATE,-11,32,52,11,37,65);
            block(ORANGE,-8,31,65,8,36,70);
            block(STEEL,-9,19,69,9,24,74);
            block(STEEL,-18,15,50,18,22,64);
            if(near){
                slope(CARBON,-1,36,39,1,52,52,39);
                block(ORANGE,-4,54,10,4,56,35);
                top(SLOT,-10,55.1f,16,-5,29);
                top(SLOT,5,55.1f,16,10,29);
                block(CARBON,-8,22,71,8,31,73);
                bow(SLOT,-7,23,7,30,73.08f);
                glow(CYAN,-4,29,4,30,73.16f);
                top(PANEL,-10,37.1f,53,10,64);
            }
            // The centre is a recessed sensor well, framed by two blunt ceramic armour rails.
            for(int s:SIGNS){
                side=s;
                block(PLATE,10,18,46,21,35,72);
                block(CARBON,11,16,60,20,24,76);
                block(ORANGE,10,22,72,21,34,78);
                block(PLATE,11,21,77,20,32,82);
                block(CARBON,12,24,81,19,30,83);
                slope(PLATE,15,35,22,20,43,53,37);
                block(PLATE,15,26,21,22,37,51);
                block(ORANGE,16,28,32,23,37,41);
                if(near){
                    // Recessed side glazing and the visor's stepped frame.
                    block(GLASS,14,40,22,16,49,39);
                    block(CARBON,15,40,30,17,50,32);
                    block(PLATE,14,48,15,17,51,38);
                    slope(CARBON,14,37,39,16,51,52,38);
                    block(PLATE,13,37,49,17,40,56);
                    block(PLATE,11,34,53,20,37,67);
                    block(STEEL,17,17,51,22,22,64);
                    top(SLOT,12,37.08f,56,19,63);
                    flank(PORTS,22.1f,26,42,34,60);
                    glow(ICE,13,26,18,28,83.10f);
                    if(fine){
                        block(CARBON,18,26,65,22,32,70);
                        flank(SLOT,22.10f,26,65,32,70);
                        block(CHROME,10,25,75,12,27,81);
                        block(CARBON,8,34,53,10,38,61);
                        block(ORANGE,14,43,19,17,48,22);
                    }
                }
            }
            side=1;
        }

        void drives(){
            stage=3;
            for(int s:SIGNS){
                side=s;
                // Two main drive cassettes. The exhaust is set into the cowling, not stuck on it.
                block(CARBON,29,16,-76,51,40,25);
                block(STEEL,28,15,-71,52,41,-49);
                block(CARBON,27,17,-78,53,39,-67);
                block(CARBON,30,14,-79,50,42,-68);
                block(STEEL,28,17,-81,52,39,-76);
                block(CARBON,27,18,-82,53,38,-79);
                block(CARBON,30,15,-82,50,41,-78);
                aft(STANDBY,29,20,51,36,-82.1f);
                // Smaller vector nozzles flank the cargo door, a full metre forward of the mains.
                block(CARBON,13,17,-58,22,34,-36);
                block(STEEL,12,19,-60,23,32,-54);
                block(CARBON,13,20,-62,22,31,-57);
                aft(STANDBY,14,22,21,29,-62.1f);
                if(!near)continue;
                for(int z:new int[]{-76,-70,-64}){
                    block(STEEL,26,21,z,54,35,z+2);
                    block(STEEL,33,13,z,47,42,z+2);
                }
                block(PLATE,26,37,-75,54,42,-59);
                block(PLATE,26,14,-75,54,19,-59);
                block(ORANGE,30,40,-73,50,44,-61);
                block(CARBON,33,43,-72,47,45,-63);
                top(IONS,33,45.1f,-72,47,-63);
                if(fine){
                    for(int x:new int[]{27,51}){
                        block(CHROME,x,18,-83,x+2,22,-80);
                        block(CHROME,x,34,-83,x+2,38,-80);
                    }
                    for(int x:new int[]{31,44})block(STEEL,x,38,-83,x+5,40,-79);
                    block(ORANGE,16,31,-60,19,33,-56);
                }
            }
            side=1;
        }

        void reactor(){
            stage=4;
            block(CARBON,-16,31,-48,16,45,9);
            block(PLATE,-13,43,-43,13,48,10);
            slope(PLATE,-12,47,-9,12,48,9,53);
            block(PLATE,-15,33,-55,15,41,-44);
            block(ORANGE,-5,40,-56,5,44,-47);
            if(near){
                block(STEEL,-9,45,-38,9,49,-8);
                top(RADIATOR,-8,49.08f,-36,8,-12);
                block(ORANGE,-3,48,-41,3,51,-10);
                slope(ORANGE,-3,47,-10,3,51,10,54);
                block(PLATE,-11,39,-54,11,46,-41);
                aft(SLOT,-8,35,8,40,-55.1f);
                for(int s:SIGNS){
                    side=s;
                    block(PLATE,11,36,-38,18,46,8);
                    block(CARBON,12,43,-35,17,47,-2);
                    block(PLATE,12,45,-33,17,48,-21);
                    block(ORANGE,12,45,-16,17,48,-6);
                    flank(PORTS,18.09f,38,-24,43,-2);
                    if(fine){
                        for(int z:new int[]{-39,-5}){
                            block(STEEL,6,47,z,10,51,z+6);
                            block(CARBON,7,50,z+1,9,54,z+5);
                        }
                    }
                }
                side=1;
                // Offset communications mast and flat array. Nothing spans the view over the bridge.
                block(STEEL,6,49,-5,11,55,2);
                block(CHROME,7,54,-4,9,64,-2);
                block(CARBON,6,62,-5,10,65,-1);
                block(ORANGE,7,64,-4,9,68,-2);
                block(CARBON,-13,49,-7,-5,53,1);
                block(STEEL,-12,50,-6,-6,58,-4);
                block(PLATE,-14,54,-5,-4,59,-2);
            }
        }

        void armour(){
            stage=5;
            // The rear airlock is set between two buttresses below the longitudinal spine.
            block(CARBON,-13,12,-56,13,36,-42);
            block(PLATE,-14,32,-59,14,37,-51);
            block(STEEL,-14,10,-58,14,15,-47);
            aft(HATCH,-11,13,11,33,-56.1f);
            if(near){
                block(CARBON,-11,12,-59,11,14,-55);
                block(ORANGE,-9,11,-60,9,13,-58);
                block(CARBON,-8,33,-60,8,36,-56);
            }
            for(int s:SIGNS){
                side=s;
                block(PLATE,10,14,-59,14,34,-52);
                block(PLATE,14,31,-52,21,38,-26);
                block(PLATE,28,19,-43,52,43,22);
                block(PLATE,26,22,-42,54,39,20);
                block(PLATE,30,15,-41,50,22,24);
                block(ORANGE,27,19,-61,53,41,-41);
                block(ORANGE,31,16,-61,49,44,-42);
                block(CARBON,28,18,20,52,38,29);
                block(PLATE,29,19,26,51,35,32);
                block(PLATE,32,20,31,48,33,36);
                block(PLATE,30,41,-36,50,46,7);
                slope(PLATE,30,33,7,50,46,27,36);
                block(CARBON,33,19,33,47,28,37);
                if(!near)continue;
                // Raised aft armour, a segmented heat exchanger, and a continuous orange shoulder.
                block(CARBON,25,20,-45,55,40,-40);
                block(STEEL,29,37,-45,51,44,-40);
                block(PLATE,29,38,-47,51,45,-44);
                block(ORANGE,38,45,-36,44,47,7);
                slope(ORANGE,38,35,7,44,47,27,37);
                block(CARBON,33,44,-33,47,48,-11);
                top(RADIATOR,33,48.12f,-33,47,-11);
                block(PLATE,30,40,-10,50,47,-5);
                block(ORANGE,25,23,-35,30,38,15);
                block(CARBON,24,27,-31,29,34,11);
                block(CARBON,52,22,-11,55,37,13);
                flank(FINS,55.1f,22,-11,37,13);
                flank(REGISTRY,54.1f,23,-37,38,-13);
                flank(ARROW,53.1f,22,-60,38,-45);
                block(ORANGE,52,26,12,55,36,23);
                block(PLATE,50,25,23,53,34,28);
                block(PLATE,27,18,-34,53,22,20);
                block(CARBON,34,29,35,46,32,37);
                bow(SLOT,34,20,46,27,37.08f);
                // Payload lockers between the bridge and the thrust frame.
                block(CARBON,17,16,19,28,34,42);
                block(PLATE,20,17,21,30,33,39);
                block(ORANGE,20,28,20,30,34,25);
                if(fine){
                    top(PANEL,31,46.11f,-4,49,6);
                    flank(PANEL,30.1f,18,22,32,38);
                    flank(PIPES,27.12f,18,-33,30,-17);
                    top(FINS,15,38.09f,-50,20,-36);
                    block(PLATE,27,22,-46,31,38,-40);
                    for(int z:new int[]{-30,-17,4}){
                        block(CHROME,24,29,z,30,38,z+2);
                    }
                    for(int z:new int[]{-59,-52}){
                        block(PLATE,30,42,z,50,45,z+3);
                    }
                    block(CARBON,52,28,-64,54,34,-61);
                    block(CHROME,53,31,-62,55,33,-46);
                    block(CHROME,53,27,-62,55,29,-46);
                    block(STEEL,52,23,-46,55,38,-43);
                    block(PLATE,52,23,-40,55,38,-37);
                    block(PLATE,52,23,-13,55,38,-11);
                    top(PANEL,16,19.14f,46,20,50);
                }
            }
            side=1;
        }

        void systems(){
            stage=6;
            glow(ICE,-6,34,6,35,-60.12f);
            if(near)glow(0xffff493c,7,66,9,68,-4.08f);
            for(int s:SIGNS){
                side=s;
                int nav=s>0?0xffff382b:0xff45ff92;
                block(CARBON,52,19,-17,56,25,-11);
                glow(nav,53,21,56,23,-17.1f);
                glow(nav,53,21,56,23,-10.9f);
                glow(ICE,35,30,45,31,37.1f);
                glow(CYAN,30,20,50,21,-75.1f);
                if(!near)continue;
                glow(CYAN,14,37,19,38,-52.1f);
                dest=lamps;
                face(FLAT,nav,p(56.1f,21,-12),p(56.1f,21,-16),p(56.1f,23,-16),p(56.1f,23,-12));
                face(FLAT,ICE,p(32,14.9f,16),p(34,14.9f,16),p(34,14.9f,-23),p(32,14.9f,-23));
                dest=skin;
            }
            side=1;
        }
    }
}
