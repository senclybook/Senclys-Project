import java.awt.*;import java.io.*;import java.awt.image.*;import javax.imageio.*;
class OrbitalArt {
static BufferedImage im,view=new BufferedImage(800,248,1);static Graphics2D g,v=view.createGraphics();static int ix;
static int k=0x302d32,a=0x494850,b=0x68676c,c=0x8f9091,d=0xbdbbb2,e=0xe5e2d1,t=0x275057,s=0x3b787f,m=0x5ca49f,h=0x9ad1b9,w=0xd6e8ce,q=0x693b2a,r=0xa45c32,u=0xd3894d,y=0xf1bc77;
static void start(){im=new BufferedImage(32,32,2);g=im.createGraphics();}
static void end(String nm)throws Exception{ImageIO.write(im,"png",new File("gtnh-space/"+nm+".png"));int x=ix++*160;v.drawImage(im,x,0,160,160,null);BufferedImage sm=new BufferedImage(16,16,2);sm.createGraphics().drawImage(im,0,0,16,16,null);v.drawImage(sm,x+48,161,64,64,null);v.drawImage(sm,x+72,231,null);}
static void p(int col,int... pt){Polygon v=new Polygon();for(int i=0;i<pt.length;i+=2)v.addPoint(pt[i],pt[i+1]);g.setColor(new Color(col));g.fillPolygon(v);g.drawPolygon(v);}
static void l(int col,int thick,int... z){g.setColor(new Color(col));g.setStroke(new BasicStroke(thick));for(int i=0;i+3<z.length;i+=2)g.drawLine(z[i],z[i+1],z[i+2],z[i+3]);g.setStroke(new BasicStroke(1));}
static void rect(int col,int x,int y,int dx,int dy){g.setColor(new Color(col));g.fillRect(x,y,dx,dy);}
static void micro()throws Exception{
start();for(int i=0;i<3;i++){int x=4+i*4,z=22+i*3;l(q,3,x,z,x+4,z-4);l(y,1,x,z-1,x+4,z-5);}
p(k,4,17,10,11,21,3,26,3,28,9,23,17,15,26,11,26,4,21);
p(b,5,19,13,14,21,18,15,25,12,25,5,20);p(d,5,17,11,12,21,18,14,24,12,24);
p(t,7,15,12,9,20,3,26,3,28,9,25,16,18,22,14,22);
p(s,17,20,20,11,27,8,24,15);p(m,9,15,17,8,23,7,16,20);p(h,9,14,13,9,21,4,25,4,16,11,12,17);p(w,11,13,14,9,21,4,23,4);
p(m,20,10,25,5,26,8);l(e,1,6,17,13,22);l(k,1,6,19,13,24);end("micro_crystal");}
static void cylinder(int z,boolean top){
p(k,6,z+1,10,z,21,z,25,z+1,25,z+5,22,z+6,9,z+6,6,z+5);rect(b,7,z+2,18,3);rect(d,8,z+2,4,3);rect(c,12,z+2,5,3);rect(a,21,z+2,3,3);rect(e,8,z+2,9,1);rect(c,10,z+1,12,1);
if(top){rect(k,13,z+1,7,2);rect(u,14,z+1,4,1);}else{rect(q,14,z+2,5,3);rect(y,15,z+2,3,1);}
}
static void jar()throws Exception{
start();rect(k,8,5,16,21);rect(t,9,8,14,16);rect(s,10,9,12,14);rect(m,11,9,3,12);rect(h,11,10,1,8);rect(w,11,11,1,3);rect(t,19,10,3,12);rect(k,14,12,6,7);rect(a,15,12,4,7);rect(q,15,13,4,5);rect(y,15,13,3,3);rect(u,16,16,3,2);rect(e,15,13,1,2);rect(c,16,9,1,3);rect(c,16,19,1,4);
for(int x:new int[]{6,23}){rect(k,x,6,3,19);rect(b,x+1,7,1,16);rect(c,x+1,9,1,6);}
cylinder(3,true);cylinder(22,false);end("particle_container");}
static void band(int z,int col,int ro,int ri){for(int yy=1;yy<30;yy++)for(int xx=2;xx<30;xx++){double x=xx-15.5,dy=yy-14.0-z;double f=Math.pow((x-dy)*.707,2)+Math.pow((x+dy)*.86,2);if(f<=ro*ro&&f>=ri*ri)im.setRGB(xx,yy,0xff000000|col);}}
static void warp()throws Exception{
start();for(int i=3;i>=0;i--)band(i,k,14,6);band(2,b,13,7);band(1,k,13,7);band(0,c,13,7);band(0,t,11,7);band(0,m,10,8);l(e,1,4,14,7,9,12,5,17,4);l(d,1,7,12,11,8);l(h,1,15,21,20,19,24,14);
for(int []pos:new int[][]{{7,10},{17,5},{25,10},{23,19},{14,24},{6,21}}){int x=pos[0],z=pos[1];rect(k,x-2,z-2,5,5);rect(q,x-1,z-1,3,3);rect(u,x-1,z-1,3,2);rect(y,x-1,z-1,2,1);}
end("space_warper");}
static void core()throws Exception{
start();p(k,3,14,8,8,15,3,23,5,24,9,28,12,26,21,21,26,13,28,10,24,6,24,3,19);
p(b,4,15,9,8,16,4,22,6,16,12,11,14,5,18);p(c,5,14,9,9,15,5,18,5,13,9,11,12);p(d,9,9,14,5,16,5,11,9);
p(a,5,19,14,12,19,7,22,7,23,11,27,13,23,19,18,25,13,26,11,22,7,23);p(b,22,11,27,13,25,17,22,14);
p(0x743326,5,18,12,14,15,9,19,8,17,12,24,12,21,17,21,22,16,20,12,23,12,19);
p(0xae5029,7,17,12,15,15,10,17,10,17,13,22,13,19,17,20,20,16,19,13,23,13,19);
p(u,11,17,16,12,18,14,21,14,17,18,15,18,14,20,14,17);p(y,13,16,16,13,18,15,16,17);rect(0xffdea1,15,14,2,2);
l(r,1,9,12,10,15,14,15);l(r,1,19,18,23,20,25,19);l(r,1,15,20,14,24,16,26);l(c,1,7,21,9,22);end("star_core");}
static void gem(int x,int yy){
p(0x3a3c54,x-4,yy,x,yy-4,x+4,yy,x,yy+4);p(0x626780,x-3,yy,x,yy-3,x+3,yy,x,yy+3);p(0x8c9cbe,x-3,yy,x,yy-3,x+3,yy);p(0xc1c8d4,x-3,yy,x,yy-3,x,yy);rect(e,x-1,yy-2,1,1);}
static void lattice()throws Exception{
start();int[][] nodes={{15,6},{7,11},{24,11},{7,20},{24,20},{15,25},{15,15}};
for(int[]z:new int[][]{{0,1},{0,2},{1,3},{2,4},{3,5},{4,5},{0,6},{3,6},{4,6}}){int[] f=nodes[z[0]],g=nodes[z[1]];l(a,3,f[0],f[1],g[0],g[1]);l(d,1,f[0],f[1]-1,g[0],g[1]-1);}
for(int[]f:nodes)gem(f[0],f[1]);end("crystal_lattice");}
public static void main(String[]args)throws Exception{v.setColor(new Color(0x8b8b8b));v.fillRect(0,0,800,248);micro();jar();warp();core();lattice();ImageIO.write(view,"png",new File("/tmp/gtnhspacepreview.png"));}}
