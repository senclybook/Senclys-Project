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
    // Keep geology on its own palette. Machinery uses clean steps, never random grain.
    private static final int INK=0x121f2e, RIM=0x95b0b9, PAPER=0xf4f1db;
    private static final int VOID=0x080f19, TI=0x172230, SLATE=0x304356, EDGE=0x637c8d,
        STEEL=0x8da5b3, SNOW=0xdde9ec, WHITE=0xf9ffff, GLACIER=0x96ffff, SEA=0x24e4ee,
        TEAL=0x007589, NAVY=0x073749, COPPER=0xc6642a, BRONZE=0x703724, SUN=0xffb122,
        GOLD=0xffdf72, HAZARD=0xffc124, GAS=0xb3a2ff;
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
    void round(int x,int y,int r,int c){
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++)if(i*i+j*j<=r*r)pixel(x+i,y+j,c);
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
    // Stepped shoulders leave a 1 px highlight and a separate dark return. Corners
    // are cut before shading, so the bevel follows both the straight and angled edges.
    void plate(int x,int y,int w,int h,int cut,int color){
        int edge=mix(color,WHITE,.49), mid=mix(color,WHITE,.21);
        int low=mix(color,VOID,.41), heel=mix(color,VOID,.68);
        for(int j=0;j<h;j++)for(int i=0;i<w;i++){
            int a=Math.min(i,w-1-i),b=Math.min(j,h-1-j);
            int d=Math.min(a+b-cut,Math.min(a,b));
            if(d<0)continue;
            boolean lit=b<=a ? j==b : i==a;
            int c=d==0?(lit?edge:heel):d==1?(lit?mid:low):j>=h-4?mix(color,VOID,.16):color;
            pixel(x+i,y+j,c);
        }
    }
    void bolt(int x,int y){
        bar(x-2,y-1,5,4,VOID);bar(x-1,y-2,3,6,VOID);
        bar(x-1,y-1,3,3,EDGE);bar(x-1,y-1,3,1,SNOW);
        bar(x-1,y,3,1,TI);bar(x-1,y+3,3,1,STEEL);
    }
    void band(int x,int y,int w,int h){
        bar(x,y-1,w,h+2,VOID);
        for(int j=0;j<h;j++)for(int i=0;i<w;i++)
            if(((i+j)/7&1)==0)pixel(x+i,y+j,j==0?GOLD:j==h-1?COPPER:HAZARD);
    }
    void vents(int x,int y,int w,int n){
        for(int k=0;k<n;k++){
            int j=y+6*k;
            bar(x,j,w,5,VOID);bar(x,j+3,w-2,2,SLATE);bar(x,j+4,w-3,1,STEEL);
            bar(x+2,j+1,w-4,1,TI);
        }
    }
    void frame(){
        begin(1);bar(0,0,64,64,VOID);
        plate(1,1,62,62,3,SLATE);plate(3,3,58,58,5,TI);
        for(int x:new int[]{5,58})for(int y:new int[]{5,57})bolt(x,y);
    }
    // A vertical separator with an actual meniscus and a recessed gauge on the right.
    void sight(int x,int y,int w,int h,int level){
        plate(x,y,w,h,4,VOID);
        int split=y+level;
        bar(x+3,y+3,w-6,h-6,NAVY);
        bar(x+3,split,w-6,y+h-3-split,TEAL);
        bar(x+3,split,w-6,3,SEA);bar(x+4,split,w-8,1,GLACIER);
        for(int j=0;j<5;j++)bar(x+w-7,y+5+j*(h-11)/4,5,1,j%2==0?SNOW:STEEL);
        bar(x+5,y+5,2,h-10,0x53b7ca);bar(x+5,y+6,1,6,WHITE);
        bar(x+w-9,split+4,2,2,GLACIER);
    }
    void conduit(int cx,int cy,int radius,int light){
        round(cx,cy,radius,VOID);round(cx,cy-1,radius-2,STEEL);
        round(cx,cy,radius-3,SLATE);round(cx,cy,radius-5,light);
        round(cx,cy,radius-7,VOID);
        for(int dx:new int[]{-1,1})for(int dy:new int[]{-1,1}){
            int dist=(radius-2)*7/10;
            bar(cx+dist*dx-1,cy+dist*dy-1,3,3,TI);
            bar(cx+dist*dx-1,cy+dist*dy-1,2,1,WHITE);
        }
    }
    // Large solid icons survive a 16 px mip. Sockets use an up/down axis because
    // buses can be accessed from any side. No implied north/east conveyor direction.
    void arrow(int x,int y,boolean up,int c){
        for(int i=-10;i<=10;i++){
            int d=Math.abs(i);
            bar(x+i,y+(up?d-10:5-d),1,6,c);
        }
        bar(x-3,up?y-4:y-11,7,16,c);
    }
    void flash(int x,int y,int c){
        for(int j=0;j<13;j++){
            bar(x+1-j*2/3,y+j-13,8,1,c);
            bar(x-8+j*2/3,y+12-j,8,1,c);
        }
        bar(x-8,y-2,16,4,c);
    }
    void optic(int radius,int c){
        for(int i=-radius;i<=radius;i++){
            int d=radius-Math.abs(i);
            bar(32+i,32-d,1,2*d+1,c);
        }
    }
    void skin(String kind,boolean lid){
        frame();
        plate(5,5,54,54,8,SNOW);
        // Common service gap, off-centre latch and serial cuts.
        bar(5,46,54,2,TI);bar(8,48,48,1,WHITE);
        bar(12,51,13,3,SLATE);bar(13,51,7,1,VOID);
        for(int i=0;i<3;i++)bar(43+3*i,51,2,3,EDGE);
        switch(kind){
            case "machine" -> {
                plate(12,11,40,29,5,TI);
                vents(16,16,32,3);bar(15,35,15,2,STEEL);bar(39,35,9,2,COPPER);
                for(int x:new int[]{8,53})bar(x,18,3,16,EDGE);
            }
            case "thermal" -> {
                plate(9,10,46,32,5,BRONZE);
                for(int k=0;k<4;k++){
                    int y=14+6*k;bar(13,y,38,5,VOID);
                    bar(14,y,36,3,COPPER);bar(15,y,31,1,SUN);
                }
                for(int x:new int[]{17,43})plate(x,8,5,36,1,TI);
                bar(27,49,10,7,COPPER);bar(27,50,10,2,GOLD);
            }
            case "logistics" -> {
                band(6,37,52,9);plate(14,9,36,26,5,TI);
                for(int i=0;i<2;i++)for(int x=-11;x<=11;x++)
                    bar(32+x,12+i*9+Math.abs(x)/2,1,5,i==0?HAZARD:SNOW);
            }
            case "chem" -> {
                plate(9,9,18,35,4,TEAL);sight(11,10,14,33,13);
                plate(30,14,25,26,4,TI);
                conduit(42,27,12,SEA);round(42,27,3,TEAL);
                bar(31,9,18,3,TEAL);bar(30,42,18,2,STEEL);
            }
            case "clean" -> {
                plate(10,9,44,34,7,NAVY);
                for(int x=0;x<5;x++)for(int y=0;y<4;y++)
                    bar(15+x*7,13+y*7,6,6,x+y==3?GLACIER:x+y<3?SEA:TEAL);
                bar(29,47,6,10,SEA);
            }
            case "dyson" -> {
                plate(12,10,40,34,5,TI);
                conduit(32,27,16,GOLD);round(32,27,6,BRONZE);round(32,27,3,SUN);
                for(int x:new int[]{7,53})bar(x,15,4,24,COPPER);
                bar(27,48,10,10,TI);bar(30,48,4,10,SEA);
            }
        }
        if(lid){
            int c=switch(kind){
                case "thermal","dyson" -> SUN;
                case "chem","clean" -> SEA;
                case "logistics" -> HAZARD;
                default -> STEEL;
            };
            plate(4,4,56,56,8,TI);plate(7,7,50,50,7,SNOW);
            plate(12,12,40,40,5,EDGE);
            if(kind.equals("logistics")){
                band(12,12,40,8);band(12,44,40,8);
                plate(11,21,42,22,3,TI);bar(17,29,30,5,SNOW);
                bar(21,29,22,2,VOID);
            }else if(kind.equals("thermal")||kind.equals("machine")){
                vents(14,15,36,6);
                for(int x:new int[]{7,52})bar(x,18,5,28,c);
            }else{
                conduit(32,32,20,c);optic(10,c);optic(6,NAVY);
                for(int y:new int[]{5,52})bar(30,y,5,7,c);
            }
        }
    }
    void panels()throws IOException{
        for(String kind:new String[]{"machine","chem","logistics","dyson","clean","thermal"}){
            skin(kind,false);save("panel_"+kind);
            skin(kind,true);save("lid_"+kind);
        }
        frame();vents(6,6,52,9);
        for(int x:new int[]{8,53})bar(x,4,3,56,SLATE);
        save("louver");
        begin(1);bar(0,0,64,64,VOID);
        for(int x=0;x<64;x+=16){
            plate(x+1,0,14,64,2,SLATE);bar(x+3,1,1,62,STEEL);
            bar(x+9,4,3,56,TI);
        }
        save("rib");
        begin(1);bar(0,0,64,64,TI);
        for(int y=0;y<64;y+=16)band(0,y+1,64,14);
        save("safety");
        frame();plate(5,5,54,54,5,SLATE);
        band(6,6,52,7);band(6,51,52,7);
        for(int x:new int[]{8,53})bar(x,18,3,28,WHITE);
        for(int x=0;x<=10;x++)bar(23+x,22,1,20,x<5?VOID:SNOW);
        for(int j=0;j<9;j++)bar(33+j,22+j,1,2*(10-j),SNOW);
        save("apron");
        frame();vents(13,7,38,9);
        for(int x:new int[]{7,50})plate(x,1,7,62,1,SNOW);
        for(int y=5;y<64;y+=12)plate(10,y,44,6,1,STEEL);
        save("climb");
        begin(1);bar(0,0,64,64,BRONZE);
        for(int y=0;y<64;y+=8){
            bar(0,y,64,1,VOID);bar(0,y+1,64,4,COPPER);
            bar(0,y+1,64,1,SUN);bar(12,y+1,12,1,GOLD);bar(47,y+2,5,3,BRONZE);
        }
        save("winding");
        begin(1);bar(0,0,64,64,SLATE);
        for(int y=0;y<64;y+=8)for(int x=(y&8)/2-8;x<64;x+=8){
            bar(x+1,y+7,5,1,EDGE);bar(x+1,y+2,5,5,VOID);
            bar(x+2,y+5,3,1,TI);
        }
        save("perforated");
        frame();optic(24,SNOW);optic(19,TI);optic(12,SUN);optic(5,VOID);save("mark");
        begin(1);bar(0,0,64,64,VOID);
        for(int y=0;y<64;y+=8)for(int x=0;x<64;x++){
            int j=(y+Math.abs(32-x)/5)%64;
            for(int d=0;d<6;d++)pixel(x,(j+d)%64,d==0?EDGE:d==5?INK:TI);
        }
        save("belt_rubber");
        glass();
    }
    void glass()throws IOException{
        sheet=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<64;y++)for(int x=0;x<64;x++){
            int u=Math.min(x,63-x),v=Math.min(y,63-y),d=Math.min(u,v);
            int color=0x1437cddc;
            if(x+y>=29&&x+y<=32 || x+y==36 || x+y==97)color=0x49baffff;
            if(d==2)color=0x9751dfe6;
            if(d==1)color=0xff000000|(x==1||y==1?STEEL:SLATE);
            if(d==0)color=0xff000000|TI;
            if(u+v<11)color=0xff000000|(u+v<8?TI:EDGE);
            if((u==3&&v<7)||(v==3&&u<7))color=0xff000000|GLACIER;
            if(d==1&&Math.max(u,v)>23)color=0xff000000|SEA;
            pixel(x,y,color);
        }
        ImageIO.write(sheet,"png",output.getParent().resolve("research_glass.png").toFile());
    }
    void plumbing()throws IOException{
        frame();plate(6,6,52,52,6,SNOW);
        sight(17,9,29,46,17);
        for(int x:new int[]{7,48}){
            plate(x,10,8,44,3,TEAL);
            for(int y:new int[]{12,46})plate(x-2,y,12,6,1,SLATE);
        }
        save("fluid_tank_detail");
        frame();plate(5,5,54,54,9,SNOW);conduit(32,32,25,SEA);
        round(32,32,13,SLATE);round(32,32,10,VOID);
        save("fluid_port");
        frame();plate(6,6,52,52,6,SNOW);plate(13,7,38,50,6,TI);
        for(int x:new int[]{7,52})bar(x,15,5,33,TEAL);
        arrow(32,29,true,GOLD);bar(29,35,7,14,GOLD);
        save("fluid_arrow");
    }
    void ports()throws IOException{
        String[] names={"energy_hatch","plant_power_inlet","grid_power_inlet","transit_power_inlet",
            "generator_bus","input_bus","output_bus","liquid_inlet","liquid_outlet","gas_inlet",
            "gas_outlet","item_hatch","service_panel"};
        for(int i=0;i<names.length;i++){
            boolean out=i==6||i==8||i==10;
            frame();plate(5,5,54,54,8,SNOW);
            if(i<5){
                // Power sockets retain the cable grade in the insulator and the count of contacts.
                int c=new int[]{COPPER,0x408fea,SEA,GAS,GOLD}[i];
                plate(9,9,46,42,9,BRONZE);plate(11,11,42,38,8,VOID);
                for(int y=18;y<=40;y+=6){
                    bar(9,y,7,3,SUN);bar(48,y,7,3,SUN);
                }
                flash(32,29,SUN);bar(18,9,28,4,c);
                bar(13,50,38,7,TI);
                for(int j=0;j<=i;j++)bar(29-i*3+6*j,51,5,5,c);
            }else if(i>=7&&i<=10){
                int c=i<9?SEA:GAS;
                conduit(32,32,26,c);arrow(32,32,out,out?GOLD:GLACIER);
                if(i<9){
                    for(int x:new int[]{16,45})bar(x,28,3,9,c);
                }else{
                    for(int x:new int[]{18,45})for(int y:new int[]{26,32,38})round(x,y,2,c);
                }
            }else if(i==12){
                plate(10,10,44,44,6,STEEL);plate(12,12,40,40,5,SNOW);
                for(int x:new int[]{15,48})for(int y:new int[]{16,46})bolt(x,y);
                vents(20,16,24,3);plate(20,37,24,8,2,TI);bar(24,40,16,2,SUN);
            }else{
                band(7,8,50,7);band(7,49,50,7);
                plate(9,16,46,32,4,VOID);
                for(int x:new int[]{12,48})bar(x,22,4,20,EDGE);
                if(i==11){
                    plate(19,21,26,21,3,STEEL);bar(19,26,26,4,VOID);bar(29,22,6,10,SUN);
                }else{
                    arrow(32,32,out,out?GOLD:SEA);
                }
            }
            save("port_"+names[i]);
        }
        for(int i=0;i<3;i++){
            int c=new int[]{SEA,GAS,SUN}[i];
            begin(1);
            for(int x=0;x<64;x++){
                int n=x%32;
                int color=n==0?VOID:n<4?TI:n<9?mix(c,TI,.36):n<12?WHITE:
                    n<15?mix(c,WHITE,.45):n<22?c:n<26?mix(c,TI,.54):mix(c,VOID,.26);
                bar(x,0,1,64,color);
            }
            for(int y:new int[]{1,56})plate(0,y,64,7,0,SLATE);
            save("tube_"+i);
        }
    }
    // Distinct silhouettes in the same 64px glass, including at the 16px mip.
    void readouts()throws IOException{
        for(String shape:new String[]{"flow","route","lab","power"}){
            for(boolean run:new boolean[]{false,true}){
                int count=run?8:1;
                begin(count);
                for(frame=0;frame<count;frame++){
                    boolean amber=shape.equals("power")||shape.equals("route");
                    int tint=run?(amber?SUN:SEA):0x506778;
                    int dim=run?(amber?BRONZE:TEAL):SLATE;
                    int lit=run?(amber?GOLD:GLACIER):EDGE;
                    int wave=4-Math.abs(4-frame);
                    bar(0,0,64,64,VOID);
                    plate(1,1,62,62,5,TI);plate(3,3,58,58,4,VOID);
                    for(int i=0;i<7;i++){
                        bar(7,8+8*i,50,1,TI);bar(8+8*i,7,1,50,TI);
                    }
                    switch(shape){
                        case "flow" -> {
                            for(int i=0;i<3;i++){
                                int x=9+16*i;
                                int y=20+i*5-2*(4-Math.abs(4-(frame+i*3)%8));
                                plate(x,8,14,48,4,dim);
                                bar(x+3,11,8,41,NAVY);bar(x+3,y,8,52-y,tint);
                                bar(x+3,y,8,4,lit);bar(x+4,11,2,40,lit);
                                bar(x+8,y+8,3,3,dim);
                            }
                        }
                        case "route" -> {
                            for(int i=0;i<2;i++)for(int dx=-19;dx<=19;dx++){
                                int y=10+i*18+Math.abs(dx)*2/3;
                                bar(32+dx,y,1,10,i==0&&wave>1?lit:tint);
                            }
                            for(int i=0;i<8;i++)
                                bar(9+i*6,53,4,3,i==frame?lit:dim);
                        }
                        case "lab" -> {
                            int radius=23;
                            for(int dx=-radius;dx<=radius;dx++){
                                int h=radius-Math.abs(dx)/2;
                                int x=32+dx;
                                bar(x,32-h,1,2*h,dx<0?dim:tint);
                                bar(x,9+Math.abs(dx)/2,1,23-Math.abs(dx),lit);
                                bar(x,32-Math.abs(dx)/2-2,1,3,VOID);
                                bar(x,10+Math.abs(dx)/2,1,3,tint);
                            }
                            bar(30,32,4,24,VOID);
                            for(int i=0;i<4;i++){
                                int y=49-((i*4+frame*2)%16);
                                bar(12,y-8,4,2,lit);bar(48,y-8,4,2,lit);
                            }
                        }
                        case "power" -> {
                            conduit(32,32,25,tint);flash(32,32,lit);
                            for(int x:new int[]{7,54})bar(x,25-wave,3,14+wave*2,lit);
                        }
                    }
                }
                save("display_"+shape+(run?"":"_idle"));
            }
        }
    }
    void signal()throws IOException{
        String[] keys={"0","1","2","3","4","heat","heat_idle"};
        for(int type=0;type<keys.length;type++){
            boolean hot=type>=5,run=type==4||type==5;
            int peak=new int[]{SLATE,0x557279,HAZARD,0xff5337,SEA,SUN,0x65737c}[type];
            String id=keys[type];
            for(boolean strip:new boolean[]{true,false}){
                if(strip&&type==6)continue;
                int count=run?8:1;
                begin(count);
                for(frame=0;frame<count;frame++){
                    // A single wave crossing the light pipe, no full-frame flash on the wrap.
                    int crest=4-Math.abs(4-frame);
                    int tint=run?mix(peak,WHITE,crest*.115):peak;
                    int low=mix(peak,VOID,run?.58:.32);
                    bar(0,0,64,64,VOID);
                    if(strip){
                        bar(0,5,64,54,low);
                        for(int i=0;i<8;i++){
                            int phase=Math.floorMod(frame-i,8);
                            int color=run&&phase==0?WHITE:run&&phase==1?tint:
                                    run?peak:type==3&&(i==3||i==4)?TI:tint;
                            bar(i*8,8,7,46,color);
                            bar(i*8,9,7,10,mix(color,WHITE,run?.6:.12));
                        }
                        continue;
                    }
                    plate(1,1,62,62,6,TI);
                    plate(3,3,58,58,5,VOID);
                    for(int i=0;i<6;i++){
                        bar(9,9+9*i,46,1,TI);bar(9+9*i,9,1,46,TI);
                    }
                    for(int x:new int[]{6,52})for(int y:new int[]{6,50}){
                        bar(x,y,6,7,tint);bar(x,y+1,6,2,low);
                    }
                    if(type==2||type==3){
                        if(type==2){
                            bar(21,18,8,28,peak);bar(35,18,8,28,peak);
                        }else for(int i=0;i<25;i++){
                            bar(i+16,i+20,8,5,peak);bar(i+16,44-i,8,5,peak);
                        }
                    }else if(hot){
                        for(int i=0;i<3;i++)for(int j=0;j<26;j++){
                            int offset=(j+frame*2+i*4)%16;
                            int x=17+12*i+Math.abs(offset-8)/2;
                            bar(x-2,17+j,9,1,run?BRONZE:SLATE);bar(x,17+j,5,1,tint);
                        }
                        bar(14,45,36,4,peak);
                    }else{
                        optic(22,low);optic(19,tint);optic(14,VOID);
                        optic(8+crest,low);optic(6+crest,tint);optic(3+crest,run?WHITE:low);
                        for(int i=0;i<8;i++)bar(9+6*i,55,4,2,run&&i==frame?WHITE:low);
                    }
                }
                save((strip?"state_":"display_")+id);
            }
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
        art.panels();art.ports();art.plumbing();art.signal();art.readouts();art.mineral();
    }
}
