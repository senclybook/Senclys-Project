package plan.sencly;

import static plan.sencly.Words.tr;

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

    static final int W=308,H=248, CYAN=0xff65efda, PALE=0xffd8e7ee, AMBER=0xffffc26c;
    int x,y,period;
    boolean infinite,fuel,renew;
    EditBox capacity;
    Button btnFree,btnStd,btnHard,stock,power,rate,recovery,skyDetail,apply;
    ProductionScreen() { super(tr("settings.title")); }
    @Override public boolean isPauseScreen() { return false; }
    private Button button(int dx,int dy,int w,String text,Button.OnPress action) {
        return addRenderableWidget(Button.builder(text.isEmpty()?Component.empty():tr("settings."+text),action)
            .bounds(x+dx,y+dy,w,18).build());
    }
    @Override protected void init() {
        var values=capacity==null?Production.client:settings();
        x=(width-W)/2;
        y=Math.max(22,(height-H)/2);
        btnFree=button(12,32,92,"free",b->preset(Production.FREE));
        btnStd=button(108,32,92,"std",b->preset(Production.STANDARD));
        btnHard=button(204,32,92,"hard",b->preset(Production.HARD));
        capacity=addRenderableWidget(new EditBox(font,x+100,y+61,105,16,tr("settings.capacity")));
        capacity.setMaxLength(9);
        capacity.setFilter(s->s.matches("[0-9]{0,9}"));
        stock=button(211,60,85,"",b->{infinite=!infinite; refresh();});
        rate=button(100,83,196,"",b->{period=period==5?40:period/2; refresh();});
        power=button(100,106,196,"",b->{fuel=!fuel;refresh();});
        recovery=button(100,129,196,"",b->{renew=!renew;refresh();});
        skyDetail=button(100,152,196,"",b->{OrbitalPreferences.cycle();refresh();});
        button(12,218,91,"cancel",b->onClose());
        apply=button(108,218,188,"apply",b->save());
        preset(values.valid()?values:Production.STANDARD);
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if(button==0 && TeamTechScreen.clickConsoleBar(x,y,2,mx,my)) return true;
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean keyPressed(int keyCode,int scanCode,int modifiers) {
        if(!capacity.isFocused() && OPEN.matches(keyCode,scanCode)) { onClose(); return true; }
        if(keyCode==GLFW.GLFW_KEY_ENTER || keyCode==GLFW.GLFW_KEY_KP_ENTER) { save(); return true; }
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
        recovery.setMessage(tr(infinite?"settings.never":renew?"settings.regen":"settings.spend",OreCell.RECOVERY/1200));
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
        var p=settings();
        apply.active=p.valid();
        super.render(g,mx,my,partial);
        TeamTechScreen.renderConsoleBar(g,font,x,y,2,mx,my);
        g.drawString(font,title,x+12,y+12,CYAN,false);
        String brand="Sencly's Project";
        g.drawString(font,brand,x+W-12-font.width(brand),y+12,0xff91a9c4,false);
        // Active preset underline indicator
        if(p.equals(Production.FREE)) g.fill(x+12,y+50,x+104,y+52,CYAN);
        else if(p.equals(Production.STANDARD)) g.fill(x+108,y+50,x+200,y+52,CYAN);
        else if(p.equals(Production.HARD)) g.fill(x+204,y+50,x+296,y+52,AMBER);
        Component[] labels={tr("settings.capacity"),tr("settings.drill"),tr("settings.power"),tr("settings.renew"),
            Component.translatable("sky.sencly.label")};
        for(int i=0;i<labels.length;i++) g.drawString(font,labels[i],x+13,y+65+i*23,PALE,false);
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
        g.drawString(font,summary,x+13,y+180,AMBER,false);
        g.drawString(font,tr("settings.explain"),x+13,y+196,0xffb2c6d6,false);
        // Preset hover tooltips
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
        g.fill(0,0,width,height,0x9004101c);
        g.fill(x-1,y-1,x+W+1,y+H+1,0xff53768a);
        g.fillGradient(x,y,x+W,y+H,0xff122639,0xff0a1423);
        g.fill(x,y,x+W,y+2,CYAN);
        g.fill(x+12,y+25,x+W-12,y+26,0xff304e61);
        g.fill(x+10,y+153,x+W-10,y+190,0xff102736);
    }
}
