package plan.sencly;

import static plan.sencly.Words.tr;
import static plan.sencly.ControlDeck.*;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class ProductionScreen extends Screen {
    static final KeyMapping OPEN=new KeyMapping("key.sencly.production",GLFW.GLFW_KEY_I,"key.categories.sencly");
    @SubscribeEvent public static void register(RegisterKeyMappingsEvent e) { e.register(OPEN); }
    @SubscribeEvent public static void key(ClientTickEvent.Post e) {
        var mc=Minecraft.getInstance();
        while(OPEN.consumeClick()) if(mc.player!=null && mc.screen==null) mc.setScreen(new ProductionScreen());
    }

    static final int W=384;
    private final long openedAt=net.minecraft.Util.getMillis();
    private int h,pitch;
    private static final String[] LABELS={"capacity","drill","power","renew","sky"};
    static int rowPitch(int screenHeight){return Math.clamp((screenHeight-120)/5,24,31);}
    private int row(int index){return 46+pitch*index;}
    int x,y,period;
    boolean infinite,fuel,renew;
    EditBox capacity;
    Button btnFree,btnStd,btnHard,stock,power,rate,recovery,skyDetail,apply;
    ProductionScreen() { super(tr("settings.title")); }
    @Override public boolean isPauseScreen() { return false; }
    private Button button(int dx,int dy,int w,String text,Button.OnPress action){
        return addRenderableWidget(widget(x+dx,y+dy,w,17,text.isEmpty()?Component.empty():tr("settings."+text),action,
            ()->switch(text){
                case "free" -> settings().equals(Production.FREE);
                case "std" -> settings().equals(Production.STANDARD);
                case "hard" -> settings().equals(Production.HARD);
                default -> !text.equals("cancel");
            }));
    }
    @Override protected void init() {
        var values=capacity==null?Production.client:settings();
        pitch=rowPitch(height);
        h=94+5*pitch;
        x=(width-W)/2;
        y=Math.max(22,(height-h)/2);
        btnFree=button(8,24,120,"free",b->preset(Production.FREE));
        btnStd=button(132,24,120,"std",b->preset(Production.STANDARD));
        btnHard=button(256,24,120,"hard",b->preset(Production.HARD));
        int inset=(pitch-19)/2;
        capacity=addRenderableWidget(new EditBox(font,x+178,y+row(0)+inset+4,84,11,tr("settings.capacity")));
        capacity.setBordered(false);
        capacity.setTextColor(ICE);
        capacity.setMaxLength(9);
        capacity.setFilter(s->s.matches("[0-9]{0,9}"));
        stock=button(274,row(0)+inset,96,"",b->{infinite=!infinite;refresh();});
        rate=button(214,row(1)+inset,156,"",b->{period=period==5?40:period/2;refresh();});
        power=button(214,row(2)+inset,156,"",b->{fuel=!fuel;refresh();});
        recovery=button(214,row(3)+inset,156,"",b->{renew=!renew;refresh();});
        skyDetail=button(214,row(4)+inset,156,"",b->{OrbitalPreferences.cycle();refresh();});
        button(8,h-22,116,"cancel",b->onClose());
        apply=button(128,h-22,248,"apply",b->save());
        preset(values.valid()?values:Production.STANDARD);
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if(button==0 && TeamTechScreen.clickConsoleBar(x,y,2,mx,my)) return true;
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean keyPressed(int keyCode,int scanCode,int modifiers) {
        if(!capacity.isFocused() && OPEN.matches(keyCode,scanCode)) { onClose(); return true; }
        if(keyCode==GLFW.GLFW_KEY_ENTER || keyCode==GLFW.GLFW_KEY_KP_ENTER) { ControlDeck.click(); save(); return true; }
        return super.keyPressed(keyCode,scanCode,modifiers);
    }
    void preset(Production p) {
        period=p.period(); infinite=p.infinite(); fuel=p.fuel(); renew=p.renew();
        capacity.setValue(Integer.toString(p.capacity()));
        refresh();
    }
    void refresh() {
        if(infinite && amount()==0) capacity.setValue("10000");
        capacity.setEditable(!infinite);
        stock.setMessage(tr(infinite?"ore.unlimited":"settings.finite"));
        power.setMessage(fuel?tr("settings.coal",Machine.PER_COAL):tr("mine.free"));
        rate.setMessage(tr("settings.rate",settings().speed()));
        recovery.active=!infinite;
        recovery.setMessage(infinite?tr("settings.never"):renew?tr("settings.regen",OreCell.RECOVERY/1200):tr("settings.spend"));
        if(skyDetail!=null) {
            int st=OrbitView.sky().stage();
            skyDetail.setMessage(Component.translatable("sky.sencly.detail."+OrbitalPreferences.detail(),st));
        }
    }
    int amount() { return capacity.getValue().isEmpty()?0:Integer.parseInt(capacity.getValue()); }
    Production settings() { return new Production(amount(),period,infinite,fuel,renew); }
    void save() {
        if(!settings().valid()) return;
        PacketDistributor.sendToServer(settings());
        onClose();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        g.fill(0,0,width,height,VEIL);
        try(var panel=enterHolo(g,mx,my,openedAt,260)){drawDeck(g,mx,my,partial);}
        presetTip(g,mx,my);
    }
    private void drawDeck(GuiGraphics g,int mx,int my,float partial) {
        var p=settings();
        apply.active=p.valid();
        int accent=p.valid()?AERO_CYAN:ROSE;
        super.render(g,mx,my,partial);
        TeamTechScreen.renderConsoleBar(g,font,x,y,2,mx,my);
        statusLed(g,x+14,y+8,accent,p.valid());
        fit(g,title,x+23,y+6,220,ICE);
        badge(g,x+W-116,y+4,108,tr("settings.scope"),AERO_CYAN);
        for(int i=0;i<LABELS.length;i++){
            int baseline=y+row(i)+(pitch-22)/2;
            Component label=i==4?Component.translatable("sky.sencly.label"):tr("settings."+LABELS[i]);
            fit(g,label,x+17,baseline+1,i==0?148:190,ICE);
            fit(g,tr("settings.note."+LABELS[i]),x+17,baseline+11,i==0?150:191,FAINT);
        }
        Component summary;
        if(!p.valid()) summary=tr("settings.error",Production.number(Production.MAX_ORE));
        else {
            long secs=((long)amount()*period+19)/20;
            var life=infinite?tr("ore.unlimited"):Component.literal(String.format(java.util.Locale.ROOT,
                "%d:%02d:%02d",secs/3600,secs/60%60,secs%60));
            int mk2=20/Math.max(Machine.STEP,period/2);
            int mk3=20/Math.max(Machine.STEP,period/4);
            summary=tr("settings.life",life,period/Machine.STEP,mk2,mk3);
        }
        statusLed(g,x+13,y+h-44,p.valid()?TEAL:ROSE,p.valid());
        fit(g,summary,x+22,y+h-46,W-34,p.valid()?TEAL:ROSE);
        fit(g,tr("settings.explain"),x+22,y+h-35,W-34,FAINT);
    }
    private void presetTip(GuiGraphics g,int mx,int my) {
        if(btnFree!=null && btnFree.isHovered()) {
            g.renderComponentTooltip(font,java.util.List.of(
                tr("settings.free"),tr("settings.free.desc")),mx,my);
        } else if(btnStd!=null && btnStd.isHovered()) {
            g.renderComponentTooltip(font,java.util.List.of(
                tr("settings.std"),tr("settings.std.desc",Production.STANDARD.amount())),mx,my);
        } else if(btnHard!=null && btnHard.isHovered()) {
            g.renderComponentTooltip(font,java.util.List.of(
                tr("settings.hard"),tr("settings.hard.desc",Production.HARD.amount())),mx,my);
        }
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        var p=settings();
        holoFrame(g,x,y,W,h,p.valid()?AERO_CYAN:ROSE);
        // Subtle aerospace preset divider trim
        g.fill(x+8,y+43,x+W-8,y+44,AERO_STEEL);
        g.fill(x+8,y+43,x+78,y+44,AERO_ORANGE);
        for(int i=0;i<5;i++){
            int tint=i==0&&!p.valid()?ROSE:i==3&&infinite?FAINT:i==4?AERO_ORANGE:AERO_CYAN;
            card(g,x+8,y+row(i),W-16,pitch-2,tint);
        }
        editFrame(g,x+173,y+row(0)+(pitch-19)/2,95,17,!infinite&&capacity.isFocused());
        // Recessed telemetry summary tray above footer actions
        TeamTechScreen.aeroPill(g,x+8,y+h-49,W-16,24,p.valid()?TEAL:ROSE);
    }
}
