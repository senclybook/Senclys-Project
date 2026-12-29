package plan.sencly;

import java.util.Set;

/** No running client or graphical context required. */
public final class ControlDeckTest {
    public static void main(String[] args) {
        var palette=Set.of(ControlDeck.TEAL,ControlDeck.AMBER,ControlDeck.ROSE,ControlDeck.BLUE,ControlDeck.FAINT);
        assert palette.size()==5;
        for(int color:palette)assert color>>>24==255 && color!=ControlDeck.BASE;
        assert ControlDeck.pixels(-1,5,8)==0;
        assert ControlDeck.pixels(0,2,2)==0;
        assert ControlDeck.pixels(8,1,0)==0;
        assert ControlDeck.pixels(8,Long.MAX_VALUE,-1)==0;
        assert ControlDeck.pixels(8,Long.MIN_VALUE,1)==0;
        assert ControlDeck.pixels(8,0,9)==0;
        assert ControlDeck.pixels(8,9,9)==8;
        assert ControlDeck.pixels(8,Long.MAX_VALUE,9)==8;
        assert ControlDeck.pixels(1,1,2)==1;
        assert ControlDeck.pixels(100,29,100)==29;
        assert ControlDeck.pixels(170,Long.MAX_VALUE-1,Long.MAX_VALUE)==169;
        assert ControlDeck.pixels(Integer.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE)==Integer.MAX_VALUE;
        for(int width:new int[]{1,2,7,66,148,398,Integer.MAX_VALUE}) {
            int previous=0;
            for(int fill=0;fill<=1001;fill++){
                int pixels=ControlDeck.pixels(width,fill,1000);
                assert pixels>=previous && pixels<=width;
                previous=pixels;
            }
        }
        checkMotion();
        checkReadouts();
        var deck=new ControlDeck();
        deck.region(7,10,20,30,14);
        deck.region(8,40,20,31,14);
        deck.region(9,10,34,30,12);
        assert deck.hit(10,20)==7;
        assert deck.hit(39.999,33.999)==7;
        assert deck.hit(40,20)==8;
        assert deck.hit(10,34)==9;
        assert deck.hit(40,34)==-1;
        assert deck.hit(9.999,20)==-1;
        assert deck.hit(10,19.999)==-1;
        assert deck.hit(71,25)==-1;
        assert deck.hit(Double.NaN,20)==-1;
        assert !ControlDeck.inside(0,0,0,0,0,1);
        assert ControlDeck.inside(-4,-7,-5,-9,3,4);
        assert ControlDeck.inside(Integer.MAX_VALUE,5,Integer.MAX_VALUE-1,4,16,6);
        // Verify horizontal DAG layout across all 40 tech nodes, 30 personal ranks, and 4 infinite tracks.
        var layout = new TeamTechScreen.TreeLayout();
        checkHorizontalDag(layout);
        checkCategoryGrid(layout, TeamTechNet.CAT_PERSONAL, 6, 5);
        checkCategoryGrid(layout, TeamTechNet.CAT_INFINITE, 2, 2);
    }
    private static void checkReadouts(){
        for(int width:new int[]{320,410,560,854})for(int height:new int[]{240,282,342}){
            for(int x=0;x<width;x+=13)for(int y=0;y<height;y+=9){
                var box=ConsoleTip.place(width,height,x,y,192,84,null);
                assert box.x()>=3&&box.x()+192<=width-3;
                assert box.y()>=3&&box.y()+84<=height-3;
                assert !ControlDeck.inside(x,y,box.x()-9,box.y()-9,210,102);
            }
        }
        var free=ConsoleTip.place(560,342,218,143,132,61,null);
        assert free.x()>218;
        var avoiding=ConsoleTip.place(560,342,218,143,132,61,
            (x,y,r,b)->ControlDeck.inside(253,143,x,y,r-x,b-y)?150:0);
        assert avoiding.x()+132<218;
    }
    private static void checkMotion(){
        assert DeckMotion.progress(50,22)==0;
        assert DeckMotion.progress(50,50)==0;
        assert DeckMotion.progress(50,95)==.75f;
        assert DeckMotion.progress(50,139)<1;
        assert DeckMotion.progress(50,140)==1;
        assert DeckMotion.progress(50,2000)==1;
        var motion=new DeckMotion(50);
        assert motion.begin(13,17,50)==0&&motion.lift==4;
        float start=motion.glow(10,10,20,10,true);
        assert start>0&&start<.5f;
        motion.down(13,17,0);
        assert !motion.pressed(10,10,20,10); // no action accepted yet
        motion.activate(50);
        assert motion.pressed(10,10,20,10);
        assert !motion.pressed(15,10,20,10);
        assert motion.begin(13,17,95)==.75f&&motion.lift==1;
        float lit=motion.glow(10,10,20,10,true);
        assert lit>start&&lit<1;
        motion.up(1);
        assert motion.begin(13,17,140)==1&&motion.lift==0;
        assert motion.pressed(10,10,20,10); // still held after a different release
        assert motion.glow(10,10,20,10,false)==1;
        motion.begin(35,17,162);
        assert !motion.pressed(30,10,20,10); // dragging across a neighbour
        assert !motion.pressed(10,10,20,10);
        float tail=motion.glow(10,10,20,10,false);
        assert tail>0&&tail<1;
        assert motion.glow(10,10,20,10,true)==tail; // reverse without a pop
        motion.up(0);
        motion.begin(13,17,181);
        assert !motion.pressed(10,10,20,10);
        motion.down(13,17,1);motion.activate(181);motion.up(1);
        assert motion.pressed(10,10,20,10); // a tap shorter than one frame
        motion.begin(13,17,250);
        assert !motion.pressed(10,10,20,10);
        assert motion.glow(10,10,20,10,false)==0; // previous page no longer painted
        assert motion.glow(10,10,20,10,true)==start;
    }
    private static void checkHorizontalDag(TeamTechScreen.TreeLayout layout){
        var nodes = plan.sencly.research.ResearchTree.NODES;
        assert TeamTechNet.HORIZONTAL_DAG.keySet().equals(nodes.keySet()) : "Missing or extra DAG layout key";
        int cw = layout.cardWidth(TeamTechNet.CAT_TECH), ch = layout.cardHeight(TeamTechNet.CAT_TECH);
        assert cw >= 120 && ch >= 38;
        var placed = new java.util.ArrayList<int[]>();
        for (var entry : nodes.entrySet()) {
            int[] pos = TeamTechNet.layout(entry.getKey(), 0);
            int x = layout.worldX(TeamTechNet.CAT_TECH, pos[1]);
            int y = layout.worldY(TeamTechNet.CAT_TECH, pos[0]);
            for (int[] other : placed) {
                boolean overlap = x < other[0] + cw + 8 && x + cw + 8 > other[0]
                    && y < other[1] + ch + 8 && y + ch + 8 > other[1];
                assert !overlap : "Overlapping tech cards for " + entry.getKey();
            }
            placed.add(new int[]{x, y});
            for (String pid : entry.getValue().parents()) {
                int[] pPos = TeamTechNet.layout(pid, 0);
                int px = layout.worldX(TeamTechNet.CAT_TECH, pPos[1]);
                assert px + cw < x : "Parent " + pid + " not strictly left of " + entry.getKey();
            }
        }
    }
    private static void checkCategoryGrid(TeamTechScreen.TreeLayout layout,int tab,int columns,int rows){
        int w=layout.cardWidth(tab),h=layout.cardHeight(tab);
        assert w>=80&&h>=36;
        for(int c=0;c<columns;c++){
            int x=layout.worldX(tab,c);
            if(c+1<columns)assert x+w<layout.worldX(tab,c+1);
        }
        for(int r=0;r<rows;r++){
            int y=layout.worldY(tab,r);
            if(r+1<rows)assert y+h<layout.worldY(tab,r+1);
        }
    }
}
