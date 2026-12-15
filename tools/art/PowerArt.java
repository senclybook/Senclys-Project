// Run from project root: java tools/art/PowerArt.java
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
class PowerArt {
    static BufferedImage tile = new BufferedImage(32,32,BufferedImage.TYPE_INT_RGB);
    static final int BLACK=0x14191d,SHADOW=0x29323a,IRON=0x48565e,STEEL=0x768891,LIGHT=0xaebdbf,
        RUST=0x683923,COPPER=0xb46635,GOLD=0xefaf62,BONE=0xffebc1,RED=0xaf392b;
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
        Path folder=Path.of("src/main/resources/assets/sencly/textures/block");
        Files.createDirectories(folder);
        ImageIO.write(tile,"png",folder.resolve(id+".png").toFile());
    }
    public static void main(String[] args) throws Exception {
        plate();
        rim(6,6,20,20,STEEL,IRON,BLACK);
        for(int x=8;x<25;x+=4) rect(x,8,2,16,SHADOW);
        save("power_base");
        plate();
        rim(5,6,22,20,BLACK,IRON,STEEL);
        for(int y=8;y<24;y+=4){
            rect(7,y,18,3,BLACK);
            rect(7,y+2,18,1,STEEL);
        }
        for(int x:new int[]{10,20})rim(x,5,3,22,GOLD,COPPER,RUST);
        save("coal_generator_top");
        plate();
        rim(5,5,22,16,STEEL,IRON,BLACK);
        rim(7,7,18,11,RUST,COPPER,GOLD);
        rim(8,8,16,9,BLACK,SHADOW,RUST);
        for(int y:new int[]{10,13})rect(9,y,14,2,BLACK);
        for(int x:new int[]{5,24}) rim(x,10,3,6,LIGHT,STEEL,BLACK);
        rim(8,19,16,3,LIGHT,IRON,BLACK);
        for(int x=7;x<=23;x+=4)rim(x,23,3,4,BLACK,BLACK,STEEL);
        save("coal_generator");
        plate();
        for(int x:new int[]{6,18}){
            rim(x,5,8,22,LIGHT,STEEL,BLACK);
            rim(x+1,7,6,18,IRON,SHADOW,LIGHT);
            for(int y=9;y<=21;y+=4)rim(x, y,8,3,GOLD,COPPER,RUST);
            rim(x-1,11,10,10,BONE,LIGHT,IRON);
            rim(x+1,13,6,6,x==6?0xff9270:STEEL,x==6?RED:SHADOW,BLACK);
            rect(x+2,15,4,1,BONE);
            if(x==6)rect(x+3,14,1,3,BONE);
        }
        save("accumulator_top");
        plate();
        for(int x:new int[]{5,13,21}){
            rim(x,6,6,20,STEEL,IRON,BLACK);
            rect(x+1,8,1,16,LIGHT);
            for(int y:new int[]{6,23})rim(x,y,6,3,GOLD,COPPER,RUST);
        }
        rim(9,9,14,14,BLACK,BLACK,STEEL);
        rim(10,10,12,12,GOLD,0xd68a35,RUST);
        for(int i=0;i<4;i++){
            rect(16-i,11+i,3,1,BLACK);
            rect(15-i,17+i,2,1,BLACK);
        }
        rect(12,15,8,2,BLACK);
        save("accumulator");
        rect(0,0,32,32,SHADOW);
        rim(0,0,12,12,STEEL,IRON,BLACK);
        rim(1,1,10,10,GOLD,COPPER,RUST);
        rim(2,2,8,8,BONE,LIGHT,IRON);
        rim(3,3,6,6,BLACK,SHADOW,STEEL);
        rim(4,4,4,4,GOLD,COPPER,RUST);
        rim(12,0,8,10,IRON,SHADOW,BLACK);
        rect(14,0,1,10,STEEL);
        rim(12,2,8,3,GOLD,COPPER,RUST);
        rim(12,7,8,3,BONE,LIGHT,IRON);
        save("power_cable");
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
        Path item=Path.of("src/main/resources/assets/sencly/textures/item");
        Files.createDirectories(item);
        ImageIO.write(tile,"png",item.resolve("wire_spool.png").toFile());
    }
}
