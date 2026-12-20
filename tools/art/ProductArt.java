import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/**
 * Original icons for the orbital freight workshop. A dark key line keeps silhouettes legible
 * on pale storage slots. The same copper, turquoise, amber and ice finishes recur on the machines.
 * Usage: java ProductArt.java <resource-root> [contact-sheet.png]
 */
public final class ProductArt {
    private static final int LINE=0x101c2b, DARK=0x1d3246, SHADOW=0x30495a, STEEL=0x527286,
        RIM=0x90b4bd, SHELL=0xc2d5d4, WHITE=0xf2f4da, COPPER=0xc95828, ORANGE=0xf38632,
        YELLOW=0xffce63, SEA=0x146c79, MINT=0x32dfc4, ICE=0xb0fff2, BLUE=0x428ed1,
        IRIS=0x655fc1, LILAC=0xc4adfe, CHERRY=0xbd3747, ROSE=0xff7469, OLIVE=0x87ab67;
    private BufferedImage canvas;
    private Graphics2D pen;
    private final Map<String,BufferedImage> icons=new LinkedHashMap<>();
    private final Path folder;
    private ProductArt(Path folder){this.folder=folder;}
    private static int tone(int rgb,double a){
        int out=0;
        for(int i=0;i<=16;i+=8)out|=Math.clamp((int)Math.round(((rgb>>i)&255)*a),0,255)<<i;
        return out;
    }
    private static int mix(int a,int b,double fraction){
        int out=0;
        for(int i=0;i<=16;i+=8)out|=Math.clamp((int)Math.round(((a>>i)&255)*(1-fraction)+((b>>i)&255)*fraction),0,255)<<i;
        return out;
    }
    private void begin(int width,int height){
        if(pen!=null)pen.dispose();
        canvas=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        pen=canvas.createGraphics();
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
        pen.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        pen.setStroke(new BasicStroke(1f,BasicStroke.CAP_SQUARE,BasicStroke.JOIN_MITER));
    }
    private void icon(){begin(64,64);}
    private void save(String name)throws IOException{
        var target=folder.resolve(name+".png");
        Files.createDirectories(target.getParent());
        ImageIO.write(canvas,"png",target.toFile());
    }
    private void finish(String name)throws IOException{
        if(icons.putIfAbsent(name,canvas)!=null)throw new IllegalArgumentException(name);
        save("item/"+name);
    }
    private void color(int c){pen.setColor(new Color(c));}
    private void rect(int c,int x,int y,int w,int h){color(c);pen.fillRect(x,y,w,h);}
    private void oval(int c,int x,int y,int w,int h){color(c);pen.fillOval(x,y,w,h);}
    private void poly(int c,int... xy){
        color(c);Polygon shape=new Polygon();
        for(int i=0;i<xy.length;i+=2)shape.addPoint(xy[i],xy[i+1]);
        pen.fillPolygon(shape);
    }
    private void line(int c,int width,int... path){
        color(c);pen.setStroke(new BasicStroke(width,BasicStroke.CAP_SQUARE,BasicStroke.JOIN_BEVEL));
        for(int i=2;i<path.length;i+=2)pen.drawLine(path[i-2],path[i-1],path[i],path[i+1]);
    }
    private void plate(int x,int y,int w,int h,int c,int rim){
        rect(LINE,x,y,w,h);rect(tone(c,.66),x+rim,y+rim,w-rim*2,h-rim*2);
        rect(c,x+rim,y+rim,w-3*rim,h-3*rim);
        rect(mix(c,WHITE,.54),x+rim,y+rim,w-rim*2,rim);
        rect(mix(c,WHITE,.22),x+rim,y+rim,rim,h-rim*2);
    }
    private void light(int x,int y,int c){
        rect(LINE,x-2,y-2,11,8);rect(c,x,y,7,4);rect(WHITE,x+1,y,3,2);
    }
    private void rivet(int x,int y){
        rect(LINE,x-2,y-2,5,5);rect(RIM,x-1,y-1,3,3);rect(WHITE,x-1,y-1,2,1);
    }
    private void lens(int x,int y,int r,int c){
        oval(LINE,x-r,y-r,2*r,2*r);
        oval(STEEL,x-r+3,y-r+3,2*r-6,2*r-6);
        oval(DARK,x-r+5,y-r+5,2*r-10,2*r-10);
        oval(tone(c,.55),x-r+7,y-r+7,2*r-14,2*r-14);
        oval(c,x-r+8,y-r+8,2*r-19,2*r-19);
        oval(mix(c,WHITE,.75),x-5,y-5,5,5);
    }
    private void pebble(int x,int y,int size,int color,int seed){
        var rng=new Random(seed);
        int[] xs=new int[8],ys=new int[8];
        for(int i=0;i<8;i++){
            double angle=(i+.22)*Math.PI/4;
            double radius=(.75+rng.nextDouble()*.24)*size;
            xs[i]=x+(int)Math.round(Math.cos(angle)*radius);
            ys[i]=y+(int)Math.round(Math.sin(angle)*radius*.84);
        }
        color(LINE);pen.fillPolygon(xs,ys,8);
        for(int i=0;i<8;i++){
            xs[i]+=Integer.signum(x-xs[i])*2;
            ys[i]+=Integer.signum(y-ys[i])*2;
        }
        for(int i=0;i<8;i++){
            int j=(i+1)%8;
            int side=tone(color,new double[]{.6,.72,.82,1.0,1.35,1.2,.96,.73}[i]);
            poly(side,x-3,y-3,xs[i],ys[i],xs[j],ys[j]);
        }
        poly(mix(color,WHITE,.38),xs[4],ys[4],xs[5],ys[5],x+size/4,y-size/3,x-3,y-3);
    }
    private void shard(int x,int y,int w,int h,int c){
        poly(LINE,x-w,y-h+7,x+1,y-h-3,x+w,y-h+5,x+w,y-4,x+1,y+2,x-w,y-3);
        poly(c,x-w+2,y-h+8,x,y-h,x+w-2,y-h+6,x+w-2,y-5,x,y,x-w+2,y-5);
        poly(tone(c,.56),x+1,y-h+11,x+w-2,y-h+6,x+w-2,y-4,x+1,y-1);
        poly(mix(c,WHITE,.43),x-w+2,y-h+8,x,y-h,x+w-2,y-h+6,x,y-h+11);
        line(mix(c,WHITE,.75),2,x-w+4,y-h+10,x-w+4,y-7);
    }
    private void aggregate(String id,int base,int fleck,int form)throws IOException{
        icon();
        Random r=new Random(id.hashCode());
        if(form==0||form==1){
            pebble(32,33,31,base,id.hashCode());
            if(form==0){
                for(int k=0;k<3;k++){
                    int y=19+k*9;
                    line(LINE,6,13,y+6,23,y+2,40,y+6,50,y+1);
                    line(k==1?fleck:tone(fleck,.72),3,13,y+6,23,y+2,40,y+6,50,y+1);
                }
                rect(WHITE,22,21,4,2);
            }else{
                pebble(19,44,14,tone(base,.84),3);
                pebble(44,41,14,base,5);
                for(int i=0;i<20;i++){
                    int x=17+r.nextInt(32),y=18+r.nextInt(29);
                    int size=i%4+2;
                    rect(i%2==1?fleck:tone(fleck,.68),x,y,size,size);
                    rect(mix(fleck,WHITE,.47),x,y,size,1);
                }
            }
        }else if(form==2){
            for(int j=0;j<3;j++)for(int i=0;i<=j;i++)
                pebble(32-j*10+i*20+(j==2?-1:0),20+j*13,14,i==j?fleck:base,r.nextInt());
        }else{
            poly(LINE,3,47,19,25,31,16,43,23,61,44,54,52,20,55,4,51);
            poly(tone(base,.68),6,47,19,27,31,19,42,26,58,44,52,49,19,52,6,49);
            poly(base,7,46,24,24,31,19,46,32,37,43,18,48);
            poly(mix(fleck,WHITE,.27),17,36,24,24,31,19,39,27,32,26,23,36);
            for(int i=0;i<62;i++){
                int y=24+r.nextInt(25),x=32+r.nextInt((y-14)*4/3)-(y-14)*2/3;
                rect(i%4==0?fleck:tone(base,.56+r.nextDouble()*.75),x,y,2+r.nextInt(3),2);
            }
            rect(LINE,5,54,6,3);rect(fleck,6,54,3,2);
            rect(LINE,50,53,9,4);rect(base,51,53,6,2);
        }
        finish(id);
    }
    private void ore()throws IOException{
        aggregate("banded_ore",0x954b39,0xf49462,0);
        aggregate("nickel_sulfide",0x537361,0xbed66d,1);
        aggregate("oil_shale",0x2a3846,0x8295a4,0);
        aggregate("gold_gravel",0x865b39,0xffcd51,1);
        aggregate("coke",0x283643,0x405b6b,2);
        aggregate("sponge_silicon",0x68798f,0xacc5ce,1);
        aggregate("nickel_oxide",0x66854e,0xbacc78,3);
        aggregate("titaniferous_sand",0x634d70,0xc2a2e6,3);
        aggregate("mixed_tailings",0x716252,0xcc8c4d,2);
        aggregate("leach_residue",0x803e2d,0xbabc52,3);
        aggregate("washed_sand",0xceb78d,0xffedc1,3);
        aggregate("polyethylene",0xadc5cf,0xeff5db,2);
        icon();
        pebble(32,41,28,0x43516d,247);
        shard(23,44,10,28,IRIS);shard(39,48,12,41,0x8d64e6);
        shard(17,51,7,18,MINT);shard(47,50,7,22,0xdb85c8);
        finish("prism_schist");
        icon();
        shard(21,53,11,35,0x29b9be);shard(38,46,12,38,0xc760d3);
        shard(40,57,8,23,LILAC);line(WHITE,2,12,17,24,17);line(WHITE,2,18,11,18,23);
        finish("birefringent_grain");
        icon();
        poly(LINE,6,46,10,25,37,10,53,14,58,33,31,55);
        poly(0x7f9777,9,44,13,27,37,13,50,16,55,32,30,52);
        poly(0xcaddab,13,27,37,13,50,16,29,34);
        poly(0x526f5d,30,34,50,16,55,32,30,52);
        line(WHITE,3,14,28,28,33,46,18);line(OLIVE,2,15,38,24,42);
        finish("nickel_ingot");
        icon();
        for(int k=0;k<3;k++){
            int y=30-k*8;
            poly(LINE,4,y+12,33,y-3,59,y+9,59,y+15,31,y+29,4,y+18);
            poly(tone(STEEL,1+k*.25),7,y+13,32,y,56,y+10,56,y+13,31,y+25,7,y+16);
            poly(k==2?0x878cf0:0x586aa1,7,y+13,32,y,56,y+10,31,y+22);
        }
        line(ICE,3,11,27,32,16,51,24);line(LILAC,3,24,30,41,21);
        finish("pure_silicon");
        icon();oval(LINE,8,31,49,25);oval(0x353146,11,34,43,18);
        poly(LINE,15,43,16,27,29,8,38,18,50,35,47,46,31,51);
        poly(0x403550,18,41,19,28,29,14,35,21,46,35,43,44,31,47);
        poly(0x796279,20,40,20,29,29,16,24,34);
        line(0xcfafc3,2,21,32,24,26);oval(STEEL,16,45,9,3);finish("pitch");
    }
    private void concentrates()throws IOException{
        String[] kinds={"iron","copper","nickel","titanium"};
        int[] colors={0xee935a,0x3ad7bc,0xb7d16e,0xbb92fa};
        for(int t=0;t<4;t++){
            icon();int c=colors[t];
            poly(LINE,9,24,55,24,51,54,40,59,23,59,13,54);
            poly(STEEL,12,25,52,25,48,51,39,56,24,56,16,51);
            rect(SHADOW,33,31,12,23);rect(RIM,18,32,4,19);
            oval(LINE,7,15,50,23);oval(RIM,10,17,44,17);
            oval(DARK,13,18,38,14);
            for(int j=0;j<3;j++)for(int i=0;i<=j;i++){
                pebble(32-j*7+i*14,13+j*6,9,tone(c,.8+(i%2)*.23),112*j+i);
            }
            rect(LINE,14,36,36,13);rect(c,15,38,34,9);
            for(int i=0;i<=t;i++)rect(LINE,30-t*4+i*8,39,4,7);
            finish(kinds[t]+"_concentrate");
        }
    }
    private void vessel(int x,int y,int w,int h,int c,int band){
        rect(LINE,x,y+5,w,h-10);oval(LINE,x,y,w,12);oval(LINE,x,y+h-12,w,12);
        rect(c,x+3,y+6,w-6,h-12);oval(c,x+3,y+h-13,w-6,10);
        rect(tone(c,.58),x+w-10,y+7,7,h-15);
        rect(mix(c,WHITE,.45),x+6,y+6,4,h-14);
        for(int i:new int[]{y+10,y+h-13}){
            rect(LINE,x-1,i,w+2,6);rect(band,x+1,i+1,w-2,3);rect(WHITE,x+5,i+1,w/4,2);
        }
        oval(LINE,x,y,w,12);oval(RIM,x+3,y+2,w-6,8);oval(DARK,x+7,y+3,w-14,6);
    }
    private void canisters()throws IOException{
        icon();vessel(12,6,40,52,0x306987,MINT);
        poly(LINE,23,33,32,22,41,33,41,38,35,44,28,43,23,39);
        poly(MINT,26,34,32,26,38,34,38,38,34,41,29,40,26,38);
        rect(WHITE,29,32,3,5);rect(ORANGE,18,10,7,3);
        finish("liquid_drum");
        icon();plate(23,5,18,18,STEEL,2);plate(17,5,30,7,ORANGE,2);
        vessel(16,15,32,45,IRIS,LILAC);rect(LINE,25,30,14,14);
        for(int i=0;i<3;i++)line(ICE,2,28,32+i*4,35,32+i*4);
        finish("gas_cylinder");
        for(int k=0;k<4;k++){
            String[] names={"contact_bed","polymer_catalyst","cracking_catalyst","spent_catalyst"};
            int c=new int[]{YELLOW,MINT,0xfa7752,0x84685d}[k];
            icon();plate(10,12,44,41,STEEL,3);
            rect(LINE,15,17,34,32);
            if(k==0)for(int i=0;i<5;i++){
                rect(COPPER,17+i*6,17,4,32);rect(YELLOW,17+i*6,18,2,28);
                for(int j=0;j<4;j++)rect(DARK,17+i*6,20+j*7,4,2);
            }else for(int i=0;i<4;i++)for(int j=0;j<4;j++){
                int x=17+i*8,y=18+j*8;
                if(k==1){rect(SEA,x,y,6,6);rect(MINT,x,y,4,4);}
                else {oval(tone(c,.65),x,y,6,6);oval(c,x,y,5,4);}
            }
            plate(7,6,50,12,c,2);plate(7,46,50,12,c,2);
            for(int i:new int[]{13,50}){rivet(i,12);rivet(i,51);}
            if(k==3){line(LINE,8,22,22,41,41);line(ROSE,4,22,22,41,41);line(ROSE,4,22,41,41,22);}
            finish(names[k]);
        }
        for(int k=0;k<3;k++){
            String[] names={"fuel_pellet","fusion_pellet","recovery_pellet"};
            int c=new int[]{ORANGE,LILAC,MINT}[k];
            icon();
            for(int i=0;i<3;i++){
                int x=7+15*i,y=9+Math.abs(i-1)*9;
                plate(x,y,19,38,STEEL,3);rect(c,x+4,y+10,11,18);rect(mix(c,WHITE,.74),x+6,y+11,3,14);
                rect(DARK,x+4,y+5,11,5);rect(SHELL,x+4,y+28,11,4);
                rect(YELLOW,x+5,y+2,8,3);
            }
            if(k==1){oval(LINE,23,18,19,20);oval(IRIS,26,21,13,14);oval(WHITE,29,24,6,7);}
            if(k==2){rect(WHITE,24,24,17,5);rect(WHITE,30,18,5,17);}
            finish(names[k]);
        }
        icon();plate(8,6,48,52,STEEL,3);rect(DARK,14,12,36,40);
        for(int i=0;i<5;i++){
            line(OLIVE,3,16,13+9*i,49,13+9*i);
            line(0xd9e0a4,2,17+7*i,12,17+7*i,51);
        }
        for(int y:new int[]{9,52})rect(0xcaddab,10,y,44,3);
        finish("nickel_mesh");
        icon();for(int i=2;i>=0;i--){
            oval(LINE,6,8+5*i,52,36);oval(i==0?0x474957:DARK,9,11+5*i,46,30);
            oval(LINE,19,15+5*i,26,18);
        }
        oval(SHELL,20,19,24,16);oval(DARK,23,23,18,11);
        poly(LINE,11,31,26,44,56,46,57,58,26,56,14,47);poly(ORANGE,14,38,26,46,53,49,54,55,28,53);
        finish("insulating_tape");
        icon();plate(9,8,46,48,0xa15637,3);
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            int x=13+13*i,y=13+13*j;plate(x,y,12,12,(i+j)%2==1?0xb16c49:0xd18953,1);
        }
        line(YELLOW,2,12,52,51,52);finish("thermal_tile");
    }
    private void ring(int r,int c,int core){
        oval(LINE,32-r,32-r,r*2,r*2);
        oval(tone(c,.6),35-r,35-r,2*r-6,2*r-6);
        oval(c,35-r,35-r,2*r-10,2*r-10);
        int hole=(int)(r*.58);
        oval(LINE,32-hole,32-hole,hole*2,hole*2);
        oval(core,35-hole,35-hole,hole*2-6,hole*2-6);
        for(int i=0;i<8;i++){
            double theta=i*Math.PI/4;
            rivet(31+(int)Math.round(Math.cos(theta)*(r-6)),31+(int)Math.round(Math.sin(theta)*(r-6)));
        }
    }
    private void equipment()throws IOException{
        icon();ring(26,RIM,STEEL);lens(32,32,13,MINT);finish("sealed_bearing");
        icon();ring(26,COPPER,DARK);oval(ORANGE,16,16,32,32);oval(LINE,20,20,24,24);
        oval(SEA,23,23,18,18);finish("process_seal");
        icon();ring(28,STEEL,DARK);
        for(int i=0;i<6;i++){
            pen.rotate(Math.PI/3,32,32);
            poly(MINT,32,31,33,19,39,16,45,20,38,30);line(ICE,1,34,25,37,19,41,18);
        }
        lens(32,32,11,ORANGE);finish("pump_rotor");
        icon();plate(4,19,56,26,STEEL,3);
        for(int x:new int[]{7,39})plate(x,11,18,42,SHELL,3);
        for(int i=0;i<3;i++)plate(21+6*i,15,9,34,DARK,2);
        line(MINT,2,12,21,12,39);line(MINT,2,46,21,46,39);finish("vacuum_joint");
        icon();vessel(15,6,34,52,STEEL,ORANGE);
        for(int i=0;i<4;i++){rect(LINE,10,21+5*i,44,5);rect(RIM,12,21+5*i,39,3);}
        rect(ORANGE,26,20,7,20);rect(YELLOW,27,21,2,18);finish("heat_exchanger");
        icon();plate(13,12,38,39,DARK,3);plate(18,6,28,13,SHELL,3);
        for(int k=0;k<3;k++){
            int x=8+18*k;
            plate(x,31,14,26,RIM,2);rect(MINT,x+3,41,8,6);
        }
        plate(6,23,52,13,STEEL,3);rect(SHELL,9,26,45,3);finish("sealed_manifold");
        icon();plate(5,25,54,21,RIM,3);
        for(int i=0;i<3;i++){
            int x=13+18*i;
            plate(x-6,16,13,38,STEEL,2);oval(LINE,x-8,10,17,17);
            oval(i==1?ORANGE:CHERRY,x-6,12,13,13);line(SHELL,2,x-3,21,x+3,16);
            rect(i==1?ORANGE:ROSE,x-3,42,7,4);
        }
        finish("valve_bank");
        for(int k=0;k<4;k++){
            String[] id={"reduction_nozzle","magnetic_nozzle","fuel_injector","pulse_head"};
            int c=new int[]{COPPER,IRIS,ORANGE,MINT}[k];
            icon();
            plate(16,5,32,12,STEEL,2);plate(20,15,24,21,RIM,3);
            if(k==2){
                rect(LINE,26,27,12,32);rect(SHELL,29,36,5,21);
                plate(16,20,32,20,c,3);plate(21,37,22,9,STEEL,2);
                line(LINE,8,41,21,52,21,52,12);line(ORANGE,4,41,21,52,21,52,12);
            }else {
                int inset=k==3?9:0;
                poly(LINE,20,22,44,22,57-inset,52,7+inset,52);
                poly(STEEL,22,25,42,25,52-inset,50,12+inset,50);
                poly(RIM,22,27,29,27,25,47,15+inset,47);
                for(int i=0;i<=k;i++){
                    int w=34+(k==3?0:i*5);
                    plate(32-w/2,17+i*7,w,8,c,2);
                }
                oval(LINE,7+inset,43,50-2*inset,16);oval(c,11+inset,46,42-2*inset,10);
                oval(k==0?DARK:ICE,17+inset,48,30-2*inset,6);
            }
            finish(id[k]);
        }
        icon();plate(17,6,30,19,STEEL,3);rect(LINE,12,18,40,7);
        lens(32,35,24,RIM);lens(32,35,19,MINT);
        rect(ICE,23,29,7,4);rect(ORANGE,41,48,8,4);finish("sensor_head");
        icon();plate(7,21,50,23,STEEL,3);
        plate(12,26,18,31,SHELL,3);plate(34,26,18,31,SHELL,3);
        lens(32,23,20,ORANGE);line(LINE,3,31,24,37,17);
        rect(SEA,17,46,8,5);rect(SEA,39,46,8,5);finish("regulator");
        icon();plate(7,10,50,45,SHELL,3);
        for(int i=0;i<3;i++){
            int y=16+11*i;plate(10,y,44,10,DARK,2);
            rect(i==1?ORANGE:MINT,14,y+3,5,4);rect(STEEL,24,y+3,22,3);
        }
        rect(ORANGE,12,48,38,3);finish("control_rack");
        icon();plate(19,6,26,18,STEEL,3);rect(LINE,25,12,14,6);
        plate(6,15,52,41,COPPER,3);plate(7,16,50,17,ORANGE,3);
        plate(14,27,9,13,SHELL,2);plate(41,27,9,13,SHELL,2);
        rect(WHITE,23,39,18,5);rect(WHITE,30,33,5,17);finish("service_kit");
        icon();plate(9,9,46,48,STEEL,3);
        for(int i=0;i<4;i++)plate(12+i*10,14,10,38,SEA,2);
        for(int i=0;i<2;i++)plate(15+i*24,4,11,10,YELLOW,2);
        poly(LINE,32,11,43,11,36,26,46,26,26,54,30,36,19,36);
        poly(YELLOW,33,16,38,16,31,29,40,29,30,44,34,33,24,33);finish("flight_cell");
    }
    private void rail(int x,int y,int w,int h,int color){
        plate(x,y,w,h,STEEL,2);
        rect(color,x+2,y+3,w-5,3);
        for(int i=x+5;i<x+w-5;i+=12)rect(DARK,i,y+7,6,Math.max(2,h-10));
    }
    private void ship()throws IOException{
        icon();rail(5,14,54,13,SHELL);rail(5,39,54,13,SHELL);
        for(int i=0;i<3;i++) {
            int x=9+i*15;
            line(LINE,9,x,25,x+12,40);line(ORANGE,4,x,25,x+12,40);
        }
        finish("structural_rib");
        icon();plate(7,9,50,46,DARK,3);
        for(int j=0;j<3;j++)for(int i=0;i<4;i++){
            int x=12+i*10,y=14+j*13;
            rect(i==1?0x366e9f:0x34567d,x,y,9,12);
            rect(0x77c1df,x,y,9,2);rect(0x274459,x,y+8,9,2);
        }
        rect(WHITE,29,11,4,41);rect(ORANGE,52,12,3,40);finish("radiator_panel");
        icon();poly(LINE,5,14,31,5,59,14,54,39,31,60,10,40);
        poly(STEEL,9,16,31,9,55,16,51,37,31,56,13,38);
        for(int j=0;j<3;j++)for(int i=0;i<3-j;i++){
            int x=14+j*6+i*12,y=18+j*11;
            plate(x,y,12,12,j==0?COPPER:j==1?ORANGE:YELLOW,1);
        }
        line(SHELL,3,14,14,31,9,49,15);finish("heat_shield");
        icon();
        for(int i:new int[]{7,44}){
            plate(i+1,6,11,49,SHELL,2);
            for(int y:new int[]{8,43})plate(i-3,y,19,13,ORANGE,2);
        }
        line(LINE,11,14,17,50,46);line(STEEL,6,14,17,50,46);
        line(LINE,11,50,17,14,46);line(RIM,6,50,17,14,46);
        plate(24,24,16,16,DARK,2);light(28,30,MINT);finish("cargo_brace");
        icon();ring(28,ORANGE,DARK);
        for(int t=0;t<4;t++){
            pen.rotate(Math.PI/2,32,32);
            plate(22,6,20,12,SHELL,2);rect(DARK,26,10,12,4);
        }
        lens(32,32,13,YELLOW);finish("cargo_carousel");
        icon();vessel(7,13,22,41,SHELL,MINT);vessel(35,13,22,41,SHELL,MINT);
        plate(13,5,38,12,STEEL,3);plate(23,14,18,45,DARK,3);
        for(int i=0;i<3;i++)rect(i==2?ORANGE:MINT,27,31+i*7,10,4);
        finish("propellant_tank");
        icon();
        for(int i:new int[]{5,42}){
            plate(i,11,17,40,SHELL,3);rect(ORANGE,i+3,15,11,6);
            plate(i-1,41,19,14,STEEL,2);light(i+5,49,MINT);
        }
        plate(17,17,30,28,DARK,3);plate(21,21,22,17,SEA,2);
        rect(MINT,25,26,14,5);rect(ICE,28,26,8,2);finish("attitude_pack");
        icon();rail(4,36,56,15,SHELL);rail(6,15,52,13,ORANGE);
        for(int i:new int[]{7,44})plate(i,11,12,45,RIM,2);
        plate(20,23,24,20,DARK,3);light(28,30,ORANGE);finish("launch_cradle");
        icon();poly(LINE,5,41,22,12,42,12,59,41,52,53,12,53);
        poly(STEEL,9,40,23,15,40,15,55,40,50,50,14,50);
        poly(WHITE,12,37,23,16,38,16,47,37);
        for(int i:new int[]{14,41}){
            plate(i,22,9,26,ORANGE,2);rivet(i+4,31);
        }
        plate(23,6,18,52,STEEL,3);rect(SHELL,28,11,7,40);finish("keel_section");
        icon();plate(6,12,52,41,SHELL,3);plate(12,16,40,34,STEEL,2);
        plate(15,19,34,19,DARK,3);line(MINT,2,19,29,24,29,27,24,33,33,37,27,44,27);
        for(int i=0;i<3;i++)light(15+i*13,41,i==2?ORANGE:MINT);
        for(int x:new int[]{9,49})rect(ORANGE,x,8,7,16);
        finish("avionics_bay");
        icon();plate(5,19,54,19,STEEL,3);
        for(int i:new int[]{6,35}){
            plate(i+3,6,17,23,SHELL,2);
            rect(ORANGE,i+5,12,13,6);
            poly(LINE,i+5,22,i+18,22,i+25,48,i-2,48);
            poly(RIM,i+7,25,i+16,25,i+20,46,i+2,46);
            for(int k=0;k<3;k++)rect(STEEL,i+3,29+5*k,18,3);
            oval(LINE,i-2,41,27,17);oval(SEA,i+1,44,21,11);oval(ICE,i+6,46,11,6);
        }
        finish("thruster_pair");
    }
    private void chest(int color,int accent,int form){
        poly(LINE,6,16,20,6,27,6,29,12,35,12,39,6,46,6,58,15,61,30,50,34,50,56,14,56,14,34,3,30);
        poly(color,9,17,22,9,29,16,35,16,43,9,55,17,57,28,47,31,47,53,17,53,17,31,6,28);
        rect(tone(color,.64),18,37,28,14);rect(DARK,15,45,34,7);
        for(int x:new int[]{10,43}){
            plate(x-3,12,18,16,color,2);rect(accent,x-2,17,16,5);
        }
        if(form==0){
            poly(DARK,20,12,31,19,43,12,41,24,32,31,23,25);
            rect(accent,24,33,16,5);
        }else if(form==1){
            for(int i=0;i<3;i++)line(DARK,2,20,22+7*i,31,26+7*i,44,21+7*i);
            rect(accent,29,16,5,27);
        }else{
            plate(21,17,22,24,DARK,3);light(28,22,MINT);rect(accent,26,31,12,5);
            for(int x:new int[]{18,37})plate(x,41,9,13,STEEL,2);
        }
    }
    private void gear()throws IOException{
        icon();chest(STEEL,MINT,0);finish("sealed_liner");
        icon();chest(COPPER,YELLOW,1);finish("thermal_jacket");
        icon();chest(SHELL,ORANGE,2);finish("eva_chest");
        icon();poly(LINE,7,17,19,6,45,6,57,17,57,46,45,57,18,57,7,46);
        poly(SHELL,10,18,20,9,44,9,54,18,54,45,43,54,19,54,10,45);
        poly(STEEL,11,32,54,32,54,44,43,54,20,54,11,44);
        plate(4,21,12,25,ORANGE,2);plate(48,21,12,25,ORANGE,2);
        plate(12,18,40,23,DARK,3);rect(SEA,16,21,32,15);
        poly(MINT,16,22,41,22,30,30,16,35);rect(ICE,19,22,14,3);
        rect(WHITE,22,11,19,3);plate(19,40,26,14,SHELL,2);
        for(int i=0;i<4;i++)rect(DARK,23+i*5,44,3,6);
        finish("eva_helmet");
        icon();plate(10,8,44,20,SHELL,3);plate(8,9,48,10,DARK,2);plate(26,9,12,12,ORANGE,2);
        for(int x:new int[]{10,35}){
            plate(x,19,19,38,SHELL,3);plate(x-1,34,21,14,STEEL,3);
            rect(ORANGE,x+3,39,13,5);rect(DARK,x+5,51,10,3);
        }
        finish("eva_legs");
        icon();
        for(int x:new int[]{5,34}){
            plate(x+4,10,20,35,SHELL,3);rect(ORANGE,x+6,17,16,7);
            plate(x,35,25,21,RIM,3);rect(DARK,x+1,47,23,7);
            rect(MINT,x+6,48,14,3);
        }
        finish("eva_boots");
        icon();plate(6,20,52,26,STEEL,3);
        for(int i=0;i<5;i++){
            int x=8+i*10;
            plate(x,i<3?16:11,9,i<3?33:38,DARK,2);
            rect(i==0||i==4?ORANGE:MINT,x+2,31,5,11);
        }
        finish("magnetic_sole");
        icon();pen.rotate(-Math.PI/4,32,32);
        plate(5,21,49,23,SHELL,3);plate(12,34,13,24,DARK,2);
        plate(9,26,34,12,IRIS,2);rect(ICE,17,30,20,3);
        plate(40,18,15,27,STEEL,2);plate(51,23,12,17,ORANGE,2);
        rect(MINT,55,27,7,8);plate(14,12,23,12,DARK,3);light(23,16,MINT);
        pen.setTransform(new java.awt.geom.AffineTransform());
        finish("extractor_mk3");
    }
    private void tile(int x,int y,int w,int h,int c){
        rect(c,x*4,y*4,w*4,h*4);
    }
    private void sidePanel(int x,int y,int w,int h,int c){
        tile(x,y,w,h,c);
        rect(tone(c,.58),x*4,y*4,2,h*4);
        rect(tone(c,.78),(x+w)*4-3,y*4,3,h*4);
        rect(mix(c,WHITE,.52),x*4+2,y*4,w*4-4,2);
        rect(DARK,x*4,(y+h)*4-3,w*4,3);
    }
    private void armor()throws IOException{
        for(int layer=1;layer<=2;layer++){
            begin(256,128);
            if(layer==1){
                sidePanel(8,0,8,8,SHELL);sidePanel(16,0,8,8,STEEL);
                for(int i=0;i<4;i++){
                    int x=i*8;
                    sidePanel(x,8,8,8,SHELL);
                    tile(x,14,8,2,STEEL);tile(x,15,8,1,DARK);
                    if(i==0||i==2){
                        tile(x+1,10,6,4,STEEL);tile(x+2,10,4,4,ORANGE);
                        tile(x+3,11,2,2,YELLOW);tile(x+3,14,2,1,MINT);
                    }
                }
                tile(8,10,8,4,DARK);tile(8,10,8,3,SEA);
                rect(MINT,32,40,32,4);rect(ICE,35,41,9,2);
                line(MINT,2,35,48,42,43);line(MINT,2,42,48,49,43);
                tile(9,14,6,1,WHITE);tile(11,14,2,1,DARK);tile(27,11,2,3,ORANGE);
                tile(16,0,1,8,SHADOW);
                for(int x:new int[]{44,48}) sidePanel(x,16,4,4,SHELL);
                for(int x:new int[]{40,44,48,52}){
                    sidePanel(x,20,4,12,DARK);sidePanel(x,20,4,5,SHELL);
                    tile(x,22,4,1,ORANGE);sidePanel(x,26,4,4,STEEL);
                    tile(x,29,4,1,SHELL);tile(x+1,27,2,1,MINT);
                }
            }
            for(int x:new int[]{20,28})sidePanel(x,16,8,4,STEEL);
            for(int x:new int[]{16,20,28,32}){
                int w=x==16||x==28?4:8;
                sidePanel(x,20,w,12,layer==1?STEEL:DARK);
                for(int i=0;i<3;i++)tile(x,26+2*i,w,1,SHADOW);
                tile(x,30,w,1,DARK);
                if(layer==1){
                    sidePanel(x,20,w,6,SHELL);tile(x,21,w,1,WHITE);
                    tile(x,24,w,1,ORANGE);tile(x,30,w,1,DARK);
                }
            }
            if(layer==1){
                sidePanel(22,20,4,6,DARK);tile(23,22,2,1,MINT);tile(23,24,2,1,ORANGE);
                sidePanel(33,20,6,10,DARK);
                for(int x:new int[]{33,37}){sidePanel(x,21,2,8,STEEL);tile(x,22,2,1,ORANGE);tile(x,27,2,1,MINT);}
                tile(35,21,2,5,SHELL);tile(23,30,2,1,ORANGE);
            }
            for(int x:new int[]{4,8})sidePanel(x,16,4,4,DARK);
            for(int x:new int[]{0,4,8,12}){
                if(layer==2){
                    sidePanel(x,20,4,12,DARK);sidePanel(x,21,4,5,SHELL);
                    sidePanel(x,27,4,4,STEEL);tile(x,23,4,1,ORANGE);
                    if(x==4){tile(x,26,4,1,LINE);tile(x+1,27,2,1,RIM);}
                }else{
                    sidePanel(x,27,4,5,STEEL);
                    tile(x,27,4,1,SHELL);tile(x,29,4,1,ORANGE);tile(x,31,4,1,DARK);
                    if(x==4||x==12)tile(x+1,30,2,1,MINT);
                }
            }
            save("models/armor/eva_layer_"+layer);
        }
    }
    private void proof(Path output)throws IOException{
        int cell=84,cols=10,rows=(icons.size()+cols-1)/cols;
        begin(cols*cell,rows*cell);
        int i=0;
        for(var e:icons.entrySet()){
            int x=i%cols*cell,y=i/cols*cell;
            rect((i+i/cols)%2==0?0x485563:0x263447,x,y,cell,cell);
            pen.drawImage(e.getValue(),x+10,y+5,null);
            color(0xccd5d6);
            pen.setFont(new Font("Dialog",Font.PLAIN,9));
            pen.drawString(e.getKey(),x+2,y+79);
            i++;
        }
        Files.createDirectories(output.toAbsolutePath().getParent());
        ImageIO.write(canvas,"png",output.toFile());
    }
    public static void main(String[] args)throws IOException{
        ProductArt art=new ProductArt(Path.of(args[0],"assets/sencly/textures"));
        art.ore();art.concentrates();art.canisters();art.equipment();art.ship();art.gear();art.armor();
        if(args.length>=2)art.proof(Path.of(args[1]));
        art.pen.dispose();
        System.out.println("Freight workshop: "+art.icons.size()+" stock icons, 2 suit layers");
    }
}
