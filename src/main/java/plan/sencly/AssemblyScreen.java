package plan.sencly;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import static plan.sencly.Words.tr;

/** Recipes remain in the client's synchronized manager. Only a selected id travels upstream. */
final class AssemblyScreen extends Screen {
    private record Entry(ResourceLocation id,CraftingRecipe recipe,ItemStack out,String index) {}
    private static final int W=312,H=210,COLS=8,ROWS=6,CELL=21;
    private static final int INK=0xff0b161f,STEEL=0xff203340,PAPER=0xffd9edef,
        CYAN=0xff67eddd,BRASS=0xffffbb62,DIM=0xff93b2bb;
    private final AssemblyCatalog.Open snapshot;
    private final List<Entry> all=new ArrayList<>();
    private List<Entry> matches;
    private int x,y,offset;
    private EditBox filter;
    private Button choose;
    private Entry active;
    private String lastClickId;
    private long lastClickAt;
    private boolean onlyPowered;
    private String query="";
    static void show(AssemblyCatalog.Open open){
        var mc=Minecraft.getInstance();
        if(mc.level!=null&&mc.player!=null)mc.setScreen(new AssemblyScreen(open));
    }
    private AssemblyScreen(AssemblyCatalog.Open open){
        super(tr("asm.catalog"));
        snapshot=open;
        var world=Minecraft.getInstance().level;
        for(var text:open.jobs()){
            var id=ResourceLocation.tryParse(text);
            if(id==null)continue;
            var holder=world.getRecipeManager().byKey(id);
            if(holder.isEmpty()||!(holder.get().value() instanceof CraftingRecipe r))continue;
            var out=r.getResultItem(world.registryAccess());
            if(out.isEmpty())continue;
            StringBuilder index=new StringBuilder(text).append(' ').append(out.getHoverName().getString());
            for(var ingredient:r.getIngredients()) {
                var list=ingredient.getItems();
                if(list.length>0)index.append(' ').append(list[0].getHoverName().getString());
            }
            var e=new Entry(id,r,out,index.toString().toLowerCase(Locale.ROOT));
            all.add(e);
            if(text.equals(open.current()))active=e;
        }
    }
    @Override protected void init(){
        x=(width-W)/2;y=(height-H)/2;
        filter=addRenderableWidget(new EditBox(font,x+10,y+26,166,16,tr("asm.search")));
        filter.setMaxLength(80);
        filter.setHint(tr("asm.search"));
        filter.setValue(query);
        filter.setResponder(s->{query=s;refresh();});
        addRenderableWidget(Button.builder(mode(),b->{onlyPowered=!onlyPowered;b.setMessage(mode());refresh();})
            .bounds(x+187,y+25,115,18).build());
        choose=addRenderableWidget(Button.builder(tr("asm.run"),b->confirm()).bounds(x+187,y+182,115,19).build());
        refresh();
        setInitialFocus(filter);
    }
    private Component mode(){return tr(onlyPowered?"asm.only":"asm.all");}
    private void refresh(){
        String s=query.strip().toLowerCase(Locale.ROOT);
        matches=all.stream().filter(e->!onlyPowered||e.recipe instanceof AssemblyRecipe)
            .filter(e->e.index.contains(s)).toList();
        if(active==null||!matches.contains(active))active=matches.isEmpty()?null:matches.getFirst();
        offset=Math.max(0,Math.min(maxOffset(),matches.indexOf(active)/COLS));
        choose.active=active!=null;
    }
    private int maxOffset(){return Math.max(0,(matches.size()+COLS-1)/COLS-ROWS);}
    private void confirm(){
        if(active==null)return;
        PacketDistributor.sendToServer(new AssemblyCatalog.Choose(snapshot.token(),active.id));
        onClose();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(mx>=x+8&&mx<x+182&&my>=y+47&&my<y+177&&dy!=0){
            offset=Math.clamp(offset-(int)Math.signum(dy),0,maxOffset());
            return true;
        }
        return super.mouseScrolled(mx,my,dx,dy);
    }
    private Entry hit(double mx,double my){
        if(mx<x+9||my<y+49||mx>=x+9+COLS*CELL||my>=y+49+ROWS*CELL)return null;
        int slot=(int)((mx-x-9)/CELL)+COLS*((int)((my-y-49)/CELL)+offset);
        return slot<matches.size()?matches.get(slot):null;
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        Entry e=hit(mx,my);
        if(button==0&&e!=null){
            long now=Util.getMillis();
            String id=e.id.toString();
            boolean dbl=id.equals(lastClickId)&&now-lastClickAt<=300;
            lastClickId=id;
            lastClickAt=now;
            active=e;
            if(dbl)confirm();
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){confirm();return true;}
        return super.keyPressed(key,scan,mods);
    }
    private void fit(GuiGraphics g,Component text,int l,int t,int width,int color){
        float scale=Math.min(1f,width/(float)Math.max(1,font.width(text)));
        g.pose().pushPose();
        g.pose().translate(l,t,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,text,0,0,color,false);
        g.pose().popPose();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){

        g.fill(0,0,width,height,0x93041017);
        g.fill(x-1,y-1,x+W+1,y+H+1,0xff456775);
        g.fill(x,y,x+W,y+H,INK);
        g.fill(x,y,x+W,y+20,0xff172c37);
        g.fill(x,y,x+3,y+20,CYAN);
        fit(g,title,x+9,y+6,212,CYAN);
        String count=matches.size()+" / "+all.size();
        g.drawString(font,count,x+W-10-font.width(count),y+6,DIM,false);
        g.fill(x+185,y+47,x+304,y+176,0xff101f2a);
        super.render(g,mx,my,dt);
        Entry hover=hit(mx,my);
        ItemStack tip=hover==null?ItemStack.EMPTY:hover.out;
        for(int slot=0;slot<COLS*ROWS;slot++){
            int i=offset*COLS+slot;
            int l=x+9+(slot%COLS)*CELL,t=y+49+(slot/COLS)*CELL;
            Entry e=i<matches.size()?matches.get(i):null;
            g.fill(l,t,l+20,t+20,e==null?0xff101e28:active==e?0xff236361:hover==e?0xff445563:STEEL);
            if(e==null)continue;
            if(e==active)g.renderOutline(l,t,20,20,CYAN);
            if(e.recipe instanceof AssemblyRecipe)g.fill(l+1,t+1,l+4,t+4,BRASS);
            g.renderItem(e.out,l+2,t+2);
            g.renderItemDecorations(font,e.out,l+2,t+2);
            if(e.id.toString().equals(snapshot.current()))g.fill(l+2,t+18,l+18,t+20,CYAN);
        }
        if(maxOffset()>0){
            int track=ROWS*CELL,thumb=Math.max(8,track*ROWS/(ROWS+maxOffset()));
            int top=y+49+(track-thumb)*offset/maxOffset();
            g.fill(x+179,y+49,x+181,y+49+track,STEEL);
            g.fill(x+179,top,x+181,top+thumb,CYAN);
        }
        fit(g,tr("asm.legend"),x+9,y+182,169,DIM);
        fit(g,tr("asm.sample"),x+9,y+194,169,BRASS);
        if(active!=null){
            fit(g,active.out.getHoverName(),x+190,y+54,109,PAPER);
            var r=active.recipe;
            int w=r instanceof ShapedRecipe shaped?shaped.getWidth():3;
            for(int i=0;i<9;i++){
                int l=x+191+(i%3)*20,t=y+71+(i/3)*20;
                g.fill(l,t,l+19,t+19,STEEL);
                if(i%3>=w)continue;
                int j=i/3*w+i%3;
                if(j>=r.getIngredients().size())continue;
                var variants=r.getIngredients().get(j).getItems();
                if(variants.length==0)continue;
                var in=variants[(minecraft.player.tickCount/30)%variants.length];
                g.renderItem(in,l+1,t+1);
                if(mx>=l&&mx<l+19&&my>=t&&my<t+19)tip=in;
            }
            g.drawString(font,"→",x+254,y+96,CYAN,false);
            g.fill(x+272,y+90,x+294,y+112,0xff284747);
            g.renderItem(active.out,x+275,y+93);
            g.renderItemDecorations(font,active.out,x+275,y+93);
            if(mx>=x+272&&mx<x+294&&my>=y+90&&my<y+112)tip=active.out;
            int ticks=r instanceof AssemblyRecipe a?a.ticks():40;
            int fee=r instanceof AssemblyRecipe?ticks*20:0;
            fit(g,tr("asm.cycle",((ticks+Machine.STEP-1)/Machine.STEP)*Machine.STEP/20.0),x+191,y+139,107,DIM);
            fit(g,tr("asm.draw",Production.number(fee)),x+191,y+153,107,fee==0?CYAN:BRASS);
        }else fit(g,tr("asm.no_match"),x+191,y+96,107,DIM);
        if(!tip.isEmpty())g.renderTooltip(font,tip,mx,my);
    }

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float dt){}
}
