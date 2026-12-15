package plan.sencly;

import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import plan.sencly.TeamTechNet.*;

/** A non-pausing view. Only a fresh station-open packet can create a screen. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class TeamTechScreen extends Screen {
    static final int INK=0xff09131f, PANEL=0xff13283a, LINE=0xff34526a, TEXT=0xffe0edf7,
        DIM=0xff99b1c7, ACTIVE=0xff61eedc, GOLD=0xffffcb72;
    private Snapshot view;
    private boolean personal;
    private String selection;
    private String notice="";
    private int x,y,w,h,step,rowHeight,age,waiting,noticeTicks;
    private TeamTechScreen(Snapshot s){
        super(Component.literal("矩阵研究站"));
        view=s;
        selectNext();
    }
    @SubscribeEvent public static void incoming(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        Snapshot s=TeamTechNet.latest;
        TeamTechNet.latest=null;
        if(s==null || mc.player==null || !mc.player.isAlive()) return;
        if(s.open() && (mc.screen==null || mc.screen instanceof TeamTechScreen)) mc.setScreen(new TeamTechScreen(s));
        else if(mc.screen instanceof TeamTechScreen screen && s.session().equals(screen.view.session())){
            if(!s.team().equals(screen.view.team())){
                screen.selection=null;
                screen.notice="队伍已变，请重选";
                screen.noticeTicks=60;
            }
            screen.view=s;
            screen.age=0;
            if(!s.message().isEmpty()){
                screen.waiting=0;
                screen.notice=s.message();
                screen.noticeTicks=60;
            }
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        w=Math.min(500,width-6);
        h=Math.min(288,height-6);
        x=(width-w)/2;
        y=(height-h)/2;
        step=(w-2)/3;
        rowHeight=(h-84)/3;
    }
    @Override public void tick(){
        if(noticeTicks>0) noticeTicks--;
        if(waiting>0 && --waiting==0) age=119;
        if(++age%40==0 && waiting==0) send("");
    }
    private void send(String id){
        PacketDistributor.sendToServer(new Request(view.session(),view.team(),id));
    }
    private List<Node> visible(){
        return view.nodes().stream().filter(n->n.personal()==personal).toList();
    }
    private void selectNext(){
        var list=visible();
        if(list.isEmpty()) { selection=null; return; }
        selection=list.stream().filter(n->!n.done() && n.ready()).findFirst()
            .orElse(list.getFirst()).id();
    }
    private Node selected(){
        return visible().stream().filter(n->n.id().equals(selection)).findFirst().orElse(null);
    }
    private String reason(Node n){
        if(waiting>0) return "等待确认";
        if(age>=100) return "正在同步";
        if(view.team().isEmpty()) return "队伍不可用";
        if(n==null) return "请选择节点";
        if(n.done()) return "已解锁";
        if(!n.ready()) return "前置未满足";
        if(!view.near()) return "靠近研究站";
        if(!n.affordable(view)) return "矩阵不足";
        return "";
    }
    private int left(Node n){return x+6+step*n.col();}
    private int top(Node n){
        if(personal) return y+35+rowHeight*n.row();
        // Two clean tiers on the tech tree tab: Tier 1 (home matrices) and Tier 2 (spaceflight & titanium).
        return y+48+(rowHeight+20)*n.row();
    }
    private int boxHeight(){return personal?rowHeight-4:rowHeight-2;}
    private boolean in(double mx,double my,int a,int b,int width,int height){
        return mx>=a && mx<a+width && my>=b && my<b+height;
    }
    @Override public boolean mouseClicked(double mx,double my,int key){
        if(key!=0) return false;
        if(in(mx,my,x+w-19,y,19,18)){onClose();return true;}
        if(in(mx,my,x,y,116,18)){
            personal=mx>=x+58;
            selectNext();
            return true;
        }
        for(var n:visible()) if(in(mx,my,left(n),top(n),step-10,boxHeight())){
            selection=n.id();
            noticeTicks=0;
            return true;
        }
        var n=selected();
        if(in(mx,my,x+w-91,y+h-24,85,19) && reason(n).isEmpty()){
            send(n.id());
            waiting=80;
            noticeTicks=0;
            return true;
        }
        return false;
    }
    private void label(GuiGraphics g,String s,int a,int b,int max,int color){
        String clipped=font.width(s)>max?font.plainSubstrByWidth(s,Math.max(0,max-font.width("…")))+"…":s;
        g.drawString(font,clipped,a,b,color,false);
    }
    private static String cost(Node n){
        return ((n.blue()>0?"蓝"+n.blue()+" ":"")+(n.red()>0?"红"+n.red()+" ":"")+(n.yellow()>0?"黄"+n.yellow():"")).stripTrailing();
    }
    private void drawConnector(GuiGraphics g, Node parent, Node child, int color){
        int bh=boxHeight(), bw=step-10;
        int pa=left(parent), pb=top(parent), ca=left(child), cb=top(child);
        if(parent.row()==child.row() && child.col()>parent.col()){
            int mid=(cb+cb+bh)/2;
            g.fill(pa+bw,mid,ca,mid+1,color);
            g.fill(ca-4,mid-2,ca-2,mid+3,color);
        } else {
            // Cross-row DAG connector routed through the gap between row 0 and row 1.
            int pMidX=pa+bw/2, cMidX=ca+bw/2;
            int pBottom=pb+bh, gapY=(pBottom+cb)/2;
            g.fill(pMidX,pBottom,pMidX+1,gapY+1,color);
            g.fill(Math.min(pMidX,cMidX),gapY,Math.max(pMidX,cMidX)+1,gapY+1,color);
            g.fill(cMidX,gapY,cMidX+1,cb,color);
            g.fill(cMidX-2,cb-3,cMidX+3,cb-1,color);
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        g.fill(0,0,width,height,0xa0000611);
        g.fill(x-1,y-1,x+w+1,y+h+1,LINE);
        g.fill(x,y,x+w,y+h,INK);
        g.fill(x,y,x+w,y+18,PANEL);
        int tab=x+(personal?58:0);
        g.fill(tab,y+16,tab+58,y+18,ACTIVE);
        label(g,"解锁科技",x+7,y+5,50,personal?DIM:ACTIVE);
        label(g,"个人强化",x+65,y+5,50,personal?ACTIVE:DIM);
        label(g,view.team().isEmpty()?"队伍不可用":"FTB 队伍共享 · "+view.name(),x+124,y+5,w-145,
            view.team().isEmpty()?GOLD:TEXT);
        label(g,"×",x+w-13,y+5,12,TEXT);
        label(g,"我的矩阵",x+7,y+22,52,DIM);
        label(g,"蓝 "+view.blue(),x+59,y+22,55,0xff75cfff);
        label(g,"红 "+view.red(),x+116,y+22,55,0xffff8886);
        label(g,"黄 "+view.yellow(),x+173,y+22,55,GOLD);
        var list=visible();
        long count=list.stream().filter(Node::done).count();
        label(g,"已解锁 "+count+"/"+list.size(),x+w-77,y+22,73,DIM);
        for(int a=x+8;a<x+w-4;a+=12) for(int b=y+38;b<y+h-50;b+=12) g.fill(a,b,a+1,b+1,0xff253b50);
        if(!personal){
            label(g,"第一阶 · 母星矩阵科研",x+8,y+36,w-16,DIM);
            label(g,"第二阶 · 星际航行与隔壁星钛处理",x+8,y+48+rowHeight+8,w-16,GOLD);
        }
        // Render DAG edges behind node cards.
        for(var n:list){
            for(String pid:n.parents()){
                var parent=list.stream().filter(p->p.id().equals(pid)).findFirst().orElse(null);
                if(parent!=null) drawConnector(g,parent,n,parent.done()?ACTIVE:LINE);
            }
        }
        int bh=boxHeight();
        for(var n:list){
            int a=left(n),b=top(n),r=a+step-10,d=b+bh;
            int state=n.done()?ACTIVE:!n.ready()?DIM:!n.affordable(view)?GOLD:TEXT;
            boolean focus=n.id().equals(selection);
            g.fill(a,b,r,d,focus?ACTIVE:in(mx,my,a,b,r-a,d-b)?TEXT:LINE);
            g.fill(a+1,b+1,r-1,d-1,focus?0xff174154:n.done()?0xff103235:PANEL);
            g.fill(a,b,a+2,d,state);
            label(g,n.title(),a+5,b+3,r-a-8,TEXT);
            String status=n.done()?"已解锁":!n.ready()?"未开放":!n.affordable(view)?"缺矩阵":"可研究";
            label(g,status,a+5,d-11,31,state);
            String price=cost(n);
            if(font.width(price)>r-a-42 && d-b>=36)
                label(g,price,a+5,b+(d-b-8)/2,r-a-8,DIM);
            else label(g,price,a+39,d-11,r-a-42,DIM);
        }
        int f=y+h-48;
        g.fill(x,f,x+w,y+h,PANEL);
        Node n=selected();
        if(n!=null){
            String parent=n.parents().isEmpty()?"无":n.parents().stream()
                .map(pid->list.stream().filter(p->p.id().equals(pid)).map(Node::title).findFirst().orElse(pid))
                .collect(Collectors.joining(" + "));
            String price="消耗："+cost(n);
            int priceWidth=font.width(price);
            label(g,n.title()+"   /   前置："+parent,x+7,f+4,w-22-priceWidth,ACTIVE);
            label(g,price,x+w-7-priceWidth,f+4,priceWidth,ACTIVE);
            label(g,n.detail(),x+7,f+17,w-104,TEXT);
        }
        label(g,noticeTicks>0?notice:personal?"强化对同队成员生效，按等级依次研究。":"点出「星际航行」后可获离开母星前往隔壁首航星的航行许可。",
            x+7,f+33,w-104,noticeTicks>0?GOLD:DIM);
        String why=reason(n);
        g.fill(x+w-91,f+24,x+w-6,f+43,why.isEmpty()?ACTIVE:LINE);
        g.drawCenteredString(font,why.isEmpty()?"提交研究":why,x+w-49,f+29,why.isEmpty()?INK:TEXT);
    }
}
