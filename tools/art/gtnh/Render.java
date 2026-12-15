import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
class Render {
 static BufferedImage a; static Graphics2D g;
 static final int S=0x343536, D=0x52545a, A=0x787d83, B=0xa6aaad, L=0xd7d8d2, W=0xfaf9e5, C0=0x652e18,C1=0x984422,C2=0xc66733,C3=0xec9653,C4=0xffca88,C5=0xffe8b8,G=0xffce72;
 static void start(){a=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);g=a.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);}
 static void col(int c){g.setColor(new Color(c));}
 static void r(int c,int x,int y,int w,int h){col(c);g.fillRect(x,y,w,h);}
 static void l(int c,int...q){col(c);for(int i=2;i<q.length;i+=2)g.drawLine(q[i-2],q[i-1],q[i],q[i+1]);}
 static void p(int c,int...q){col(c);Polygon path=new Polygon();for(int i=0;i<q.length;i+=2)path.addPoint(q[i],q[i+1]);g.fillPolygon(path);g.drawPolygon(path);}
 static void o(int c,int x,int y,int w,int h){col(c);g.fillOval(x,y,w,h);g.drawOval(x,y,w,h);}
 static void save(String n)throws Exception{g.dispose();ImageIO.write(a,"png",new File(n+".png"));}
 static void wire()throws Exception{
  start();
  for(int y=14;y>=6;y-=4){
   int[] t={5,y+6,6,y+3,9,y+1,14,y,20,y,23,y+1,26,y+4,26,y+7,24,y+10,21,y+12,13,y+12,9,y+11,6,y+9,5,y+6};
   for(int k=0;k<4;k++){for(int i=0;i<t.length;i+=2){int x=t[i],z=t[i+1];int c=k==0?C0:k==1?C2:k==2?C3:C4;
      if(i>0){g.setStroke(new BasicStroke(k==0?5:k==1?3:k==2?2:1,BasicStroke.CAP_SQUARE,BasicStroke.JOIN_ROUND));if(k<3||i<10||i>17)l(c,t[i-2],t[i-1]-(k==3?1:0),x,z-(k==3?1:0));}
   }}
   g.setStroke(new BasicStroke(1));l(C1,23,y+10,26,y+8);l(C5,6,y+3,9,y+2);l(C4,14,y+11,19,y+11);
  }
  p(C0,5,13,11,16,16,17,22,17,25,19,28,25,28,27,26,28,22,22,13,22,8,20,5,17);l(C2,7,16,12,19,22,19,24,20,27,26);l(C3,7,15,12,18,22,18,24,19,27,25);l(C4,10,17,14,18,20,18);r(C5,26,25,2,2);
  save("copper_wire");
 }
 static void coil()throws Exception{
  start();
  p(S,7,8,22,3,25,3,29,7,29,12,24,15,20,13,17,10,14,10,11,13);
  for(int i=0;i<7;i++){
   int x=17-2*i,y=3+2*i;
   p(C0,x,y,x+4,y,x+8,y+2,x+12,y+6,x+12,y+11,x+9,y+14,x+5,y+14,x,y+9,x-2,y+5,x-2,y+2);
   l(C2,x-1,y+4,x+1,y+1,x+5,y+1,x+10,y+5,x+11,y+8,x+11,y+11,x+9,y+13);
   l(C3,x-1,y+5,x+1,y+2,x+5,y+2,x+9,y+5,x+10,y+8,x+10,y+10);
   l(C4,x,y+5,x+2,y+3,x+5,y+3,x+8,y+5); l(C5,x+1,y+3,x+3,y+2,x+4,y+2);
  }
  p(S,3,17,6,16,11,17,15,21,17,25,16,28,13,29,8,28,4,24,2,20);
  p(A,3,19,6,17,10,18,14,21,16,25,15,27,13,28,9,27,5,23);
  l(L,4,19,6,18,10,19,14,22);p(D,6,20,9,20,13,24,13,26,10,26,6,22);l(S,7,21,9,21,12,24);
  l(B,22,4,25,4,28,7,28,10);l(W,23,4,25,4,27,6);
  save("coil");
 }
 static void beam(int x,int y,int u,int v){for(int k=0;k<4;k++){g.setStroke(new BasicStroke(new int[]{5,3,2,1}[k],BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER));l(new int[]{S,A,B,L}[k],x,y-(k==3?1:0),u,v-(k==3?1:0));}g.setStroke(new BasicStroke(1));}
 static void frame()throws Exception{start();beam(16,4,16,18);beam(4,23,16,18);beam(16,18,27,23);beam(4,9,4,23);beam(27,9,27,23);beam(4,23,15,28);beam(27,23,15,28);beam(15,14,15,28);beam(4,9,16,4);beam(16,4,27,9);beam(4,9,15,14);beam(15,14,27,9);
   for(int[] k:new int[][]{{3,8},{26,8},{14,13},{14,26},{3,21},{26,21}}){r(D,k[0],k[1],3,3);r(B,k[0],k[1],2,2);r(W,k[0],k[1],1,1);}save("machine_frame");}
 static void board(int type)throws Exception{start();boolean plain=type==0,foil=type==1;
  int border=plain?0x614534:foil?0x6c341e:0x264029,side=plain?0x9b7854:foil?C1:0x41623a,base=plain?0xc8955f:foil?C2:0x55854a,lit=plain?0xe6bd82:foil?C4:0x8bb85f;
  p(border,3,8,24,4,28,8,28,24,7,28,3,25);p(side,4,22,27,18,27,23,7,27,4,25);
  p(base,4,9,24,5,27,8,27,21,6,25,4,24);l(lit,4,24,4,9,23,5);l(border,6,25,27,21);l(lit,8,26,25,23);
  for(int[]pt:new int[][]{{6,10},{23,7},{7,22},{25,19}}){int x=pt[0],y=pt[1];r(lit,x,y,2,3);r(border,x,y,2,2);}
  if(plain){for(int i=0;i<4;i++){l(0xddac73,9,12+i*3,22,10+i*3);l(0xb88048,12,12+i*3,20,11+i*3);}l(0xefcb91,5,13,5,17);r(0xf2cd93,8,9,5,1);}
  if(foil){p(C3,6,15,15,8,21,7,7,20,6,20);p(C4,10,21,21,10,25,10,14,21);l(C5,11,20,22,10);l(C3,16,20,24,12,25,12,18,20);l(C1,20,20,24,16,24,18,22,20);}
  if(type==2){int t=0xbed177; l(t,6,13,10,13,10,9,15,9);l(t,6,19,10,19,10,21,14,21,14,17);l(t,17,12,20,12,20,10,24,10);l(t,16,18,18,18,18,21,23,21);l(t,22,12,24,12,24,16,20,16,20,18);for(int x=12;x<19;x+=2)r(L,x,10,1,10);
  r(0x292a2a,11,11,9,8);r(0x424346,12,12,7,5);l(A,12,12,18,12);r(0xa8aa98,13,13,1,1);
  for(int x=10;x<24;x+=3){int y=21+(24-x)/5;r(0x8d5726,x,y,2,3);r(G,x,y,2,2);}
  r(S,6,14,3,4);r(0xbc563b,6,14,2,3);r(0xd4d6bc,6,14,2,1);r(S,21,13,3,6);r(0x7d93a5,21,14,2,3);r(W,21,13,2,1);}
  save(plain?"circuit_board":foil?"coated_board":"circuit");
 }
 static void motor()throws Exception{start();for(int i=0;i<3;i++){r(S,18+4*i,2+i*2,3,6);r(C3,19+4*i,3+i*2,1,5);}
  p(S,5,15,17,5,22,5,27,8,29,13,28,17,18,26,12,26,6,21);
  p(A,6,15,18,6,22,6,26,9,28,13,27,16,17,25,12,24,7,20);
  p(L,6,15,18,6,22,6,25,9,13,18,10,18);
  p(D,16,22,27,12,27,16,17,25);
  for(int[] k:new int[][]{{8,15,18,7},{11,16,21,7},{14,17,24,9},{16,19,26,11},{18,21,27,13}})l(D,k);
  for(int i=0;i<3;i++){int x=14+i,y=10-i;l(C0,x-1,y,x+4,y+1,x+8,y+5,x+9,y+9);l(i==1?C4:C2,x,y,x+4,y+2,x+7,y+5,x+8,y+8);}
  o(S,4,13,15,14);o(B,5,14,13,12);o(L,6,14,9,9);o(A,7,16,10,9);o(D,8,17,7,7);o(S,8,18,5,5);
  p(S,2,25,9,19,12,19,13,21,13,23,6,29,3,29,2,28);p(A,3,26,10,20,12,21,12,23,6,28,3,28);l(W,3,26,10,20);l(D,6,28,12,23);l(B,3,27,5,27,5,28);save("motor");}
 static void cpu()throws Exception{start();for(int i=6;i<27;i+=3){r(0x6e5427,i,2,2,28);r(G,i,3,1,26);r(0x6e5427,2,i,28,2);r(G,3,i,26,1);}
  r(S,5,5,22,22);r(D,6,6,20,19);r(A,6,6,19,1);r(B,6,6,1,18);
  r(0x23262a,9,9,14,14);r(0x55555e,10,10,12,12);r(0x949692,10,10,12,1);r(0x767d84,10,10,1,11);
  for(int i=0;i<3;i++)for(int j=0;j<3;j++){r(0x37383d,11+3*i,11+3*j,3,3);r(i+j<2?0xc09759:0x9a7548,11+3*i,11+3*j,2,2);}
  l(0xb7a078,10,21,20,21,21,20,21,12);r(W,7,7,2,2);save("processor");}
 static void vacuum()throws Exception{start();r(S,14,2,4,5);r(B,15,3,2,4);p(0x434c55,7,12,9,8,13,5,19,5,23,8,25,12,25,24,7,24);
  p(0x7f9ba2,8,12,10,8,14,6,18,6,22,8,24,12,24,22,8,22);
  p(0xbcd3cd,9,12,11,9,14,7,18,7,21,9,23,12,23,20,9,20);l(W,10,15,10,12,12,9,14,8);r(W,10,17,1,2);
  r(D,12,11,8,11);r(A,13,11,5,10);r(C0,14,12,4,10);for(int y=12;y<21;y+=3){l(C3,13,y+1,17,y);l(C4,14,y+1,17,y);}r(S,7,21,19,6);r(A,8,22,17,3);r(B,9,22,6,2);r(D,21,22,3,3);r(S,10,26,3,4);r(S,15,26,3,4);r(S,20,26,3,4);for(int x=11;x<=21;x+=5)r(G,x,26,1,3);save("vacuum_tube");}
 static void turbine()throws Exception{start();o(S,3,3,26,26);o(A,4,4,24,24);o(D,5,5,22,22);o(0x393b40,7,7,18,18);l(L,5,12,7,9,10,6,14,5);l(B,15,5,19,5,23,7);
  for(int j=0;j<8;j++){var old=g.getTransform();g.rotate(Math.PI*j/4,16,16);p(A,15,14,12,11,12,7,15,6,18,6,16,10,17,14);p(j>3?L:B,15,13,13,10,13,7,17,6,15,9);l(j>3?W:L,13,8,13,7,16,6);g.setTransform(old);}
  o(S,11,11,10,10);o(B,12,12,8,8);o(D,13,13,6,6);o(C2,14,14,4,4);r(C4,15,14,2,2);save("turbine");}
 public static void main(String[]a)throws Exception{wire();coil();frame();board(0);board(1);board(2);motor();cpu();vacuum();turbine();
  var b=new BufferedImage(860,416,BufferedImage.TYPE_INT_RGB);g=b.createGraphics();r(0x939393,0,0,860,416);int i=0;for(String f:"copper_wire coil machine_frame motor turbine circuit_board coated_board circuit processor vacuum_tube".split(" ")){var png=ImageIO.read(new File(f+".png"));int x=i%5*172,y=i/5*208;g.drawImage(png,x+6,y+4,160,160,null);g.drawImage(png,x+60,y+169,32,32,null);g.drawImage(png,x+99,y+177,16,16,null);i++;}ImageIO.write(b,"png",new File("src/preview.png"));}
}
