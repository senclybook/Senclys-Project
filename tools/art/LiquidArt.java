// Run from repository root: java tools/art/LiquidArt.java
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
class LiquidArt {
    static final int K=0x14191e,S=0x29323a,M=0x48565e,G=0x768891,L=0xaebdbf,
                     D=0x673928,C=0xb26839,B=0xeaad61,W=0xffecae,T=0x255261,H=0x66959a;
    static final BufferedImage tile=new BufferedImage(32,32,BufferedImage.TYPE_INT_RGB);
    static void box(int x,int y,int w,int h,int color){
        for(int i=x;i<x+w;i++) for(int j=y;j<y+h;j++) tile.setRGB(i,j,color);
    }
    static void frame(int x,int y,int w,int h,int a,int b,int c){
        box(x,y,w,h,c);box(x,y,w-1,h-1,a);box(x+1,y+1,w-2,h-2,b);
    }
    static void steel(int x,int y,int w,int h){frame(x,y,w,h,L,M,S);}
    static void brass(int x,int y,int w,int h){frame(x,y,w,h,B,C,D);}
    static void bolt(int x,int y){box(x,y,2,2,K);box(x,y,1,1,L);}
    static void base(){
        box(0,0,32,32,K);steel(1,1,30,30);box(4,4,24,24,S);
        for(int x:new int[]{2,28})for(int y:new int[]{2,28})bolt(x,y);
    }
    static void port(){
        frame(6,6,20,20,G,M,K);brass(8,8,16,16);
        frame(11,11,10,10,D,K,B);box(13,13,6,6,S);
        for(int x:new int[]{9,21})for(int y:new int[]{9,21})bolt(x,y);
    }
    static void save(String id)throws Exception{
        Path p=Path.of("src/main/resources/assets/sencly/textures/block/"+id+".png");
        Files.createDirectories(p.getParent());ImageIO.write(tile,"png",p.toFile());
    }
    public static void main(String[] args)throws Exception{
        base();port();save("fluid_port");
        base();steel(4,2,24,28);box(6,3,3,26,G);box(9,3,1,26,L);box(24,3,3,26,S);
        for(int y:new int[]{3,25}){brass(1,y,30,4);bolt(3,y+1);bolt(27,y+1);}
        frame(12,7,9,18,S,K,G);box(14,9,4,14,T);box(14,9,1,14,H);
        for(int y=10;y<=22;y+=3)box(17,y,(y-10)%6==0?3:2,1,W);
        for(int y:new int[]{7,22})brass(12,y,9,3);
        save("fluid_tank");
        base();for(int y=7;y<26;y+=4)frame(7,y,18,3,K,S,G);
        for(int x:new int[]{3,25})brass(x,5,4,22);
        save("fluid_motor");
        base();port();for(int x:new int[]{12,18})box(x,14,2,4,H);
        save("fluid_in");
        base();port();box(13,13,6,6,K);
        for(int i=0;i<4;i++)box(15-i,4+i,2+2*i,1,W);
        save("fluid_out");
        base();for(int x:new int[]{4,24})brass(x,4,4,24);
        steel(9,3,14,26);box(10,4,11,23,K);
        for(int i=0;i<5;i++)box(15-2*i,6+2*i,2+4*i,2,i==0?W:B);
        box(13,15,6,7,B);box(13,23,6,2,C);box(13,15,1,7,W);
        save("fluid_arrow");
        box(0,0,32,32,K);steel(0,0,12,12);brass(1,1,10,10);
        frame(2,2,8,8,D,S,B);box(4,4,4,4,K);
        for(int y=0;y<12;y++){
            int[] row={K,G,L,M,M,S,S,K};
            for(int x=0;x<8;x++)box(x+12,y,1,1,row[x]);
        }
        brass(12,1,8,3);brass(12,9,8,3);
        save("fluid_pipe");
    }
}
