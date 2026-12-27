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
        // 1280x720 at GUI scales 3 and 2, including the breakpoint for group labels.
        for(int w:new int[]{419,604})for(int h=212;h<=392;h++){
            var layout=new TeamTechScreen.TreeLayout(4,22,w,h);
            checkGrid(layout,TeamTechNet.CAT_TECH,4,5);
            checkGrid(layout,TeamTechNet.CAT_PERSONAL,6,5);
            checkGrid(layout,TeamTechNet.CAT_INFINITE,2,2);
            assert layout.top(TeamTechNet.CAT_TECH,0)==layout.top(TeamTechNet.CAT_TECH,5);
        }
    }
    private static void checkGrid(TeamTechScreen.TreeLayout layout,int tab,int columns,int rows){
        int w=layout.cardWidth(tab),h=layout.cardHeight(tab);
        assert w>=26&&h>=22;
        for(int c=0;c<columns;c++){
            int x=layout.left(tab,c);
            assert x>layout.x()&&x+w<layout.sideX();
            if(c+1<columns)assert x+w<layout.left(tab,c+1);
        }
        for(int r=0;r<rows;r++){
            int top=layout.top(tab,r);
            assert top>layout.y()+41&&top+h<=layout.y()+layout.h()-16;
            if(r+1<rows)assert top+h<layout.top(tab,r+1);
        }
    }
}
