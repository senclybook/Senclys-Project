import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

class Matrix {
    static BufferedImage tile;
    static Graphics2D g;
    static int[] colors;
    static final BufferedImage preview=new BufferedImage(900,250,BufferedImage.TYPE_INT_RGB);
    static final Graphics2D view=preview.createGraphics();
    static final int iron=0x45464a, ironL=0x8c8a84, steel=0xc0bcb3, silver=0xe7e7dc;
    static int idx=0;
    static void init(int... pal){
        colors=pal;
        tile = new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);g=tile.createGraphics();
    }
    static int c(int color){ return color<10?colors[color]:color; }
    static void rect(int col,int x,int y,int w,int h){
        g.setColor(new Color(c(col)));g.fillRect(x,y,w,h);
    }
    static void poly(int col,int ... xy) {
        int n=xy.length/2;
        int[] xx=new int[n],yy=new int[n];
        for (int k=0;k<n;k++){ xx[k]=xy[k*2]; yy[k]=xy[k*2+1]; }
        g.setColor(new Color(c(col)));g.fillPolygon(xx,yy,n);g.drawPolygon(xx,yy,n);
    }
    static void line(int col,int...xy) {
        g.setColor(new Color(c(col)));
        for (int k=2;k<xy.length;k+=2)g.drawLine(xy[k-2],xy[k-1],xy[k],xy[k+1]);
    }
    static void finish(String name) throws Exception {
        g.dispose();
        ImageIO.write(tile,"png",new File(name+".png"));
        int base=idx++*180;
        view.drawImage(tile,base+10,10,160,160,null);
        view.drawImage(tile,base+65,191,32,32,null);
        view.drawImage(tile,base+114,199,16,16,null);
        int min=32;
        for(int y=0;y<32;y++) for(int x=0;x<32;x++){
            int alpha=tile.getRGB(x,y)>>>24;
            if (alpha!=0&&alpha!=255)throw new AssertionError("antialias");
            if (alpha!=0)min=Math.min(min,Math.min(Math.min(x,31-x),Math.min(y,31-y)));
        }
        if(min<2)throw new AssertionError("missing border");
        System.out.println(name+" clear margin: "+min);
    }

    static void body(){
        poly(0,2,9,15,2,17,2,29,8,29,22,17,29,14,29,2,23);
        poly(2,3,9,16,3,28,9,28,21,16,28,3,22);
        // Front-left facet. The large slanted bands are cleaved crystal, not emission.
        poly(4,3,10,15,16,15,28,3,22);
        poly(3,3,16,10,13,15,16,15,28,3,22);
        poly(4,5,21,15,16,15,20,10,25,5,23);
        line(5,3,11,3,20);
        line(2,4,22,14,27);
        line(1,16,16,16,27,28,21);
        poly(1,18,17,27,12,27,21,18,26);
        poly(2,17,17,27,12,27,15,17,23);
        line(3,25,11,28,10,28,18);
        // Top cut and bevel.
        poly(5,3,9,16,3,28,9,16,15);
        poly(6,4,9,16,3,20,5,7,11);
        poly(4,12,12,23,7,26,9,16,14);
        line(6,3,10,15,16,16,16);
        line(7,5,10,11,7);
        line(4,17,16,28,10);
        line(3,16,17,16,25);
        line(5,11,13,15,15);
        rect(7,5,9,3,1);
    }
    static void matrix(int type)throws Exception{
        String name=switch(type){
            case 0->{init(0x1d2b45,0x283f74,0x335ca5,0x4381c8,0x569edc,0x7fbfe7,0xaddeed,0xe1f7fa);yield "blue";}
            case 1->{init(0x4d192b,0x7e2234,0xa5313a,0xc84545,0xe15d4d,0xf68661,0xffb777,0xffebc6);yield "red";}
            default->{init(0x56341f,0x864b1d,0xaa6621,0xcf8a2c,0xe3ab35,0xf3ca5a,0xfbe18e,0xfff6c9);yield "yellow";}
        };
        body();
        if (type==0) {
            // An induction loop with a bright upper bevel, two copper contacts.
            poly(3,9,9,16,5,23,9,16,13);
            line(1,11,9,16,6,21,9,16,12,11,9);
            line(7,11,10,16,13,21,10);
            line(5,14,9,16,8,18,9,16,10,14,9);
            line(2,6,15,6,20,12,23,12,18,9,16);
            line(6,7,15,7,19,11,21,11,18);
            line(3,20,18,20,22,25,19,25,15,22,16);
            line(5,21,18,21,20,24,18,24,15);
            rect(0x8e522e,5,13,3,3);rect(0xffc27d,5,13,2,2);
            rect(0x8e522e,24,13,3,3);rect(0xe99c56,24,13,2,2);
        }
        if (type==1) {
            // Laminated redstone heat exchanger, channels continue over the edge.
            for(int i=0;i<3;i++){
                int x=10+i*3,y=7-i;
                line(3,x,y,x+11,y+6);
                line(6,x,y-1,x+11,y+5);
                line(1,x+10,y+7,x+10,y+15);
                line(4,x+9,y+7,x+9,y+14);
            }
            line(2,5,13,10,16,10,19,13,21,13,24);
            line(6,5,14,9,16,9,20,12,22,12,24);
            line(1,4,18,7,20,7,23);
            line(5,4,17,8,19,8,23);
            rect(7,8,15,2,2);
        }
        if (type==2) {
            // Structural lattice. Metal pins keep the corners together.
            line(3,8,10,16,6,23,10,16,13,8,10);
            line(4,12,8,19,11);line(4,13,11,20,8);
            line(7,9,9,16,5,23,9);
            line(2,5,14,13,24);line(2,5,21,13,18);
            line(6,5,13,13,23);line(6,5,20,13,17);
            line(0,19,18,26,20);line(0,19,24,26,14);
            line(4,19,17,26,19);line(4,19,23,26,13);
            for(int[] pt:new int[][]{{5,13},{12,17},{5,21},{12,24},{19,17},{19,23},{26,13},{26,19},{16,9}}){
                int x=pt[0],y=pt[1];
                rect(1,x-1,y-1,3,3);rect(6,x-1,y-1,2,2);rect(7,x-1,y-1,1,1);
            }
        }
        finish("matrix_"+name);
    }
    static void plate(boolean structural)throws Exception{
        if (structural)init(0x473021,0x73502d,0x997038,0xc09349,0xe7bc6a,0xfbe9aa);
        else init(0x48201b,0x783126,0xa64d3a,0xe07b51,0xf7ab72,0xffdaad);
        poly(0,2,17,17,6,19,6,29,11,29,15,14,26,11,26,2,22);
        poly(1,3,18,18,8,28,12,28,15,13,25,3,21);
        line(3,3,20,12,24);
        line(iron,14,24,28,14);
        line(ironL,14,23,28,13);
        poly(3,3,17,18,7,28,12,13,22);
        line(5,3,17,18,7,24,10);
        line(4,4,18,12,22);
        if(!structural){
            // Redstone strip insulated between two copper plates, with glass cap.
            poly(1,6,17,18,9,25,12,13,20);
            poly(0x5b1725,8,17,18,10,23,12,13,19);
            line(0x9c2834,9,17,18,11);
            line(0xd43e37,10,17,19,11);
            line(0xf47359,11,17,20,11);
            line(0xb93438,12,17,21,11);
            line(0x9e2e32,13,17,21,12);
            line(0xdde9da,10,14,13,13,16,14,12,17);
            line(0x7a9f99,13,17,16,15,17,15);
            line(0xfaedbf,5,16,7,17);line(0xf5b576,6,15,8,16);
            line(4,20,16,24,13);
        }else{
            // Closed socket network, watch the lamination edge.
            poly(1,6,17,18,9,25,12,13,20);
            for(int[] pt:new int[][]{{10,16},{14,13},{18,10},{14,18},{18,15},{22,12}}){
                int x=pt[0],y=pt[1];
                poly(3,x-2,y,x,y-1,x+2,y,x,y+1);
                line(5,x-2,y,x,y-1,x+1,y-1);
                rect(0,x,y,2,1);
            }
            line(iron,4,16,12,20);line(silver,5,16,13,20);
            line(iron,16,8,24,12);line(silver,17,8,25,12);
            rect(steel,10,22,3,2);
            rect(steel,24,16,2,2);
        }
        finish(structural?"structure_substrate":"energy_substrate");
    }
    public static void main(String[] args)throws Exception{
        view.setColor(new Color(0x8b8b8b));view.fillRect(0,0,900,250);
        view.setColor(new Color(0xbdbdbd));view.fillRect(0,175,900,75);
        matrix(0);matrix(1);matrix(2);plate(false);plate(true);
        ImageIO.write(preview,"png",new File("src/preview.png"));
    }
}
