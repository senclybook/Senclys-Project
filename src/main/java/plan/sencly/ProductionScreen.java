/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.KeyMapping
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.client.gui.components.Button
 *  net.minecraft.client.gui.components.Button$OnPress
 *  net.minecraft.client.gui.components.EditBox
 *  net.minecraft.client.gui.components.events.GuiEventListener
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.protocol.common.custom.CustomPacketPayload
 *  net.neoforged.api.distmarker.Dist
 *  net.neoforged.bus.api.SubscribeEvent
 *  net.neoforged.fml.common.EventBusSubscriber
 *  net.neoforged.neoforge.client.event.ClientTickEvent$Post
 *  net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent
 *  net.neoforged.neoforge.network.PacketDistributor
 */
package plan.sencly;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import plan.sencly.Production;

@EventBusSubscriber(modid="sencly", value={Dist.CLIENT})
public final class ProductionScreen
extends Screen {
    static final KeyMapping OPEN = new KeyMapping("key.sencly.production", 73, "key.categories.sencly");
    static final int W = 308;
    static final int H = 222;
    static final int CYAN = -10096678;
    static final int PALE = -2562066;
    static final int AMBER = -15764;
    int x;
    int y;
    int period;
    boolean infinite;
    boolean fuel;
    boolean renew;
    EditBox capacity;
    Button stock;
    Button power;
    Button rate;
    Button recovery;
    Button apply;

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent registerKeyMappingsEvent) {
        registerKeyMappingsEvent.register(OPEN);
    }

    @SubscribeEvent
    public static void key(ClientTickEvent.Post post) {
        Minecraft minecraft = Minecraft.getInstance();
        while (OPEN.consumeClick()) {
            if (minecraft.player == null || minecraft.screen != null) continue;
            minecraft.setScreen((Screen)new ProductionScreen());
        }
    }

    ProductionScreen() {
        super((Component)Component.literal((String)"\u5929\u4e66\u5de5\u7a0b \u00b7 \u91c7\u8fd0\u8bbe\u7f6e"));
    }

    private Button button(int n, int n2, int n3, String string, Button.OnPress onPress) {
        return (Button)this.addRenderableWidget((GuiEventListener)Button.builder((Component)Component.literal((String)string), (Button.OnPress)onPress).bounds(this.x + n, this.y + n2, n3, 18).build());
    }

    protected void init() {
        Production production = this.capacity == null ? Production.client : this.settings();
        this.x = (this.width - 308) / 2;
        this.y = (this.height - 222) / 2;
        this.button(12, 32, 92, "\u60a0\u95f2", button -> this.preset(Production.FREE));
        this.button(108, 32, 92, "\u6807\u51c6", button -> this.preset(Production.STANDARD));
        this.button(204, 32, 92, "\u6311\u6218", button -> this.preset(Production.HARD));
        this.capacity = (EditBox)this.addRenderableWidget((GuiEventListener)new EditBox(this.font, this.x + 100, this.y + 61, 105, 16, (Component)Component.literal((String)"\u6bcf\u683c\u521d\u59cb\u50a8\u91cf")));
        this.capacity.setMaxLength(9);
        this.capacity.setFilter(string -> string.matches("[0-9]{0,9}"));
        this.stock = this.button(211, 60, 85, "", button -> {
            this.infinite = !this.infinite;
            this.refresh();
        });
        this.rate = this.button(100, 83, 196, "", button -> {
            this.period = this.period == 5 ? 40 : this.period / 2;
            this.refresh();
        });
        this.power = this.button(100, 106, 196, "", button -> {
            this.fuel = !this.fuel;
            this.refresh();
        });
        this.recovery = this.button(100, 129, 196, "", button -> {
            this.renew = !this.renew;
            this.refresh();
        });
        this.button(12, 192, 91, "\u53d6\u6d88", button -> this.onClose());
        this.apply = this.button(108, 192, 188, "\u5e94\u7528\u5230\u5f53\u524d\u4e16\u754c", button -> this.save());
        this.preset(production.valid() ? production : Production.STANDARD);
    }

    void preset(Production production) {
        this.period = production.period();
        this.infinite = production.infinite();
        this.fuel = production.fuel();
        this.renew = production.renew();
        this.capacity.setValue(Integer.toString(production.capacity()));
        this.refresh();
    }

    void refresh() {
        if (this.infinite && this.amount() == 0) {
            this.capacity.setValue("10000");
        }
        this.capacity.setEditable(!this.infinite);
        this.stock.setMessage((Component)Component.literal((String)(this.infinite ? "\u00a7b\u65e0\u9650" : "\u6709\u9650")));
        this.power.setMessage((Component)Component.literal((String)(this.fuel ? "\u8017\u7164 \u00b7 \u6bcf\u5757\u5f00\u91c7 8 \u4efd" : "\u514d\u71c3\u6599")));
        this.rate.setMessage((Component)Component.literal((String)("\u2039   " + this.settings().speed() + " \u4efd / \u79d2   \u203a")));
        boolean bl = this.recovery.active = !this.infinite;
        this.recovery.setMessage((Component)Component.literal((String)(this.infinite ? "\u65e0\u9650\u77ff\u65e0\u9700\u6062\u590d" : (this.renew ? "\u8017\u5c3d\u540e 10 \u5206\u949f\u6062\u590d" : "\u4e0d\u518d\u751f"))));
    }

    int amount() {
        return this.capacity.getValue().isEmpty() ? 0 : Integer.parseInt(this.capacity.getValue());
    }

    Production settings() {
        return new Production(this.amount(), this.period, this.infinite, this.fuel, this.renew);
    }

    void save() {
        if (!this.settings().valid()) {
            return;
        }
        PacketDistributor.sendToServer((CustomPacketPayload)this.settings(), (CustomPacketPayload[])new CustomPacketPayload[0]);
        this.onClose();
    }

    public void render(GuiGraphics guiGraphics, int n, int n2, float f) {
        Object object;
        Production production = this.settings();
        this.apply.active = production.valid();
        super.render(guiGraphics, n, n2, f);
        guiGraphics.drawString(this.font, "\u5929\u4e66\u5de5\u7a0b   /   \u91c7\u8fd0\u8bbe\u7f6e", this.x + 12, this.y + 12, -10096678, false);
        String string = "Sencly\u2018s Project";
        guiGraphics.drawString(this.font, string, this.x + 308 - 12 - this.font.width(string), this.y + 12, -7231036, false);
        String[] stringArray = new String[]{"\u5355\u683c\u521d\u59cb\u50a8\u91cf", "\u77ff\u673a\u91c7\u901f", "\u52a8\u529b\u9700\u6c42", "\u77ff\u70b9\u518d\u751f"};
        for (int i = 0; i < stringArray.length; ++i) {
            guiGraphics.drawString(this.font, stringArray[i], this.x + 13, this.y + 65 + i * 23, -2562066, false);
        }
        if (!production.valid()) {
            object = "\u8bf7\u8f93\u5165 1 \u5230 999,999,999 \u7684\u6574\u6570";
        } else {
            long l = ((long)this.amount() * (long)this.period + 19L) / 20L;
            String string2 = this.infinite ? "\u65e0\u9650" : (String)(l >= 3600L ? l / 3600L + "\u65f6" : "") + (String)(l >= 60L ? l % 3600L / 60L + "\u5206" : "") + l % 60L + "\u79d2";
            object = "\u5355\u683c\u53ef\u91c7 " + string2 + "    /    \u6bcf\u6761\u5e26\u53ef\u63a5 " + this.period / 5 + " \u53f0\u77ff\u673a";
        }
        guiGraphics.drawString(this.font, (String)object, this.x + 13, this.y + 158, -15764, false);
        guiGraphics.drawString(this.font, "\u5df2\u91c7\u6570\u91cf\u4fdd\u7559\u3002\u5207\u5230\u65e0\u9650\u65f6\u6682\u505c\u6263\u51cf\uff0c\u5207\u56de\u540e\u7ee7\u7eed\u3002", this.x + 13, this.y + 174, -5060906, false);
    }

    public void renderBackground(GuiGraphics guiGraphics, int n, int n2, float f) {
        guiGraphics.fill(0, 0, this.width, this.height, -1878781924);
        guiGraphics.fill(this.x - 1, this.y - 1, this.x + 308 + 1, this.y + 222 + 1, -11307382);
        guiGraphics.fillGradient(this.x, this.y, this.x + 308, this.y + 222, -15587783, -16116701);
        guiGraphics.fill(this.x, this.y, this.x + 308, this.y + 2, -10096678);
        guiGraphics.fill(this.x + 12, this.y + 25, this.x + 308 - 12, this.y + 26, -13611423);
        guiGraphics.fill(this.x + 10, this.y + 153, this.x + 308 - 10, this.y + 187, -15718602);
    }
}

