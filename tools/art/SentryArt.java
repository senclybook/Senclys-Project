import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** A pair of induction slugs with a copper collar and cyan ceramic insulators. */
public final class SentryArt {
    static final int[] STEEL={0x282730,0x494850,0x8f9091,0xbdbbb2,0xe5e2d1,0xfaf9ff};
    static final int[] BRASS={0x652e18,0x984422,0xc66733,0xec9653,0xffca88,0xffe8b8};
    static final int[] TEAL={0x1a3440,0x275057,0x3b787f,0x5ca49f,0x9ad1b9,0xd6e8ce};
    static final BufferedImage icon=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);

    static void slug(int x, int y) {
        for(int j=2;j<=29;j++) for(int i=2;i<=29;i++) {
            int along=i-x+y-j, side=i-x+j-y;
            if (along<0 || along>32) continue;
            int width=along<4?6:along==5?4:along<=19?6:along<=23?5:Math.min(4,(34-along)/2);
            if(Math.abs(side)>width) continue;
            int color=STEEL[0];
            if (Math.abs(side)<width && along>1 && along<32) {
                int[] ramp=along<5 || along>=24?STEEL:along>=19?TEAL:BRASS;
                int k=side<-3?3:side<-1?5:side<=0?4:side<=2?3:side<=4?2:1;
                if (along==4 || along==6 || along==18 || along==23) k=1;
                if (along==7 || along==20 || along==25) k=Math.min(k+1,5);
                color=ramp[k];
            }
            icon.setRGB(i,j,0xff000000|color);
        }
    }

    public static void main(String[] args) throws Exception {
        slug(5,21);
        slug(11,27);
        File dst=new File("modules/outpost/src/main/resources/assets/sencly_outpost/textures/item/coil_round.png");
        dst.getParentFile().mkdirs();
        ImageIO.write(icon,"png",dst);
    }
}
