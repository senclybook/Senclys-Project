package plan.sencly;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import plan.sencly.research.ResearchTree;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class WorksScreen extends AbstractContainerScreen<WorksMenu> {
    private static final int ICE=0xffd6ebfa, AQUA=0xff57e6d2, AMBER=0xffffbb62, STEEL=0xff88a9bb;
    private static final int[] X={53,9,31,111,166}, W={55,19,19,52,51};
    private ItemStack hover=ItemStack.EMPTY;
    @SubscribeEvent public static void register(RegisterMenuScreensEvent event) {
        event.register(IndustrialWorks.MENU.get(),WorksScreen::new);
    }
    WorksScreen(WorksMenu menu,Inventory player,Component title) {
        super(menu,player,title);
        imageWidth=WorksMenu.WIDTH;
        imageHeight=WorksMenu.HEIGHT;
    }
    private String status() {
        return switch(menu.state()) {
            case STRUCTURE -> "缺件或占位 "+menu.missing();
            case PORT -> "检查两仓归属";
            case SECOND_PORT -> "补第二能源仓";
            case PAUSED -> "红石暂停";
            case POWER -> "供电不足";
            case TEAM -> "请重新绑定";
            case PURGING -> "净化 "+menu.purity()/2+"%";
            case RESEARCH -> "科研未解锁";
            case HEAT -> "需相位线圈";
            case READY -> "等待投料";
            case INPUT -> "原料不足";
            case OUTPUT -> "清空产物槽";
            case RUNNING -> "生产中 ×"+menu.batch();
            case REMOVED -> "重选工单";
        };
    }
    private void text(GuiGraphics g,String label,int x,int y,int width,int color) {
        g.drawString(font,font.plainSubstrByWidth(label,width),x,y,color,false);
    }
    private int button(int x,int y) {
        if (y>=111 && y<128) for (int i=0;i<X.length;i++) if(x>=X[i] && x<X[i]+W[i]) return i;
        return -1;
    }
    @Override public boolean mouseClicked(double x,double y,int key) {
        int id=button((int)x-leftPos,(int)y-topPos);
        if (id<0 || key!=0) return super.mouseClicked(x,y,key);
        if (id==4 && !hasShiftDown()) return true;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);
        return true;
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my) {}
    @Override protected void renderBg(GuiGraphics g,float partial,int mouseX,int mouseY) {
        int mx=mouseX-leftPos,my=mouseY-topPos;
        g.pose().pushPose();
        g.pose().translate(leftPos,topPos,0);
        g.fill(0,0,226,222,0xff426376);
        g.fill(1,1,225,221,0xff0d1926);
        g.fill(2,2,224,21,0xff1c3344);
        g.fill(2,2,5,21,AQUA);
        text(g,title.getString(),10,7,95,ICE);
        String charge=menu.energy()+" / 64000 FE";
        text(g,charge,217-font.width(charge),7,110,AQUA);
        g.fill(2,21,2+222*menu.energy()/Fabricator.CAPACITY,23,AQUA);
        hover=ItemStack.EMPTY;
        var recipe=menu.preview();
        if(recipe!=null) {
            int n=menu.batch();
            for(int i=0;i<recipe.inputs().size();i++) {
                int x=10+i*19;
                var cost=recipe.inputs().get(i);
                int qty=cost.getCount()*n;
                g.fill(x-1,27,x+17,46,0xff203544);
                g.fill(x,45,x+16,46,menu.stocked(cost)>=qty ? AQUA : AMBER);
                g.renderItem(cost,x,28);
                g.renderItemDecorations(font,cost,x,28,""+qty);
                if(mx>=x && mx<x+17 && my>=27 && my<46) hover=cost;
            }
            g.renderItem(recipe.result(),129,28);
            text(g,recipe.result().getHoverName().getString()+" ×"+recipe.result().getCount()*n,148,33,70,ICE);
            if(mx>=128 && mx<218 && my>=26 && my<46) hover=recipe.result();
            text(g,(menu.shown()+1)+"/"+menu.count()+"  "+ResearchTree.NODES.get(recipe.requires()).label(),10,51,117,STEEL);
            text(g,(recipe.rate()*n)+" FE/t  "+recipe.ticks()/(menu.phase()&&!recipe.hot()?40.0:20.0)+"s",129,51,90,STEEL);
        }
        for(var slot:menu.slots) {
            int x=slot.x,y=slot.y;
            g.fill(x-1,y-1,x+17,y+17,slot.index==8 ? AQUA : 0xff304d61);
            g.fill(x,y,x+16,y+16,0xff182b3c);
        }
        text(g,status(),89,69,98,menu.state()==Fabricator.Status.RUNNING?AQUA:AMBER);
        g.fill(89,83,181,87,0xff304757);
        if(recipe!=null) g.fill(89,83,89+Math.min(92,menu.progress()*92/recipe.ticks()),87,AQUA);
        String mode=switch(menu.station()) {
            case 0 -> menu.phase()?"相位":"感应";
            case 1 -> "洁净 "+menu.purity()/2+"%";
            default -> "精装";
        };
        text(g,mode+" · "+menu.lanes()+" 路",89,94,101,STEEL);
        String[] labels={menu.auto()?"自动":"解除锁定","<",">",menu.paired()?"允许双批":"单批","撤销工单"};
        for(int i=0;i<X.length;i++) {
            g.fill(X[i],111,X[i]+W[i],128,button(mx,my)==i ? 0xff365773 : 0xff1a3447);
            text(g,labels[i],X[i]+(W[i]-font.width(labels[i]))/2,115,W[i],i==4?AMBER:ICE);
        }
        g.fill(10,132,216,133,0xff294456);
        g.pose().popPose();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        super.render(g,mx,my,partial);
        renderTooltip(g,mx,my);
        if(!hover.isEmpty()) g.renderTooltip(font,hover,mx,my);
        int id=button(mx-leftPos,my-topPos);
        if(id>=0) g.renderTooltip(font,Component.literal(switch(id) {
            case 4 -> "Shift + 单击撤销进度，材料保留";
            case 3 -> "两座能源仓可并行，下一批生效";
            default -> menu.progress()!=0?"先完成或撤销当前工单":id==0?"按库存自动选配方":"锁定预览，再次点击切换配方";
        }),mx,my);
    }
}
