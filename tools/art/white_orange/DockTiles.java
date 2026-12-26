import java.nio.file.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.Random;

/** Original block sprite sheets using a 16-pixel grid, including one 8-frame magnetic stator sprite. */
public class DockTiles {
    static Path out;
    static BufferedImage tile;
    static int frame;
    static void box(int x,int y,int xx,int yy,int c){
        for(int j=y;j<yy;j++)for(int i=x;i<xx;i++)if(i>=0&&i<16&&j>=0&&j<16) tile.setRGB(i,j+frame*16,c|0xff000000);
    }
    static void begin(){frame=0;tile=new BufferedImage(16,16,2);}
    static void field(int... c){
        Random r=new Random(1951248L+c[0]);
        for(int j=0;j<16;j++)for(int i=0;i<16;i++){
            int a=r.nextInt(12);
            int k=a<7?0:a<10?1:a==10?2:3;
            box(i,j,i+1,j+1,c[k]);
        }
        for (int j=0;j<8;j++){
            int i=r.nextInt(16),k=r.nextInt(16);
            box(i,k,i+2,k+1,c[j%3]);
        }
    }
    static void file(String name) throws Exception{
        ImageIO.write(tile,"png",out.resolve(name+".png").toFile());
    }
    static void simple(String n,int... c)throws Exception{begin();field(c);file(n);}
    static final int SHADOW=0x111927,DEEP=0x233040,TEAL=0x63e4f7,MINT=0xccfff8,STEEL=0x546679,
        LIGHT=0xf4f4eb,METAL=0x9baab3,ORANGE=0xf27d21;
    static void raised(int x,int y,int X,int Y,int hi,int fill,int lo){
        box(x,y,X,Y,lo);box(x,y,X-1,Y-1,fill);box(x,y,x+1,Y-1,hi);box(x,y,X-1,y+1,hi);
    }
    static void corner(int x,int y){
        box(x-1,y-1,x+1,y+1,0x647785);box(x-1,y-1,x+1,y,0x98a8b3);box(x,y,x+1,y+1,0xd1d6d7);
    }
    static void ceramic(){
        field(0xe4e4da,0xeae8dc,0xd4d8d5,0xdde1dc);
    }
    static void orange(){field(ORANGE,0xfe892d,0xe07122,0xff9b32);}
    static void animate(String name,int ticks)throws Exception{
        Files.writeString(out.resolve(name+".png.mcmeta"),"{\"animation\":{\"frametime\":"+ticks+",\"interpolate\":false}}\n");
    }
    static void iris(int step){
        box(0,0,16,16,SHADOW);
        box(1,3,15,13,STEEL);box(3,1,13,15,STEEL);
        int ring=step==0?0x39c4dc:0x99ffff;
        box(2,4,14,12,ring);box(4,2,12,14,ring);
        box(3,5,13,11,DEEP);box(5,3,11,13,DEEP);
        box(5,5,11,11,0x28a2bb);box(6,6,10,10,MINT);
        int[][] line={{7,2},{11,3},{12,7},{11,11},{7,12},{3,11},{2,7},{3,3}};
        if(step>0)for(int k=0;k<2;k++){
            int[]pt=line[(step+k*4)%8];box(pt[0],pt[1],pt[0]+2,pt[1]+2,ORANGE);
        }
    }
    // A stepped isometric data crystal. Animation moves the scan line by one texel per frame.
    static void prism(int step) {
        box(0,0,16,16,0x0c2230);
        for(int j=2;j<15;j++) {
            for(int i=0;i<16;i++) {
                int x=i<8?7-i:i-8;
                if(x>6||j<1+x/2||j>14-x/2)continue;
                boolean roof=j<=7-x/2;
                int c=roof?(j==1+x/2?MINT:0x82f2eb):i<8?0x28becb:0x167995;
                if(!roof&&(j==8-x/2||i==0||i==7||i==15))c=0x58e3ed;
                if(step<0)c=roof?0x75c5c5:i<8?0x298fa0:0x1a546c;
                if(step>=0&&(j+step)%16<2)c=0xe9ffff;
                if(j==14-x/2)c=step<0?0x276985:TEAL;
                box(i,j,i+1,j+1,c);
            }
        }
        box(6,1,10,2,step<0?0x63a6ac:MINT);
        for(int i:new int[]{0,14})for(int j:new int[]{1,13})box(i,j,i+2,j+2,step<0?0x9c642e:0xffb249);
    }
    static void matrix()throws Exception{
        begin();prism(-1);file("crystal");
        tile=new BufferedImage(16,16*16,2);
        for(frame=0;frame<16;frame++)prism(frame);
        file("scan");animate("scan",2);
        begin();field(0x133146,0x18455b,0x16415b,0x122c40);
        for(int j=2;j<15;j+=4){
            box(2,j,14,j+2,0x1b5d6d);box(2,j,5+(j*3)%8,j+1,0x5ebac7);
        }
        box(0,0,16,1,STEEL);box(0,15,16,16,SHADOW);file("readout");
        tile=new BufferedImage(16,16*16,2);
        for(frame=0;frame<16;frame++){
            box(0,0,16,16,0x0c2230);
            for(int j=2;j<15;j+=4){
                box(2,j,14,j+2,0x217084);
                int w=3+Math.abs((j*3+frame)%16-8);
                box(2,j,w+2,j+2,TEAL);box(w,j,w+2,j+1,MINT);
            }
            box(1,1,15,2,0x275863);
        }
        file("stream");animate("stream",3);
    }
    public static void main(String[]args)throws Exception{
        out=Path.of(args[0]);Files.createDirectories(out);
        simple("charcoal",0x212b38,0x283140,0x172031,0x303946);
        simple("alloy",0x535e6a,0x4a5764,0x404d5d,0x5a6674);
        simple("titan",0x98a7b1,0x8f9da7,0x9caeb7,0xa8b5bb);
        simple("glass",0x16415b,0x10384d,0x1b5062,0x122c40);
        simple("ceramic",0xe2e3dd,0xe7e6df,0xd8dad6,0xecebe1);
        simple("enamel",0xf98523,0xf77d23,0xe96a19,0xff9b31);
        begin();ceramic();
        box(0,0,16,1,LIGHT);box(0,15,16,16,0x9ca7ac);
        box(0,1,1,15,0xd0d5d0);box(15,0,16,15,0xbac1c0);
        corner(3,3);corner(13,13);
        box(2,12,7,13,0xabb5bb);box(2,13,5,14,0xc8cfcf);
        file("panel");
        begin();orange();
        box(0,15,16,16,0xba4616);box(0,0,16,1,0xffba55);
        for(int i:new int[]{1,13})box(i,6,i+2,9,0x95461b);
        file("lock");
        begin();field(0x1f2e3d,0x21313d,0x303a48,0x192534);
        for(int h=1;h<16;h+=3){
            box(1,h,15,h+1,0x586778);box(1,h+1,15,h+2,0x354252);box(1,h+2,15,h+3,0x101923);
        }
        file("louvre");
        begin();field(0x304051,0x394859,0x2c3947,0x333f4a);
        for(int i=0;i<16;i+=4)for(int j=0;j<16;j+=4){int z=j+(i/4%2)*2;box(i,z,i+2,z+1,0x526373);box(i,z+1,i+2,z+2,0x202c3d);}
        file("tread");
        begin();box(0,0,16,16,0x1c2332);
        for(int i=-16;i<24;i+=8)for(int j=0;j<16;j++)box(i+j/2,j,i+j/2+4,j+1,0xff9d32);
        file("hazard");
        begin();ceramic();box(0,0,16,1,0xfff9ed);box(0,14,16,16,0xbac3c6);
        for(int j=0;j<4;j++)box(7-j*2,4+j,9+j*2,6+j,ORANGE);
        box(6,8,10,12,ORANGE);box(3,11,13,13,0xc15912);file("hoist");
        begin();box(0,0,16,16,SHADOW);
        for(int j=0;j<5;j++) {
            int w=new int[]{3,6,7,6,3}[j];
            int y=new int[]{1,3,5,11,13}[j];box(8-w,y,8+w,j==2?11:y+2,0x405365);
        }
        box(3,5,13,11,0x101b29);box(5,3,11,13,0x101b29);
        for(int j=0;j<4;j++){box(7,3,9,7,METAL);box(9,7,13,9,METAL);box(7,9,9,13,METAL);box(3,7,7,9,METAL);}
        raised(6,6,10,10,LIGHT,0x899696,STEEL);file("motor");
        for (int g=1;g<=4;g++){
            begin();box(0,0,16,16,DEEP);
            int x=(16-3*g+1)/2;
            for(int n=0;n<g;n++)box(x+3*n,5,x+3*n+2,11,g<4?0xffaa43:TEAL);
            box(0,1,16,2,STEEL);box(0,14,16,15,SHADOW);
            file("rating"+g);
        }
        simple("arc",0x60e6f6,0x5ededc,0x6ff6f7,0x9cffff);
        begin();box(0,0,16,16,0x163346);
        for(int j=0;j<16;j+=4){box(2,j,14,j+3,0x2c859c);box(4,j,12,j+2,0x4dd7e5);}
        file("reserve");
        matrix();
        begin();iris(0);file("iris");
        tile=new BufferedImage(16,128,2);
        for(frame=0;frame<8;frame++)iris(frame+1);
        file("rotor");animate("rotor",2);
        tile=new BufferedImage(16,128,2);
        for(frame=0;frame<8;frame++){
            box(0,0,16,16,DEEP);
            for(int d=0;d<3;d++){
                int k=15-((frame*2+d*7)%21);
                for(int j=0;j<4;j++)box(7-j*2,k+j,9+j*2,k+2+j,d==1?LIGHT:0xffad3d);
            }
        }
        file("motion");animate("motion",2);
        tile=new BufferedImage(16,128,2);
        for(frame=0;frame<8;frame++){
            box(0,0,16,16,0x122534);
            for(int i=0;i<16;i++) {
                int d=Math.abs((i+frame*2)%16-7);
                int c=d<1?MINT:d<3?TEAL:d<6?0x22a1b8:0x17617d;
                box(2,i,14,i+1,c);
            }
            for(int i=1;i<16;i+=4)box(0,i,16,i+1,0x1d4053);
        }
        file("stator");
        Files.writeString(out.resolve("stator.png.mcmeta"),"{\"animation\":{\"frametime\":3,\"interpolate\":false}}\n");
    }
}
