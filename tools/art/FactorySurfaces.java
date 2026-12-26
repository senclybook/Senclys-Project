import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Seam-safe 64 px materials for factory blocks. Coordinates use the same 16-unit grid as the
 * model kit, subdivided four times. All variation is deterministic and generated from geometry.
 */
final class FactorySurfaces {
    private static final int INK=0x121f2e,DECK=0x243748,SHADOW=0x395060,STEEL=0x607f90,
        RIM=0x95b0b9,SHELL=0xc3d7d6,PAPER=0xf4f1db,TEAL=0x17868d,SEA=0x52e0ca,
        SKY=0x96f8ee,EMBER=0xc45723,AMBER=0xffa53e,GOLD=0xffdb75,ROSE=0xff6053,
        IRIS=0x9487ed,ICE=0x94cfff,BLUE=0x478ed5;
    final Path output;
    BufferedImage sheet;
    int frame;
    FactorySurfaces(Path output){this.output=output;}
    static int mix(int a,int b,double amount){
        int result=0;
        for(int i=0;i<24;i+=8){
            int channel=(int)Math.round((a>>i&255)*(1-amount)+(b>>i&255)*amount);
            result|=Math.clamp(channel,0,255)<<i;
        }
        return result;
    }
    void begin(int frames){
        sheet=new BufferedImage(64,64*frames,BufferedImage.TYPE_INT_RGB);
        frame=0;
    }
    void save(String name)throws IOException{
        ImageIO.write(sheet,"png",output.resolve(name+".png").toFile());
        if(sheet.getHeight()>64)Files.writeString(output.resolve(name+".png.mcmeta"),
            "{\"animation\":{\"frametime\":2,\"interpolate\":false}}\n");
    }
    void pixel(int x,int y,int c){
        if(x>=0&&x<64&&y>=0&&y<64)sheet.setRGB(x,y+frame*64,c);
    }
    void bar(int x,int y,int w,int h,int c){
        for(int i=x;i<x+w;i++)for(int j=y;j<y+h;j++)pixel(i,j,c);
    }
    void face(int x,int y,int w,int h,int c,int d){
        bar(x,y,w,h,INK);
        if(w<d*2||h<d*2)return;
        bar(x+d,y+d,w-2*d,h-2*d,c);
        bar(x+d,y+d,w-2*d,d,mix(c,PAPER,.44));
        bar(x+d,y+d,d,h-2*d,mix(c,PAPER,.26));
        bar(x+w-d*2,y+2*d,d,h-3*d,mix(c,INK,.32));
        bar(x+d,y+h-2*d,w-2*d,d,mix(c,INK,.54));
    }
    void round(int x,int y,int r,int c){
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++)if(i*i+j*j<=r*r)pixel(x+i,y+j,c);
    }
    void pin(int x,int y){
        round(x,y,3,INK);bar(x-1,y-1,3,3,RIM);bar(x-1,y-1,3,1,SHELL);bar(x-1,y,3,1,SHADOW);
    }
    void stripe(int y,int height,int dark,int accent){
        for(int x=0;x<64;x++)for(int h=0;h<height;h++)pixel(x,y+h,(x+h)%16<8?accent:dark);
    }
    void texture(int base,int amount,int seed){
        Random r=new Random(seed);
        for(int j=0;j<64;j++){
            int c=mix(base,j<30?PAPER:INK,Math.abs(32-j)*.0018);
            for(int i=0;i<64;i+=2){
                int v=r.nextInt(amount*2+1)-amount;
                bar(i,j,2,1,mix(c,v>0?PAPER:INK,Math.abs(v)*.009));
            }
        }
    }
    void panels()throws IOException{
        String[] ids={"machine","chem","logistics","dyson","clean","thermal"};
        int[] base={0x829eac,0x9cb5b4,0xd2ddd9,0x526e83,0xd5e0dc,0x774934};
        int[] accent={SEA,0x80be68,AMBER,0xe9ba6c,ICE,0xf68a32};
        for(int i=0;i<ids.length;i++){
            int b=base[i],c=accent[i];
            begin(1);texture(b,3,i+37);
            face(1,1,62,62,mix(b,INK,.18),1);
            face(5,5,54,54,b,1);
            for(int x:new int[]{7,54})for(int y:new int[]{7,54})pin(x,y);
            if(i==0){
                face(13,15,38,34,STEEL,2);
                face(18,20,28,24,DECK,1);
                for(int j=0;j<4;j++)bar(21,23+5*j,21,2,j==0?c:RIM);
                bar(15,53,28,2,c);
            }else if(i==1){
                for(int x:new int[]{18,45}){
                    round(x,31,11,INK);round(x,31,9,STEEL);round(x,31,7,DECK);
                    round(x,31,4,c);bar(x-2,30,5,2,INK);
                }
                for(int j:new int[]{12,47})face(16,j,32,5,STEEL,1);
                bar(20,52,24,3,c);
            }else if(i==2){
                face(12,16,40,32,SHELL,1);
                for(int j:new int[]{20,26,32,38})face(16,j,32,5,STEEL,1);
                for(int j=0;j<3;j++)bar(21+j*8,50,6,5,c);
                bar(19,10,27,3,c);
            }else if(i==3){
                for(int k:new int[]{20,42}){
                    face(k-6,9,13,46,DECK,1);
                    face(k-4,13,9,38,c,1);
                    for(int l=0;l<4;l++)bar(k-3,18+7*l,7,2,SHADOW);
                }
                face(16,27,32,9,STEEL,1);bar(24,30,16,3,SKY);
            }else if(i==4){
                face(12,11,40,42,SHELL,1);
                for(int k=0;k<7;k++)bar(16,15+5*k,32,2,mix(b,SHADOW,.65));
                bar(22,52,20,3,c);
            }else{
                for(int j=1;j<5;j++){
                    bar(5,j*12,54,2,INK);
                    bar(j%2==0?35:22,j*12-10,2,10,INK);
                }
                face(13,22,38,19,DECK,2);bar(19,29,26,5,c);
            }
            save("panel_"+ids[i]);
            begin(1);texture(mix(b,SHELL,.24),2,37+i);
            face(0,0,64,64,b,1);
            face(5,5,54,54,mix(b,SHADOW,.13),1);
            face(10,10,44,44,b,1);
            for(int j:new int[]{8,55})for(int k:new int[]{8,55})pin(j,k);
            for(int k:new int[]{18,43}){face(k,19,5,26,STEEL,1);bar(k+1,21,2,8,c);}
            bar(28,14,8,2,SHADOW);bar(28,48,8,2,SHADOW);bar(27,30,10,4,SHADOW);
            save("lid_"+ids[i]);
        }
        begin(1);texture(DECK,5,3);
        for(int j=0;j<8;j++){
            bar(0,j*8,64,4,INK);bar(0,j*8+5,64,2,STEEL);
        }
        bar(0,0,3,64,SHADOW);bar(61,0,3,64,SHADOW);
        save("louver");
        begin(1);texture(SHADOW,4,3);
        for(int x=0;x<64;x+=16){face(x,-4,16,72,STEEL,2);bar(x+4,0,2,64,RIM);}
        save("rib");
        begin(1);texture(DECK,4,1);
        for(int y=0;y<64;y+=16)stripe(y,9,INK,AMBER);
        save("safety");
        begin(1);texture(0x708394,3,913);
        face(0,0,64,64,0x6a8194,2);face(6,6,52,52,0x5f7586,1);
        for(int y=9;y<54;y+=6)for(int x=10;x<54;x+=6)bar(x,y,2,2,SHADOW);
        for(int x:new int[]{5,58})for(int y:new int[]{5,58})pin(x,y);
        save("apron");
        begin(1);texture(STEEL,5,48);
        for(int x:new int[]{4,48})face(x,-1,12,66,DECK,2);
        for(int y=6;y<64;y+=13)face(8,y,48,7,RIM,1);
        save("climb");
        begin(1);texture(0x886549,4,42);
        for(int x:new int[]{0,13,26,39,52})face(x,-2,12,69,0xbd7448,1);
        save("winding");
        begin(1);texture(0x536c73,2,9);face(1,1,62,62,DECK,1);
        for(int y=4;y<62;y+=7)for(int x=4;x<62;x+=7)face(x,y,6,6,STEEL,1);
        save("perforated");
        begin(1);texture(SHADOW,3,45);
        for(int j=0;j<4;j++){
            int x=8+j*14;
            face(x,-4,7,72,INK,1);bar(x+2,0,3,64,j==0||j==3?SHELL:AMBER);
        }
        save("mark");
        begin(1);texture(0x3d616b,2,16);
        for(int j=4;j<64;j+=9){bar(0,j,64,4,INK);bar(0,j+4,64,2,STEEL);}
        save("belt_rubber");
    }

    void ports()throws IOException{
        String[] names={"energy_hatch","plant_power_inlet","grid_power_inlet","transit_power_inlet","generator_bus",
            "input_bus","output_bus","liquid_inlet","liquid_outlet","gas_inlet","gas_outlet","item_hatch","service_panel"};
        int[] colors={0xdc945e,ICE,SEA,IRIS,GOLD,0x57d8ad,AMBER,0x5ec3fd,0x5ec3fd,0xc2a6ff,0xc2a6ff,PAPER,0xd5d697};
        for(int i=0;i<names.length;i++){
            boolean outward=i==4||i==6||i==8||i==10;
            int c=colors[i];
            begin(1);texture(STEEL,2,i);
            face(0,0,64,64,SHADOW,2);
            face(4,4,56,56,DECK,2);
            for(int x:new int[]{9,54})for(int y:new int[]{9,54})pin(x,y);
            if(i<5){
                face(10,12,44,40,INK,1);
                for(int x:new int[]{12,47})for(int y=15;y<49;y+=6)bar(x,y,5,3,c);
                for(int y=0;y<13;y++)bar(30-y,15+y,12,2,c);
                bar(21,27,22,5,c);
                for(int y=0;y<16;y++)bar(34-y,31+y,8,1,c);
                for(int b=0;b<=Math.min(i,3);b++)bar(29-6*Math.min(i,3)+12*b,53,7,5,c);
                if(outward)stripe(7,5,INK,c);
            }else if(i==12){
                face(9,12,46,38,STEEL,1);
                bar(15,25,34,11,INK);bar(26,14,11,34,INK);
                bar(17,27,30,7,c);bar(28,16,7,30,c);
                stripe(50,7,INK,AMBER);
            }else {
                if(i>=7&&i<11){
                    round(31,31,25,INK);round(31,31,22,c);round(31,31,18,STEEL);
                    round(31,31,16,INK);
                    if(i>8){
                        for(int u:new int[]{5,57})for(int j=0;j<3;j++)bar(u-1,21+j*8,4,5,c);
                    }
                }else{
                    face(9,9,46,46,c,2);face(15,15,34,34,INK,2);
                }
                int d=outward?-1:1;
                if(i==11){
                    for(int y=0;y<9;y++)for(int x=0;x<=y;x++){
                        bar(31-x,18+y,2,1,SEA);bar(31+x,18+y,2,1,SEA);
                        bar(31-x,44-y,2,1,AMBER);bar(31+x,44-y,2,1,AMBER);
                    }
                }else{
                    for(int k:new int[]{-7,3})for(int x=-10;x<=10;x++){
                        int y=31+d*(k+5-Math.abs(x)*3/4);
                        bar(x+31,y-2,1,5,outward?AMBER:SEA);
                    }
                    if(outward)bar(23,5,18,3,AMBER);
                    else bar(23,55,18,3,SEA);
                }
            }
            save("port_"+names[i]);
        }
        for(int i=0;i<3;i++){
            int c=i==0?BLUE:i==1?IRIS:AMBER;
            begin(1);texture(DECK,1,32+i);
            for(int x=0;x<64;x+=16){
                bar(x,0,1,64,RIM);bar(x+7,0,3,64,c);bar(x+12,0,2,64,INK);
            }
            save("tube_"+i);
        }
    }
    void signal()throws IOException{
        for(int i=0;i<5;i++){
            int frames=i==4?8:1;
            begin(frames);
            int color=new int[]{STEEL,SKY,AMBER,ROSE,SEA}[i];
            for(frame=0;frame<frames;frame++){
                texture(INK,3,2);
                for(int j=0;j<5;j++){
                    int x=2+j*13;
                    bar(x,0,10,64,i==0||i==2&&j%2==1||i==3&&j==2?DECK:color);
                    bar(x+1,0,8,64,i==0?STEEL:mix(color,PAPER,i==4&&j==frame%5?.8:.19));
                }
            }
            save("state_"+i);
            begin(frames);
            for(frame=0;frame<frames;frame++){
                texture(INK,1,2);
                face(0,0,64,64,SHADOW,1);bar(4,4,56,56,0x0d2430);
                for(int j=6;j<60;j+=6)for(int x=6;x<60;x+=6)pixel(x,j,STEEL);
                bar(8,8,10,3,color);bar(21,8,5,3,STEEL);
                bar(44,8,12,3,STEEL);
                switch(i){
                    case 0->{face(20,18,24,24,STEEL,3);bar(25,23,14,14,DECK);}
                    case 1->{for(int j=0;j<4;j++)bar(14+j*10,20+j%2*4,7,20-j%2*4,color);}
                    case 2->{for(int y=0;y<27;y++){
                        int w=(26-y)*2/3+2;
                        bar(32-w,17+y,2*w,1,color);bar(32-w,43-y,2*w,1,color);
                        if(y<11){bar(35-w,20+y,Math.max(0,2*w-6),1,INK);bar(35-w,40-y,Math.max(0,2*w-6),1,INK);}
                    }}
                    case 3->{
                        for(int y=0;y<30;y++)bar(31-y*2/3,15+y,2+y*4/3,1,ROSE);
                        bar(29,24,6,11,INK);bar(29,38,6,4,INK);
                    }
                    default->{
                        for(int x=0;x<8;x++){
                            int h=new int[]{6,12,16,9,13,24,19,15}[(x+8-frame)%8];
                            bar(9+x*6,43-h,4,h,x==frame?PAPER:color);
                        }
                    }
                }
                for(int k=0;k<6;k++)bar(9+8*k,50,6,5,i<4||k<=frame?color:SHADOW);
            }
            save("display_"+i);
        }
    }
    void mineral()throws IOException{
        String[] names={"iron","copper","coal","redstone","titanium","banded","sulfide","auriferous","ironsand","oil","prism","meteoric"};
        int[] base={0x644435,0x314d4d,0x33373e,0x5a3439,0x413f65,0x67372b,0x41553c,0x66523d,0x4c495c,0x343846,0x4d3769,0x423e49};
        int[] vein={0xe78443,0x30c9a9,0x192333,0xdc2841,0xa783e7,0xcb572c,0x9bac4e,0xf1bb40,0x9779a6,0x101928,0xad5bd9,0xc46636};
        int[] light={0xffd890,0x91ffdd,0x7792a4,0xff8970,0xdeccff,0xffbd64,0xe4ed8c,0xffff97,0xdacbfc,0x68779d,0x99f9f3,0xe9c6a2};
        for(int n=0;n<names.length;n++){
            for(int j=0;j<2;j++){
                begin(1);Random r=new Random(n*11+77+j);
                texture(base[n],6,9+n);
                for(int k=0;k<96;k++){
                    int x=r.nextInt(64),y=r.nextInt(64),w=r.nextInt(3,15),h=r.nextInt(2,9);
                    int c=mix(base[n],r.nextBoolean()?0:0xaaa994,r.nextDouble()*.35);
                    for(int dx=-w;dx<w;dx++)for(int dy=-h;dy<h;dy++){
                        if(Math.abs(dx)+Math.abs(dy)*1.8>w*1.24)continue;
                        pixel((x+dx+64)%64,(y+dy+64)%64,dy==-h?mix(c,RIM,.18):c);
                    }
                }
                if(j==0||n==5||n==9){
                    for(int u=0;u<(n==5?4:3);u++){
                        int y=8+u*(n==5?14:22),bump=r.nextInt(3);
                        for(int x=0;x<64;x++){
                            double phase=2*Math.PI*x/64;
                            int yy=y+(int)Math.round(Math.sin(phase+bump)*3+Math.cos(phase*3+u)*2);
                            int t=3+(int)Math.round(Math.sin(2*phase)*1.9);
                            bar(x,yy-2,1,t+4,INK);bar(x,yy-1,1,t+1,vein[n]);
                            if(x%17<10)bar(x,yy-1,1,1,light[n]);
                        }
                    }
                }
                int count=(j==0?18:38);
                if(n==5||n==9)count=8;
                for(int k=0;k<count;k++){
                    int x=r.nextInt(62)+1,y=r.nextInt(62)+1;
                    int w=r.nextInt(3,j==0?7:10),h=r.nextInt(3,8);
                    if(n==8){w=3;h=2;}
                    if(n==4||n==10){w=4;h=10;}
                    for(int dx=-w;dx<=w;dx++){
                        int cut=(int)Math.round(Math.abs(dx)*.65*h/w);
                        for(int dy=-h+cut;dy<=h-cut;dy++){
                            int c=dy==-h+cut||dy==h-cut||Math.abs(dx)==w?INK:
                                dy<-h/3?light[n]:dx>0?mix(vein[n],INK,.39):vein[n];
                            pixel((64+x+dx+dy/3)%64,(64+y+dy)%64,c);
                        }
                    }
                }
                if(n==9){
                    for(int t=0;t<13;t++){
                        int x=r.nextInt(54)+5,y=r.nextInt(54)+5;
                        round(x,y,5,INK);round(x,y,4,0x17263d);
                        bar(x-2,y-3,4,2,0x7783a3);bar(x+2,y+1,2,2,0x4c587f);
                    }
                }
                save("ore_"+names[n]+(j==0?"_face":"_cap"));
            }
        }
    }
    public static void main(String[] args)throws IOException {
        Path root=Path.of(args[0],"assets/sencly/textures/block/workshop");
        Files.createDirectories(root);var art=new FactorySurfaces(root);
        art.panels();art.ports();art.signal();art.mineral();
    }
}
