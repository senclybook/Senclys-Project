import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

// Hand-drawn sprites. One character per pixel, nearest-neighbor scaling for PCL.
public class Art {
    static final String KEY = ".#bdgctlwaoh";
    static final int[] RGB = {0, 0x091326, 0x122342, 0x204469, 0x6394a5, 0x08a8b2,
            0x1de4d5, 0x98fff2, 0xfffbe0, 0x975238, 0xff9847, 0xffda79};
    static void write(String path, int scale, String... rows) throws Exception {
        // The build copies authored item sprites first. Only generate missing item art.
        if (path.contains("/assets/sencly/textures/item/") && new File(path).isFile()) return;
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
    static void vein(String path,String name,int a,int b,int c,int d,int e) throws Exception {
        int[] colors={0x353d49,0x515c66,0x65727a,0x778188,0x859299,a,b,c,d,e};
        metal(path,name,colors,
            "2311122322301122","3222232223011201","2011112300153212","0158951015785112",
            "1578765016876123","2066651015655012","3205501120101150","2310032112056760",
            "1222211000579951","0155101560168512","1587650685055112","0579650576010022",
            "1056500151001233","2100122101155022","3221133210586523","2232222100155012");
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
        plate(path,"carbon",0x0b1624,0x0e1c2b,0x182c42,0x32485d);
        plate(path,"alloy",0x243752,0x344e67,0x57768c,0x8ca8b7);
        plate(path,"shell",0x6e8da4,0xa8c2ce,0xe5eff0,0xffffff);
        plate(path,"amber",0xbd4616,0xe4671b,0xff9625,0xffdb79);
        plate(path,"lamp",0x087790,0x0abcc3,0x32f9f5,0xe3ffff);
        plate(path,"hot",0xdc4118,0xff7022,0xffce55,0xfff9b3);
        plate(path,"titan",0x19335a,0x1d5780,0x2987aa,0x6cdceb);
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
        metal(path,"fork",palette,
            "2222222222222222","2111111cc1111112","211111cddc111112","21111cddddc11112",
            "2111ccbccbcc1112","2111111cc1111112","2111111cc1181112","2111111cc1188112",
            "2111111cc118a812","2111111cc888aa82","2111111cc888aa82","2111111cc118a812",
            "2111111cc1188112","2111111cc1181112","2111111cc1111112","2222222222222222");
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
    }
    public static void main(String[] args) throws Exception {
        String root=args[0], item=root+"/assets/sencly/textures/item/";
        String block=root+"/assets/sencly/textures/block/";
        new File(block).mkdirs();
        vein(block,"copper_deposit",0x214851,0x18837b,0x30c6a5,0x83fcd4,0xff9957);
        vein(block,"iron_deposit",0x7c4031,0xb9643b,0xee945d,0xffd190,0xffedd0);
        vein(block,"coal_deposit",0x0f111c,0x1b2130,0x2a3047,0x434f6b,0x98a5c1);
        vein(block,"redstone_deposit",0x500c30,0x9c1545,0xe91d43,0xff4545,0xffb580);
        industrial(block);
        write(item+"power_cell.png",1,
            "......####......",".....#aaha#.....","....##gggg##....","...#wwwwwwwg#...",
            "...#g######g#...","...#g#tttt#g#...","...#g#cccc#g#...","...#g######g#...",
            "...#g#tttt#g#...","...#g#cccc#g#...","...#g######g#...","...#g#tttt#g#...",
            "...#g#cccc#g#...","...#g######g#...","...#wwwaawwg#...","....########....");
        write(item+"wrench.png",1,
            "..........##..#.",".........#ww##w#","........#wc##ww#","........#wc#wwg#",
            "........#wwwwg#.",".......#dgcgg#..","......#dgd###...",".....#dgd#......",
            "....#dgd#.......","...#dgd#........","..#dad#.........",".#doa#..........",
            "#wga#...........","#gcg#...........",".#gd#...........","..##............");
        for(boolean mk2:new boolean[]{false,true}) {
            String tier=mk2?"_mk2":"";
            write(item+"visor"+tier+".png",1,
                "................","................","................","................",
                "....########....","..##wwwwwwww##..",".#ggd######dgg#.","#w#llllllllll#w#",
                mk2?"#a#hhhhhhhhhh#a#":"#a#tttttttttt#a#",mk2?"#g#oaahaaahho#g#":"#g#cctlccctlc#g#",
                ".##dddd##dddd##.","...####..####...","................","................","................","................");
            write(item+"extractor"+tier+".png",1,
                "............##..","...........#lt#.","..........#lcgt#",".........#dg#tc#",
                mk2?"........#aadg##.":"........#wwdg##.",mk2?".......#haoag#..":".......#wgcwg#..",
                "......#dgatg#...",".....#wgdgg#....","....#wclgd#.....","...#dgctg#......",
                "..#agddg#.......",".#aggdg#........",".#gddg#.........","..#cg#..........",
                "...##...........","................");
        }
        write(item+"copper_wire.png",1,
            "................",".......####.....",".....##hooo##...","....#oha##aho#..",
            "...#oh#....#oa#.","..#oh#.....#ho#.","..#oa#....#ho#..","..#oa#...#ho#...",
            "...#oh###ho#....","....#oohho#.....","...#hoaaao#.....","..#ho#...#oh##..",
            ".#ho#.....#ooh#.",".#a#.......###..","..#.............","................");
        write(item+"coil.png",1,
            "..........###...",".........#glg#..",".......###gdg#..","......#hooabd#..",
            ".....#ohaoo##...","....#ooohaho#...","...#hohaoooa#...","..#oooohahoa#...",
            "..#ohaoooa##....","..#oohahoa#.....","..##aooaa#......",".#gg#aaa#.......",
            ".#gdg###........","..#db#..........","...##...........","................");
        write(item+"machine_frame.png",1,
            "......####......","....##glgg##....","..##gg####gg##..",".#gl##....##lg#.",
            ".#gg##....##gg#.",".#gdgg####ggdg#.",".#gd##glgg##dg#.",".#gd..#gg#..dg#.",
            ".#gd..#gd#..dg#.",".#gd..#gd#..dg#.",".#gg###gd###gg#.",".#ddgg#gg#ggdd#.",
            "..##ddggggdd##..","....##dddd##....","......####......","................");
        write(item+"circuit.png",1,
            "................","...#o#o##o#o#...","..#ccccccctcc#..",".#cctcbbcctbc#o.",
            ".ocbtb###ctbc#..",".#cct#ggg#tbc#o.",".ocbc#gdg#ccc#..",".#ctt#ggg#bbc#o.",
            ".ocbc#####ttc#..",".#cttccctcbbc#o.",".ocbbctctttcc#..",".#cccccccccbb#..",
            "..#bbbbbbbbbb#..","...#o#o##o#o#...","................","................");
        write(item+"motor.png",1,
            "................",".........###....",".......##glg#...","......#gggdgg#..",
            ".....#ohoggdg#..","....#ghohogdb#..","...#ggghoaab#...","..#glgggoad#....",
            "..#ggggdga#.....","..#g###gd#......","..##gl#db#......","..#glg###.......",
            ".#glgd#.........",".#gdd#..........","..###...........","................");
        write(item+"terminal.png",1,
            "...........##...", "..........#ho#..", "..........#oa#..", "..........#d#...",
            "...###########..", "..#gggggggggdd#.", "..#g########bd#.", "..#g#bbbbltb#d#.",
            "..#g#bblwttb#d#.", "..#g#bttlcbb#d#.", "..#d#tcbbbbc#b#.", "..#d########bb#.",
            "..#dggdddbbhob#.", "..#baoooabboab#.", "...#bbbbbbbbb#..", "....#########...");
        write(item+"star_core.png",1,
            ".......#........", "......#l#....h..", ".....#lwt#......", "....#lwwtc#.....",
            "...#lwwttcc#.a#.", "..#lwwtttccd#o#.", "..#twtttlccdh#..", ".#ttttllwcho#...",
            "..#ccclwhoad#...", "..#cchhoacdd#...", ".#hhooadcdd#....", "#ooaadccd##.....",
            ".##..#dd##......", "......###...t...", "...c...#........", "................");
        write(item+"micro_crystal.png",1,
            "................",
            ".......##.......",
            "......#ll#......",
            ".....#lwwl#.....",
            ".....#lwttc#....",
            "....#lwtcc#.....",
            "...#lwtc##......",
            "...#wttc#.......",
            "..#lwtcc#.......",
            "..#ttcc#........",
            "..#ttc#.........",
            "...#cc#.........",
            "..#o##c#........",
            ".#oa#.#c#.......",
            ".##....#........",
            "................");
        write(item+"processor.png",1,
            "................",
            "...o.#o.#o.o....",
            "..###g########..",
            "..#gdbbbbbbbb#..",
            "..#dbbbbbbbbd#..",
            "..#db#tttt#bd#..",
            "..#d#tlwwlt#d#..",
            "..#d#tlwwlt#d#..",
            "..#d#tlwwlt#d#..",
            "..#d#tttttt#d#..",
            "..#db#tttt#bd#..",
            "..#dbbbbbbbbd#..",
            "..#gdbbbbbbbb#..",
            "..##########g#..",
            "....o.#o.#o.o...",
            "................");
        write(item+"turbine.png",1,
            "................",
            ".......##.......",
            "......#hlh#.....",
            ".....#hlwwlh#...",
            "..##g#lwttwl#g##",
            ".#gddg#tttt#gddg",
            ".#dbbd#tlwt#dbbd",
            "..##gb#lwwl#bg##",
            "....#g#lwtl#g#..",
            "...#gd#tllt#dg#.",
            "..#ddg#tllt#gdd#",
            "..#dbb##tt##bbd#",
            "...#ddgggggdd#..",
            "....#gdddgg#....",
            ".....######.....",
            "................");
        write(item+"particle_container.png",1,
            "................",
            "....########....",
            "...#gddddddg#...",
            "...#d######d#...",
            "..#g#llllll#g#..",
            "..#g#lwwwwl#g#..",
            "..#g#lwttwl#g#..",
            "..#g#lwttwl#g#..",
            "..#g#lwwwwl#g#..",
            "..#g#llllll#g#..",
            "...#d######d#...",
            "...#gddddddg#...",
            "....########....",
            "....#o#oo#o#....",
            "....########....",
            "................");
        write(item+"space_warper.png",1,
            "................",
            ".....######.....",
            "...##oohhoo##...",
            "..#oohh####hhoo#",
            ".#ohh#tttttt#hho",
            ".#oh#tlwwwwlt#ho",
            ".#oh#tlwtttlt#ho",
            ".#oh#tlwtttlt#ho",
            ".#oh#tlwtttlt#ho",
            ".#oh#tlwwwtlt#ho",
            ".#ohh#tllllt#hho",
            "..#oohh####hhoo#",
            "...##oohhoo##...",
            ".....######.....",
            "................",
            "................");
        write(item+"vacuum_tube.png",1,
            "................",
            ".....######.....",
            "....#llllll#....",
            "...#lwwwwwwl#...",
            "..#lww....wwl#..",
            "..#lw......wl#..",
            "..#lw......wl#..",
            "..#lw......wl#..",
            "..#lw......wl#..",
            "..#lww....wwl#..",
            "...#lwwwwwwl#...",
            "....#cccccc#....",
            "....#gddddg#....",
            "....#oaaaao#....",
            ".....######.....",
            "................");
        write(item+"circuit_board.png",1,
            "................",
            "..aaaaaaaaaaaa..",
            "..a##########a..",
            "..a#aaaaaaaa#a..",
            "..a#a######a#a..",
            "..a#a#aaaa#a#a..",
            "..a#a#a##a#a#a..",
            "..a#a#aaaa#a#a..",
            "..a#a######a#a..",
            "..a#aaaaaaaa#a..",
            "..a##########a..",
            "..aaaaaaaaaaaa..",
            "................",
            "................",
            "................",
            "................");
        write(item+"coated_board.png",1,
            "................",
            "..aaaaaaaaaaaa..",
            "..ahhhhhhhhhha..",
            "..aooooooooooa..",
            "..aooooooooooa..",
            "..aooooooooooa..",
            "..aooooooooooa..",
            "..aooooooooooa..",
            "..aooooooooooa..",
            "..aooooooooooa..",
            "..ahhhhhhhhhha..",
            "..aaaaaaaaaaaa..",
            "................",
            "................",
            "................",
            "................");
        write(root+"/sencly.png",8,
            "..############..", ".#bbbbbbbbbbbb#.", "#bbdbbbbbbbhbbb#", "#bbbbbbccbbobbb#",
            "#bbdbcttltcbbdb#", "#bbbccttlltcbbb#", "#bbd#ccttltbbbo#", "#bbg##ccctboohb#",
            "#bbg##bbbohhbbb#", "#b#g#dbohhbb#db#", "#b#g#ohhbbdd#bb#", "#bbohhd#ddtt#bb#",
            "#boobtt#ttcc#db#", "#bddb########bb#", ".#bbbbbbbbbbbb#.", "..############..");
    }
}
