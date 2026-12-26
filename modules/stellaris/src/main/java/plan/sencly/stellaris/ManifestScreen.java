package plan.sencly.stellaris;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid="sencly_stellaris",value=Dist.CLIENT)
public final class ManifestScreen extends AbstractContainerScreen<ManifestMenu> {
    @SubscribeEvent public static void screens(RegisterMenuScreensEvent e){e.register(ManifestMenu.TYPE.get(),ManifestScreen::new);}
    private ManifestScreen(ManifestMenu menu,Inventory player,Component title){
        super(menu,player,title);imageWidth=182;imageHeight=182;
    }
    private int button(int x,int y){return y>=57&&y<74&&x>=10&&x<172?(x<92?0:1):-1;}
    private Component tr(String key,Object... args){return Component.translatable("hold.sencly."+key,args);}
    @Override public boolean mouseClicked(double x,double y,int key){
        int i=button((int)x-leftPos,(int)y-topPos);
        if(i<0||key!=0)return super.mouseClicked(x,y,key);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,i);return true;
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my){}
    @Override protected void renderBg(GuiGraphics g,float tick,int x,int y){
        g.pose().pushPose();g.pose().translate(leftPos,topPos,0);
        g.fill(0,0,182,182,0xff0a1b28);g.renderOutline(0,0,182,182,0xff396778);
        g.drawString(font,title,10,9,0xff7de2d7,false);
        var state=menu.data;int max=Math.max(1,state.get(0)),load=state.get(1);
        String amount=load+" / "+max;
        g.drawString(font,amount,172-font.width(amount),9,0xffe7f6ff,false);
        g.fill(10,23,172,26,0xff335266);g.fill(10,23,10+Math.min(162,162*load/max),26,0xff58dbc9);
        for(var slot:menu.slots){
            g.fill(slot.x-1,slot.y-1,slot.x+17,slot.y+17,slot.index<9?0xff275660:0xff213849);
            g.renderOutline(slot.x-1,slot.y-1,18,18,0xff38596f);
        }
        for(int i=0;i<2;i++){
            int left=10+82*i;
            g.fill(left,57,left+80,74,button(x-leftPos,y-topPos)==i?0xff336677:0xff1e4051);
            g.drawCenteredString(font,tr(i==1?"offload":state.get(3)>0?"auto":"manual"),left+40,62,0xffcce5ee);
        }
        g.drawString(font,tr("integrity",state.get(2)),10,81,state.get(2)<40?0xffff9b6b:0xff8caec7,false);
        g.pose().popPose();
    }
    @Override public void render(GuiGraphics g,int x,int y,float dt){
        super.render(g,x,y,dt);renderTooltip(g,x,y);
        if(button(x-leftPos,y-topPos)==0)g.renderTooltip(font,font.split(tr("hint"),212),x,y);
        if(y>=topPos+77&&y<topPos+93)g.renderTooltip(font,tr("click"),x,y);
    }
}
