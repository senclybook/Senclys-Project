package plan.sencly;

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

    static final int W=308,H=226, CYAN=0xff65efda, PALE=0xffd8e7ee, AMBER=0xffffc26c;
    int x,y,period;
    boolean infinite,fuel,renew;
    EditBox capacity;
    Button btnFree,btnStd,btnHard,stock,power,rate,recovery,apply;
    ProductionScreen() { super(Component.literal("天书工程 · 采运设置")); }
    @Override public boolean isPauseScreen() { return false; }
    private Button button(int dx,int dy,int w,String text,Button.OnPress action) {
        return addRenderableWidget(Button.builder(Component.literal(text),action)
            .bounds(x+dx,y+dy,w,18).build());
    }
    @Override protected void init() {
        var values=capacity==null?Production.client:settings();
        x=(width-W)/2;
        y=(height-H)/2;
        btnFree=button(12,32,92,"悠闲",b->preset(Production.FREE));
        btnStd=button(108,32,92,"标准",b->preset(Production.STANDARD));
        btnHard=button(204,32,92,"挑战",b->preset(Production.HARD));
        capacity=addRenderableWidget(new EditBox(font,x+100,y+61,105,16,Component.literal("每格初始储量")));
        capacity.setMaxLength(9);
        capacity.setFilter(s->s.matches("[0-9]{0,9}"));
        stock=button(211,60,85,"",b->{infinite=!infinite; refresh();});
        rate=button(100,83,196,"",b->{period=period==5?40:period/2; refresh();});
        power=button(100,106,196,"",b->{fuel=!fuel;refresh();});
        recovery=button(100,129,196,"",b->{renew=!renew;refresh();});
        button(12,196,91,"取消",b->onClose());
        apply=button(108,196,188,"应用到当前世界",b->save());
        preset(values.valid()?values:Production.STANDARD);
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
        stock.setMessage(Component.literal(infinite?"§b无限":"有限"));
        power.setMessage(Component.literal(fuel?"耗煤 · 每块开采 8 份":"免燃料"));
        rate.setMessage(Component.literal("‹   "+settings().speed()+" 份 / 秒   ›"));
        recovery.active=!infinite;
        recovery.setMessage(Component.literal(infinite?"无限矿无需恢复":renew?"耗尽后 10 分钟恢复":"不再生"));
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
        g.drawString(font,"天书工程   /   采运设置",x+12,y+12,CYAN,false);
        String brand="Sencly's Project";
        g.drawString(font,brand,x+W-12-font.width(brand),y+12,0xff91a9c4,false);
        // Active preset underline indicator
        if(p.equals(Production.FREE)) g.fill(x+12,y+50,x+104,y+52,CYAN);
        else if(p.equals(Production.STANDARD)) g.fill(x+108,y+50,x+200,y+52,CYAN);
        else if(p.equals(Production.HARD)) g.fill(x+204,y+50,x+296,y+52,AMBER);
        String[] labels={"单格初始储量","一代采速","动力需求","矿点再生"};
        for(int i=0;i<labels.length;i++) g.drawString(font,labels[i],x+13,y+65+i*23,PALE,false);
        String summary;
        if(!p.valid()) summary="请输入 1 到 999,999,999 的整数";
        else {
            long secs=((long)amount()*period+19)/20;
            String life=infinite?"无限":(secs>=3600?secs/3600+"时":"")+
                (secs>=60?secs%3600/60+"分":"")+secs%60+"秒";
            String mk2=period==40?"1":String.valueOf(40/period);
            summary="单格可采 "+life+" · 单带 "+(period/5)+" 台一代 / 二代 "+mk2+" 份/秒";
        }
        g.drawString(font,summary,x+13,y+158,AMBER,false);
        g.drawString(font,"已采数量保留；切无限暂停扣减。[Enter] 应用 · [I] 关闭",x+13,y+174,0xffb2c6d6,false);
        // Preset hover tooltips
        if(btnFree!=null && btnFree.isHovered()) {
            g.renderComponentTooltip(font,java.util.List.of(
                Component.literal("§b悠闲预设"),
                Component.literal("§7无限储量 · 1 份/秒 · 免燃料")),mx,my);
        } else if(btnStd!=null && btnStd.isHovered()) {
            g.renderComponentTooltip(font,java.util.List.of(
                Component.literal("§b标准预设（推荐）"),
                Component.literal("§7单格 10,000 矿 · 1 份/秒 · 免燃料")),mx,my);
        } else if(btnHard!=null && btnHard.isHovered()) {
            g.renderComponentTooltip(font,java.util.List.of(
                Component.literal("§6挑战预设"),
                Component.literal("§7单格 2,500 矿 · 1 份/秒 · 矿机耗煤（1 煤/8 矿）")),mx,my);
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
