package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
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
import static plan.sencly.TeamTechNet.CAT_TECH;
import static plan.sencly.TeamTechNet.CAT_PERSONAL;
import static plan.sencly.TeamTechNet.CAT_INFINITE;

/** Team tech tree & personal upgrade panel. Opened via [T] once illuminated or at a Matrix Lab. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class TeamTechScreen extends Screen {
    static final KeyMapping OPEN = new KeyMapping("key.sencly.tech_tree", GLFW.GLFW_KEY_T, "key.categories.sencly");
    static final int INK=0xff08121e, PANEL=0xff122536, CARD=0xff142c40, LINE=0xff33526b,
        TEXT=0xffe4f0fa, DIM=0xff8fa9c2, ACTIVE=0xff59eedc, GOLD=0xffffcb72, OK_BG=0xff0f3538;

    private final Map<String,ItemStack> iconCache = new HashMap<>();
    private Snapshot view;
    private int tab; // 0 = team tech, 1 = personal perks, 2 = infinite research
    private int page;
    private boolean queue(){
        return tab==CAT_TECH && hasShiftDown() && view.nodes().stream().anyMatch(n->n.id().equals("parallel_lab") && n.done());
    }
    private int pages(){
        return Math.max(1,((int)view.nodes().stream().filter(n->n.category()==CAT_TECH).count()+19)/20);
    }
    private void page(int offset){
        page=Math.floorMod(page+offset,pages());
        selectNext();
        noticeTicks=0;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(tab==CAT_TECH && dy!=0){ page(dy>0?-1:1); return true; }
        return super.mouseScrolled(mx,my,dx,dy);
    }
    private String selection;
    private String lastClickId;
    private long lastClickAt;
    private String notice="";
    private int x,y,w,h,step,rowHeight,age,waiting,noticeTicks;

    @SubscribeEvent public static void registerKeys(RegisterKeyMappingsEvent e) { e.register(OPEN); }

    private TeamTechScreen(Snapshot s){
        super(tr("tech.title"));
        view=s;
        selectNext();
    }

    private static final String[] CONSOLE_TABS = {
        "console.sencly.tab_tech", "console.sencly.tab_telemetry", "console.sencly.tab_settings"
    };
    private static final int CONSOLE_TAB_W = 74, CONSOLE_TAB_H = 17, CONSOLE_TAB_GAP = 3;

    static void renderConsoleBar(GuiGraphics g, Font font, int panelLeft, int panelTop, int activeIndex, int mx, int my) {
        int barY = Math.max(2, panelTop - 19);
        for (int i = 0; i < CONSOLE_TABS.length; i++) {
            int tx = panelLeft + i * (CONSOLE_TAB_W + CONSOLE_TAB_GAP);
            boolean active = i == activeIndex;
            boolean hover = !active && mx >= tx && mx < tx + CONSOLE_TAB_W && my >= barY && my < barY + CONSOLE_TAB_H;
            int bg = active ? 0xF0143347 : hover ? 0xE011283B : 0xD00B1926;
            int border = active ? ACTIVE : hover ? 0xFF477899 : 0xFF2B4A60;
            int textColor = active ? ACTIVE : hover ? TEXT : 0xFF9BB6CC;
            g.fill(tx, barY, tx + CONSOLE_TAB_W, barY + 1, border);
            g.fill(tx, barY + CONSOLE_TAB_H - 1, tx + CONSOLE_TAB_W, barY + CONSOLE_TAB_H, border);
            g.fill(tx, barY + 1, tx + 1, barY + CONSOLE_TAB_H - 1, border);
            g.fill(tx + CONSOLE_TAB_W - 1, barY + 1, tx + CONSOLE_TAB_W, barY + CONSOLE_TAB_H - 1, border);
            g.fill(tx + 1, barY + 1, tx + CONSOLE_TAB_W - 1, barY + CONSOLE_TAB_H - 1, bg);
            if (active) g.fill(tx, barY, tx + CONSOLE_TAB_W, barY + 2, ACTIVE);
            Component label = Component.translatable(CONSOLE_TABS[i]);
            if (active) label = label.copy().withStyle(ChatFormatting.BOLD);
            g.drawCenteredString(font, label, tx + CONSOLE_TAB_W / 2, barY + 5, textColor);
        }
    }

    static boolean clickConsoleBar(int panelLeft, int panelTop, int activeIndex, double mx, double my) {
        int barY = Math.max(2, panelTop - 19);
        if (my < barY || my >= barY + CONSOLE_TAB_H) return false;
        for (int i = 0; i < CONSOLE_TABS.length; i++) {
            int tx = panelLeft + i * (CONSOLE_TAB_W + CONSOLE_TAB_GAP);
            if (mx >= tx && mx < tx + CONSOLE_TAB_W) {
                if (i == activeIndex) return true;
                var mc = Minecraft.getInstance();
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                if (i == 0) PacketDistributor.sendToServer(new TeamTechNet.OpenRequest());
                else if (i == 1) PacketDistributor.sendToServer(new FactoryTelemetry.Request(true));
                else if (i == 2) mc.setScreen(new ProductionScreen());
                return true;
            }
        }
        return false;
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
        if(s.open() && (mc.screen==null || mc.screen instanceof TeamTechScreen || mc.screen instanceof TelemetryScreen || mc.screen instanceof ProductionScreen)) mc.setScreen(new TeamTechScreen(s));
        else if(mc.screen instanceof TeamTechScreen screen && s.session().equals(screen.view.session())){
            if(!s.team().equals(screen.view.team())){
                screen.selection=null;
                screen.notice=tr("tech.changed").getString();
                screen.noticeTicks=60;
            }
            screen.view=s;
            screen.age=0;
            if(!s.message().isEmpty()){
                screen.waiting=0;
                screen.notice=Component.translatable(s.message()).getString();
                screen.noticeTicks=60;
            }
        }
    }

    @Override public boolean isPauseScreen(){return false;}

    @Override protected void init(){
        w=Math.min(548,width-8);
        h=Math.min(392,height-28);
        x=(width-w)/2;
        y=Math.max(22,(height-h)/2);
        rowHeight=(h-88)/5;
    }

    private int cols(){ return tab==CAT_PERSONAL ? 6 : tab==CAT_INFINITE ? 2 : 4; }
    private int personalHeaderW(){ return Math.min(118, w / 4); }
    private int colStep(){
        if(tab==CAT_PERSONAL) return (w - 14 - personalHeaderW()) / 6;
        return (w - 6) / cols();
    }
    private int cardWidth(){
        return tab==CAT_PERSONAL ? colStep() - 4 : colStep() - 8;
    }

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
            if(item == Items.AIR) item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly:power_data")).orElse(Items.NETHER_STAR);
            return new ItemStack(item);
        });
    }

    private List<Node> visible(){
        return view.nodes().stream().filter(n->n.category()==tab && (tab!=CAT_TECH || n.row()/5==page)).toList();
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
        if(waiting>0) return local("wait");
        if(age>=100) return local("sync");
        if(view.team().isEmpty()) return local("no_team");
        if(n==null) return local("pick");
        if(n.done()) return local("done");
        if(inLab(n))return local("running");
        if(!n.ready()) return local("locked");
        if(!view.canSubmit()) return local("offline");
        if(queue() && view.nodes().stream().filter(TeamTechScreen::inLab).count()>=8)return local("limit");
        if(!canPay(n)) return local("poor");
        return "";
    }

    private void submitSelected(){
        var n=selected();
        if(n!=null && reason(n).isEmpty()){
            send((queue()?"+":"")+n.id());
            waiting=80;
            noticeTicks=0;
        }
    }

    private int left(Node n){
        if(tab==CAT_PERSONAL) return x + 10 + personalHeaderW() + colStep() * n.col();
        return x + 6 + colStep() * n.col();
    }
    private int top(Node n){
        if(tab==CAT_PERSONAL) return y+44+((h-94)/5)*n.row();
        if(tab==CAT_INFINITE) return y+54+((h-108)/2)*n.row();
        if(rowHeight<47) return y+44+rowHeight*(n.row()%5);
        return y+54+rowHeight*(n.row()%5);
    }
    private int boxHeight(){
        if(tab==CAT_PERSONAL) return (h-94)/5-6;
        if(tab==CAT_INFINITE) return (h-108)/2-10;
        return rowHeight-(rowHeight<47?6:18);
    }
    private boolean in(double mx,double my,int a,int b,int width,int height){
        return mx>=a && mx<a+width && my>=b && my<b+height;
    }

    @Override public boolean keyPressed(int keyCode,int scanCode,int modifiers){
        if(OPEN.matches(keyCode, scanCode)){ onClose(); return true; }
        if(tab==CAT_TECH && (keyCode==GLFW.GLFW_KEY_PAGE_UP || keyCode==GLFW.GLFW_KEY_PAGE_DOWN)) {
            page(keyCode==GLFW.GLFW_KEY_PAGE_UP?-1:1);return true;
        }
        if(keyCode==GLFW.GLFW_KEY_TAB){
            tab=(tab+1)%3;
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
        if(clickConsoleBar(x,y,0,mx,my)) return true;
        if(in(mx,my,x+w-20,y,20,20)){onClose();return true;}
        if(tab==CAT_TECH && in(mx,my,x+198,y,64,20)) { page(mx<x+230?-1:1);return true; }
        if(in(mx,my,x,y,195,20)){
            tab=Math.min(2,(int)(mx-x)/65);
            selectNext();
            return true;
        }
        int cw=cardWidth();
        for(var n:visible()) if(in(mx,my,left(n),top(n),cw,boxHeight())){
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
        if(max<=0)return;
        String clipped=font.width(s)>max?font.plainSubstrByWidth(s,Math.max(0,max-font.width("…")))+"…":s;
        g.drawString(font,clipped,a,b,color,false);
    }

    private void fitLabel(GuiGraphics g,String s,int a,int b,int max,int color){
        if(max<=0)return;
        int sw=font.width(s);
        if(sw<=max){ g.drawString(font,s,a,b,color,false); return; }
        float sc=Math.max(0.66f,(float)max/sw);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(a,b+Math.round((1f-sc)*4f),0);
        pose.scale(sc,sc,1f);
        label(g,s,0,0,(int)(max/sc),color);
        pose.popPose();
    }

    private void sectionLabel(GuiGraphics g,String s,int a,int b,int max,int color){
        int sw=Math.min(max,font.width(s));
        // Mask connector lines cleanly behind tier headers so text never clashes with wires.
        g.fill(a-2,b-1,a+sw+2,b+9,INK);
        label(g,s,a,b,max,color);
    }

    private static String local(String key,Object... args){return tr("tech."+key,args).getString();}
    private static boolean inLab(Node n){return n.category()==CAT_TECH&&n.detail().startsWith("#");}
    private boolean canPay(Node n){return queue()?n.queueCost(view):n.affordable(view);}
    private int[] quote(Node n) {
        if(n.category()==CAT_TECH&&(queue()||inLab(n))) {
            var project=plan.sencly.research.ResearchTree.NODES.get(n.id());
            if(project!=null)return project.cost().labCost().quantities();
        }
        return new int[]{n.power(),n.material(),n.fabrication(),n.routing(),n.orbital(),n.deepSpace()};
    }
    private String cost(Node n){
        if(n.done())return "";
        int[] amounts=quote(n);
        var result=new java.util.StringJoiner(" ");
        for(int i=0;i<amounts.length;i++)if(amounts[i]>0) result.add(local("currency."+i)+amounts[i]);
        return result.toString();
    }

    private void drawConnector(GuiGraphics g, Node parent, Node child, int color){
        int bh=boxHeight(), bw=cardWidth();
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

    private static final String[] WALLET_ITEMS={"sencly:power_data","sencly:material_data","sencly:fabrication_data","sencly:routing_data","sencly:orbital_data","sencly:deep_space_data"};
    private static final int[] WALLET_COLORS={0xff75cfff,0xffff8886,GOLD,0xffd78cff,0xff62f7a0,0xffdeeeee};

    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        g.fill(0,0,width,height,0xa4000712);
        renderConsoleBar(g,font,x,y,0,mx,my);
        g.fill(x-1,y-1,x+w+1,y+h+1,LINE);
        g.fill(x,y,x+w,y+h,INK);
        // Header bar with triple tabs: team tech | personal perks | infinite deep-space research
        g.fill(x,y,x+w,y+20,PANEL);
        int tabX=x+tab*65;
        g.fill(tabX,y+18,tabX+65,y+20,tab==CAT_INFINITE?GOLD:ACTIVE);
        label(g,local("projects"),x+6,y+6,55,tab==CAT_TECH?ACTIVE:DIM);
        label(g,local("perks"),x+71,y+6,55,tab==CAT_PERSONAL?ACTIVE:DIM);
        label(g,local("infinite"),x+136,y+6,55,tab==CAT_INFINITE?GOLD:DIM);
        String teamBadge=view.team().isEmpty()?local("no_team"):local(view.unlocked()?"team":"preview",view.name());
        if(tab==CAT_TECH) {
            g.fill(x+198,y+2,x+262,y+18,LINE);
            g.drawCenteredString(font,"‹ "+(page+1)+"/"+pages()+" ›",x+230,y+6,ACTIVE);
        }
        label(g,teamBadge,x+268,y+6,Math.max(0,w-292),view.team().isEmpty()?GOLD:view.unlocked()?TEXT:DIM);
        label(g,"×",x+w-13,y+6,12,TEXT);

        // Matrix wallet bar with live matrix icons & tab completion bar
        g.fill(x,y+20,x+w,y+40,0xff0d1d2d);
        g.fill(x,y+39,x+w,y+40,0xff1e384e);
        int[] balances={view.power(),view.material(),view.fabrication(),view.routing(),view.orbital(),view.deepSpace()};
        boolean wide=w>=420;
        int cell=(w-(wide?104:12))/6;
        for(int i=0;i<6;i++){
            int left=x+6+i*cell;
            g.renderItem(iconStack(WALLET_ITEMS[i]),left,y+22);
            fitLabel(g,(cell<65?"":local("currency."+i)+" ")+balances[i],left+18,y+26,cell-20,WALLET_COLORS[i]);
        }
        var list=visible();
        if(wide){
            int barW=84,barX=x+w-barW-8,barY=y+33;
            if(tab==CAT_INFINITE){
                long totalLv=list.stream().mapToLong(Node::rank).sum();
                fitLabel(g,local("total_lv",totalLv),barX,y+23,barW,GOLD);
                g.fill(barX,barY,barX+barW,barY+3,0xff1c3244);
                if(totalLv>0) g.fill(barX,barY,barX+barW,barY+3,GOLD);
            } else {
                long count=list.stream().filter(Node::done).count();
                fitLabel(g,local("count",count,list.size()),barX,y+23,barW,DIM);
                g.fill(barX,barY,barX+barW,barY+3,0xff1c3244);
                int filled=list.isEmpty()?0:(int)(barW*count/list.size());
                if(filled>0) g.fill(barX,barY,barX+filled,barY+3,ACTIVE);
            }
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
        if(tab==CAT_TECH && rowHeight>=47){
            for(int i=0;i<5;i++) sectionLabel(g,Component.translatable("tech.sencly.group."+(5*page+i)).getString(),
                x+8,y+43+rowHeight*i,w-16,i%2==0?DIM:ACTIVE);
        } else if(tab==CAT_INFINITE) {
            sectionLabel(g,Component.translatable("infinite.sencly.banner").getString(),x+8,y+43,w-16,GOLD);
        }

        // Render node cards with crisp item icons & animated researchable pulse
        int bh=boxHeight(), bw=cardWidth();
        float pulse=0.5f+0.5f*(float)Math.sin(System.currentTimeMillis()/260.0);
        int pulseBorder=lerpColor(0xff2aa9a5,0xff8cfff3,pulse);
        Node hovered=null;
        if(tab==CAT_PERSONAL){
            int hw=personalHeaderW()-4;
            int[] donePerRow=new int[5];
            Node[] rowSample=new Node[5];
            for(var n:list){
                if(n.row()>=0 && n.row()<5){
                    if(rowSample[n.row()]==null) rowSample[n.row()]=n;
                    if(n.done()) donePerRow[n.row()]++;
                }
            }
            for(int rIdx=0;rIdx<5;rIdx++){
                Node sample=rowSample[rIdx];
                if(sample==null) continue;
                int ry=top(sample);
                g.fill(x+6,ry,x+6+hw,ry+bh,0xff0f2030);
                g.fill(x+6,ry,x+8,ry+bh,donePerRow[rIdx]>=6?ACTIVE:LINE);
                int iconY=ry+(bh-16)/2;
                g.renderItem(iconStack(sample.icon()),x+10,iconY);
                String trackName=tr("perk."+sample.title(),0).getString().replaceAll("\\s*0\\s*$","").trim();
                fitLabel(g,trackName,x+29,ry+Math.max(4,(bh-22)/2),hw-27,TEXT);
                fitLabel(g,donePerRow[rIdx]+" / 6",x+29,ry+Math.max(15,(bh-22)/2+12),hw-27,donePerRow[rIdx]>=6?ACTIVE:DIM);
            }
        }
        String[] romans={"I","II","III","IV","V","VI"};
        for(var n:list){
            int a=left(n),b=top(n),r=a+bw,d=b+bh;
            boolean researchable=!n.done() && n.ready() && canPay(n) && view.canSubmit();
            int state=n.done()?ACTIVE:inLab(n)?0xff8bceff:!n.ready()?DIM:!canPay(n)?GOLD:researchable?0xff7ffff2:TEXT;
            boolean focus=n.id().equals(selection);
            boolean hover=in(mx,my,a,b,bw,bh);
            if(hover) hovered=n;
            int border=focus?ACTIVE:hover?TEXT:researchable?pulseBorder:LINE;
            g.fill(a,b,r,d,border);
            g.fill(a+1,b+1,r-1,d-1,focus?0xff174357:n.done()?OK_BG:researchable?0xff12364a:CARD);
            g.fill(a,b,a+3,d,state);
            if(tab==CAT_PERSONAL){
                int tx=a+6, tw=bw-9;
                String tierTag=n.col()>=0&&n.col()<romans.length?romans[n.col()]:Integer.toString(n.col()+1);
                String mark=n.done()?"✓":researchable?"★":!n.ready()?"·":"";
                fitLabel(g,tierTag+(mark.isEmpty()?"":" "+mark),tx,b+4,tw,state);
                if(bh>=32) fitLabel(g,n.localDetail(),tx,b+(bh-8)/2,tw,n.done()?ACTIVE:TEXT);
                String price=n.done()?local("done"):cost(n);
                fitLabel(g,price,tx,d-12,tw,n.done()?ACTIVE:!canPay(n)?GOLD:DIM);
                continue;
            }
            // Icon badge on left inside card
            int iconY=b+(bh-16)/2;
            g.fill(a+6,iconY-1,a+24,iconY+17,0xff0b1926);
            g.renderItem(iconStack(n.icon()), a+7, iconY);
            int tx=a+28, tw=r-tx-5;
            if (bh<25) {
                fitLabel(g,n.localTitle(),tx,b+(bh-9)/2,tw,state);
                continue;
            }
            fitLabel(g,n.localTitle(),tx,b+4,tw,tab==CAT_INFINITE?GOLD:TEXT);
            if(tab==CAT_INFINITE && bh>=58){
                int dy=b+19;
                for(var line:font.getSplitter().splitLines(n.localDetail(),Math.max(40,tw),net.minecraft.network.chat.Style.EMPTY)){
                    if(dy>d-24) break;
                    g.drawString(font,line.getString(),tx,dy,DIM,false);
                    dy+=10;
                }
            }
            String status=local(inLab(n)?"running":n.done()?"done":!n.ready()?"locked":!canPay(n)?"poor":researchable?"ready":"offline");
            fitLabel(g,status,tx,d-13,Math.min(tw,48),state);
            String price=cost(n);
            if(tab!=CAT_INFINITE && !price.isEmpty()&&bh>=40)fitLabel(g,price,tx,b+(bh-8)/2,tw,DIM);
            else if(font.width(price)<=tw-52)label(g,price,tx+52,d-13,tw-52,tab==CAT_INFINITE?GOLD:DIM);
        }

        // Footer detail & research submission bar
        int f=y+h-50;
        g.fill(x,f,x+w,y+h,PANEL);
        g.fill(x,f,x+w,f+1,LINE);
        Node n=selected();
        if(n!=null){
            String parent=n.parents().isEmpty()?local("none"):n.parents().stream()
                .map(pid->view.nodes().stream().filter(p->p.id().equals(pid)).map(Node::localTitle).findFirst().orElse(pid))
                .collect(Collectors.joining(" + "));
            String price=n.done()?"":local(inLab(n)?"paid_quote":queue()?"lab_quote":"price",cost(n));
            int priceWidth=Math.min(w/2,font.width(price));
            fitLabel(g,n.localTitle()+"  /  "+local("prereq",parent),x+8,f+5,w-24-priceWidth,ACTIVE);
            fitLabel(g,price,x+w-8-priceWidth,f+5,priceWidth,ACTIVE);
            fitLabel(g,n.localDetail(),x+8,f+18,w-110,TEXT);
        }
        String hint=noticeTicks>0?notice:local(tab==CAT_PERSONAL?"hint_perk":tab==CAT_INFINITE?"hint_infinite":queue()?"hint_lab":"hint");
        fitLabel(g,hint,x+8,f+34,w-110,noticeTicks>0?GOLD:DIM);
        String why=reason(n);
        boolean readyBtn=why.isEmpty();
        boolean btnHover=in(mx,my,x+w-95,f+25,88,20);
        g.fill(x+w-95,f+25,x+w-7,f+45,readyBtn?(btnHover?0xff8bf8ea:ACTIVE):LINE);
        g.drawCenteredString(font,readyBtn?local(queue()?"queue":"submit"):why,x+w-51,f+31,readyBtn?INK:TEXT);

        if(hovered!=null)renderNodeTooltip(g,hovered,list,mx,my);
        else if(n!=null&&in(mx,my,x+7,f+1,w-110,46))renderNodeTooltip(g,n,list,mx,my);
        else if(in(mx,my,x+6,y+20,6*cell,19))g.renderTooltip(font,iconStack(WALLET_ITEMS[(mx-x-6)/cell]),mx,my);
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
        String badge="  "+(n.done()?"§a✓ "+local("done"):inLab(n)?"§b"+local("running")
            :!n.ready()?"§7"+local("locked"):!view.canSubmit()?"§e"+local("offline")
            :!canPay(n)?"§6"+local("poor"):"§b★ "+local("ready"));
        lines.add(Component.literal("§f"+n.localTitle()+badge));
        for(var line:font.getSplitter().splitLines(n.localDetail(),220,net.minecraft.network.chat.Style.EMPTY)){
            lines.add(Component.literal("§7"+line.getString()));
        }
        if(!n.parents().isEmpty()){
            lines.add(tr("tech.parents"));
            for(String pid:n.parents()){
                Node p=view.nodes().stream().filter(x->x.id().equals(pid)).findFirst().orElse(null);
                boolean ok=p!=null && p.done();
                String pname=p!=null?p.localTitle():pid;
                lines.add(Component.literal((ok?"  §a✓ ":"  §c✗ ")+pname));
            }
        }
        int[] req=quote(n);
        int[] have={view.power(),view.material(),view.fabrication(),view.routing(),view.orbital(),view.deepSpace()};
        if(!n.done())lines.add(tr(inLab(n)?"tech.lab_spent":queue()?"tech.lab_cost":"tech.wallet_cost"));
        for(int i=0;!n.done()&&i<6;i++){
            var sample=iconStack(WALLET_ITEMS[i]).getHoverName();
            if(req[i]<=0) continue;
            if(inLab(n)){
                lines.add(tr("tech.used",sample,req[i]));
            } else if(have[i]>=req[i]){
                lines.add(tr("tech.enough",sample,req[i],have[i]));
            } else {
                lines.add(tr("tech.shortage",sample,req[i],have[i],req[i]-have[i]));
            }
        }
        if(!n.done() && n.ready() && canPay(n) && view.canSubmit()){
            lines.add(tr(queue()?"tech.send_lab":"tech.send"));
        } else if(!n.done() && !view.canSubmit()){
            lines.add(tr("tech.awaken",OPEN.getTranslatedKeyMessage()));
        }
        g.renderComponentTooltip(font,lines,mx,my);
    }
}
