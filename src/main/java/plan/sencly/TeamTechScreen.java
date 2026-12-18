package plan.sencly;

import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import plan.sencly.TeamTechNet.*;

/** Team tech tree & personal upgrade panel. Opened via [T] once illuminated or at a Matrix Lab. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class TeamTechScreen extends Screen {
    static final KeyMapping OPEN = new KeyMapping("key.sencly.tech_tree", GLFW.GLFW_KEY_T, "key.categories.sencly");
    static final int INK=0xff08121e, PANEL=0xff122536, CARD=0xff142c40, LINE=0xff33526b,
        TEXT=0xffe4f0fa, DIM=0xff8fa9c2, ACTIVE=0xff59eedc, GOLD=0xffffcb72, OK_BG=0xff0f3538;

    private final Map<String,ItemStack> iconCache = new HashMap<>();
    private Snapshot view;
    private boolean personal;
    private String selection;
    private String lastClickId;
    private long lastClickAt;
    private String notice="";
    private int x,y,w,h,step,rowHeight,age,waiting,noticeTicks;

    @SubscribeEvent public static void registerKeys(RegisterKeyMappingsEvent e) { e.register(OPEN); }

    private TeamTechScreen(Snapshot s){
        super(Component.literal("天书工程 · 科技树"));
        view=s;
        selectNext();
    }

    @SubscribeEvent public static void incoming(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        while(OPEN.consumeClick()) {
            if(mc.player!=null && mc.player.isAlive() && mc.screen==null)
                PacketDistributor.sendToServer(new OpenRequest());
        }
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
        w=Math.min(548,width-8);
        h=Math.min(400,height-8);
        x=(width-w)/2;
        y=(height-h)/2;
        rowHeight=(h-88)/5;
    }

    private int cols(){ return personal ? 3 : 4; }
    private int colStep(){ return (w-6)/cols(); }

    @Override public void tick(){
        if(noticeTicks>0) noticeTicks--;
        if(waiting>0 && --waiting==0) age=119;
        if(++age%40==0 && waiting==0) send("");
    }

    private void send(String id){
        PacketDistributor.sendToServer(new Request(view.session(),view.team(),id));
    }

    private ItemStack iconStack(String id){
        return iconCache.computeIfAbsent(id, key -> {
            var rl = ResourceLocation.tryParse(key);
            var item = rl == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.AIR);
            if(item == Items.AIR) item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly:matrix_blue")).orElse(Items.NETHER_STAR);
            return new ItemStack(item);
        });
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
        if(!view.canSubmit()) return "待电磁矩阵点亮";
        if(!n.affordable(view)) return "矩阵不足";
        return "";
    }

    private void submitSelected(){
        var n=selected();
        if(n!=null && reason(n).isEmpty()){
            send(n.id());
            waiting=80;
            noticeTicks=0;
        }
    }

    private int left(Node n){return x+6+colStep()*n.col();}
    private int top(Node n){
        if(personal) return y+44+((h-94)/3)*n.row();
        if(rowHeight<47) return y+44+rowHeight*n.row();
        return y+54+rowHeight*n.row();
    }
    private int boxHeight(){return personal?(h-94)/3-6:rowHeight-(rowHeight<47?6:18);}
    private boolean in(double mx,double my,int a,int b,int width,int height){
        return mx>=a && mx<a+width && my>=b && my<b+height;
    }

    @Override public boolean keyPressed(int keyCode,int scanCode,int modifiers){
        if(OPEN.matches(keyCode, scanCode)){ onClose(); return true; }
        if(keyCode==GLFW.GLFW_KEY_TAB){
            personal=!personal;
            selectNext();
            return true;
        }
        if(keyCode==GLFW.GLFW_KEY_ENTER || keyCode==GLFW.GLFW_KEY_KP_ENTER){
            submitSelected();
            return true;
        }
        if(keyCode==GLFW.GLFW_KEY_LEFT || keyCode==GLFW.GLFW_KEY_RIGHT
                || keyCode==GLFW.GLFW_KEY_UP || keyCode==GLFW.GLFW_KEY_DOWN){
            moveSelection(
                keyCode==GLFW.GLFW_KEY_RIGHT?1:keyCode==GLFW.GLFW_KEY_LEFT?-1:0,
                keyCode==GLFW.GLFW_KEY_DOWN?1:keyCode==GLFW.GLFW_KEY_UP?-1:0);
            return true;
        }
        return super.keyPressed(keyCode,scanCode,modifiers);
    }

    private void moveSelection(int dx,int dy){
        var list=visible();
        if(list.isEmpty()) return;
        var cur=selected();
        if(cur==null){ selection=list.getFirst().id(); return; }
        Node best=null;
        int bestScore=Integer.MAX_VALUE;
        for(var n:list){
            if(n.id().equals(cur.id())) continue;
            int dc=n.col()-cur.col(), dr=n.row()-cur.row();
            if(dx!=0 && Integer.signum(dc)!=dx) continue;
            if(dy!=0 && Integer.signum(dr)!=dy) continue;
            int primary=dx!=0?Math.abs(dc):Math.abs(dr);
            int secondary=dx!=0?Math.abs(dr):Math.abs(dc);
            int score=primary*10+secondary*30;
            if(score<bestScore){ bestScore=score; best=n; }
        }
        if(best!=null){ selection=best.id(); noticeTicks=0; }
    }

    @Override public boolean mouseClicked(double mx,double my,int key){
        if(key!=0) return false;
        if(in(mx,my,x+w-20,y,20,20)){onClose();return true;}
        if(in(mx,my,x,y,144,20)){
            personal=mx>=x+72;
            selectNext();
            return true;
        }
        for(var n:visible()) if(in(mx,my,left(n),top(n),colStep()-8,boxHeight())){
            long now=System.currentTimeMillis();
            boolean dbl=n.id().equals(lastClickId) && now-lastClickAt<320;
            lastClickId=n.id();
            lastClickAt=now;
            selection=n.id();
            noticeTicks=0;
            if(dbl) submitSelected();
            return true;
        }
        if(in(mx,my,x+w-95,y+h-25,88,20)){
            submitSelected();
            return true;
        }
        return false;
    }

    private void label(GuiGraphics g,String s,int a,int b,int max,int color){
        String clipped=font.width(s)>max?font.plainSubstrByWidth(s,Math.max(0,max-font.width("…")))+"…":s;
        g.drawString(font,clipped,a,b,color,false);
    }

    private void fitLabel(GuiGraphics g,String s,int a,int b,int max,int color){
        int sw=font.width(s);
        if(sw<=max){ g.drawString(font,s,a,b,color,false); return; }
        float sc=Math.max(0.66f,(float)max/sw);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(a,b+Math.round((1f-sc)*4f),0);
        pose.scale(sc,sc,1f);
        g.drawString(font,s,0,0,color,false);
        pose.popPose();
    }

    private void sectionLabel(GuiGraphics g,String s,int a,int b,int max,int color){
        int sw=Math.min(max,font.width(s));
        // Mask connector lines cleanly behind tier headers so text never clashes with wires.
        g.fill(a-2,b-1,a+sw+2,b+9,INK);
        label(g,s,a,b,max,color);
    }

    private static String cost(Node n){
        return ((n.blue()>0?"电磁"+n.blue()+" ":"")+(n.red()>0?"能量"+n.red()+" ":"")+(n.yellow()>0?"结构"+n.yellow()+" ":"")
            +(n.purple()>0?"信息"+n.purple()+" ":"")+(n.green()>0?"引力"+n.green():"")).stripTrailing();
    }

    private void drawConnector(GuiGraphics g, Node parent, Node child, int color){
        int bh=boxHeight(), bw=colStep()-8;
        int pa=left(parent), pb=top(parent), ca=left(child), cb=top(child);
        if(parent.row()==child.row() && child.col()==parent.col()+1){
            int mid=(cb+cb+bh)/2;
            g.fill(pa+bw,mid,ca,mid+1,color);
            g.fill(ca-4,mid-2,ca-2,mid+3,color);
        } else if(parent.row()==child.row() && child.col()>parent.col()+1){
            // Skip-column arc just below the cards so energy -> structure stays clear of tier headers.
            int pMidX=pa+bw/2, cMidX=ca+bw/2, pBot=pb+bh, arcY=pBot+3;
            g.fill(pMidX,pBot,pMidX+1,arcY+1,color);
            g.fill(Math.min(pMidX,cMidX),arcY,Math.max(pMidX,cMidX)+1,arcY+1,color);
            g.fill(cMidX,pBot,cMidX+1,arcY+1,color);
            g.fill(cMidX-2,pBot+1,cMidX+3,pBot+3,color);
        } else {
            int pMidX=pa+bw/2, cMidX=ca+bw/2;
            int pBottom=pb+bh, gapY=Math.min(cb-6, pBottom+6);
            g.fill(pMidX,pBottom,pMidX+1,gapY+1,color);
            g.fill(Math.min(pMidX,cMidX),gapY,Math.max(pMidX,cMidX)+1,gapY+1,color);
            g.fill(cMidX,gapY,cMidX+1,cb,color);
            g.fill(cMidX-2,cb-3,cMidX+3,cb-1,color);
        }
    }

    private static final String[] WALLET_ITEMS={"sencly:matrix_blue","sencly:matrix_red","sencly:matrix_yellow","sencly:matrix_purple","sencly:matrix_green"};
    private static final String[] WALLET_LABELS={"电磁","能量","结构","信息","引力"};
    private static final int[] WALLET_COLORS={0xff75cfff,0xffff8886,GOLD,0xffd78cff,0xff62f7a0};

    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        g.fill(0,0,width,height,0xa4000712);
        g.fill(x-1,y-1,x+w+1,y+h+1,LINE);
        g.fill(x,y,x+w,y+h,INK);
        // Header bar with dual tabs
        g.fill(x,y,x+w,y+20,PANEL);
        int tab=x+(personal?72:0);
        g.fill(tab,y+18,tab+72,y+20,ACTIVE);
        label(g,"解锁新内容",x+8,y+6,60,personal?DIM:ACTIVE);
        label(g,"个人强化",x+86,y+6,56,personal?ACTIVE:DIM);
        String teamBadge=view.team().isEmpty()?"队伍不可用":"队伍共享 · "+view.name()+(view.unlocked()?" · [T] 远程科研":" · 研究站预览");
        label(g,teamBadge,x+152,y+6,w-176,view.team().isEmpty()?GOLD:view.unlocked()?TEXT:DIM);
        label(g,"×",x+w-13,y+6,12,TEXT);

        // Matrix wallet bar with live matrix icons & tab completion bar
        g.fill(x,y+20,x+w,y+40,0xff0d1d2d);
        g.fill(x,y+39,x+w,y+40,0xff1e384e);
        int[] balances={view.blue(),view.red(),view.yellow(),view.purple(),view.green()};
        boolean wide=w>=420;
        int cell=(w-(wide?104:12))/5;
        for(int i=0;i<5;i++){
            int left=x+6+i*cell;
            g.renderItem(iconStack(WALLET_ITEMS[i]),left,y+22);
            label(g,WALLET_LABELS[i]+" "+balances[i],left+18,y+26,cell-20,WALLET_COLORS[i]);
        }
        var list=visible();
        if(wide){
            long count=list.stream().filter(Node::done).count();
            int barW=84,barX=x+w-barW-8,barY=y+33;
            label(g,"已解锁 "+count+"/"+list.size(),barX,y+23,barW,DIM);
            g.fill(barX,barY,barX+barW,barY+3,0xff1c3244);
            int filled=list.isEmpty()?0:(int)(barW*count/list.size());
            if(filled>0) g.fill(barX,barY,barX+filled,barY+3,ACTIVE);
        }

        // Subtle tech-grid dots
        for(int a=x+10;a<x+w-6;a+=14) for(int b=y+46;b<y+h-54;b+=14) g.fill(a,b,a+1,b+1,0xff20364a);

        // Render DAG edges behind tier headers and node cards
        for(var n:list){
            for(String pid:n.parents()){
                var parent=list.stream().filter(p->p.id().equals(pid)).findFirst().orElse(null);
                if(parent!=null) drawConnector(g,parent,n,parent.done()?ACTIVE:LINE);
            }
        }
        if(!personal && rowHeight>=47){
            sectionLabel(g,"01   母星材料   /   冶金与化工并行",x+8,y+43,w-16,DIM);
            sectionLabel(g,"02   精密制造   /   飞控与首航",x+8,y+43+rowHeight,w-16,GOLD);
            sectionLabel(g,"03   异星工业   /   钛合金与信息矩阵",x+8,y+43+rowHeight*2,w-16,0xffd1a6fb);
            sectionLabel(g,"04   恒星工程   /   星际运输与戴森系统",x+8,y+43+rowHeight*3,w-16,ACTIVE);
            sectionLabel(g,"05   深空能源   /   反物质与宇宙矩阵",x+8,y+43+rowHeight*4,w-16,DIM);
        }

        // Render node cards with crisp item icons & animated researchable pulse
        int bh=boxHeight(), bw=colStep()-8;
        float pulse=0.5f+0.5f*(float)Math.sin(System.currentTimeMillis()/260.0);
        int pulseBorder=lerpColor(0xff2aa9a5,0xff8cfff3,pulse);
        Node hovered=null;
        for(var n:list){
            int a=left(n),b=top(n),r=a+bw,d=b+bh;
            boolean researchable=!n.done() && n.ready() && n.affordable(view) && view.canSubmit();
            int state=n.done()?ACTIVE:!n.ready()?DIM:!n.affordable(view)?GOLD:researchable?0xff7ffff2:TEXT;
            boolean focus=n.id().equals(selection);
            boolean hover=in(mx,my,a,b,bw,bh);
            if(hover) hovered=n;
            int border=focus?ACTIVE:hover?TEXT:researchable?pulseBorder:LINE;
            g.fill(a,b,r,d,border);
            g.fill(a+1,b+1,r-1,d-1,focus?0xff174357:n.done()?OK_BG:researchable?0xff12364a:CARD);
            g.fill(a,b,a+3,d,state);
            // Icon badge on left inside card
            int iconY=b+(bh-16)/2;
            g.fill(a+6,iconY-1,a+24,iconY+17,0xff0b1926);
            g.renderItem(iconStack(n.icon()), a+7, iconY);
            int tx=a+28, tw=r-tx-5;
            if (bh<25) {
                fitLabel(g,n.title(),tx,b+(bh-9)/2,tw,state);
                continue;
            }
            fitLabel(g,n.title(),tx,b+4,tw,TEXT);
            String status=n.done()?"✓已解锁":!n.ready()?"未开放":!n.affordable(view)?"缺矩阵":researchable?"★可研究":"待点亮";
            label(g,status,tx,d-13,38,state);
            String price=cost(n);
            if(font.width(price)>tw-40 && bh>=40)
                fitLabel(g,price,tx,b+(bh-8)/2,tw,DIM);
            else label(g,price,tx+40,d-13,Math.max(10,tw-40),DIM);
        }

        // Footer detail & research submission bar
        int f=y+h-50;
        g.fill(x,f,x+w,y+h,PANEL);
        g.fill(x,f,x+w,f+1,LINE);
        Node n=selected();
        if(n!=null){
            String parent=n.parents().isEmpty()?"无":n.parents().stream()
                .map(pid->list.stream().filter(p->p.id().equals(pid)).map(Node::title).findFirst().orElse(pid))
                .collect(Collectors.joining(" + "));
            String price="消耗："+cost(n);
            int priceWidth=font.width(price);
            label(g,n.title()+"   /   前置："+parent,x+8,f+5,w-24-priceWidth,ACTIVE);
            label(g,price,x+w-8-priceWidth,f+5,priceWidth,ACTIVE);
            label(g,n.detail(),x+8,f+18,w-110,TEXT);
        }
        String hint=noticeTicks>0?notice:personal
            ?"同队共享强化，按 电磁 → 能量 → 结构 依次升级 · 方向键/Tab 切页 · [T] 关闭"
            :"悬停节点看完整说明与矩阵缺口 · 双击或 [Enter] 提交 · 方向键导航 · [T] 关闭";
        label(g,hint,x+8,f+34,w-110,noticeTicks>0?GOLD:DIM);
        String why=reason(n);
        boolean readyBtn=why.isEmpty();
        boolean btnHover=in(mx,my,x+w-95,f+25,88,20);
        g.fill(x+w-95,f+25,x+w-7,f+45,readyBtn?(btnHover?0xff8bf8ea:ACTIVE):LINE);
        g.drawCenteredString(font,readyBtn?"提交研究":why,x+w-51,f+31,readyBtn?INK:TEXT);

        if(hovered!=null){
            renderNodeTooltip(g,hovered,list,mx,my);
        }
    }

    private static int lerpColor(int a,int b,float t){
        int ar=(a>>16)&255, ag=(a>>8)&255, ab=a&255;
        int br=(b>>16)&255, bg=(b>>8)&255, bb=b&255;
        return 0xff000000
            | (((int)(ar+(br-ar)*t)&255)<<16)
            | (((int)(ag+(bg-ag)*t)&255)<<8)
            | ((int)(ab+(bb-ab)*t)&255);
    }

    private void renderNodeTooltip(GuiGraphics g,Node n,List<Node> list,int mx,int my){
        List<Component> lines=new ArrayList<>();
        String badge=n.done()?" §a[✓ 已解锁]"
            :!n.ready()?" §7[前置未满足]"
            :!view.canSubmit()?" §e[待电磁矩阵点亮]"
            :!n.affordable(view)?" §6[矩阵不足]"
            :" §b[★ 可立即研究]";
        lines.add(Component.literal("§f"+n.title()+badge));
        for(var line:font.getSplitter().splitLines(n.detail(),220,net.minecraft.network.chat.Style.EMPTY)){
            lines.add(Component.literal("§7"+line.getString()));
        }
        if(!n.parents().isEmpty()){
            lines.add(Component.literal("§3前置科技："));
            for(String pid:n.parents()){
                Node p=list.stream().filter(x->x.id().equals(pid)).findFirst().orElse(null);
                boolean ok=p!=null && p.done();
                String pname=p!=null?p.title():pid;
                lines.add(Component.literal((ok?"  §a✓ ":"  §c✗ ")+pname));
            }
        }
        int[] req={n.blue(),n.red(),n.yellow(),n.purple(),n.green()};
        int[] have={view.blue(),view.red(),view.yellow(),view.purple(),view.green()};
        String[] names={"电磁矩阵","能量矩阵","结构矩阵","信息矩阵","引力矩阵"};
        lines.add(Component.literal("§3研究消耗（对比背包）："));
        for(int i=0;i<5;i++){
            if(req[i]<=0) continue;
            if(n.done()){
                lines.add(Component.literal("  §7· "+names[i]+" ×"+req[i]+"（已投入）"));
            } else if(have[i]>=req[i]){
                lines.add(Component.literal("  §a✓ "+names[i]+" ×"+req[i]+"（背包 "+have[i]+"）"));
            } else {
                lines.add(Component.literal("  §c✗ "+names[i]+" ×"+req[i]+"（背包 "+have[i]+"，缺 "+(req[i]-have[i])+"）"));
            }
        }
        if(!n.done() && n.ready() && n.affordable(view) && view.canSubmit()){
            lines.add(Component.literal("§b▶ 双击节点或按 [Enter] 提交研究"));
        } else if(!n.done() && !view.canSubmit()){
            lines.add(Component.literal("§e先合成 1 枚电磁矩阵点亮科技树即可按 [T] 远程研究"));
        }
        g.renderComponentTooltip(font,lines,mx,my);
    }
}
