package plan.sencly.outpost;

import static plan.sencly.Words.tr;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import plan.sencly.SenclyHooks;
import static plan.sencly.outpost.DefenseNet.*;

/** North is always up. The setup screen and the running tactical instrument use the same radar. */
@EventBusSubscriber(modid="sencly_outpost",value=Dist.CLIENT)
public final class CommandScreen extends Screen {
    private static final int INK=0xff08141f, SURFACE=0xff102535, LINE=0xff294252, SEA=0xff55ebdc,
        DUSK=0xff879fae, TEXT=0xffe7faf6, COPPER=0xffffb75f, RED=0xffff735a, PURPLE=0xffbcacff;
    static final int W=368,H=258;
    private static Frame active;
    private static int remaining;
    private Frame view;
    private boolean surge;
    private boolean sent;
    private double scale=1;
    private int x0,y0;

    private CommandScreen(Frame f) {
        super(tr("front.desk"));
        view=f;
        surge=(f.flags()&KEY)!=0;
    }
    @Override public boolean isPauseScreen() { return false; }

    @SubscribeEvent public static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        incoming=null; active=null; remaining=0;
    }

    private static boolean supportedClient(net.minecraft.world.level.Level level) {
        return level != null && (level.dimension() == Level.OVERWORLD
            || level.dimension().location().toString().startsWith(plan.sencly.SectorAtlas.PREFIX));
    }

    @SubscribeEvent public static void update(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || !supportedClient(mc.level)) {
            incoming=null; active=null; remaining=0;
            return;
        }
        if (remaining>0 && --remaining==0) active=null;
        Frame f=incoming;
        if (f==null) return;
        incoming=null;
        if (f.mode()==OPEN) {
            if (mc.screen==null && !SenclyHooks.isCutsceneActive()) mc.setScreen(new CommandScreen(f));
            else PacketDistributor.sendToServer(new Order(f.id(),0));
        } else if (f.mode()==UPDATE || f.mode()==CLOSE) {
            if (mc.screen instanceof CommandScreen screen && screen.view.id()==f.id()) {
                if (f.mode()==CLOSE) { screen.sent=true; screen.onClose(); }
                else screen.view=f;
            }
        } else {
            if (mc.screen instanceof CommandScreen screen) { screen.sent=true; screen.onClose(); }
            active=f;
            remaining=f.mode()==LIVE?20:120;
        }
    }

    @Override protected void init() {
        scale=Math.min(1,Math.min((width-8.0)/W,(height-8.0)/H));
        x0=(int)((width-W*scale)*.5);
        y0=(int)((height-H*scale)*.5);
    }

    @Override public void removed() {
        if (!sent && minecraft.getConnection()!=null) PacketDistributor.sendToServer(new Order(view.id(),0));
        sent=true;
    }

    private void launch() {
        if (!sent && view.reason(surge).isEmpty()) {
            sent=true;
            PacketDistributor.sendToServer(new Order(view.id(),surge?5:3));
            onClose();
        }
    }

    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (key==GLFW.GLFW_KEY_LEFT || key==GLFW.GLFW_KEY_RIGHT || key==GLFW.GLFW_KEY_TAB) {
            surge=key==GLFW.GLFW_KEY_TAB?!surge:key==GLFW.GLFW_KEY_RIGHT;
            return true;
        }
        if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) { launch(); return true; }
        return super.keyPressed(key,scan,modifiers);
    }

    private static boolean inside(int x,int y,int l,int t,int w,int h) {
        return x>=l && x<l+w && y>=t && y<t+h;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (button!=0) return false;
        int x=(int)((mx-x0)/scale),y=(int)((my-y0)/scale);
        if (inside(x,y,338,4,26,23)) onClose();
        else if (inside(x,y,179,38,84,32)) surge=false;
        else if (inside(x,y,269,38,85,32)) surge=true;
        else if (inside(x,y,179,166,175,26)) launch();
        else return super.mouseClicked(mx,my,button);
        return true;
    }

    private static String label(String key,Object... args){return tr("front."+key,args).getString();}
    static String recap(String log){
        var p=log.split("/",-1);
        if(p.length!=7||!"v2".equals(p[0]))return log;
        return label("result",label("1".equals(p[1])?"surge":"defend"),label("1".equals(p[2])?"clear":"stop"),
            p[3],p[4],p[5],p[6]);
    }
    private static void text(GuiGraphics g,String str,int x,int y,int color) {
        g.drawString(Minecraft.getInstance().font,str,x,y,color,false);
    }

    private static void right(GuiGraphics g,String str,int x,int y,int color) {
        text(g,str,x-Minecraft.getInstance().font.width(str),y,color);
    }

    private static void center(GuiGraphics g,String s,int x,int y,int color) {
        text(g,s,x-Minecraft.getInstance().font.width(s)/2,y,color);
    }

    private static void diamond(GuiGraphics g,int x,int y,int r,int c) {
        for (int i=-r;i<=r;i++) {
            int k=r-Math.abs(i);
            g.fill(x-k,y+i,x+k+1,y+i+1,c);
        }
    }

    private static void ring(GuiGraphics g,int x,int y,int r,int color) {
        // One span per row and quadrant keeps rings round at every GUI scale.
        int end=(int)Math.round(r*.707106781);
        for (int i=0;i<=end;i++) {
            int d=(int)Math.round(Math.sqrt(r*r-i*i));
            for (int sx=-1;sx<=1;sx+=2) for (int sy=-1;sy<=1;sy+=2) {
                int ax=x+sx*d,ay=y+sy*i, bx=x+sx*i,by=y+sy*d;
                g.fill(ax,ay,ax+1,ay+1,color);
                g.fill(bx,by,bx+1,by+1,color);
            }
        }
    }

    private static Dot radar(GuiGraphics g,Frame f,int cx,int cy,int r,int mx,int my,int predicted) {
        boolean large=r>40;
        int half=r/2;
        if (large) for (int i=-r;i<=r;i+=r/4) {
            g.fill(cx+i,cy-r,cx+i+1,cy+r+1,0xff152f40);
            g.fill(cx-r,cy+i,cx+r+1,cy+i+1,0xff152f40);
        }
        g.fill(cx-r,cy,cx+r+1,cy+1,LINE); g.fill(cx,cy-r,cx+1,cy+r+1,LINE);
        ring(g,cx,cy,r,0xff426475); ring(g,cx,cy,half,LINE);
        if (large) {
            ring(g,cx,cy,r*3/4,LINE);
            text(g,"N",cx-2,cy-r-10,TEXT);
            text(g,"16 m",cx+r-20,cy+r-8,DUSK);
            for (int k=0;k<64;k++) {
                double a=k*Math.PI/32;
                int x=cx+(int)Math.round((r+3)*Math.cos(a)),y=cy+(int)Math.round((r+3)*Math.sin(a));
                g.fill(x,y,x+1,y+1,(k&3)==0?SEA:LINE);
            }
        }
        var player=Minecraft.getInstance().player;
        double dx=player.getX()-f.front().getX()-.5, dz=player.getZ()-f.front().getZ()-.5;
        double ratio=r/Math.max(16,Math.hypot(dx,dz));
        int px=cx+(int)Math.round(dx*ratio),py=cy+(int)Math.round(dz*ratio);
        double yaw=Math.toRadians(player.getYRot());
        for (int i=2;i<=(large?7:4);i++) {
            int x=px-(int)Math.round(Math.sin(yaw)*i),y=py+(int)Math.round(Math.cos(yaw)*i);
            g.fill(x,y,x+1,y+1,PURPLE);
        }
        diamond(g,px,py,large?2:1,PURPLE);
        Dot hover=null;
        int min=36;
        for (var d:f.dots()) {
            double k=r/Math.max(16,Math.hypot(d.x(),d.z()));
            int x=cx+(int)Math.round(d.x()*k), y=cy+(int)Math.round(d.z()*k);
            if (isDefense(d.kind())) {
                int n=large?3:1;
                g.fill(x-n-1,y-n-1,x+n+2,y+n+2,INK);
                g.fill(x-n,y-n,x+n+1,y+n+1,d.kind()==READY?SEA:DUSK);
                if (large) g.fill(x-1,y-1,x+2,y+2,INK);
                int dist=(mx-x)*(mx-x)+(my-y)*(my-y);
                if (dist<min) { min=dist; hover=d; }
            } else if (d.kind()==SITE) {
                boolean incoming=!large || (predicted&(1<<d.ammo()))!=0;
                diamond(g,x,y,large && incoming?3:1,incoming?COPPER:LINE);
                if (large && incoming) diamond(g,x,y,1,TEXT);
            } else {
                diamond(g,x,y,d.kind()==HEAVY?3:2,RED);
                if (d.kind()==HEAVY) diamond(g,x,y,1,TEXT);
            }
        }
        diamond(g,cx,cy,large?5:2,TEXT);
        diamond(g,cx,cy,large?3:1,INK);
        diamond(g,cx,cy,large?1:0,SEA);
        return hover;
    }

    private void plan(GuiGraphics g,int x,boolean five,boolean hover) {
        int tint=five?COPPER:SEA;
        boolean sel=surge==five;
        g.fill(x,38,x+84,70,sel?(five?0xff432e20:0xff103b40):hover?0xff1c374a:SURFACE);
        g.fill(x,38,x+84,40,sel?tint:hover?DUSK:LINE);
        text(g,label(five?"storm":"routine"),x+7,45,sel?tint:TEXT);
        text(g,label(five?"leader":"raiders"),x+7,57,DUSK);
    }

    private void statistic(GuiGraphics g,int y,String key,String value,int color) {
        text(g,key,181,y,DUSK);
        right(g,value,352,y,color);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        int x=(int)((mx-x0)/scale),y=(int)((my-y0)/scale);
        g.fill(0,0,width,height,0x99040b12);
        g.pose().pushPose();
        g.pose().translate(x0,y0,0);
        g.pose().scale((float)scale,(float)scale,1);
        g.fill(-1,-1,W+1,H+1,0xff3f6071); g.fill(0,0,W,H,INK);
        g.fill(0,0,W,28,SURFACE); g.fill(0,0,94,2,SEA);
        diamond(g,16,14,7,SEA); diamond(g,16,14,4,SURFACE); diamond(g,16,14,1,TEXT);
        text(g,label("command"),31,10,TEXT);
        text(g,label("relay"),90,10,DUSK);
        right(g,view.front().toShortString(),329,10,DUSK);
        center(g,"×",351,10,inside(x,y,338,4,26,23)?RED:TEXT);
        g.fill(10,36,168,192,0xff0c1e2c);
        int pads=0,selected=0;
        for(var d:view.dots())if(d.kind()==SITE)pads|=1<<d.ammo();
        var firstWave=RaidForecast.wave(surge,(view.flags()&OFFWORLD)!=0,1,pads);
        for(var contact:firstWave)selected|=1<<contact.site();
        Dot hover=radar(g,view,89,113,64,x,y,selected);
        plan(g,179,false,inside(x,y,179,38,84,32));
        plan(g,269,true,inside(x,y,269,38,84,32));
        text(g,label(surge?"timer":"duration"),181,77,surge?COPPER:SEA);
        g.fill(179,92,354,93,LINE);
        boolean offworld=(view.flags()&OFFWORLD)!=0;
        String sheets=view.homeStock()==-2||offworld
            ? Integer.toString(view.frontStock())
            : view.frontStock()+" / "+(view.homeStock()<0?label("offline"):Integer.toString(view.homeStock()));
        statistic(g,100,label("sheets"),sheets,(view.flags()&SUPPLY)==0?RED:TEXT);
        statistic(g,116,label("ready"),view.ready()+" / "+view.towers(),view.ready()==0?COPPER:SEA);
        statistic(g,132,label("budget"),label("rounds",view.budget()),view.budget()>0?TEXT:COPPER);
        String reason=view.reason(surge);
        String hint=!reason.isEmpty()?reason:label(view.ready()==0?"manual":"one");
        text(g,font.plainSubstrByWidth(hint,174),180,149,!reason.isEmpty()?RED:DUSK);
        boolean over=inside(x,y,179,166,175,26);
        int accent=surge?COPPER:SEA;
        g.fill(179,166,354,192,reason.isEmpty()?(over?TEXT:accent):SURFACE);
        String launchText;
        if (!reason.isEmpty()) {
            launchText=label("wait");
        } else if (offworld) {
            String key=surge?"launch5_offworld":"launch3_offworld";
            if (net.minecraft.client.resources.language.I18n.exists("text.sencly.front."+key)) {
                launchText=label(key);
            } else {
                String base=label(surge?"launch5":"launch3");
                launchText=surge?base.replace("×3","×5"):base.replace("×1","×2");
            }
        } else {
            launchText=label(surge?"launch5":"launch3");
        }
        center(g,launchText,266,175,reason.isEmpty()?INK:DUSK);
        g.fill(10,199,356,200,LINE);
        if (hover!=null) {
            String stock=hover.ammo()==AMMO_NONE
                ? (net.minecraft.client.resources.language.I18n.exists("text.sencly.front.stock_energy")
                    ? label("stock_energy",hover.power())
                    : label("gun")+" / "+hover.power()+" FE")
                : label("stock",hover.ammo(),hover.power());
            text(g,stock,12,208,hover.kind()==READY?SEA:COPPER);
            String state=label(switch (hover.kind()) {
                case READY -> "able";
                case NO_AMMO -> "ammo";
                case NO_POWER -> "power";
                default -> "halt";
            });
            right(g,state,353,208,TEXT);
        } else {
            diamond(g,15,212,2,COPPER);text(g,label("pad"),22,208,DUSK);
            g.fill(51,210,56,215,SEA);text(g,label("gun"),60,208,DUSK);
            diamond(g,90,212,2,PURPLE);text(g,label("you"),97,208,DUSK);
            String line=view.report().isEmpty()?label("hover"):label("last",recap(view.report()));
            right(g,font.plainSubstrByWidth(line,233),355,208,view.report().isEmpty()?DUSK:TEXT);
        }
        g.fill(10,223,356,224,LINE);
        if(firstWave.isEmpty())text(g,AlertText.text("lost").getString(),12,236,RED);
        else {
            var eta=AlertText.text("first",RaidForecast.seconds(RaidForecast.FIRST));
            text(g,eta.append("  ").append(AlertText.unit(firstWave.getFirst().model(),firstWave.size())).getString(),12,228,COPPER);
            right(g,AlertText.text("north").getString(),354,228,DUSK);
            int col=0;
            for(var contact:firstWave){
                int index=contact.site();
                if((selected&(1<<index))==0)continue;
                selected&=~(1<<index);
                text(g,AlertText.bearing(RaidForecast.dx(index),RaidForecast.dz(index)).getString(),12+col++*115,242,TEXT);
            }
        }
        g.pose().popPose();
    }

    private static void cells(GuiGraphics g,int x,int y,int n,int color) {
        int total=Math.max(3,Math.min(5,n));
        int step=total>3?8:10, w=total>3?6:8;
        for (int i=0;i<total;i++) g.fill(x+i*step,y,x+w+i*step,y+4,i<n?color:LINE);
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        var f=active;
        if (mc.level==null || mc.player==null || f==null || remaining<=0 || mc.screen!=null || mc.options.hideGui
            || !supportedClient(mc.level) || !mc.player.isAlive() || mc.player.isSpectator()
            || SenclyHooks.isCutsceneActive() || mc.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(f.front()))>1600) return;
        var g=event.getGuiGraphics();
        int x=g.guiWidth()-144,y=g.guiWidth()<538?85:9;
        if (f.mode()!=LIVE) {
            int accent=f.mode()==WON?SEA:COPPER;
            String report=mc.font.plainSubstrByWidth(recap(f.report()),Math.max(120,g.guiWidth()-36));
            int w=Math.max(142,mc.font.width(report)+16);
            x=g.guiWidth()-w-9;
            y=Math.min(92,g.guiHeight()-90);
            g.fill(x,y,x+w,y+36,0xe708141f);
            g.fill(x,y,x+w*remaining/120,y+1,accent);
            text(g,label(f.mode()==WON?"safe":"over"),x+8,y+7,accent);
            right(g,f.spent()+" FE",x+w-8,y+7,DUSK);
            text(g,report,x+8,y+21,TEXT);
            return;
        }
        int enemies=f.contacts();
        int accent=enemies==0?SEA:COPPER;
        g.fill(x,y,x+135,y+68,0xe008141f);
        g.fill(x,y,x+135,y+1,LINE);
        g.fill(x,y,x+Math.min(135,135*f.seconds()/(enemies==0?10:30)),y+1,accent);
        radar(g,f,x+32,y+35,25,-20,-20,0);
        text(g,label(f.waves()==5?"surge":"defend")+" "+f.wave()+"/"+f.waves(),x+64,y+7,TEXT);
        right(g,f.seconds()+"s",x+130,y+7,accent);
        text(g,label(enemies==0?"alarm":"hostile",enemies),x+64,y+19,accent);
        text(g,label("shield"),x+64,y+31,SEA); cells(g,x+80,y+33,f.shield(),SEA);
        text(g,label("hull"),x+64,y+42,COPPER); cells(g,x+80,y+44,f.hull(),COPPER);
        String supply=label((f.flags()&SHORTAGE)!=0?"low":f.towers()==0?"hand":f.ready()==0?"halt":"rounds",f.budget());
        text(g,supply,x+64,y+54,(f.flags()&SHORTAGE)!=0||f.towers()>0&&f.ready()==0?RED:DUSK);
        int row=y+68;
        if(enemies==0) {
            var hits=f.dots().stream().filter(d->d.kind()==SITE).toList();
            if(!hits.isEmpty()) {
                var hit=hits.get(Math.floorMod(mc.level.getGameTime()/20L,hits.size()));
                String info=AlertText.bearing(hit.x(),hit.z()).append("  ")
                    .append(AlertText.unit(hit.ammo(),(int)hits.stream().filter(h->h.ammo()==hit.ammo()).count())).getString();
                g.fill(x,row,x+135,row+14,0xe008141f);
                text(g,mc.font.plainSubstrByWidth(info,127),x+4,row+2,COPPER);
                row+=14;
            }
        }
        if ((f.flags()&(CORE_FIRST|ARC_FIRST))!=0) {
            String message=AlertText.text((f.flags()&CORE_FIRST)!=0?"core":"close").getString();
            g.fill(x,row,x+135,row+14,0xe008141f);
            text(g,mc.font.plainSubstrByWidth(message,127),x+4,row+2,RED);
        }
    }
}
