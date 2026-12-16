// Optional offline generator. From repository root: java tools/art/OrbitPlate.java <output.png>
// All coordinates are in the same design space as WorkshopOrbit, not GUI pixels.
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

class OrbitPlate {
    static final Random rng = new Random(721519);
    static final double X = 1374.9, Y = 450.8;
    static Graphics2D g;
    record P(double x,double y) {
        P add(double dx,double dy){return new P(x+dx,y+dy);}
        P to(P q,double t){return new P(x+t*(q.x-x),y+t*(q.y-y));}
    }
    static Color rgb(int c){return new Color(c);}
    static Color alpha(int c,int a){return new Color((a<<24)|c,true);}
    static int mix(int a,int b,double t){
        int out=0;
        for(int i=0;i<24;i+=8)
            out |= (int)round(((a>>i)&255)*(1-t)+((b>>i)&255)*t)<<i;
        return out;
    }
    static void poly(int c,P... p){
        Path2D path = new Path2D.Double();
        path.moveTo(p[0].x,p[0].y);
        for(int i=1;i<p.length;i++) path.lineTo(p[i].x,p[i].y);
        path.closePath();
        g.setColor(rgb(c)); g.fill(path);
    }
    static void line(P a,P b,double w,int c){
        g.setStroke(new BasicStroke((float)w,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER));
        g.setColor(rgb(c)); g.draw(new Line2D.Double(a.x,a.y,b.x,b.y));
    }
    static void box(P p,double w,double h,int c){
        g.setColor(rgb(c));g.fill(new Rectangle2D.Double(p.x-w/2,p.y-h/2,w,h));
    }
    static void glow(P p,double r,int c,int a){
        g.setPaint(new RadialGradientPaint((float)p.x,(float)p.y,(float)r,
            new float[]{0,.16f,.5f,1},new Color[]{alpha(c,a),alpha(c,a*2/3),alpha(c,a/5),alpha(c,0)}));
        g.fill(new Rectangle2D.Double(p.x-r,p.y-r,r*2,r*2));
    }
    static void lamp(P p,double r){
        glow(p,r*8,0xff8207,146);
        box(p,2*r,r*1.45,0xffab23);box(p,r*1.3,.85*r,0xfff6b8);
    }
    static void sky(){
        g.setColor(rgb(0x040a15));g.fillRect(0,0,1920,1080);
        glow(new P(901,66),850,0x275080,54);
        glow(new P(494,876),610,0x182e52,61);
        for(int i=0;i<1040;i++){
            P p=new P(rng.nextDouble()*1920,rng.nextDouble()*1080);
            double r=.4+pow(rng.nextDouble(),9)*1.8;
            if(r>1.97) glow(p,8,0x97ceff,72);
            box(p,r,r,mix(0x223044,0xd6f5ff,pow(r/2.2,2)));
        }
        P s=new P(X,Y);
        glow(s,848,0xec6814,114);glow(s,446,0xef6b07,131);
        glow(s,249,0xff8e02,232);glow(s,163,0xffc325,255);
        for(int i=-52;i<=52;i++)for(int j=-52;j<=52;j++){
            double r=hypot(i,j)/52;
            if(r>1)continue;
            double a=sin(i*.32+sin(j*.25))+cos(j*.43+i*.18)+sin(hypot(i+6,j-14)*.26);
            double t=min(1,max(0,.12+rng.nextDouble()*.2+.23*sqrt(1-r*r)+a*.14+.65*pow(r,7)));
            box(s.add(i*2,j*2),2.45,2.45,mix(0xff8800,0xfffe8b,t));
        }
    }
    // Orthographic projection of curved collector strips. A recessed lattice sits under the bus bars.
    static P pos(double lon,double lat,double radius){
        double a=toRadians(lon), b=toRadians(lat);
        double x=cos(b)*sin(a), y=sin(b)*.985+cos(b)*cos(a)*.172;
        return new P(X+radius*(x*.997+y*.075),Y+radius*(y*.997-x*.075));
    }
    static void beam(P a,P b,double w,boolean lit){
        double len=hypot(b.x-a.x,b.y-a.y);
        if(len<.1)return;
        double dx=-(b.y-a.y)/len*w,dy=(b.x-a.x)/len*w;
        if(dx*(a.x-X)+dy*(a.y-Y)>0){dx=-dx;dy=-dy;}
        line(a,b,w+1,0x090e16);
        line(a,b,w,lit?0x4f5360:0x242938);
        line(a.add(dx*.4,dy*.4),b.add(dx*.4,dy*.4),w*.17,lit?0xffb458:0x765239);
        line(a.add(-dx*.44,-dy*.44),b.add(-dx*.44,-dy*.44),w*.1,lit?0x87909d:0x39465e);
        line(a,b,w*.42,0x121725);
        for(int i=0;i<len/13;i++) {
            P p=a.to(b,i*13/len);
            line(p.add(-dx*.42,-dy*.42),p.add(dx*.42,dy*.42),w*.22,lit?0x8b7461:0x4b4d55);
        }
    }
    static void panel(double a,double b){
        int face=mix(0x102345,0x435a83,.5+.41*cos(toRadians(a*1.4+b*2.5)));
        for(int i=0;i<8;i++)for(int j=0;j<12;j++){
            double u=a+i*1.5,v=b+j;
            P x=pos(u,v,450),y=pos(u+1.5,v,450),z=pos(u+1.5,v+1,450),w=pos(u,v+1,450);
            poly(mix(face,0x718dbb,rng.nextDouble()*.14),x,y,z,w);
            line(x,y,j%4==0?.88:.43,0x879aba);
            line(x,w,i%4==0?.9:.46,0x96a6bc);
            line(x.to(w,.47),y.to(z,.47),.38,0x152342);
        }
    }
    static void shell(int sign){
        for(int i=0;i<4;i++)for(int j=-5;j<5;j++){
            if((sign<0 && (j==-3||j==-4||j==0||j==1)) ||
               (sign>0 && (j==-2||j==-1||j==2)))panel((sign<0?-84:36)+12*i,j*12);
        }
        for(int a=84;a>=36;a-=12)for(int b=-78;b<78;b+=3){
            if((a==60 || a==48) && (b< -60 || b>=60))continue;
            P p=pos(sign*a,b,452),q=pos(sign*a,b+3,452);
            if(a==36||a==84){
                P t=pos(sign*a,b,431),u=pos(sign*a,b+3,431);
                beam(t,u,4,true);line(t,q,2.1,0xbf793b);line(t,p,2.8,0x966b46);
            }
            beam(p,q,a==36?11:6,a==36);
        }
        for(int b=-72;b<=72;b+=12){
            int end=(b%36==0?24:sign<0&&b==-12?30:36);
            for(int a=90;a>end;a-=3){
                P p=pos(sign*a,b,452),q=pos(sign*(a-3),b,452);
                beam(p,q,6.7,a<=36||b<0);
                if(a%12==0){
                    box(p,10,10,0x393339);
                    box(p,7,7,0x1b202b);
                    if(a==36||b%36==0||a==72)lamp(p,2.5);
                }
                if(a-3==end)lamp(q,2);
            }
        }
    }
    // Modular launch deck in oblique projection, rows run away from camera.
    static P tile(double x,double z,double h){
        return new P(720+x*41+z*38,1085+x*5-z*14-h*32);
    }
    static void block(int x,int z,int h,int col){
        P a=tile(x,z,h),b=tile(x+1,z,h),c=tile(x+1,z+1,h),d=tile(x,z+1,h);
        P v=a.add(0,33),w=b.add(0,33),u=c.add(0,33);
        poly(0x111927,b,c,u,w);poly(0x272c36,a,b,w,v);
        poly(col,a,b,c,d);
        line(a,b,1.8,0x161921);line(b,c,1.3,0x131a25);
        line(a,d,1.2,0x10131b);line(b,w,1.4,0x101421);
        line(v,w,1.2,0x090f19);line(w,u,1.7,0x040a13);
        line(a.add(2,-1.7),b.add(2,-1.7),1.1,x>=8?0x68707b:0x948f83);
        line(a.add(3,-.3),d.add(3,-.3),1.3,x>=8?0x586270:0xf6b868);
        if(x==0||x==5||h!=0){
            line(a.add(0,7),b.add(0,7),1,0x111824);
            line(a.add(0,24),b.add(0,24),1,0x111824);
            line(b.add(0,7),c.add(0,7),1,0x030911);
            line(b.add(0,24),c.add(0,24),1,0x030911);
            box(a.add(6,13),2,2,0x73604a);
            box(a.add(35,13),2,2,0x73604a);
        }
    }
    static void dock(){
        for(int z=38;z>=-9;z--){
            for(int x=0;x<14;x++){
                int top=x==0||x==5?1:x>5&&x<8?-1:0;
                if(z%11==4 && x<6)top=4;
                for(int h=-4;h<=top;h++){
                    if(h>1 && h<4 && x>0&&x<5)continue;
                    int c=mix(0xb59a7f,0x354658,min(1,.26+x*.092+rng.nextDouble()*.17));
                    block(x,z,h,c);
                    if(h==top && (x==0||x==5||x==8) && z%3==0){
                        P p=tile(x+.5,z+.5,h);
                        line(p.add(-11,4),p.add(11,-4),6,0x2e2728);
                        line(p.add(-10,3.6),p.add(10,-3.6),3,0xffcf67);
                        glow(p,29,0xff8711,116);
                    }
                    if(h==top && (x==1||x==4)){
                        P p=tile(x+(x==1?.2:.8),z,h);
                        line(p,p.add(38,-14),2.8,0xc89049);
                    }
                    if(x==5&&h==1&&z%3==1){
                        P p=tile(6,z+.5,1).add(0,15);
                        line(p.add(-11,4),p.add(11,-4),10,0x040e18);
                        line(p.add(-9,3.3),p.add(9,-3.3),3,0x55e4eb);
                        glow(p,24,0x13e2fa,74);
                    }
                }
            }
        }
    }
    public static void main(String[] args)throws Exception{
        int scale = args.length==2?Integer.parseInt(args[1]):2;
        var image=new BufferedImage(1920*scale,1080*scale,BufferedImage.TYPE_INT_RGB);
        g=image.createGraphics();g.scale(scale,scale);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        sky();shell(-1);shell(1);dock();g.dispose();
        ImageIO.write(image,"png",new File(args[0]));
    }
}
