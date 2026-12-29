package plan.sencly;

import static plan.sencly.Words.tr;
import static plan.sencly.ControlDeck.*;

import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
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
import static plan.sencly.TeamTechNet.CAT_TECH;
import static plan.sencly.TeamTechNet.CAT_PERSONAL;
import static plan.sencly.TeamTechNet.CAT_INFINITE;

/** Team tech tree & personal upgrade panel. Opened via [T] once illuminated or at a Matrix Lab. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class TeamTechScreen extends Screen {
    static final KeyMapping OPEN = new KeyMapping("key.sencly.tech_tree", GLFW.GLFW_KEY_T, "key.categories.sencly");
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
    private int noticeColor=AMBER;
    private int x,y,w,h,age,waiting,noticeTicks;
    private TreeLayout layout;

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

    // Unified Modern Aerospace Industrial UI palette (dark-titanium slate + safety-orange & plasma-cyan trim)
    public static final int AERO_SLATE = 0xE8101620;
    public static final int AERO_PANEL = 0xF0141C28;
    public static final int AERO_HEADER = 0xF2172130;
    public static final int AERO_STEEL = 0xFF2E3E52;
    public static final int AERO_ORANGE = 0xFFF28524;
    public static final int AERO_CYAN = 0xFF3CE6F2;

    /** Crisp dark-titanium translucent slate backdrop with safety-orange & plasma-cyan aerospace header trim. */
    public static void aeroShell(GuiGraphics g, int x, int y, int w, int h, int statusAccent) {
        int right = x + w, bottom = y + h;
        g.fill(x + 1, y + 1, right - 1, bottom - 1, AERO_SLATE);
        g.fillGradient(x + 2, y + 2, right - 2, y + 20, AERO_HEADER, 0xEC111824);
        g.renderOutline(x + 1, y + 1, w - 2, h - 2, AERO_STEEL);
        int orangeW = Math.clamp(w / 4, 34, 96);
        int cyanW = Math.clamp(w / 3, 44, 136);
        g.fill(x + 2, y + 1, x + 2 + orangeW, y + 3, AERO_ORANGE);
        g.fill(x + 4 + orangeW, y + 1, Math.min(right - 2, x + 4 + orangeW + cyanW), y + 2, AERO_CYAN);
        g.fill(x + 2, y + 20, right - 2, y + 21, AERO_STEEL);
        g.fill(x + 2, y + 20, x + 2 + Math.min(orangeW, w / 5), y + 21, statusAccent);
        g.fill(x + 6, y + 5, x + 8, y + 16, AERO_ORANGE);
        g.fill(x + 9, y + 5, x + 10, y + 16, AERO_CYAN);
        g.fill(x + 1, bottom - 4, x + 2, bottom - 1, AERO_CYAN);
        g.fill(x + 1, bottom - 2, x + 5, bottom - 1, AERO_CYAN);
        g.fill(right - 2, bottom - 4, right - 1, bottom - 1, AERO_ORANGE);
        g.fill(right - 5, bottom - 2, right - 1, bottom - 1, AERO_ORANGE);
    }

    /** Recessed dark-titanium slate viewport/panel with crisp 1px steel-slate border. */
    public static void aeroSurface(GuiGraphics g, int x, int y, int w, int h, boolean elevated) {
        if (w < 4 || h < 4) return;
        g.fill(x, y, x + w, y + h, elevated ? AERO_PANEL : AERO_SLATE);
        g.renderOutline(x, y, w, h, AERO_STEEL);
    }

    /** High-contrast dark-titanium status pill with colored left telemetry rail & steel border. */
    public static void aeroPill(GuiGraphics g, int x, int y, int w, int h, int accent) {
        if (w < 6 || h < 6) return;
        g.fill(x, y, x + w, y + h, AERO_PANEL);
        g.renderOutline(x, y, w, h, AERO_STEEL);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, accent);
    }

    static void renderConsoleBar(GuiGraphics g, Font font, int panelLeft, int panelTop, int activeIndex, int mx, int my) {
        int barY = Math.max(2, panelTop - 19);
        for (int i = 0; i < CONSOLE_TABS.length; i++) {
            int tx = panelLeft + i * (CONSOLE_TAB_W + CONSOLE_TAB_GAP);
            boolean active = i == activeIndex;
            boolean hover = !active && inside(mx, my, tx, barY, CONSOLE_TAB_W, CONSOLE_TAB_H);
            g.fill(tx, barY, tx + CONSOLE_TAB_W, barY + CONSOLE_TAB_H, active ? AERO_HEADER : hover ? AERO_PANEL : AERO_SLATE);
            g.renderOutline(tx, barY, CONSOLE_TAB_W, CONSOLE_TAB_H, active ? AERO_CYAN : hover ? 0xFF4B647F : AERO_STEEL);
            if (active) {
                g.fill(tx + 1, barY + 1, tx + 22, barY + 3, AERO_ORANGE);
                g.fill(tx + 23, barY + 1, tx + CONSOLE_TAB_W - 1, barY + 2, AERO_CYAN);
                g.fill(tx + 1, barY + CONSOLE_TAB_H - 1, tx + CONSOLE_TAB_W - 1, barY + CONSOLE_TAB_H, AERO_CYAN);
            } else if (hover) {
                g.fill(tx + 1, barY + 1, tx + 16, barY + 2, AERO_ORANGE);
            }
            center(g, Component.translatable(CONSOLE_TABS[i]), tx + 3, barY + 5, CONSOLE_TAB_W - 6, active ? ICE : hover ? BLUE : FAINT);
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
                ControlDeck.click();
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
                screen.noticeColor=AMBER;
                screen.noticeTicks=60;
            }
            screen.view=s;
            screen.age=0;
            if(!s.message().isEmpty()){
                screen.waiting=0;
                screen.notice=Component.translatable(s.message()).getString();
                screen.noticeColor=switch(s.message()){
                    case "tech.sencly.unlocked","message.sencly.queue" -> TEAL;
                    case "tech.sencly.pending","text.sencly.tech.needed" -> ROSE;
                    default -> AMBER;
                };
                screen.noticeTicks=60;
            }
        }
    }

    @Override public boolean isPauseScreen(){return false;}

    @Override protected void init(){
        w=Math.min(604,width-8);
        h=Math.min(392,height-28);
        x=(width-w)/2;
        y=Math.max(22,(height-h)/2);
        layout=new TreeLayout(x,y,w,h);
    }

    // Drawing and hit testing use the same grid at every GUI scale.
    record TreeLayout(int x,int y,int w,int h) {
        int side(){return Math.clamp(w/3,138,176);}
        int sideX(){return x+w-side()-6;}
        int graph(){return w-side()-18;}
        int track(){return Math.clamp(graph()/4,66,100);}
        int pitch(){return (h-59)/5;}
        boolean headers(){return pitch()>=46;}
        int step(int category){
            return switch(category){
                case CAT_PERSONAL -> (graph()-track())/6;
                case CAT_INFINITE -> graph()/2;
                default -> graph()/4;
            };
        }
        int left(int category,int col){
            return x+9+(category==CAT_PERSONAL?track():0)+step(category)*col;
        }
        int top(int category,int row){
            if(category==CAT_INFINITE)return y+57+(h-73)/2*row;
            int offset=category==CAT_TECH&&headers()?12:0;
            return y+45+offset+pitch()*(row%5);
        }
        int cardWidth(int category){return step(category)-6;}
        int cardHeight(int category){
            if(category==CAT_INFINITE)return (h-73)/2-7;
            return pitch()-(category==CAT_TECH&&headers()?18:6);
        }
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
            ControlDeck.click();
            send((queue()?"+":"")+n.id());
            waiting=80;
            noticeTicks=0;
        }
    }

    private int left(Node n){return layout.left(tab,n.col());}
    private int top(Node n){return layout.top(tab,n.row());}
    private int cardWidth(){return layout.cardWidth(tab);}
    private int boxHeight(){return layout.cardHeight(tab);}

    @Override public boolean keyPressed(int keyCode,int scanCode,int modifiers){
        if(OPEN.matches(keyCode, scanCode)){ onClose(); return true; }
        if(tab==CAT_TECH && (keyCode==GLFW.GLFW_KEY_PAGE_UP || keyCode==GLFW.GLFW_KEY_PAGE_DOWN)) {
            page(keyCode==GLFW.GLFW_KEY_PAGE_UP?-1:1);return true;
        }
        if(keyCode==GLFW.GLFW_KEY_TAB){
            ControlDeck.click();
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
        if(inside(mx,my,x+w-20,y,20,20)){ControlDeck.click();onClose();return true;}
        if(tab==CAT_TECH && inside(mx,my,x+198,y,64,20)) { ControlDeck.click();page(mx<x+230?-1:1);return true; }
        if(inside(mx,my,x,y,195,20)){
            ControlDeck.click();
            tab=Math.min(2,(int)(mx-x)/65);
            selectNext();
            return true;
        }
        int cw=cardWidth();
        for(var n:visible()) if(inside(mx,my,left(n),top(n),cw,boxHeight())){
            ControlDeck.click();
            long now=System.currentTimeMillis();
            boolean dbl=n.id().equals(lastClickId) && now-lastClickAt<320;
            lastClickId=n.id();
            lastClickAt=now;
            selection=n.id();
            noticeTicks=0;
            if(dbl) submitSelected();
            return true;
        }
        if(inside(mx,my,x+w-95,y+h-25,88,20)){
            submitSelected();
            return true;
        }
        return false;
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
    private static final String[] WALLET_ITEMS={"sencly:power_data","sencly:material_data","sencly:fabrication_data",
        "sencly:routing_data","sencly:orbital_data","sencly:deep_space_data"};
    private static final String[] ROMANS={"I","II","III","IV","V","VI"};
    private static final String[] TABS={"projects","perks","infinite"};

    private int[] balances(){
        return new int[]{view.power(),view.material(),view.fabrication(),view.routing(),view.orbital(),view.deepSpace()};
    }
    private String state(Node n){
        return n.done()?"done":inLab(n)?"running":!n.ready()?"locked":!view.canSubmit()?"offline":!canPay(n)?"poor":"ready";
    }
    private static int ink(String state){
        return switch(state){
            case "done","running" -> TEAL;
            case "ready","poor" -> AMBER;
            default -> FAINT;
        };
    }
    private static void wire(GuiGraphics g,int a,int b,int c,int d,int color){
        int l=Math.min(a,c),t=Math.min(b,d),r=Math.max(a,c)+1,bot=Math.max(b,d)+1;
        g.fill(l-1,t-1,r+1,bot+1,WELL);
        g.fill(l,t,r,bot,color);
    }

    // Route non-adjacent prerequisites through the gutters, behind the node cards.
    private void drawConnector(GuiGraphics g,Node parent,Node child,int color){
        int bw=cardWidth(),bh=boxHeight();
        int ax=left(parent),ay=top(parent),bx=left(child),by=top(child);
        if(ay==by && Math.abs(ax-bx)==layout.step(tab)){
            int mid=ay+bh/2;
            wire(g,Math.min(ax,bx)+bw,mid,Math.max(ax,bx),mid,color);
            return;
        }
        int from=ax+bw/2,to=bx+bw/2;
        int start=ay+bh,bend=start+2;
        wire(g,from,start,from,bend,color);
        if(ay==by){
            wire(g,from,bend,to,bend,color);
            wire(g,to,bend,to,by+bh,color);
        } else {
            int end=by-3;
            int channel=bx-3;
            if(ay<by && by-ay==layout.pitch()){
                wire(g,from,bend,to,bend,color);
                wire(g,to,bend,to,by,color);
            } else {
                wire(g,from,bend,channel,bend,color);
                wire(g,channel,bend,channel,end,color);
                wire(g,channel,end,to,end,color);
                wire(g,to,end,to,by,color);
            }
            g.fill(to-1,by-2,to+2,by,color);
        }
    }

    private int header(GuiGraphics g,int mx,int my,List<Node> list,int[] have){
        for(int i=0;i<TABS.length;i++){
            int tx=x+i*65;
            boolean hover=inside(mx,my,tx,y,65,20);
            headerTab(g,tx,y,65,20,tr("tech."+TABS[i]),tab==i,hover);
        }
        if(tab==CAT_TECH){
            button(g,x+198,y+3,64,14,Component.literal("‹ "+(page+1)+"/"+pages()+" ›"),BLUE,
                inside(mx,my,x+198,y,64,20),true);
        }
        int label=tab==CAT_TECH?268:205;
        var team=view.team().isEmpty()?tr("tech.no_team"):tr(view.unlocked()?"tech.team":"tech.preview",view.name());
        fit(g,team,x+label,y+6,w-label-24,view.team().isEmpty()?AMBER:FAINT);
        button(g,x+w-19,y+3,15,14,Component.literal("×"),ROSE,inside(mx,my,x+w-20,y,20,20),true);

        // Recessed dark-titanium telemetry wallet bar
        aeroSurface(g,x+5,y+21,w-10,19,true);
        int cell=(w-96)/6;
        for(int i=0;i<6;i++){
            int left=x+6+i*cell;
            if(i>0)g.fill(left-2,y+24,left-1,y+37,AERO_STEEL);
            g.renderItem(iconStack(WALLET_ITEMS[i]),left,y+23);
            String labelText=(cell>=72?local("currency."+i)+" ":"")+have[i];
            fit(g,Component.literal(labelText),left+18,y+27,cell-21,ICE);
        }
        int barX=x+w-87;
        if(tab==CAT_INFINITE){
            long total=list.stream().mapToLong(Node::rank).sum();
            badge(g,barX,y+24,79,tr("tech.total_lv",total),AERO_CYAN);
        } else {
            long count=list.stream().filter(Node::done).count();
            fit(g,tr("tech.count",count,list.size()),barX,y+22,79,FAINT);
            meter(g,barX,y+33,79,6,count,list.size(),AERO_CYAN);
        }
        g.fill(x+6,y+41,x+w-6,y+42,AERO_STEEL);
        return cell;
    }

    private void trackLabels(GuiGraphics g,List<Node> list){
        int bh=boxHeight(),tw=layout.track()-4;
        for(var sample:list){
            if(sample.col()!=0)continue;
            long count=list.stream().filter(n->n.row()==sample.row()&&n.done()).count();
            int top=top(sample);
            card(g,x+6,top,tw,bh,count==6?TEAL:EDGE);
            int offset=tw>78?23:5;
            if(tw>78)g.renderItem(iconStack(sample.icon()),x+10,top+(bh-16)/2);
            String name=tr("perk."+sample.title(),0).getString().replaceAll("\\s*0\\s*$","").trim();
            fit(g,Component.literal(name),x+6+offset,top+bh/2-10,tw-offset-3,ICE);
            fit(g,Component.literal(count+" / 6"),x+6+offset,top+bh/2+1,tw-offset-3,count==6?TEAL:FAINT);
        }
    }

    private void node(GuiGraphics g,Node n,boolean over,int pulse){
        int a=left(n),b=top(n),bw=cardWidth(),bh=boxHeight();
        float light=glow(g,a,b,bw,bh,over);
        b+=press(g,a,b,bw,bh);
        boolean focus=n.id().equals(selection);
        String status=state(n);
        int ink=ink(status);
        int border=switch(status){
            case "ready" -> pulse;
            case "done","running" -> AERO_CYAN;
            default -> AERO_STEEL;
        };
        if(n.done()||status.equals("ready")||focus)
            g.renderOutline(a-1,b-1,bw+2,bh+2,(focus?AERO_CYAN:border)&0xffffff|0x52000000);
        int fill=blend(focus?0xF41B293C:n.done()?AERO_PANEL:AERO_SLATE,0xF422354D,light);
        g.fill(a,b,a+bw,b+bh,fill);
        g.renderOutline(a,b,bw,bh,blend(focus?AERO_CYAN:border,ICE,light));
        int rail=switch(status){
            case "done","running" -> AERO_CYAN;
            case "ready" -> AERO_ORANGE;
            case "poor" -> AMBER;
            default -> AERO_STEEL;
        };
        g.fill(a+1,b+1,a+3,b+bh-1,rail);
        if(focus){
            g.fill(a+3,b+1,a+Math.min(bw-2,24),b+2,AERO_ORANGE);
            g.fill(a+3,b+bh-2,a+bw-3,b+bh-1,AERO_CYAN);
        }
        if(tab==CAT_PERSONAL){
            String rank=n.col()<ROMANS.length?ROMANS[n.col()]:Integer.toString(n.col()+1);
            center(g,Component.literal(rank),a+2,b+bh/2-(bh>=36?11:4),bw-4,ink);
            if(bh>=36)center(g,tr("tech."+status),a+2,b+bh/2+2,bw-4,ink);
            return;
        }

        int iconY=b+(bh-16)/2;
        plate(g,a+3,iconY-1,18,18,BASE);
        g.renderItem(iconStack(n.icon()),a+4,iconY);
        int tx=a+23,tw=bw-26;
        boolean shortCard=bh<26;
        fit(g,Component.literal(n.localTitle()),tx,b+(shortCard?(bh-9)/2:5),tw,
            focus||over||!status.equals("locked")?ICE:FAINT);
        if(shortCard){
            g.fill(a+3,b+3,a+5,b+5,ink);
        } else {
            if(tab==CAT_INFINITE)paragraph(g,n.localDetail(),tx,b+18,tw,bh-34);
            fit(g,tr("tech."+status),tx,b+bh-13,tw,ink);
        }
    }

    private void paragraph(GuiGraphics g,String value,int left,int top,int maxWidth,int maxHeight){
        var lines=font.getSplitter().splitLines(value,maxWidth,net.minecraft.network.chat.Style.EMPTY);
        int visible=Math.min(lines.size(),maxHeight/11);
        for(int i=0;i<visible;i++){
            String line=lines.get(i).getString();
            if(i==visible-1 && lines.size()>visible)line=font.plainSubstrByWidth(line,maxWidth-font.width("…"))+"…";
            g.drawString(font,line,left,top+11*i,ICE,false);
        }
    }

    private int prices(GuiGraphics g,Node n,int top,int[] have){
        int sx=layout.sideX(),sw=layout.side();
        boolean paid=n.done()||inLab(n);
        int[] req=quote(n);
        int count=0;
        for(int amount:req)if(amount>0)count++;
        boolean expanded=layout.headers();
        int height=expanded?Math.max(48,18+16*count):48;
        card(g,sx,top,sw,height,paid||canPay(n)?TEAL:AMBER);
        fit(g,tr(inLab(n)?"tech.spent":n.done()?"tech.base_cost":queue()?"tech.discount":"tech.cost"),sx+7,top+4,sw-14,FAINT);
        if(expanded&&!paid&&count>0)fit(g,tr("tech.balance"),sx+sw-75,top+4,70,FAINT);
        int columns=expanded||count<=2?1:count<=4?2:3;
        int cw=(sw-9)/columns,slot=0;
        if(count==0)fit(g,tr("tech.none"),sx+7,top+23,sw-14,FAINT);
        for(int i=0;i<req.length;i++)if(req[i]>0){
            int ax=sx+6+cw*(slot%columns),ay=top+16+(expanded?16:15)*(slot/columns);
            g.pose().pushPose();
            g.pose().translate(ax,ay,0);
            g.pose().scale(.75f,.75f,1);
            g.renderItem(iconStack(WALLET_ITEMS[i]),0,0);
            g.pose().popPose();
            int color=paid?TEAL:have[i]>=req[i]?ICE:ROSE;
            if(expanded&&!paid){
                fit(g,iconStack(WALLET_ITEMS[i]).getHoverName(),ax+14,ay+2,sw-99,ICE);
                fit(g,Component.literal(have[i]+" / "+req[i]),sx+sw-75,ay+2,69,color);
            }else{
                String name=columns==1?iconStack(WALLET_ITEMS[i]).getHoverName().getString()+" ×":"";
                fit(g,Component.literal(name+req[i]),ax+14,ay+2,cw-16,color);
            }
            slot++;
        }
        return height;
    }

    private Node parent(String id){
        return view.nodes().stream().filter(p->p.id().equals(id)).findFirst().orElse(null);
    }

    private String details(GuiGraphics g,Node n,int[] have,int mx,int my){
        int sx=layout.sideX(),sw=layout.side(),top=y+44,bottom=y+h;
        if(n!=null){
            int detailY=top+32+prices(g,n,top+28,have);
            int detailHeight=bottom-33-detailY;
            int parentHeight=20+14*n.parents().size();
            boolean checklist=!n.parents().isEmpty()&&detailHeight>=parentHeight+64;
            fit(g,Component.literal(n.localTitle()),sx+3,top+(checklist?8:2),sw-6,ICE);
            if(checklist){
                detailHeight-=parentHeight+4;
                int row=bottom-33-parentHeight;
                card(g,sx,row,sw,parentHeight,EDGE);
                section(g,sx+6,row+4,sw-12,tr("tech.parents"));
                for(String id:n.parents()){
                    Node p=parent(id);
                    boolean done=p!=null&&p.done();
                    fit(g,Component.literal((done?"✓  ":"○  ")+(p==null?id:p.localTitle())),sx+7,row+17,sw-14,done?TEAL:AMBER);
                    row+=14;
                }
            }else{
                String parents=n.parents().isEmpty()?local("none"):n.parents().stream()
                    .map(id->{Node p=parent(id);return p==null?id:p.localTitle();})
                    .collect(Collectors.joining(" + "));
                fit(g,tr("tech.prereq",parents),sx+3,top+15,sw-6,FAINT);
            }
            card(g,sx,detailY,sw,detailHeight,BLUE);
            section(g,sx+6,detailY+4,sw-12,tr(tab==CAT_TECH?"tech.unlocks":"tech.effect"));
            paragraph(g,n.localDetail(),sx+7,detailY+17,sw-13,detailHeight-18);
        }
        String why=reason(n);
        boolean ready=why.isEmpty();
        boolean over=inside(mx,my,x+w-95,bottom-25,88,20);
        int color=ready?AMBER:n==null?FAINT:ink(state(n));
        card(g,sx,bottom-29,sw,26,ready?BLUE:color);
        fit(g,ready?tr("tech.ready"):Component.literal(why),sx+6,bottom-20,sw-99,color);
        button(g,x+w-95,bottom-25,88,20,tr(queue()?"tech.queue":"tech.submit"),BLUE,over,ready);
        return over&&!ready?why:null;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        g.fill(0,0,width,height,VEIL);
        int cell;
        Node hovered=null,current;
        String hint,why;
        try(var panel=enter(g,mx,my)){
            renderConsoleBar(g,font,x,y,0,mx,my);
            frame(g,x,y,w,h,AERO_CYAN);
            aeroShell(g,x,y,w,h,AERO_ORANGE);
            // Recessed dark-titanium engineering graph viewport with subtle dot grid
            int gx=x+5,gy=y+43,gw=layout.sideX()-x-9,gh=h-61;
            aeroSurface(g,gx,gy,gw,gh,false);
            for(int dx=gx+10;dx<gx+gw-4;dx+=16)
                for(int dy=gy+10;dy<gy+gh-4;dy+=16)
                    g.fill(dx,dy,dx+1,dy+1,0x283CE6F2);
            var list=visible();
            int[] have=balances();
            cell=header(g,mx,my,list,have);
            int pulse=lerpColor(AERO_STEEL,AERO_ORANGE,.72f+.28f*(float)Math.sin(net.minecraft.Util.getMillis()/300.0));
            for(var n:list){
                for(String id:n.parents()){
                    var parent=list.stream().filter(p->p.id().equals(id)).findFirst().orElse(null);
                    if(parent!=null)drawConnector(g,parent,n,!parent.done()?AERO_STEEL:state(n).equals("ready")?pulse:AERO_CYAN);
                }
            }
            if(tab==CAT_TECH && layout.headers()){
                for(int i=0;i<5;i++){
                    int cy=y+45+layout.pitch()*i;
                    var heading=Component.translatable("tech.sencly.group."+(5*page+i));
                    g.fill(x+7,cy-1,x+Math.min(layout.graph(),font.width(heading)+18),cy+10,AERO_HEADER);
                    g.fill(x+7,cy,x+9,cy+9,AERO_ORANGE);
                    section(g,x+11,cy,layout.graph()-9,heading);
                }
            } else if(tab==CAT_INFINITE){
                section(g,x+8,y+45,layout.graph()-6,Component.translatable("infinite.sencly.banner"));
            } else if(tab==CAT_PERSONAL)trackLabels(g,list);

            for(var n:list){
                boolean over=inside(mx,my,left(n),top(n),cardWidth(),boxHeight());
                if(over)hovered=n;
                node(g,n,over,pulse);
            }
            current=selected();
            why=details(g,current,have,mx,my);
            // Recessed footer telemetry bar
            aeroSurface(g,x+5,y+h-16,layout.sideX()-x-9,13,true);
            g.fill(x+6,y+h-15,x+8,y+h-4,noticeTicks>0?noticeColor:AERO_CYAN);
            hint=noticeTicks>0?notice:local(tab==CAT_PERSONAL?"hint_perk":tab==CAT_INFINITE?"hint_infinite":queue()?"hint_lab":"hint");
            fit(g,Component.literal(hint),x+11,y+h-13,layout.graph()-7,noticeTicks>0?noticeColor:FAINT);
        }
        if(why!=null)g.renderTooltip(font,Component.literal(why),mx,my);
        if(hovered!=null)renderNodeTooltip(g,hovered,mx,my);
        else if(current!=null && inside(mx,my,layout.sideX(),y+44,layout.side(),h-77))renderNodeTooltip(g,current,mx,my);
        else if(inside(mx,my,x+6,y+20,6*cell,19))g.renderTooltip(font,iconStack(WALLET_ITEMS[(mx-x-6)/cell]),mx,my);
        else if(inside(mx,my,x+6,y+h-16,layout.graph(),14)&&font.width(hint)>layout.graph()-4)
            g.renderTooltip(font,Component.literal(hint),mx,my);
    }
    private static int lerpColor(int a,int b,float t){
        int ar=(a>>16)&255, ag=(a>>8)&255, ab=a&255;
        int br=(b>>16)&255, bg=(b>>8)&255, bb=b&255;
        return 0xff000000
            | (((int)(ar+(br-ar)*t)&255)<<16)
            | (((int)(ag+(bg-ag)*t)&255)<<8)
            | ((int)(ab+(bb-ab)*t)&255);
    }

    private void renderNodeTooltip(GuiGraphics g,Node n,int mx,int my){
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
                Node p=parent(pid);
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
