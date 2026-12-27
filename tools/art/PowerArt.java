// Power equipment and wiring. The generator supplies a staging directory.
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
class PowerArt {
    static Path folder;
    static BufferedImage tile = new BufferedImage(32,32,BufferedImage.TYPE_INT_RGB);
    static final int BLACK=0x080e16,SHADOW=0x152133,IRON=0x314459,STEEL=0x849fae,LIGHT=0xe0ebf0,
        RUST=0x733421,COPPER=0xd97626,GOLD=0xffb933,BONE=0xfff6d1,RED=0xaf392b,
        TEAL0=0x0c3849,TEAL1=0x008aa7,TEAL2=0x1eebf1,TEAL3=0xc8ffff,
        SOLAR0=0x0b1727,SOLAR1=0x143d75,SOLAR2=0x2579ae,SOLAR3=0x7ae8ff,
        FIRE0=0x8d2b15,FIRE1=0xd95b1e,FIRE2=0xffa834,FIRE3=0xffe999;
    static void rect(int x,int y,int w,int h,int c){
        for(int i=x;i<x+w;i++) for(int j=y;j<y+h;j++) tile.setRGB(i,j,0xff000000 | c);
    }
    static void rim(int x,int y,int w,int h,int top,int fill,int bottom){
        rect(x,y,w,h,bottom); rect(x,y,w-1,h-1,top); rect(x+1,y+1,w-2,h-2,fill);
    }
    static void plate(){
        rect(0,0,32,32,BLACK);
        rim(1,1,30,30,LIGHT,STEEL,SHADOW);
        rim(3,3,26,26,IRON,SHADOW,LIGHT);
        for(int x:new int[]{2,27})for(int y:new int[]{2,27}){
            rim(x,y,3,3,IRON,BLACK,SHADOW); rect(x,y,2,1,LIGHT);
        }
    }
    static void save(String id) throws Exception{
        Files.createDirectories(folder);
        ImageIO.write(tile,"png",folder.resolve(id+".png").toFile());
    }
    // Dedicated faces so the shared casing/track atlas stays unchanged. 1 texel = 1/32 block.
    static final int GRAPHITE=0x152433, CAST=0x4a6274, EDGE=0xa6bfcb, POLISH=0xf9ffff,
        BLACKENED=0x080f19, OXIDE=0x703724, BRASS=0xd47326, BRIGHT=0xffc845,
        ENAMEL=0xe1ecf0, COOL=0x97afbd, OIL=0x1a2d3c, GLASS=0x134a5d;
    static void bolt(int cx, int cy) {
        rect(cx-1,cy-1,3,3,GRAPHITE);
        rect(cx-1,cy-1,2,2,EDGE);
        rect(cx-1,cy-1,1,1,POLISH); rect(cx,cy,1,1,CAST);
    }
    static void housing(int face, int top) {
        rect(0,0,32,32,BLACKENED);
        rim(1,1,30,30,top,face,GRAPHITE);
        rect(1,1,1,1,CAST); rect(30,1,1,1,CAST);
        rect(2,29,28,1,IRON); rect(29,2,1,27,IRON);
        rect(4,2,15,1,top); rect(2,4,1,7,top);
        for(int x:new int[]{3,28})for(int y:new int[]{3,28})bolt(x,y);
    }
    static void slot(int x,int y,int w) {
        rect(x,y,w,3,BLACKENED);
        rect(x+1,y+1,w-2,1,OIL);
        rect(x,y+2,w,1,STEEL);
        rect(x+1,y+2,w/3,1,EDGE);
    }
    static void coalFaces() throws Exception {
        // Cast fire door, two hinge pins, brass sight-gauge and a sliding ash drawer.
        housing(ENAMEL,POLISH);
        rect(3,4,1,21,0x566164);rect(28,5,1,21,0x283236);
        rect(4,29,23,1,0x454b4b);
        rim(5,4,22,18,BLACKENED,GRAPHITE,EDGE);
        rim(6,5,20,16,STEEL,IRON,BLACK);
        rim(7,6,18,14,BRIGHT,BRASS,OXIDE);
        rim(8,7,16,12,BLACKENED,CAST,STEEL);
        rim(9,8,14,10,IRON,GRAPHITE,BLACK);
        // Working ember model covers x11..20 at y10..11 and y13..14; leave those openings clear.
        for(int y:new int[]{10,13})slot(10,y,12);
        rect(10,9,12,1,0x65665d);rect(11,16,10,1,0x65665d);
        rect(12,17,8,1,0x343632);rect(10,18,12,1,0x222628);
        for(int y:new int[]{7,15}){
            rim(4,y,4,4,EDGE,CAST,BLACK);
            rect(4,y+1,3,1,0x87928f);rect(5,y+1,1,3,POLISH);
            rect(6,y+2,1,1,0x343b3c);
        }
        rim(22,10,6,4,EDGE,CAST,BLACK);
        rect(25,11,2,7,BLACK);rect(25,11,1,6,BRIGHT);
        rect(23,15,2,3,0x685b47);rect(23,15,1,2,0xb8a389);
        rim(5,22,14,6,EDGE,IRON,BLACK);
        for(int x=7;x<18;x+=3){
            rect(x,23,2,4,BLACKENED);
            rect(x,26,2,1,CAST);
        }
        // Flywheel animation uses the center 5×5 area from (21,22); retain its fixed bearing.
        rim(20,21,7,8,BLACKENED,OXIDE,IRON);
        rect(21,23,5,3,0x252b2b);rect(22,22,3,5,0x252b2b);
        rect(22,23,3,3,0x897b62);rect(23,23,1,1,0xc9b68e);
        rect(23,24,1,1,GRAPHITE);rect(22,26,3,1,0x59615b);
        save("coal_generator");
        housing(ENAMEL,POLISH);
        rim(4,4,24,24,BLACK,IRON,STEEL);
        rim(5,5,22,22,STEEL,GRAPHITE,BLACK);
        for(int y=7;y<25;y+=3)slot(6,y,20);
        for(int x:new int[]{8,20}){
            rim(x,3,4,26,OXIDE,BRASS,BLACKENED);
            rect(x+1,4,1,22,BRIGHT);
            for(int y:new int[]{5,23}){
                rim(x-1,y,6,4,POLISH,STEEL,BLACK);
                rect(x,y+1,1,1,0x262d2d);rect(x+3,y+1,1,1,0x262d2d);
            }
            for(int y:new int[]{12,18}){
                rect(x,y,4,1,0x514037);rect(x+1,y+1,2,1,0xad8b69);
            }
        }
        for(int x:new int[]{6,25})for(int y:new int[]{6,25}){
            rect(x,y,1,1,0xaab2a9);rect(x,y+1,1,1,0x333a39);
        }
        save("coal_generator_top");
    }
    static void electricMachineFaces() throws Exception {
        tile = new BufferedImage(32,32,BufferedImage.TYPE_INT_RGB);
        // Wind: sealed transmission housing and service access around the rotor mast.
        housing(ENAMEL,POLISH);
        rim(6,5,20,22,STEEL,IRON,BLACK);
        for(int y=7;y<=15;y+=4)slot(8,y,16);
        rim(8,19,16,6,EDGE,GRAPHITE,BLACK);
        rect(13,21,6,2,GOLD);rect(14,22,4,1,BLACK);
        for(int x:new int[]{5,24}) rim(x,7,3,18,LIGHT,STEEL,SHADOW);
        save("wind_turbine");
        housing(ENAMEL,POLISH);
        rim(4,4,24,24,POLISH,IRON,BLACK);
        rim(5,5,22,22,BLACK,GRAPHITE,STEEL);
        // Tangential blades: one bright pressure edge on each of four separate scoops.
        for(int r=0;r<4;r++)for(int i=0;i<9;i++)for(int j=0;j<3;j++){
            int x=15+i/2+j,y=14-i;
            for(int k=0;k<r;k++){int t=x;x=31-y;y=t;}
            rect(x,y,1,1,j==0?POLISH:j==1?STEEL:0x505a60);
        }
        rim(12,12,8,8,OXIDE,COPPER,BLACK);
        rim(14,14,4,4,EDGE,IRON,SHADOW);
        save("wind_turbine_top");

        // Thermal: ceramic firebrick around a finned hot core, heavy feed fittings.
        housing(ENAMEL,POLISH);
        rim(4,5,24,22,IRON,BLACKENED,STEEL);
        for(int x:new int[]{5,23}){
            rim(x,6,4,18,GOLD,COPPER,BLACK);
            rim(x-1,7,6,3,EDGE,IRON,BLACK);rim(x-1,20,6,3,EDGE,IRON,BLACK);
        }
        rim(10,6,12,17,BRIGHT,BRASS,OXIDE);
        rim(11,7,10,14,STEEL,BLACKENED,BLACK);
        for(int y:new int[]{8,12,16}){
            rect(12,y,8,2,COPPER);rect(14,y,4,1,GOLD);
            rect(11,y+2,10,1,IRON);rect(12,y+2,4,1,STEEL);
        }
        rim(10,23,12,3,EDGE,IRON,BLACK);
        save("thermal_generator");
        housing(ENAMEL,POLISH);
        rim(4,4,24,24,GOLD,COPPER,BLACK);
        rim(6,6,20,20,BLACK,GRAPHITE,STEEL);
        for(int y=8;y<23;y+=3)slot(8,y,16);
        for(int x:new int[]{6,22})for(int y:new int[]{6,22}){
            rim(x,y,4,4,EDGE,IRON,BLACK);
        }
        save("thermal_generator_top");

        // Exchanger: opposing contacts isolated by separate off-white ceramic ribs.
        housing(ENAMEL,POLISH);
        rim(5,5,22,22,STEEL,GRAPHITE,BLACK);
        for(int x:new int[]{7,19}){
            rim(x,7,6,18,POLISH,STEEL,BLACK);
            for(int y=9;y<23;y+=3){
                rect(x,y,6,1,ENAMEL);rect(x+1,y+1,4,1,IRON);
            }
            rim(x,14,6,5,BRIGHT,COPPER,OXIDE);
        }
        rect(13,15,6,3,TEAL0);rect(14,16,4,1,TEAL2);
        save("energy_exchanger");
        housing(ENAMEL,POLISH);
        rim(5,5,22,22,STEEL,GRAPHITE,BLACK);
        for(int x:new int[]{7,18}){
            rim(x,8,7,16,ENAMEL,IRON,BLACK);
            for(int y=10;y<23;y+=3)rect(x+1,y,5,1,ENAMEL);
            rim(x+1,13,5,6,BRIGHT,BRASS,OXIDE);
        }
        rect(14,13,4,6,IRON);rect(15,14,2,4,TEAL2);
        save("energy_exchanger_top");

        // A layered bed of refractory tiles and a clamped, insulated heat well.
        housing(ENAMEL,POLISH);
        rim(5,4,22,24,STEEL,GRAPHITE,BLACK);
        for(int y=6;y<26;y+=5){
            rim(6,y,20,4,BRIGHT,COPPER,OXIDE);
            rect(12,y+1,8,2,OXIDE);
        }
        for(int x:new int[]{9,20})rim(x,4,3,24,POLISH,IRON,BLACK);
        rim(12,11,8,10,EDGE,BLACK,CAST);
        rect(14,12,4,8,GOLD);rect(15,12,2,8,BONE);
        save("geothermal_generator");
        housing(ENAMEL,POLISH);
        for(int y=3;y<29;y++)for(int x=3;x<29;x++){
            int dx=Math.abs(2*x-31),dy=Math.abs(2*y-31);
            int d=Math.max(dx,dy)+Math.min(dx,dy)/2;
            if(d<25)rect(x,y,1,1,d>=22?BLACK:d>=19?GOLD:d>=16?BRASS:d>=13?OXIDE:
                d>=10?BLACKENED:d>=7?FIRE1:d>=4?FIRE2:FIRE3);
        }
        for(int x:new int[]{5,26})for(int y:new int[]{5,26})bolt(x,y);
        save("geothermal_generator_top");
    }
    public static void main(String[] args) throws Exception {
        folder=Path.of(args[0],"assets/sencly/textures/block");
        coalFaces();
        if(args.length > 0 && args[0].equals("--coal-only")) return;
        if(args.length > 0 && args[0].equals("--machine-panels")) return;
        plate();
        rim(6,6,20,20,STEEL,IRON,BLACK);
        for(int x=8;x<25;x+=4) rect(x,8,2,16,SHADOW);
        save("power_base");
        // Atlas: steel pole, boot, ceramic collar and copper stud.
        rect(0,0,32,32,SHADOW);
        for(int x=0;x<8;x++) rect(x,0,1,32,new int[]{IRON,STEEL,LIGHT,STEEL,STEEL,IRON,IRON,SHADOW}[x]);
        rim(8,0,16,16,LIGHT,IRON,SHADOW);
        for(int x:new int[]{9,21})for(int y:new int[]{1,13})rim(x,y,2,2,LIGHT,BLACK,BLACK);
        rim(8,16,16,6,STEEL,IRON,BLACK);
        rect(8,18,16,2,COPPER);
        rim(8,22,8,8,BONE,LIGHT,IRON);
        rim(16,22,8,8,GOLD,COPPER,RUST);
        save("power_pole");
        tile = new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        rim(6,6,20,21,BLACK,SHADOW,BLACK);
        for(int y=8;y<=22;y+=2) {
            rect(6,y,20,2,RUST);
            rect(7,y,17,1,COPPER);
            rect(9,y,8,1,GOLD);
            rect(11,y,2,1,BONE);
        }
        for(int y:new int[]{3,23}){
            rect(3,y+1,26,5,BLACK); rect(5,y,22,7,BLACK);
            rim(4,y+2,24,3,STEEL,IRON,SHADOW);
            rect(6,y+1,20,1,LIGHT);rect(8,y+1,5,1,BONE);
            rect(13,y+2,6,3,SHADOW);rect(14,y+2,4,2,BLACK);
        }
        rect(22,16,6,3,BLACK); rect(23,17,5,1,GOLD);
        rect(26,16,4,6,BLACK); rect(27,17,2,4,COPPER);
        rect(27,19,2,2,GOLD); rect(27,19,1,1,BONE);
        Path item=folder.resolveSibling("item");
        Files.createDirectories(item);
        ImageIO.write(tile,"png",item.resolve("wire_spool.png").toFile());

        // 2. Solar Panel (side + top)
        tile = new BufferedImage(32,32,BufferedImage.TYPE_INT_RGB);
        plate();
        rim(5,5,22,12,SOLAR2,SOLAR0,BLACK);
        for(int x=7;x<=23;x+=4) rect(x,6,2,10,SOLAR1);
        rect(6,9,20,1,SOLAR3);
        rim(6,19,20,7,GOLD,COPPER,RUST);
        for(int x=8;x<=22;x+=4){ rect(x,21,2,3,BLACK); rect(x,21,1,2,TEAL2); }
        save("solar_panel");

        plate();
        rim(4,4,24,24,BLACK,SOLAR0,STEEL);
        // 3x3 photovoltaic silicon cell grid with silver busbars & sheen
        for(int gx=0;gx<3;gx++) for(int gy=0;gy<3;gy++){
            int cx=5+gx*8, cy=5+gy*8;
            rim(cx,cy,7,7,SOLAR2,SOLAR1,SOLAR0);
            rect(cx+1,cy+3,5,1,SOLAR2);
            if(gx+gy<=2){ rect(cx+1,cy+1,3,1,SOLAR3); rect(cx+1,cy+2,1,1,LIGHT); }
        }
        for(int p:new int[]{12,20}){ rect(p,5,1,22,LIGHT); rect(5,p,22,1,LIGHT); }
        save("solar_panel_top");

        electricMachineFaces();

        // 5. Industrial Energy Cell Item Sprite (32x32 binary alpha, >=2px margin)
        tile = new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        // Top & bottom conductive gold terminals
        rect(11,2,10,4,BLACK); rim(12,3,8,2,BONE,GOLD,RUST);
        rect(11,26,10,4,BLACK); rim(12,27,8,2,GOLD,COPPER,RUST);
        // Armored cylinder body
        rect(7,5,18,22,BLACK);
        rim(8,6,16,20,LIGHT,STEEL,SHADOW);
        // Copper containment bands
        for(int y:new int[]{6,23}){
            rect(6,y,20,4,BLACK);
            rim(7,y+1,18,2,GOLD,COPPER,RUST);
            rect(8,y+1,5,1,BONE);
        }
        // Central recessed segmented cyan charge core
        rect(10,10,12,13,BLACK);
        rect(11,11,10,11,TEAL0);
        for(int y=11;y<=19;y+=3){
            rect(11,y,10,2,TEAL1);
            rect(12,y,8,2,TEAL2);
            rect(12,y,4,1,TEAL3);
            rect(13,y,2,1,BONE);
        }
        // Left specular cylinder rim highlight
        rect(8,10,1,13,BONE);
        ImageIO.write(tile,"png",item.resolve("energy_cell.png").toFile());
    }
}
