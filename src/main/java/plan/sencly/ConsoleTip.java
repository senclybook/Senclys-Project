package plan.sencly;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import static plan.sencly.ControlDeck.*;

/** Non-interactive map readouts. Item and ingredient tooltips stay with Minecraft / JEI. */
public final class ConsoleTip {
    private ConsoleTip(){}
    @FunctionalInterface public interface Occlusion {
        int cost(int left,int top,int right,int bottom);
    }
    record Box(int x,int y){}

    /** Try beside, above and below the cursor. Keep the high-priority marks and the pointer clear. */
    static Box place(int screenW,int screenH,int mx,int my,int w,int h,Occlusion occlusion){
        int min=Integer.MAX_VALUE;
        Box best=null;
        for(int i=0;i<12;i++){
            int x,y;
            if(i<6){
                x=i%2==0?mx+14:mx-w-14;
                y=my-(i<2?h/2:i<4?h-9:9);
            }else{
                x=mx-(i<8?w/2:i<10?w-9:9);
                y=i%2==0?my+15:my-h-15;
            }
            x=Math.clamp(x,3,Math.max(3,screenW-3-w));
            y=Math.clamp(y,3,Math.max(3,screenH-3-h));
            int cost=occlusion==null?0:occlusion.cost(x,y,x+w,y+h);
            if(inside(mx,my,x-9,y-9,w+18,h+18))cost+=10000;
            if(cost<min){
                best=new Box(x,y);min=cost;
                if(cost==0)break;
            }
        }
        return best;
    }

    public static void show(GuiGraphics g,Font font,List<Component> rows,int mx,int my,
                            int accent,boolean separateLast,Occlusion occlusion){
        if(rows.isEmpty())return;
        int width=104;
        for(var row:rows)width=Math.max(width,font.width(row)+17);
        width=Math.min(width,Math.min(192,g.guiWidth()-8));
        int height=separateLast?15:11;
        var lines=new java.util.ArrayList<List<FormattedCharSequence>>(rows.size());
        for(var row:rows){
            var parts=font.split(row,width-16);lines.add(parts);
            height+=parts.size()*11;
        }
        var box=place(g.guiWidth(),g.guiHeight(),mx,my,width,height,occlusion);
        g.pose().pushPose();
        try{
            g.pose().translate(box.x,box.y,310);
            plate(g,-1,-1,width+2,height+3,0x78020b14);
            plate(g,0,0,width,height,0xf0091a2a);
            g.fillGradient(1,1,width-1,Math.min(19,height-1),accent&0xffffff|0x19000000,0x00091625);
            g.renderOutline(0,0,width,height,0xb24f819d);g.fill(0,2,2,height-2,accent);
            int y=6;
            for(int i=0;i<lines.size();i++){
                if(separateLast&&i==lines.size()-1){g.fill(8,y,width-7,y+1,EDGE);y+=4;}
                for(var part:lines.get(i)){
                    g.drawString(font,part,8,y,i==0?ICE:0xffc7deef,false);y+=11;
                }
            }
        }finally{g.pose().popPose();}
    }
}
