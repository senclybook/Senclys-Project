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
import static plan.sencly.ControlDeck.*;

/** Recipes remain in the client's synchronized manager. Only a selected id travels upstream. */
final class AssemblyScreen extends Screen {
    private record Entry(ResourceLocation id,CraftingRecipe recipe,ItemStack out,String index) {}
    private static final int W=312,H=210,COLS=8,ROWS=6,CELL=21;
    private final net.minecraft.core.BlockPos machine=FxSounds.Client.target(Assembler.class);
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
        filter=addRenderableWidget(new EditBox(font,x+14,y+30,158,11,tr("asm.search")));
        filter.setBordered(false);
        filter.setTextColor(ICE);
        filter.setMaxLength(80);
        filter.setHint(tr("asm.search"));
        filter.setValue(query);
        filter.setResponder(s->{query=s;refresh();});
        addRenderableWidget(widget(x+187,y+25,115,18,mode(),b->{
            onlyPowered=!onlyPowered;b.setMessage(mode());refresh();
        },()->onlyPowered,machine));
        choose=addRenderableWidget(widget(x+187,y+182,115,19,tr("asm.run"),b->confirm(),()->true,machine));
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
            ControlDeck.click(machine);
            if(dbl)confirm();
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){if(active!=null)ControlDeck.click(machine);confirm();return true;}
        return super.keyPressed(key,scan,mods);
    }
    // The catalog does not include a position. Show the last block update only for a matching machine and recipe.
    private Assembler currentMachine(){
        if(machine==null||minecraft.level==null||!minecraft.level.hasChunkAt(machine))return null;
        return minecraft.level.getBlockEntity(machine) instanceof Assembler cell
            &&cell.recipeId.equals(snapshot.current())?cell:null;
    }
    private record State(Component label,int color){}
    private State state(Assembler cell){
        if(!cell.cargo.isEmpty())return new State(tr("asm.collect"),TEAL);
        return switch(cell.state){
            case "energy" -> new State(Component.translatable("plant.sencly.state.power"),ROSE);
            case "feed","amount","missing" -> new State(Component.translatable("works.sencly.state.input"),AMBER);
            case "pause" -> new State(tr("asm.redstone"),AMBER);
            case "craft","powered" -> new State(Component.translatable("plant.sencly.state.working"),TEAL);
            case "bind" -> new State(tr("asm.unclaimed"),AMBER);
            case "research" -> new State(tr("asm.locked"),AMBER);
            case "retired","size","wrong","unavailable","none" -> new State(tr("asm.check"),ROSE);
            case "changed" -> new State(tr("asm.changed"),BLUE);
            default -> new State(tr("asm.idle"),AMBER);
        };
    }
    private static boolean isCrafting(Assembler cell){
        return cell!=null&&(!cell.cargo.isEmpty()||"craft".equals(cell.state)||"powered".equals(cell.state));
    }
    private List<Component> readings(GuiGraphics g,Assembler cell,int ticks,int fee,int mx,int my){
        int effTicks=Math.ceilDiv(ticks,Machine.STEP)*Machine.STEP;
        var cycle=tr("asm.cycle",effTicks/20.0);
        var draw=tr("asm.draw",Production.number(fee));
        if(cell==null){
            TeamTechScreen.aeroSurface(g,x+189,y+131,112,41,false);
            fit(g,cycle,x+193,y+134,104,FAINT);
            fit(g,draw,x+193,y+146,104,fee==0?TEAL:AMBER);
            fit(g,tr("asm.estimate"),x+193,y+159,104,FAINT);
            return List.of();
        }
        boolean running=isCrafting(cell);
        int charge=cell.power.getEnergyStored(),cap=cell.power.getMaxEnergyStored();
        int tint=charge<fee?ROSE:AERO_CYAN;
        int percent=Math.clamp(100L*cell.progress/Math.max(1,ticks),0,100);
        fit(g,cycle,x+191,y+132,78,FAINT);
        fit(g,Component.literal(percent+"%"),x+272,y+132,26,AERO_CYAN);
        flowBar(g,x+191,y+143,107,6,cell.progress,ticks,AERO_CYAN,running);
        fit(g,tr("asm.batch_fee",fee),x+191,y+152,50,FAINT);
        fit(g,tr("asm.storage",charge),x+245,y+152,53,tint);
        flowBar(g,x+191,y+164,107,6,charge,cap,tint,running&&charge>0);
        return inside(mx,my,x+188,y+131,115,42)?List.of(cycle,draw,
            tr("asm.cost_hint",Production.number(charge),Production.number(cap))):List.of();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        var cell=currentMachine();
        var status=cell==null?null:state(cell);
        boolean running=isCrafting(cell);
        g.fill(0,0,width,height,VEIL);
        ItemStack tip;
        List<Component> help=List.of();
        try(var panel=enter(g,mx,my)){
            int headerAccent=status!=null?status.color:active==null?AMBER:AERO_CYAN;
            holoFrame(g,x,y,W,H,headerAccent);
            fit(g,title,x+14,y+6,118,ICE);
            if(status!=null){
                statusLed(g,x+135,y+8,status.color,running);
                badge(g,x+143,y+4,79,status.label,status.color);
            }
            badge(g,x+227,y+4,75,Component.literal(matches.size()+" / "+all.size()),AERO_CYAN);
            editFrame(g,x+9,y+25,168,18,filter.isFocused());
            TeamTechScreen.aeroSurface(g,x+6,y+46,177,132,false);
            g.fill(x+7,y+46,x+56,y+47,AERO_ORANGE);
            card(g,x+185,y+47,120,129,active==null?FAINT:AERO_CYAN);
            super.render(g,mx,my,dt);
            if(filter.isFocused()&&query.isEmpty())fit(g,tr("asm.search"),x+23,y+30,148,FAINT);
            Entry hover=hit(mx,my);
            tip=hover==null?ItemStack.EMPTY:hover.out;
            for(int slot=0;slot<COLS*ROWS;slot++){
                int i=offset*COLS+slot;
                int l=x+9+(slot%COLS)*CELL,t=y+49+(slot/COLS)*CELL;
                Entry e=i<matches.size()?matches.get(i):null;
                if(e==null){plate(g,l,t,20,20,WELL);continue;}
                float light=glow(g,l,t,CELL,CELL,hover==e);
                t+=press(g,l,t,CELL,CELL);
                plate(g,l,t,20,20,blend(active==e?RAISED:BASE,EDGE,light));
                if(e==active||light>0)g.renderOutline(l,t,20,20,blend(e==active?AERO_CYAN:AERO_STEEL,ICE,light));
                if(e.recipe instanceof AssemblyRecipe)g.fill(l+1,t+1,l+4,t+4,AERO_ORANGE);
                g.renderItem(e.out,l+2,t+2);
                g.renderItemDecorations(font,e.out,l+2,t+2);
                if(e.id.toString().equals(snapshot.current()))g.fill(l+2,t+18,l+18,t+20,TEAL);
            }
            if(maxOffset()>0){
                int track=ROWS*CELL,thumb=Math.max(8,track*ROWS/(ROWS+maxOffset()));
                int top=y+49+(track-thumb)*offset/maxOffset();
                g.fill(x+179,y+49,x+181,y+49+track,AERO_STEEL);
                g.fill(x+179,top,x+181,top+thumb,AERO_CYAN);
            }
            fit(g,tr("asm.legend"),x+9,y+182,169,FAINT);
            fit(g,tr("asm.sample"),x+9,y+194,169,AMBER);
            if(active!=null){
                fit(g,active.out.getHoverName(),x+191,y+52,108,ICE);
                boolean current=active.id.toString().equals(snapshot.current());
                badge(g,x+254,y+67,46,tr(!current?"asm.preview":cell==null?"asm.current":"asm.synced"),current?TEAL:BLUE);
                var r=active.recipe;
                int w=r instanceof ShapedRecipe shaped?shaped.getWidth():3;
                for(int i=0;i<9;i++){
                    int l=x+191+(i%3)*20,t=y+71+(i/3)*20;
                    holoSlotFrame(g,l+1,t+1,EDGE);
                    if(i%3>=w)continue;
                    int j=i/3*w+i%3;
                    if(j>=r.getIngredients().size())continue;
                    var variants=r.getIngredients().get(j).getItems();
                    if(variants.length==0)continue;
                    var in=variants[(minecraft.player.tickCount/30)%variants.length];
                    g.renderItem(in,l+1,t+1);
                    if(mx>=l&&mx<l+19&&my>=t&&my<t+19)tip=in;
                }
                g.drawString(font,"→",x+255,y+91,AERO_ORANGE,false);
                holoSlotFrame(g,x+275,y+88,AERO_CYAN);
                g.renderItem(active.out,x+275,y+88);
                g.renderItemDecorations(font,active.out,x+275,y+88);
                if(mx>=x+272&&mx<x+294&&my>=y+85&&my<y+107)tip=active.out;
                int ticks=r instanceof AssemblyRecipe a?a.ticks():40;
                int fee=r instanceof AssemblyRecipe?ticks*20:0;
                int effTicks=Math.ceilDiv(ticks,Machine.STEP)*Machine.STEP;
                double perMin=active.out.getCount()*1200.0/Math.max(1,effTicks);
                rateBadge(g,x+251,y+111,52,formatPerMin(perMin),current&&running?AERO_CYAN:BLUE);
                help=readings(g,current?cell:null,ticks,fee,mx,my);
            }else fit(g,tr("asm.no_match"),x+191,y+96,107,FAINT);
        }
        if(!help.isEmpty())g.renderComponentTooltip(font,help,mx,my);
        if(cell!=null&&inside(mx,my,x+134,y+4,88,13))
            g.renderComponentTooltip(font,List.of(cell.job(),cell.status()),mx,my);
        if(!tip.isEmpty())g.renderTooltip(font,tip,mx,my);
    }

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float dt){}
}
