import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Original field-kit sprite and player-layer atlas. Run from project root. */
public class JetpackArt {
    static BufferedImage img;
    static final int[] colours = {
        0x151b23,0x2a323c,0x424f5d,0x687884,0x91a0a5,0xc2caca,0xe1e5da,
        0x8d4426,0xd3762e,0xfbb952,0x1a5557,0x42b2ac,0xb7fff3
    };
    static void row(int x, int y, String pixels) {
        for (int i=0;i<pixels.length();i++) {
            int c=Character.digit(pixels.charAt(i),16);
            if(c>=0) img.setRGB(x+i,y,0xff000000|colours[c]);
        }
    }
    static void draw(int x,int y,String... rows) {
        for(String s:rows) row(x,y++,s);
    }
    static void save(String type) throws Exception {
        ImageIO.write(img,"png",new File("src/main/resources/assets/sencly/textures/"+type+"/jetpack.png"));
    }
    public static void main(String[] args) throws Exception {
        img=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        draw(10,3,
            "..00000000..","..05333320..","..04000020..","000400002000",
            "044544443320","032222222110","024555554210","023011110210",
            "0230cbba0210","0230bbba0210","023011110210","023444443210",
            "021111111210","022444443210","021000000110","022333332210",
            "021000000110","022333332210","021111111110","024388772210",
            "013222221110","000000000000");
        for(int x:new int[]{2,21}) {
            draw(x,4,
              "..00000..","..054320.",".0343220.","045555430","032222210",
              "098888770","076654320","045543320","046543320","045543320",
              "045443320","044443220","043333220","033333220","032222210",
              "098888770","043332210","021111110",".0233210.",".0211110.",
              ".0322220.","032333210","021111110",".0aabba0.","..00000..");
        }
        save("item");
        img=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        for(int i=0;i<32;i++) row(0,i,"2".repeat(32));
        draw(0,3,"34444433444443","22322112232222","32311113231cb1","32311113231bb1",
             "22344443234443","12100001210001","12133331213331","11287721128772");
        draw(0,12,"33335443333333","33336553333333","33335543333333","33334433333333",
             "44334534333453","88879878887987","55436545543654","44335434433543",
             "44335434433543","33334323333432","22223322222332","88779878877987","11112211111221");
        draw(16,12,"2222222222","2222222222","222bbbaa22","3334433344","1112211122");
        save("entity");
    }
}
