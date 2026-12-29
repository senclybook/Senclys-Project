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
    private static final int FROST=0xf5fcff, CERAMIC=0xd3e3ed, TITANIUM=0x405265, OXIDE=0x783721,
        AMBER=0xffad42, GILT=0xffe79b, CYAN=0x41e3ef, DEEP=0x215272, INDIGO=0x494781;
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
        poly(LINE,4,38,10,24,37,8,54,13,61,29,60,38,31,56,6,49);
        poly(0x65837a,7,38,13,26,38,11,52,16,58,30,57,36,30,53,9,47);
        poly(0xa4bf97,7,38,13,26,30,32,30,53,9,47);
        poly(0x456364,30,44,58,28,57,36,30,53);
        poly(0xd3e6bd,13,26,38,11,52,16,28,31);
        poly(WHITE,15,25,38,12,42,13,20,27);
        poly(0x98bda9,34,30,50,20,55,24,36,36);
        line(FROST,3,12,26,28,31,46,20);line(0xe0edc5,2,13,29,10,39);
        line(0x617967,2,15,39,22,41);line(WHITE,2,16,42,22,44);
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
    /** Staggered, sawn plate edges. The star alloy has thinner laminae and an offset key. */
    private void slab(int x,int y,int c,int lip){
        poly(LINE,x,y+13,x+17,y,x+53,y,x+53,y+13,x+36,y+26,x,y+26);
        poly(tone(c,.52),x+3,y+15,x+18,y+3,x+50,y+3,x+50,y+12,x+35,y+23,x+3,y+23);
        rect(tone(c,.76),x+3,y+15,32,8);
        poly(c,x+3,y+15,x+18,y+3,x+50,y+3,x+35,y+15);
        poly(mix(c,FROST,.39),x+7,y+14,x+20,y+4,x+30,y+4,x+17,y+14);
        line(mix(c,FROST,.65),2,x+4,y+15,x+34,y+15,x+48,y+4);
        rect(lip,x+4,y+18,9,4);rect(mix(lip,WHITE,.55),x+5,y+18,6,1);
    }
    private void metals()throws IOException{
        icon();
        slab(4,32,STEEL,COPPER);slab(7,20,STEEL,ORANGE);slab(4,8,RIM,AMBER);
        line(CERAMIC,2,24,20,32,14);rect(TITANIUM,29,27,7,2);
        finish("alloy_steel");
        icon();
        slab(8,32,INDIGO,IRIS);slab(3,20,IRIS,LILAC);slab(8,8,LILAC,CYAN);
        poly(INDIGO,24,22,38,11,53,11,39,22);
        line(CYAN,3,28,21,39,12,45,12);rect(ICE,37,11,6,3);
        line(LILAC,3,48,28,55,23);rect(CYAN,30,26,8,4);
        finish("stellar_alloy");
        icon();
        for(int j=0;j<2;j++){
            int x=3+11*j,y=33+11*j;
            poly(LINE,x,y,x+32,y-28,x+46,y-24,x+46,y-14,x+14,y+15,x,y+10);
            poly(OXIDE,x+3,y+2,x+33,y-25,x+43,y-22,x+43,y-15,x+13,y+12,x+3,y+8);
            poly(ORANGE,x+3,y+2,x+33,y-25,x+43,y-22,x+13,y+5);
            line(AMBER,3,x+6,y,x+33,y-23);line(GILT,2,x+12,y+4,x+39,y-20);
            for(int k=0;k<3;k++){
                int a=x+11+12*k,b=y-10*k;
                oval(LINE,a-4,b-3,8,6);rect(COPPER,a-2,b-2,4,2);
            }
        }
        finish("copper_bus");
        icon();
        poly(LINE,6,7,25,7,25,36,28,40,36,40,39,36,39,7,58,7,58,42,43,57,21,57,6,42);
        poly(0x782c3e,9,12,22,12,22,37,27,43,37,43,42,37,42,12,55,12,55,41,42,54,22,54,9,41);
        poly(CHERRY,9,19,18,19,18,39,24,46,39,46,46,38,46,19,55,19,55,36,41,50,23,50,9,36);
        line(ROSE,3,11,22,11,35,22,46);rect(ROSE,47,20,3,15);
        for(int x:new int[]{6,39}){
            plate(x,6,19,17,CERAMIC,3);rect(FROST,x+4,10,8,3);
        }
        finish("magnet");
        icon();
        gearWheel(25,25,22,STEEL);gearWheel(43,43,17,CERAMIC);
        finish("steel_gear");
    }
    private void gearWheel(int x,int y,int r,int c){
        var original=pen.getTransform();
        for(int i=0;i<8;i++){
            pen.rotate(Math.PI/4,x,y);
            rect(LINE,x-6,y-r,12,13);rect(c,x-4,y-r+2,8,9);
            rect(mix(c,FROST,.64),x-4,y-r+2,8,3);
        }
        pen.setTransform(original);
        oval(LINE,x-r+5,y-r+5,2*r-10,2*r-10);
        oval(c,x-r+7,y-r+7,2*r-14,2*r-14);
        for(int i=0;i<8;i++){
            pen.rotate(Math.PI/4,x,y);
            rect(c,x-4,y-r+5,8,6);
        }
        pen.setTransform(original);
        if(r>20)oval(RIM,x-12,y-13,23,22);
        oval(LINE,x-9,y-9,18,18);oval(r>20?RIM:AMBER,x-7,y-7,14,14);
        rect(DARK,x-4,y-4,8,8);rect(OXIDE,x-4,y-4,8,2);
    }
    /** A loose lead, an axial coil and a split iron core are different silhouettes at slot scale. */
    private void winding(int x,int y,int w,int turns){
        rect(LINE,x,y,w,turns*7+4);
        for(int i=0;i<turns;i++){
            int row=y+7*i;
            poly(OXIDE,x+2,row+2,x+w-2,row+2,x+w-2,row+7,x+w-6,row+9,x+6,row+9,x+2,row+7);
            rect(COPPER,x+3,row+2,w-6,5);rect(ORANGE,x+4,row+2,w-11,4);
            rect(AMBER,x+6,row+2,w/3,4);rect(GILT,x+7,row+2,4,2);
        }
    }
    private void windings()throws IOException{
        icon();
        for(int i=2;i>=0;i--){
            int y=8+9*i;
            oval(LINE,4,y,52,30);oval(OXIDE,7,y+3,46,24);
            oval(ORANGE,7,y+3,46,21);oval(LINE,13,y+7,34,13);
            line(AMBER,3,9,y+12,15,y+7,23,y+5);rect(GILT,18,y+4,7,3);
        }
        oval(OXIDE,17,20,26,8);rect(DARK,21,24,18,4);
        line(LINE,10,32,34,46,34,54,43,54,55);
        line(COPPER,5,32,34,46,34,54,43,54,55);line(AMBER,2,33,33,46,33,52,40);
        rect(YELLOW,52,50,4,7);finish("copper_wire");
        icon();
        oval(LINE,8,36,48,23);oval(STEEL,11,37,42,18);
        winding(10,17,44,5);
        oval(LINE,8,5,48,20);oval(RIM,11,8,42,14);
        oval(CERAMIC,12,8,36,11);oval(LINE,20,10,24,9);oval(TITANIUM,24,13,16,4);
        rect(FROST,14,12,5,3);rect(ORANGE,43,16,6,3);
        finish("coil");
        icon();
        for(int x:new int[]{9,39})plate(x,7,16,50,TITANIUM,3);
        for(int y:new int[]{5,46}){
            plate(9,y,46,14,STEEL,3);
            rect(CERAMIC,14,y+3,28,3);rect(CYAN,28,y+7,8,4);
        }
        for(int x:new int[]{4,34}){
            winding(x,17,26,4);
            rect(LINE,x+2,28,22,6);rect(SEA,x+3,29,20,4);rect(CYAN,x+6,29,8,3);
        }
        finish("magnetic_coil");
    }
    /** Rear bearing on the right, grounded mounting foot below, exposed keyed shaft on the left. */
    private void shaft(int y,int reach){
        plate(3,y-6,reach,13,STEEL,3);
        rect(CERAMIC,7,y-3,reach-6,3);rect(TITANIUM,5,y-2,4,6);
    }
    private void motors()throws IOException{
        icon();
        plate(24,42,29,13,TITANIUM,3);rect(RIM,28,48,19,2);
        oval(LINE,35,6,26,39);oval(STEEL,38,9,20,33);
        poly(LINE,20,15,45,6,52,11,53,42,24,55);
        for(int i=0;i<4;i++){
            int x=23+6*i,y=17-2*i;
            poly(OXIDE,x,y,x+6,y-3,x+11,y+4,x+11,y+23,x+7,y+30,x+2,y+33);
            poly(COPPER,x,y,x+4,y-2,x+9,y+4,x+9,y+21,x+4,y+29);
            poly(ORANGE,x,y,x+4,y-2,x+9,y+4,x+9,y+12,x,y+15);
            line(GILT,2,x+3,y+2,x+7,y+6);
        }
        line(LINE,6,45,10,52,15,55,27,52,38);
        line(RIM,3,45,10,52,15,55,27,52,38);
        oval(LINE,10,15,26,40);oval(RIM,13,18,20,34);
        oval(CERAMIC,14,18,17,24);oval(LINE,14,24,16,23);oval(STEEL,16,27,11,16);
        shaft(36,21);finish("motor");

        icon();
        plate(27,4,22,14,ORANGE,3);rect(GILT,31,8,7,3);
        plate(14,12,46,40,TITANIUM,3);
        for(int i=0;i<4;i++)rect(SHADOW,33,19+i*7,24,4);
        plate(45,11,15,42,CERAMIC,3);
        rect(COPPER,48,32,9,13);rect(AMBER,48,32,5,13);
        plate(11,11,27,45,RIM,3);rect(CERAMIC,15,15,18,31);
        for(int x:new int[]{17,31})for(int y:new int[]{17,49})rivet(x,y);
        oval(LINE,10,21,23,24);oval(DEEP,13,24,17,18);oval(CYAN,15,26,13,14);
        shaft(33,20);light(48,19,MINT);finish("servo_motor");

        // Crossed gimbal yokes and their four axis bearings.
        icon();
        for(int i=0;i<4;i++){
            pen.rotate(Math.PI/2,32,32);
            poly(LINE,17,9,23,4,41,4,47,9,47,26,17,26);
            poly(STEEL,20,11,24,7,40,7,44,11,44,24,20,24);
            rect(CERAMIC,24,7,16,8);rect(FROST,25,7,8,3);
            rect(LINE,27,11,10,11);rect(ORANGE,29,12,6,8);rect(YELLOW,29,12,4,4);
            rect(LINE,15,15,7,8);rect(BLUE,17,17,4,5);
        }
        lens(32,32,19,BLUE);
        poly(LINE,23,32,32,23,41,32,32,41);
        poly(ICE,27,32,32,27,37,32,32,37);
        finish("vector_motor");

        // A floating rotor sits between two open magnetic shoes, without a shaft.
        icon();
        for(int i=0;i<2;i++){
            pen.rotate(Math.PI,32,32);
            poly(LINE,5,15,16,5,48,5,59,15,59,26,48,26,41,19,23,19,16,26,5,26);
            poly(INDIGO,8,16,17,8,47,8,56,16,56,23,49,23,42,16,22,16,15,23,8,23);
            poly(CERAMIC,8,16,17,8,26,8,21,14,13,22,8,22);
            poly(RIM,40,8,47,8,56,16,56,22,51,22,44,14);
            line(CYAN,3,17,20,22,15,42,15,47,20);rect(ICE,24,13,10,3);
            rect(LINE,28,7,8,6);rect(AMBER,30,8,4,4);
        }
        oval(LINE,6,21,52,22);oval(DEEP,9,24,46,16);
        oval(CYAN,9,24,46,12);oval(INDIGO,13,25,38,8);
        oval(LINE,21,20,22,23);oval(RIM,24,23,16,16);
        oval(CERAMIC,24,23,14,12);oval(LINE,27,25,10,12);oval(CYAN,29,27,6,8);
        rect(FROST,29,27,4,3);
        finish("maglev_motor");
    }
    private void laminate(int c){
        poly(LINE,5,16,13,9,47,9,59,20,59,50,53,56,5,56);
        poly(tone(c,.48),8,18,14,12,46,12,56,22,56,49,52,53,8,53);
        poly(c,8,18,14,12,46,12,56,22,56,43,51,48,8,48);
        line(mix(c,FROST,.55),2,9,43,9,18,14,13,44,13);
        line(tone(c,.77),3,14,46,50,46,54,42);
    }
    private void pins(int x,int y,int n,int pitch){
        for(int i=0;i<n;i++,x+=pitch){
            rect(OXIDE,x,y,5,9);rect(AMBER,x,y,5,6);rect(GILT,x,y,2,6);
        }
    }
    private void boards()throws IOException{
        icon();laminate(0xb58749);
        poly(0xe3b86f,11,19,16,14,44,14,54,23,54,40,49,44,11,44);
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            int x=23+6*j,y=21+7*i;
            rect(GILT,x,y+1,4,4);rect(0x865837,x,y,3,3);
        }
        for(int x:new int[]{16,47})for(int y:new int[]{21,39}){
            rect(GILT,x-3,y-2,7,7);rect(OXIDE,x-3,y-3,6,6);rect(DARK,x-2,y-2,4,4);
        }
        line(GILT,2,10,49,48,49);finish("circuit_board");

        icon();laminate(COPPER);
        poly(ORANGE,10,19,16,14,44,14,54,23,54,41,50,45,10,45);
        poly(AMBER,10,31,27,14,41,14,10,45);
        poly(GILT,11,33,30,14,34,14,11,37);
        poly(COPPER,19,45,47,17,53,23,32,45);
        line(GILT,2,39,43,52,30);rect(0xd2a767,9,49,40,3);
        poly(OXIDE,40,12,46,12,56,22,56,28,40,28);
        poly(GILT,41,12,56,25,41,25);finish("coated_board");

        icon();laminate(0x30705a);
        for(int i=0;i<3;i++){
            int y=19+10*i;
            line(0x8bce74,3,15,y,23,y,28,26+4*i);
            rect(GILT,13,y-2,5,5);rect(CERAMIC,45,y-1,7,4);
            line(0x8bce74,2,38,26+4*i,42,y);
        }
        rect(LINE,11,47,41,13);pins(14,48,6,6);plate(20,18,23,24,TITANIUM,3);
        rect(DARK,24,23,14,15);rect(SEA,25,23,11,9);
        rect(CYAN,25,23,7,4);rect(GILT,34,34,4,4);
        finish("circuit");

        icon();plate(6,11,52,43,0x704323,3);
        pins(10,47,7,7);
        for(int x:new int[]{10,33}){
            plate(x,6,21,36,CERAMIC,3);rect(LINE,x+3,22,15,11);
            rect(CHERRY,x+4,25,13,6);rect(AMBER,x+5,25,6,4);
            rect(RIM,x+6,13,9,5);rect(FROST,x+5,12,8,3);
            rect(ORANGE,x+4,40,13,4);
        }
        finish("relay_board");

        icon();plate(5,13,54,42,DEEP,3);pins(11,48,7,7);
        for(int x:new int[]{8,43}){
            plate(x,6,13,42,STEEL,2);
            for(int y:new int[]{10,21,32}){
                rect(DARK,x+2,y,9,11);rect(CERAMIC,x+2,y,9,8);
                rect(FROST,x+3,y,4,5);
            }
        }
        plate(18,15,28,28,DARK,3);
        line(CYAN,3,22,30,27,30,30,23,34,34,37,28,41,28);
        rect(ICE,29,21,3,4);light(28,12,ORANGE);finish("process_board");

        icon();
        poly(LINE,4,36,22,10,60,10,60,27,41,54,4,54);
        poly(STEEL,7,37,24,13,57,13,57,26,40,51,7,51);
        poly(OXIDE,7,37,24,13,57,13,57,18,40,42,7,42);
        for(int i=0;i<3;i++){
            int x=8+i*11;
            poly(CHERRY,x,37,x+16,14,x+25,14,x+9,37);
            line(AMBER,3,x+7,33,x+18,17);rect(GILT,x+16,15,6,3);
            rect(DARK,x,44,8,7);rect(AMBER,x+1,45,6,5);
        }
        line(CERAMIC,2,41,44,55,24);line(ROSE,2,9,39,39,39);
        finish("energy_substrate");
        icon();
        poly(LINE,5,24,24,10,52,10,59,20,59,40,40,54,12,54,5,44);
        poly(STEEL,8,26,25,13,50,13,56,21,56,39,39,51,14,51,8,43);
        poly(OXIDE,8,26,25,13,50,13,56,21,56,31,39,43,14,43,8,35);
        for(int i=0;i<2;i++){
            int x=16+13*i;
            line(YELLOW,5,x,37,x+17,16);line(GILT,2,x-2,37,x+15,16);
        }
        line(AMBER,5,26,17,41,35);line(GILT,3,18,26,45,26);
        for(int x:new int[]{16,47})rivet(x,26);
        rect(CERAMIC,14,44,25,3);line(RIM,2,40,46,54,36);
        finish("structure_substrate");
    }
    private void chipPackage(int shell,int contacts){
        for(int i=0;i<4;i++){
            pen.rotate(Math.PI/2,32,32);
            for(int x=14;x<49;x+=7){
                rect(LINE,x-2,4,7,12);rect(contacts,x,6,4,9);rect(GILT,x,6,2,6);
            }
        }
        plate(10,10,44,44,shell,3);rect(LINE,16,16,32,32);
    }
    private void chips()throws IOException{
        icon();
        poly(LINE,4,28,31,5,60,28,60,37,33,60,4,37);
        poly(INDIGO,7,29,31,9,57,29,57,35,33,56,7,35);
        poly(BLUE,7,29,31,9,57,29,32,50);
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            int x=31+7*(i-j),y=18+6*(i+j);
            poly(i+j<2?ICE:i==j?CYAN:DEEP,x-6,y,x,y-5,x+6,y,x,y+5);
        }
        line(LILAC,3,9,34,32,53,54,34);finish("logic_die");
        icon();chipPackage(SEA,AMBER);
        plate(16,16,32,32,CERAMIC,3);rect(RIM,23,23,18,18);
        poly(FROST,21,21,42,21,21,42);rect(GILT,13,13,5,5);
        rect(TITANIUM,31,36,9,3);finish("processor");
        icon();chipPackage(0x286352,AMBER);
        for(int x:new int[]{20,43}){
            for(int y:new int[]{20,43}){
                int mid=x<32?27:36;
                line(MINT,3,x,y,mid,y,mid,30);rect(ICE,x-2,y-2,5,5);
            }
            line(CYAN,3,x,32,32,32);
        }
        plate(24,24,16,16,SEA,2);rect(CYAN,28,28,8,8);rect(ICE,28,28,5,3);
        finish("routing_chip");
        icon();chipPackage(TITANIUM,RIM);
        for(int i=0;i<4;i++){
            pen.rotate(Math.PI/2,32,32);
            poly(LINE,8,8,31,8,31,15,14,31,8,31);
            poly(CERAMIC,11,11,28,11,28,14,13,28,11,28);
            rect(AMBER,13,13,6,4);
        }
        poly(IRIS,17,32,32,17,47,32,32,47);
        poly(INDIGO,24,32,32,24,40,32,32,40);
        line(ICE,4,32,24,32,40);line(CYAN,3,25,32,39,32);
        finish("stellar_chip");
    }
    private void beam(int c,int w,int... path){
        girder(LINE,w+4,path);girder(tone(c,.62),w,path);
        int[] lip=path.clone();
        for(int i=1;i<lip.length;i+=2)lip[i]-=w/4;
        girder(c,Math.max(w/2,2),lip);
    }
    private void girder(int c,int width,int... path){
        var shape=new java.awt.geom.Path2D.Float();
        shape.moveTo(path[0],path[1]);
        for(int i=2;i<path.length;i+=2)shape.lineTo(path[i],path[i+1]);
        color(c);pen.setStroke(new BasicStroke(width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_BEVEL));
        pen.draw(shape);
    }
    private void frames()throws IOException{
        // Six different load paths: open corner posts, bolted knees, gasket, flange, truss, cage.
        icon();
        beam(STEEL,5,9,43,32,32,55,43);beam(STEEL,5,32,9,32,31);
        beam(RIM,6,9,19,32,8,55,19);
        beam(STEEL,6,9,20,9,44,32,55,55,44,55,20);
        beam(CERAMIC,6,9,19,32,30,55,19);beam(RIM,6,32,30,32,54);
        line(FROST,2,10,20,27,28);line(CERAMIC,2,53,27,53,41);
        for(int x:new int[]{9,55})rivet(x,19);
        rect(AMBER,29,32,6,5);finish("machine_frame");

        icon();
        beam(TITANIUM,8,15,12,52,12,52,43,15,43,15,12);
        for(int x:new int[]{10,45})for(int y:new int[]{21,51})
            beam(RIM,7,x,y,x+7,y-9);
        beam(STEEL,8,10,21,45,21,45,51,10,51,10,21);
        for(int x:new int[]{10,45})for(int y:new int[]{21,51}){
            int dx=x==10?1:-1,dy=y==21?1:-1;
            poly(LINE,x+18*dx,y,x,y+18*dy,x-5*dx,y+18*dy,x-5*dx,y-5*dy,x+18*dx,y-5*dy);
            poly(ORANGE,x+14*dx,y,x,y+14*dy,x-3*dx,y+14*dy,x-3*dx,y-3*dy,x+14*dx,y-3*dy);
            line(GILT,2,x+dx,y+10*dy,x+10*dx,y+dy);rivet(x+dx,y+dy);
        }
        finish("reinforced_frame");

        icon();
        poly(LINE,5,17,17,5,49,5,59,15,59,46,46,59,13,59,5,51);
        poly(TITANIUM,8,18,19,8,48,8,56,16,56,45,44,56,14,56,8,50);
        poly(RIM,8,18,19,8,48,8,53,13,46,20);
        poly(CERAMIC,8,18,43,18,49,24,49,50,43,56,14,56,8,50);
        poly(LINE,12,26,17,21,40,21,45,26,45,48,40,53,17,53,12,48);
        poly(MINT,15,27,18,24,39,24,42,27,42,47,39,50,18,50,15,47);
        rect(DARK,18,28,21,18);rect(STEEL,22,32,17,14);
        rect(SHADOW,22,32,17,8);rect(ICE,17,24,16,3);
        for(int y:new int[]{29,41}){
            plate(7,y,9,9,TITANIUM,2);plate(41,y,9,9,TITANIUM,2);
        }
        for(int y:new int[]{21,36})rect(LINE,51,y,4,9);
        rect(AMBER,23,10,14,4);finish("sealed_frame");

        icon();
        // The flange remains open in the centre, as do the welded frames.
        for(int i=0;i<8;i++){
            pen.rotate(Math.PI/4,32,32);
            plate(24,4,16,14,TITANIUM,2);
        }
        int[] bands={LINE,STEEL,CERAMIC,LINE,ORANGE};
        int[] widths={17,13,10,9,4};
        for(int i=0;i<bands.length;i++){
            color(bands[i]);pen.setStroke(new BasicStroke(widths[i]));
            int radius=i<2?17:i==2?18:14;
            pen.drawOval(32-radius,32-radius,2*radius,2*radius);
        }
        for(int i=0;i<8;i++){
            pen.rotate(Math.PI/4,32,32);
            rivet(32,11);
        }
        finish("pressure_frame");

        icon();
        beam(DEEP,5,14,40,29,9,47,40,14,40);
        beam(BLUE,5,15,40,9,52,55,52,47,40);
        beam(CERAMIC,7,9,52,31,11,55,52);
        beam(RIM,5,18,35,45,35);beam(RIM,5,18,35,31,51,45,35);
        for(int x:new int[]{9,53}){
            plate(x-5,46,13,11,STEEL,2);rect(CYAN,x-3,49,8,4);
        }
        plate(23,6,17,12,STEEL,2);rect(CYAN,26,9,11,5);rect(ICE,26,9,6,2);
        finish("titanium_frame");

        icon();
        beam(INDIGO,7,9,21,24,10,40,10,55,21,55,43,40,54,24,54,9,43,9,21);
        for(int i=0;i<2;i++){
            pen.rotate(Math.PI,32,32);
            beam(STEEL,5,10,20,23,42,41,42,54,20);
            line(LILAC,3,13,23,24,41,40,41,51,23);
            poly(LINE,5,15,23,5,42,5,48,11,40,17,25,17,10,26,5,26);
            poly(CERAMIC,8,17,24,8,40,8,44,11,38,14,24,14,11,22,8,22);
            line(FROST,2,13,15,24,9,36,9);rect(AMBER,28,9,9,5);
            plate(4,24,12,19,TITANIUM,2);rect(CYAN,7,27,5,11);rect(ICE,7,27,3,6);
        }
        finish("stellar_frame");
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
        icon();
        for(int x:new int[]{13,40})plate(x,4,11,18,AMBER,2);
        plate(8,12,48,47,TITANIUM,3);rect(DARK,13,18,37,34);
        for(int i=0;i<4;i++){
            int x=16+i*8;
            line(0x77976e,3,x,18,x+3,50);
            line(0xccdfaa,3,14,22+i*8,48,22+i*8);
            for(int y=22;y<49;y+=8)rect(WHITE,x,y-1,4,3);
        }
        for(int y:new int[]{10,49}){
            plate(5,y,54,10,0xb6cea5,2);rivet(11,y+4);rivet(52,y+4);
        }
        finish("nickel_mesh");
        icon();for(int i=2;i>=0;i--){
            oval(LINE,6,8+5*i,52,36);oval(i==0?0x474957:DARK,9,11+5*i,46,30);
            oval(LINE,19,15+5*i,26,18);
        }
        oval(SHELL,20,19,24,16);oval(DARK,23,23,18,11);
        poly(LINE,11,31,26,44,56,46,57,58,26,56,14,47);poly(ORANGE,14,38,26,46,53,49,54,55,28,53);
        finish("insulating_tape");
        icon();plate(6,7,52,50,TITANIUM,3);rect(LINE,11,12,43,42);
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            int x=12+14*i,y=11+14*j;
            rect(OXIDE,x,y,12,13);rect((i+j)%2==1?COPPER:0xc97942,x,y,11,10);
            rect(0xffc580,x,y,11,2);rect(0xfca365,x,y,2,10);
            rect(YELLOW,x,y,4,3);
        }
        for(int x:new int[]{7,49})for(int y:new int[]{8,49})plate(x,y,9,8,RIM,2);
        finish("thermal_tile");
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
        icon();
        for(int x:new int[]{4,32}){
            int slope=x==4?1:-1;
            int y=slope==1?8:15;
            poly(LINE,x,y,x+28,y+7*slope,x+28,y+7*slope+42,x,y+42);
            poly(slope==1?DEEP:TITANIUM,x+3,y+4,x+25,y+7*slope+3,x+25,y+7*slope+38,x+3,y+38);
            for(int k=0;k<5;k++){
                int h=y+7+6*k;
                line(slope==1?BLUE:STEEL,4,x+5,h,x+23,h+5*slope);
                line(slope==1?ICE:RIM,2,x+5,h-1,x+23,h+5*slope-1);
            }
        }
        plate(27,12,10,45,CERAMIC,2);
        for(int y:new int[]{13,44})plate(26,y,12,12,ORANGE,2);
        finish("radiator_panel");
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
        evaChestIcon();finish("eva_chest");
        evaHelmetIcon();finish("eva_helmet");
        evaLegsIcon();finish("eva_legs");
        evaBootsIcon();finish("eva_boots");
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
    // White-Orange Aerospace EVA exosuit palette & smooth-shaded Java2D helpers.
    private static final int EVA_WHITE_HI=0xf7fafc, EVA_WHITE_MID=0xe2eaf0, EVA_WHITE_LO=0xb6c6d3, EVA_WHITE_SH=0x889cad,
        EVA_ORG_HI=0xffb04c, EVA_ORG_MID=0xf28524, EVA_ORG_LO=0xc25614, EVA_ORG_DARK=0x7a300c,
        EVA_CARB_HI=0x495b6d, EVA_CARB_MID=0x2a3847, EVA_CARB_LO=0x18222e, EVA_CARB_DEEP=0x0d141d,
        EVA_CYAN_GLINT=0xeaffff, EVA_CYAN_HI=0x4ff3ff, EVA_CYAN_MID=0x1ab5c4, EVA_CYAN_LO=0x0b4c5d, EVA_CYAN_DEEP=0x062634;

    private void gradRect(int x,int y,int w,int h,int c1,int c2,boolean horizontal){
        if(w<=0||h<=0)return;
        pen.setPaint(horizontal
            ?new GradientPaint(x,y,new Color(c1,true),x+w,y,new Color(c2,true))
            :new GradientPaint(x,y,new Color(c1,true),x,y+h,new Color(c2,true)));
        pen.fillRect(x,y,w,h);
    }
    private void cylRect(int x,int y,int w,int h,int shadow,int hi,int mid,int deep){
        if(w<=0||h<=0)return;
        int split=Math.max(1,(int)Math.round(w*0.35));
        gradRect(x,y,split,h,0xff000000|shadow,0xff000000|hi,true);
        int midEnd=Math.max(split+1,(int)Math.round(w*0.76));
        gradRect(x+split,y,midEnd-split,h,0xff000000|hi,0xff000000|mid,true);
        if(midEnd<w)gradRect(x+midEnd,y,w-midEnd,h,0xff000000|mid,0xff000000|deep,true);
    }
    private void bevelPlate(int x,int y,int w,int h,int topCol,int botCol,int borderCol){
        if(w<3||h<3)return;
        rect(borderCol,x,y,w,h);
        gradRect(x+1,y+1,w-2,h-2,0xff000000|topCol,0xff000000|botCol,false);
        pen.setColor(new Color(255,255,255,115));
        pen.fillRect(x+1,y+1,w-2,1);
        pen.setColor(new Color(255,255,255,55));
        pen.fillRect(x+1,y+2,1,Math.max(0,h-4));
        pen.setColor(new Color(10,18,28,115));
        pen.fillRect(x+1,y+h-2,w-2,1);
        pen.setColor(new Color(10,18,28,70));
        pen.fillRect(x+w-2,y+2,1,Math.max(0,h-4));
    }
    private void cylPlate(int x,int y,int w,int h,int sh,int hi,int mid,int deep,int borderCol){
        if(w<3||h<3)return;
        rect(borderCol,x,y,w,h);
        cylRect(x+1,y+1,w-2,h-2,sh,hi,mid,deep);
        pen.setColor(new Color(255,255,255,120));
        pen.fillRect(x+1,y+1,w-2,1);
        pen.setColor(new Color(10,18,28,110));
        pen.fillRect(x+1,y+h-2,w-2,1);
    }
    private void seamH(int x,int y,int w){
        if(w<=0)return;
        pen.setColor(new Color(12,20,30,175));
        pen.fillRect(x,y,w,1);
        pen.setColor(new Color(255,255,255,95));
        pen.fillRect(x,y+1,w,1);
    }
    private void seamV(int x,int y,int h){
        if(h<=0)return;
        pen.setColor(new Color(12,20,30,170));
        pen.fillRect(x,y,1,h);
        pen.setColor(new Color(255,255,255,85));
        pen.fillRect(x+1,y,1,h);
    }
    private void bolt(int x,int y){
        pen.setColor(new Color(14,22,32,210));
        pen.fillRect(x,y,2,2);
        pen.setColor(new Color(210,226,238,225));
        pen.fillRect(x,y,1,1);
    }
    private void ribbedSuit(int x,int y,int w,int h){
        if(w<=0||h<=0)return;
        cylRect(x,y,w,h,EVA_CARB_DEEP,EVA_CARB_MID,EVA_CARB_LO,EVA_CARB_DEEP);
        for(int ry=y+1;ry<y+h-1;ry+=4){
            pen.setColor(new Color(10,16,24,185));
            pen.fillRect(x+1,ry,w-2,1);
            if(ry+1<y+h-1){
                pen.setColor(new Color(125,152,175,65));
                pen.fillRect(x+1,ry+1,w-2,1);
            }
        }
        // Subtle carbon weave highlights
        pen.setColor(new Color(180,205,225,22));
        for(int ry=y+2;ry<y+h-1;ry+=4)
            for(int rx=x+((ry>>1)&3);rx<x+w-1;rx+=4)
                pen.fillRect(rx,ry,2,1);
    }
    private void glowStrip(int x,int y,int w,int h,int core,int halo){
        if(w<=0||h<=0)return;
        pen.setColor(new Color((halo>>16)&255,(halo>>8)&255,halo&255,95));
        pen.fillRect(x-1,y-1,w+2,h+2);
        gradRect(x,y,w,h,0xff000000|EVA_CYAN_GLINT,0xff000000|core,false);
        if(w>=4&&h>=2){
            pen.setColor(new Color(255,255,255,205));
            pen.fillRect(x+1,y,Math.max(1,w-2),1);
        }
    }
    private void drawGlassVisor(int x,int y,int w,int h){
        // Beveled armored visor bezel
        bevelPlate(x,y,w,h,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
        int ix=x+2,iy=y+2,iw=w-4,ih=h-4;
        // Seamless multi-stop curved cyan-teal glass gradient (zero mid-visor step)
        int midH=Math.max(3,(int)Math.round(ih*0.52));
        gradRect(ix,iy,iw,midH,0xff46f1fc,0xff138396,false);
        gradRect(ix,iy+midH,iw,ih-midH,0xff138396,0xff062533,false);
        // Inner cyan HUD rim trace
        pen.setColor(new Color(92,248,255,155));
        pen.fillRect(ix,iy,iw,1);
        pen.setColor(new Color(52,230,245,135));
        pen.fillRect(ix,iy+ih-1,iw,1);
        pen.fillRect(ix,iy,1,ih);
        pen.fillRect(ix+iw-1,iy,1,ih);
        // Soft curved inner reflection & crisp diagonal specular glass sheen
        var prevClip=pen.getClip();
        var prevAA=pen.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        pen.setClip(ix,iy,iw,ih);
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        pen.setPaint(new GradientPaint(ix,iy,new Color(210,255,255,155),ix+iw*0.55f,iy+ih*0.65f,new Color(50,235,248,0)));
        pen.fillOval(ix-iw/5,iy-ih/2,iw,ih+2);
        // Primary bright diagonal sheen
        Polygon sheen1=new Polygon(
            new int[]{ix+iw/6,ix+iw/6+Math.max(3,iw/6),ix+iw/6-Math.max(2,iw/10),ix+iw/6-Math.max(5,iw/5)},
            new int[]{iy-1,iy-1,iy+ih+1,iy+ih+1},4);
        pen.setColor(new Color(235,255,255,170));
        pen.fillPolygon(sheen1);
        // Secondary crisp specular streak
        Polygon sheen2=new Polygon(
            new int[]{ix+iw/2,ix+iw/2+Math.max(2,iw/11),ix+iw/2-Math.max(3,iw/7),ix+iw/2-Math.max(5,iw/5)},
            new int[]{iy-1,iy-1,iy+ih+1,iy+ih+1},4);
        pen.setColor(new Color(175,252,255,125));
        pen.fillPolygon(sheen2);
        // Subtle HUD tick marks inside right corner of visor
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,prevAA);
        pen.setColor(new Color(150,255,255,175));
        pen.fillRect(ix+iw-5,iy+2,3,1);
        pen.fillRect(ix+iw-4,iy+4,2,1);
        pen.setClip(prevClip);
    }
    private void evaHelmetIcon(){
        icon();
        // Dark crisp outer silhouette
        poly(LINE,7,17,19,5,45,5,57,17,57,46,45,58,18,58,7,46);
        var prevClip=pen.getClip();
        Polygon dome=new Polygon(new int[]{10,20,44,54,54,43,19,10},new int[]{18,8,8,18,45,55,55,45},8);
        pen.setClip(dome);
        cylRect(10,8,44,47,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH);
        // Lower shaded jaw titanium housing
        gradRect(10,36,44,19,0xff3a4d60,0xff1a2533,false);
        // Forehead brow trim & central dorsal crest
        gradRect(12,13,40,4,0xffffb04c,0xffe4751c,false);
        rect(EVA_CARB_LO,29,8,6,10);
        glowStrip(31,10,2,5,EVA_CYAN_HI,EVA_CYAN_MID);
        seamH(11,17,42);
        pen.setClip(prevClip);
        // Sculpted orange side comms ear-pods
        bevelPlate(3,20,12,26,EVA_ORG_HI,EVA_ORG_LO,LINE);
        bevelPlate(49,20,12,26,EVA_ORG_HI,EVA_ORG_LO,LINE);
        rect(EVA_CARB_LO,5,39,8,4);glowStrip(6,40,6,2,EVA_CYAN_HI,EVA_CYAN_MID);
        rect(EVA_CARB_LO,51,39,8,4);glowStrip(52,40,6,2,EVA_CYAN_HI,EVA_CYAN_MID);
        bolt(6,23);bolt(56,23);
        // Panoramic cyan-teal glass visor
        drawGlassVisor(12,18,40,22);
        // Chin respirator guard
        bevelPlate(18,41,28,14,EVA_WHITE_HI,EVA_WHITE_LO,LINE);
        rect(EVA_CARB_DEEP,21,44,22,8);
        for(int i=0;i<4;i++)gradRect(23+i*5,45,3,6,0xff667d92,0xff243241,false);
        bolt(19,43);bolt(43,43);
    }
    private void evaChestIcon(){
        icon();
        poly(LINE,5,16,19,5,27,5,29,11,35,11,39,5,46,5,59,15,61,31,50,35,50,58,14,58,14,35,3,31);
        var prevClip=pen.getClip();
        Polygon body=new Polygon(
            new int[]{8,21,29,35,43,56,58,47,47,17,17,6},
            new int[]{17,8,15,15,8,17,29,32,55,55,32,29},12);
        pen.setClip(body);
        ribbedSuit(6,8,52,48);
        // Sculpted white ceramic clavicle yoke & thoracic armor plates
        cylPlate(16,8,12,6,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
        cylPlate(36,8,12,6,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
        cylPlate(16,12,32,28,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
        seamH(17,26,30);
        // Waist armored utility belt
        bevelPlate(15,43,34,11,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
        gradRect(16,46,32,4,0xfff28524,0xffba5112,false);
        pen.setClip(prevClip);
        // Layered White-Orange shoulder pauldrons
        for(int sx:new int[]{5,41}){
            bevelPlate(sx,11,18,18,EVA_WHITE_HI,EVA_WHITE_LO,LINE);
            gradRect(sx+2,16,14,6,0xffffb04c,0xffcc5d16,false);
            seamH(sx+2,22,14);
            bolt(sx+3,13);bolt(sx+13,13);
        }
        // Central chest reactor core + telemetry housing
        bevelPlate(21,16,22,25,EVA_CARB_HI,EVA_CARB_DEEP,LINE);
        glowStrip(26,20,12,7,EVA_CYAN_HI,EVA_CYAN_MID);
        // Telemetry bars
        gradRect(25,30,14,3,0xffffb04c,0xffe4751c,false);
        gradRect(25,35,9,2,0xff4ff3ff,0xff1ab5c4,false);
        bolt(23,18);bolt(39,18);bolt(23,37);bolt(39,37);
        // Lower ceramic hip guards + central cyan buckle
        bevelPlate(27,44,10,9,EVA_CARB_HI,EVA_CARB_DEEP,LINE);
        glowStrip(29,46,6,4,EVA_CYAN_HI,EVA_CYAN_MID);
    }
    private void evaLegsIcon(){
        icon();
        // Waist belt
        bevelPlate(9,6,46,16,EVA_WHITE_HI,EVA_WHITE_LO,LINE);
        gradRect(11,10,42,6,0xff2c3b4a,0xff18222e,false);
        gradRect(11,11,42,4,0xffffac4b,0xffcb5b16,false);
        bevelPlate(26,7,12,13,EVA_CARB_HI,EVA_CARB_DEEP,LINE);
        glowStrip(29,11,6,5,EVA_CYAN_HI,EVA_CYAN_MID);
        // Left & Right armored legs
        for(int x:new int[]{9,35}){
            rect(LINE,x,19,20,40);
            ribbedSuit(x+2,21,16,36);
            // Ceramic-white thigh plate
            cylPlate(x+1,20,18,16,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,LINE);
            gradRect(x+3,28,14,3,0xfff28524,0xffc25614,false);
            bolt(x+3,22);bolt(x+15,22);
            // Sculpted orange-titanium knee guard
            bevelPlate(x-1,34,22,12,EVA_CARB_HI,EVA_CARB_DEEP,LINE);
            bevelPlate(x+2,36,16,8,EVA_ORG_HI,EVA_ORG_LO,EVA_CARB_DEEP);
            glowStrip(x+6,39,8,2,EVA_CYAN_HI,EVA_CYAN_MID);
            // Lower shin ceramic greave
            cylPlate(x+2,46,16,12,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,LINE);
            rect(EVA_CARB_DEEP,x+4,53,12,3);
        }
    }
    private void evaBootsIcon(){
        icon();
        for(int x:new int[]{4,34}){
            // Upper ceramic boot shaft
            cylPlate(x+4,9,20,32,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,LINE);
            gradRect(x+6,16,16,6,0xffffb04c,0xffc85a14,false);
            seamH(x+6,23,16);
            bolt(x+7,12);bolt(x+19,12);
            // Heavy armored toe & ankle housing
            bevelPlate(x,34,26,23,EVA_WHITE_MID,EVA_WHITE_SH,LINE);
            bevelPlate(x+1,42,24,14,EVA_CARB_HI,EVA_CARB_DEEP,LINE);
            // Glowing cyan magnetic sole lock strip
            glowStrip(x+5,47,16,4,EVA_CYAN_HI,EVA_CYAN_MID);
            rect(EVA_CARB_DEEP,x+2,53,22,2);
        }
    }

    private void armor()throws IOException{
        for(int layer=1;layer<=2;layer++){
            begin(256,128);
            if(layer==1){
                // ================= HELMET (Layer 1) =================
                // Top crown (32, 0, 32x32)
                cylPlate(32,0,32,32,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                seamH(34,10,28);seamH(34,21,28);
                // Twin safety-orange longitudinal aero stripes + central spine channel
                gradRect(36,3,7,26,0xffffb04c,0xffc65a14,false);
                gradRect(53,3,7,26,0xffffb04c,0xffc65a14,false);
                bevelPlate(44,2,8,28,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                glowStrip(47,10,2,10,EVA_CYAN_HI,EVA_CYAN_MID);
                bolt(35,4);bolt(59,4);bolt(35,26);bolt(59,26);

                // Bottom neck seal ring (64, 0, 32x32)
                bevelPlate(64,0,32,32,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                bevelPlate(69,5,22,22,EVA_CARB_MID,EVA_CARB_DEEP,EVA_CARB_DEEP);
                rect(EVA_CARB_DEEP,73,9,14,14);
                for(int bx:new int[]{67,91})for(int by:new int[]{3,27})bolt(bx,by);

                // All 4 helmet faces: Right(0), Front(32), Left(64), Back(96), y=32..64
                for(int i=0;i<4;i++){
                    int px=i*32;
                    cylPlate(px,32,32,32,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    // Crisp upper brow highlight & safety-orange wraparound helmet band
                    gradRect(px+2,33,28,3,0xfff7fafc,0xffdce6ee,false);
                    gradRect(px+1,36,30,3,0xffffb04c,0xffd16218,false);
                    seamH(px+2,39,28);
                    // Lower titanium locking neck collar (y=58..64)
                    bevelPlate(px,58,32,6,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    gradRect(px+2,61,28,2,0xff1e2a36,0xff0f161f,false);
                    if(i==0||i==2){
                        // Sculpted side comms ear-pods (titanium chassis + curved orange acoustic shell + cyan LED)
                        bevelPlate(px+4,41,24,15,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                        cylPlate(px+7,43,18,10,EVA_ORG_LO,EVA_ORG_HI,EVA_ORG_MID,EVA_ORG_DARK,EVA_CARB_DEEP);
                        seamV(px+15,44,8);
                        bolt(px+6,42);bolt(px+24,42);bolt(px+6,53);bolt(px+24,53);
                        glowStrip(px+12,55,8,2,EVA_CYAN_HI,EVA_CYAN_MID);
                    }
                }
                // Front face (32, 32, 32x32): Multi-layer glass-gradient panoramic cyan-teal visor + respirator
                drawGlassVisor(33,39,30,16);
                // Ceramic cheek fairings & recessed titanium chin respirator grille
                bevelPlate(36,55,24,8,EVA_WHITE_HI,EVA_WHITE_LO,EVA_CARB_DEEP);
                rect(EVA_CARB_DEEP,39,57,18,5);
                for(int g=0;g<5;g++)gradRect(40+g*3+(g>0?1:0),58,2,4,0xff688096,0xff243241,false);
                glowStrip(34,56,2,2,EVA_CYAN_HI,EVA_CYAN_MID);
                glowStrip(60,56,2,2,EVA_CYAN_HI,EVA_CYAN_MID);

                // Back face (96, 32, 32x32): Occipital life-support telemetry & exhaust module
                bevelPlate(104,41,16,16,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                bevelPlate(107,43,10,8,EVA_ORG_HI,EVA_ORG_LO,EVA_CARB_DEEP);
                glowStrip(109,53,6,2,EVA_CYAN_HI,EVA_CYAN_MID);
                bolt(105,42);bolt(117,42);

                // ================= ARMS (Layer 1: x=160..224, y=64..128) =================
                // Top shoulder cap (176, 64, 16x16) & bottom cuff (192, 64, 16x16)
                cylPlate(176,64,16,16,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                gradRect(178,69,12,5,0xffffb04c,0xffc65a14,false);
                bolt(178,66);bolt(188,66);bolt(178,76);bolt(188,76);
                bevelPlate(192,64,16,16,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                rect(EVA_CARB_LO,195,67,10,10);

                for(int idx=0;idx<4;idx++){
                    int px=160+idx*16; // 160=outer, 176=front, 192=inner, 208=back
                    // Carbon-titanium ribbed pressure sleeve base
                    ribbedSuit(px,80,16,48);
                    // Layered Ceramic-White & Safety-Orange sculpted shoulder pauldron (y=80..98)
                    cylPlate(px,80,16,18,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    gradRect(px+1,83,14,5,0xffffb04c,0xffc85b14,false);
                    seamH(px+1,89,14);
                    gradRect(px+1,93,14,3,0xfff28524,0xffb64e12,false);
                    bolt(px+2,81);bolt(px+12,81);
                    if(idx==0){
                        // Outer shoulder mission chevron & vent
                        bevelPlate(px+4,90,8,5,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                        glowStrip(px+6,91,4,2,EVA_CYAN_HI,EVA_CYAN_MID);
                    }
                    // Articulated mechanical elbow hinge (y=98..107)
                    bevelPlate(px+1,99,14,7,EVA_CARB_HI,EVA_CARB_LO,EVA_CARB_DEEP);
                    seamH(px+2,102,12);
                    // Sculpted ceramic-white forearm gauntlet (y=107..128)
                    cylPlate(px,107,16,16,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    // Wrist telemetry strip & orange cuff lock
                    bevelPlate(px+2,110,12,6,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    glowStrip(px+4,112,8,2,EVA_CYAN_HI,EVA_CYAN_MID);
                    gradRect(px+1,120,14,3,0xffffab48,0xffc25614,false);
                    bevelPlate(px,123,16,5,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                }
            }

            // ================= TORSO (Layer 1 = Chestplate, Layer 2 = Waist Belt) =================
            // Top & Bottom torso caps (80,64,32x16) and (112,64,32x16)
            bevelPlate(80,64,32,16,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
            bevelPlate(86,67,20,10,EVA_CARB_MID,EVA_CARB_DEEP,EVA_CARB_DEEP);
            gradRect(82,66,4,12,0xffffae4b,0xffc65814,false);
            gradRect(106,66,4,12,0xffffae4b,0xffc65814,false);
            bevelPlate(112,64,32,16,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);

            int[] torsoX={64,80,112,128};
            int[] torsoW={16,32,16,32};
            for(int t=0;t<4;t++){
                int px=torsoX[t], pw=torsoW[t];
                ribbedSuit(px,80,pw,48);
                if(layer==1){
                    // High-contrast ceramic-white sculpted thoracic carapace
                    cylPlate(px,80,pw,28,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    gradRect(px+1,82,pw-2,2,0xfff7fafc,0xffdfe9f1,false);
                    // Bold safety-orange EVA harness bands across upper & lower chest
                    gradRect(px+1,86,pw-2,4,0xffffb04c,0xffc95c15,false);
                    seamH(px+2,91,pw-4);
                    gradRect(px+1,102,pw-2,4,0xffffa846,0xffc05312,false);
                    // Segmented abdominal armor & hip waist plate
                    bevelPlate(px+1,108,pw-2,12,EVA_CARB_HI,EVA_CARB_LO,EVA_CARB_DEEP);
                    cylPlate(px+3,110,pw-6,7,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    bevelPlate(px,121,pw,7,EVA_CARB_MID,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    bolt(px+2,82);bolt(px+pw-4,82);
                    bolt(px+2,118);bolt(px+pw-4,118);
                }else{
                    // Layer 2 waist utility belt & armored hip girdle (y=107..125)
                    cylPlate(px,107,pw,16,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    gradRect(px+1,112,pw-2,5,0xffffae4a,0xffc45714,false);
                    seamH(px+2,118,pw-4);
                    bevelPlate(px,123,pw,5,EVA_CARB_MID,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    if(t==1){
                        // Front belt quick-release titanium buckle with glowing cyan lock
                        bevelPlate(px+10,109,12,11,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                        glowStrip(px+13,112,6,5,EVA_CYAN_HI,EVA_CYAN_MID);
                    }else if(t==0||t==2){
                        // Side utility clamps
                        bevelPlate(px+4,110,8,9,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                        bolt(px+7,113);
                    }
                }
            }
            if(layer==1){
                // Front chest reactor core + telemetry HUD deck (80..112, y=80..128)
                bevelPlate(86,82,20,25,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                bevelPlate(88,84,16,21,EVA_CARB_MID,EVA_CARB_DEEP,EVA_CARB_DEEP);
                // Glowing cyan reactor core with radial-style nested bloom
                pen.setColor(new Color(45,235,248,95));
                pen.fillOval(89,85,14,10);
                glowStrip(91,87,10,6,EVA_CYAN_HI,EVA_CYAN_MID);
                rect(EVA_CYAN_GLINT,94,89,4,2);
                // Crisp telemetry status bars (orange/amber power & cyan O2)
                gradRect(90,96,12,3,0xffffb04c,0xffe47218,false);
                gradRect(90,101,8,2,0xff4ff3ff,0xff18aebf,false);
                rect(EVA_ORG_HI,99,101,3,2);
                bolt(87,83);bolt(103,83);bolt(87,104);bolt(103,104);
                // Central waist latch
                bevelPlate(91,119,10,7,EVA_ORG_HI,EVA_ORG_LO,EVA_CARB_DEEP);

                // Rear dual-tank EVA thruster & life-support backpack (128..160, y=80..128)
                bevelPlate(130,81,28,39,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                // Central titanium spine manifold & cooling louvers
                bevelPlate(141,83,6,34,EVA_CARB_MID,EVA_CARB_DEEP,EVA_CARB_DEEP);
                glowStrip(143,90,2,12,EVA_CYAN_HI,EVA_CYAN_MID);
                for(int ly=105;ly<=113;ly+=3)rect(EVA_CARB_HI,142,ly,4,1);
                // Twin cylindrical ceramic-white O2 / propellant tanks
                for(int rx:new int[]{132,148}){
                    cylPlate(rx,83,8,34,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    bevelPlate(rx+1,82,6,3,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    gradRect(rx+1,88,6,4,0xffffb04c,0xffc65a14,false);
                    gradRect(rx+1,102,6,3,0xffffa846,0xffc05312,false);
                    bevelPlate(rx+1,109,6,6,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    glowStrip(rx+2,111,4,2,EVA_CYAN_HI,EVA_CYAN_MID);
                }
                bolt(131,82);bolt(155,82);bolt(131,117);bolt(155,117);
            }

            // ================= LEGS (Layer 2) & MAGNETIC BOOTS (Layer 1) =================
            // Top leg cap (16, 64, 16x16) & bottom boot sole (32, 64, 16x16)
            bevelPlate(16,64,16,16,EVA_CARB_MID,EVA_CARB_DEEP,EVA_CARB_DEEP);
            bevelPlate(32,64,16,16,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
            if(layer==1){
                // Magnetic boot sole lock pads on bottom face!
                for(int sy:new int[]{67,74}){
                    bevelPlate(34,sy,12,4,EVA_CARB_MID,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    glowStrip(36,sy+1,8,2,EVA_CYAN_HI,EVA_CYAN_MID);
                }
            }
            for(int idx=0;idx<4;idx++){
                int px=idx*16; // 0=outer, 16=front, 32=inner, 48=back
                if(layer==2){
                    // Ribbed carbon-titanium pressure leggings base
                    ribbedSuit(px,80,16,48);
                    // Sculpted ceramic-white thigh armor plates (y=80..100)
                    cylPlate(px,80,16,20,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    gradRect(px+1,87,14,4,0xffffae4b,0xffc65814,false);
                    seamH(px+1,93,14);
                    bolt(px+2,82);bolt(px+12,82);
                    // Articulated knee joint & shin armor greave (y=100..128)
                    bevelPlate(px+1,100,14,10,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    cylPlate(px+1,110,14,15,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    bevelPlate(px,124,16,4,EVA_CARB_MID,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    if(idx==1){
                        // Sculpted safety-orange & titanium front knee guard + cyan shock strip
                        bevelPlate(px+1,99,14,12,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                        bevelPlate(px+3,101,10,8,EVA_ORG_HI,EVA_ORG_LO,EVA_CARB_DEEP);
                        glowStrip(px+5,104,6,2,EVA_CYAN_HI,EVA_CYAN_MID);
                        bolt(px+2,100);bolt(px+12,100);
                    }else if(idx==0){
                        // Side knee shock piston
                        bevelPlate(px+5,101,6,9,EVA_ORG_MID,EVA_ORG_DARK,EVA_CARB_DEEP);
                    }
                }else{
                    // Layer 1: Armored White-Orange Aerospace Magnetic Boots (y=106..128)
                    cylPlate(px,106,16,13,EVA_WHITE_LO,EVA_WHITE_HI,EVA_WHITE_MID,EVA_WHITE_SH,EVA_CARB_DEEP);
                    gradRect(px+1,110,14,4,0xffffb04c,0xffc65914,false);
                    seamH(px+1,115,14);
                    bolt(px+2,108);bolt(px+12,108);
                    // Heavy titanium armored toe/heel chassis + magnetic sole lock strip
                    bevelPlate(px,118,16,10,EVA_CARB_HI,EVA_CARB_DEEP,EVA_CARB_DEEP);
                    if(idx==1||idx==3){
                        glowStrip(px+3,121,10,3,EVA_CYAN_HI,EVA_CYAN_MID);
                    }else{
                        glowStrip(px+4,122,8,2,EVA_CYAN_HI,EVA_CYAN_MID);
                    }
                    rect(EVA_CARB_DEEP,px,126,16,2);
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
        art.metals();art.windings();art.motors();art.boards();art.chips();art.frames();
        art.ore();art.concentrates();art.canisters();art.equipment();art.ship();art.gear();art.armor();
        if(args.length>=2)art.proof(Path.of(args[1]));
        art.pen.dispose();
        System.out.println("Freight workshop: "+art.icons.size()+" stock icons, 2 suit layers");
    }
}
