import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

// Core procedural block textures, animated belt track, and PCL logo.
// Additional component and equipment sprites live alongside their recipes.
public class Art {
    static final String KEY = ".#bdgctlwaoh";
    static final int[] RGB = {0, 0x091326, 0x122342, 0x204469, 0x6394a5, 0x08a8b2,
            0x1de4d5, 0x98fff2, 0xfffbe0, 0x975238, 0xff9847, 0xffda79};
    static void write(String path, int scale, String... rows) throws Exception {
        int size = rows.length * scale;
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        for (int y=0; y<size; y++) {
            if (rows[y/scale].length()!=rows.length) throw new IllegalArgumentException(rows[y/scale]);
            for (int x=0; x<size; x++) {
                int id=KEY.indexOf(rows[y/scale].charAt(x/scale));
                if(id!=0) image.setRGB(x,y,0xff000000 | RGB[id]);
            }
        }
        File file=new File(path);
        file.getParentFile().mkdirs();
        ImageIO.write(image,"png",file);
    }
    static void metal(String dir,String name,int[] palette,String... pattern) throws Exception {
        var image=new BufferedImage(16,16,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<16;y++) {
            if(pattern[y].length()!=16) throw new IllegalArgumentException(pattern[y]);
            for(int x=0;x<16;x++) image.setRGB(x,y,palette[Character.digit(pattern[y].charAt(x),16)]);
        }
        ImageIO.write(image,"png",new File(dir+name+".png"));
    }
    // Machined edge highlights, cool ceramic shells and recessed controls.
    static void plate(String path,String name,int edge,int shadow,int base,int glint) throws Exception {
        var img=new BufferedImage(16,16,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<16;y++) for(int x=0;x<16;x++) {
            int color=y==15||x==15?edge:y==0||x==0?glint:y>12||x==14?shadow:base;
            img.setRGB(x,y,color);
        }
        ImageIO.write(img,"png",new File(path+name+".png"));
    }
    static void industrial(String path) throws Exception {
        plate(path,"carbon",0x050a12,0x0e1723,0x182333,0x4b6479);
        plate(path,"alloy",0x192634,0x33475b,0x738c9e,0xc7dce4);
        plate(path,"shell",0x56697c,0x9eb5c3,0xe6eff1,0xffffff);
        plate(path,"amber",0x793622,0xd3711a,0xffb322,0xffec90);
        plate(path,"lamp",0x024c65,0x0788a3,0x23e9f0,0xe3ffff);
        plate(path,"hot",0xdc4118,0xff7022,0xffce55,0xfff9b3);
        plate(path,"titan",0x0a111b,0x142233,0x2e4255,0x718da1);
        int[] palette={0x081626,0x14263b,0x293f56,0x415e74,0x7294a6,0xa6c2d0,
            0xe6f1f4,0xffffff,0xff9b2c,0xf46726,0xffde83,0x08728a,0x1ae1e2,0xb2ffff,0xbb4412,0xffc052};
        metal(path,"vent",palette,
            "4555555555555554","5222222222222223","5211111111111123","5234444444444323",
            "5200000000000023","5211111111111123","5234444444444323","5200000000000023",
            "5211111111111123","5234444444444323","5200000000000023","5211111111111123",
            "5234444444444323","5200000000000023","5222222222222223","3333333333333333");
        metal(path,"hatch",palette,
            "3444555555554443","4553bccccccb3554","4511000000001154","4310111111110134",
            "3200000000000023","3200000000000023","3200000000000023","3200000000000023",
            "3200000000000023","3201111111111023","3212333333332123","8233444444443328",
            "9222222222222229","3422222222222243","1333333333333331","0111111111111110");
        metal(path,"chevron",palette,
            "2333333333333332","3322222222222233","3211111aa1111123","321111affA111123",
            "32111affffa11123","3211aff88ffa1123","321aff8888ffa123","31aff88ee88ffa13",
            "318888e11e888813","31999e1111e99913","3211e118811e1123","3211111881111123",
            "3211111991111123","3211111111111123","3322222222222233","1222222222222221");
        // Four equal taps around the priority ring. Routing is selected in-world.
        metal(path,"fork",palette,
            "2333333333333332","3111111111111113","3151111cc1111513","311111cddc111113",
            "3111111cc1111113","3111118888111113","311c18a11a81c113","31cdca1dd1acdc13",
            "31cdca1dd1acdc13","311c18a11a81c113","3111118888111113","3111111cc1111113",
            "311111cddc111113","3151111cc1111513","3111111111111113","2333333333333332");
        // One block north per ten ticks, matching both half-slot transfers.
        var strip=new BufferedImage(32,320,BufferedImage.TYPE_INT_RGB);
        for(int f=0;f<10;f++) for(int y=0;y<32;y++) for(int x=0;x<32;x++) {
            int v=(y+Math.round(f*3.2f))%32;
            int d=Math.min(x,31-x);
            int c=switch(v%8) { case 0 -> 0x101e30; case 1 -> 0x4c6980; default -> 0x293e54; };
            if(d<2) c=v%8<2?0x647b8a:0x122339;
            if(d>=4) {
                int stripe=Math.floorMod(v-(15-d)*2/3,32);
                if(stripe<5) c=stripe==0?0xd2fffc:stripe==4?0x077d94:0x27ebda;
                if(stripe>=8 && stripe<10) c=0x5ca5b7;
            }
            strip.setRGB(x,y+32*f,c);
        }
        ImageIO.write(strip,"png",new File(path+"track.png"));
        // Periods of 5 and 2.5 ticks per block. A second repeat keeps the magnetic cycle integral.
        for(int tier=1;tier<=2;tier++) {
            BufferedImage track=new BufferedImage(32,160,BufferedImage.TYPE_INT_RGB);
            int accent=tier==1?0xfda849:0xaaabff, rim=tier==1?0x9d5122:0x5953b3;
            for(int frame=0;frame<5;frame++)for(int y=0;y<32;y++)for(int x=0;x<32;x++) {
                int d=Math.min(x,31-x),v=(y+Math.round(frame*6.4f*tier))%32;
                int slot=Math.floorMod(v-(15-d)*2/3,32);
                int c=(v%8==0?0x121b2c:v%8==1?0x495f76:0x233345);
                if(d<=2)c=d==0?0x122132:(v%8<3?accent:rim);
                else if(d>=5 && (slot<5||tier==2&&slot>=8&&slot<10))
                    c=slot==0?0xfff8e5:slot==4?rim:accent;
                track.setRGB(x,y+32*frame,c);
            }
            ImageIO.write(track,"png",new File(path+(tier==1?"timed_track.png":"magnetic_track.png")));
        }
    }
    public static void main(String[] args) throws Exception {
        String root = args[0];
        String block = root + "/assets/sencly/textures/block/";
        new File(block).mkdirs();
        industrial(block);
        if(args.length>1 && args[1].equals("--textures-only"))return;
        write(root+"/sencly.png",8,
            "..############..", ".#bbbbbbbbbbbb#.", "#bbdbbbbbbbhbbb#", "#bbbbbbccbbobbb#",
            "#bbdbcttltcbbdb#", "#bbbccttlltcbbb#", "#bbd#ccttltbbbo#", "#bbg##ccctboohb#",
            "#bbg##bbbohhbbb#", "#b#g#dbohhbb#db#", "#b#g#ohhbbdd#bb#", "#bbohhd#ddtt#bb#",
            "#boobtt#ttcc#db#", "#bddb########bb#", ".#bbbbbbbbbbbb#.", "..############..");
    }
}
