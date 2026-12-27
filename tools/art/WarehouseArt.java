// Invoked in the generator's isolated output directory.
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import javax.imageio.ImageIO;

class WarehouseArt {
    static Path dir;
    static final BufferedImage canvas = new BufferedImage(32,32,BufferedImage.TYPE_INT_RGB);
    static final int BLACK=0x070e17, SHADE=0x172636, IRON=0x34495b, RIM=0x8ea8b6, LIGHT=0xf6ffff;
    static final int BROWN=0x9c4c18, COPPER=0xffb322, GLOW=0xffec90, IVORY=0xe4f7fc;
    static void box(int x,int y,int w,int h,int color) {
        for(int i=x;i<x+w;i++) for(int j=y;j<y+h;j++) canvas.setRGB(i,j,color);
    }
    static void bevel(int x,int y,int w,int h,int light,int mid,int dark) {
        box(x,y,w,h,dark); box(x,y,w-1,h-1,light); box(x+1,y+1,w-2,h-2,mid);
    }
    static void base() {
        box(0,0,32,32,BLACK);
        bevel(1,1,30,30,RIM,IRON,SHADE);
        box(3,3,26,26,BLACK);
        for(int x:new int[]{0,27}) for(int y:new int[]{0,27}) {
            bevel(x,y,5,5,LIGHT,RIM,SHADE);
            box(x+2,y+2,2,2,SHADE); box(x+2,y+2,1,1,IRON);
        }
    }
    static void save(String face) throws IOException {
        ImageIO.write(canvas,"png",dir.resolve("warehouse_"+face+".png").toFile());
    }
    public static void main(String[] args) throws IOException {
        dir=Files.createDirectories(Path.of(args[0],"assets/sencly/textures/block"));
        base();
        for(int x:new int[]{4,25}) bevel(x,6,3,20,GLOW,COPPER,BROWN);
        for(int y:new int[]{7,16}) {
            bevel(8,y,16,8,LIGHT,RIM,IRON);
            box(9,y+1,14,1,0x959f9c);
            box(9,y+6,14,1,0x687375);
            box(12,y+2,8,3,SHADE); box(13,y+3,6,1,BLACK);
            box(13,y+2,6,1,IVORY);
            box(10,y+3,1,1,IRON); box(21,y+3,1,1,IRON);
        }
        box(8,4,8,2,BROWN); box(8,4,7,1,GLOW);
        for(int x=17;x<24;x+=2) box(x,4,1,2,IRON);
        for(int x=8;x<=20;x+=6) {
            for(int y=0;y<3;y++) box(x+2-y,25+y,3,1,y==2?COPPER:GLOW);
        }
        save("side");
        base();
        bevel(5,5,22,22,RIM,IRON,SHADE);
        for(int x:new int[]{7,21}) bevel(x,3,4,26,GLOW,COPPER,BROWN);
        for(int y:new int[]{5,23}) for(int x:new int[]{7,21}) bevel(x,y,4,4,LIGHT,IRON,BLACK);
        bevel(12,11,8,10,BLACK,SHADE,RIM);
        for(int y:new int[]{13,18}) box(14,y,4,1,IVORY);
        box(15,14,2,4,IVORY);
        for(int y:new int[]{4,24})for(int d=0;d<4;d++)for(int x=10;x<22;x++)
            box(x,y+d,1,1,(x+d)%6<3?BLACK:COPPER);
        save("top");
        base();
        for(int y:new int[]{5,14,23}) bevel(4,y,24,4,RIM,IRON,SHADE);
        for(int x:new int[]{6,22}) bevel(x,3,4,26,IRON,SHADE,BLACK);
        save("bottom");
    }
}
