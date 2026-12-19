package plan.sencly;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import static plan.sencly.ControlDeck.*;

/** Black-box recovery, work orders and current flights share one team console. */
final class FreightScreen extends Screen{
    private static final int W=312,H=222;
    private final ControlDeck ui=new ControlDeck();
    private CompoundTag state,draft;
    private int left,top,orderIndex,tripIndex,tab,ticks;
    private boolean edited;
    private int confirm=-1;
    private long selection;
    private FreightScreen(CompoundTag state){
        super(f("dispatch"));this.state=state;
        tab=state.contains("Bay")&&state.getInt("Bay")>=0?1:0;
        select(0);
    }
    static void receive(FreightNet.Panel m){
        var mc=Minecraft.getInstance();
        if(m.view()==null)return;
        if(m.window()>=0){
            if(mc.player!=null&&mc.player.containerMenu instanceof TowerMenu menu&&menu.containerId==m.window()){
                menu.view=m.view();
                if(mc.screen instanceof TowerScreen screen)screen.synced();
            }
        }else if(m.view().getBoolean("OpenDesk"))mc.setScreen(new FreightScreen(m.view()));
        else if(mc.screen instanceof FreightScreen live&&live.state.getUUID("Session").equals(m.view().getUUID("Session")))
            live.update(m.view());
    }
    private ListTag orders(){return state.getList("Orders",Tag.TAG_COMPOUND);}
    private ListTag flights(){return state.getList("Flights",Tag.TAG_COMPOUND);}
    private ListTag places(){return state.getList("Places",Tag.TAG_COMPOUND);}
    private static UUID key(CompoundTag row,String name){return FreightNet.uuid(row,name);}
    private void select(int i){
        orderIndex=Math.floorMod(i,Math.max(1,orders().size()));
        draft=orders().isEmpty()?new CompoundTag():orders().getCompound(orderIndex).copy();edited=false;
    }
    private void update(CompoundTag view){
        int oldSize=orders().size();var chosen=key(draft,"Key");boolean changedPage=state.getInt("Page")!=view.getInt("Page");
        state=view;
        if(orders().size()>oldSize)select(orders().size()-1);
        else{
            int index=-1;
            for(int i=0;i<orders().size();i++)if(chosen.equals(key(orders().getCompound(i),"Key"))){index=i;break;}
            if(index<0||!edited)select(index<0?Math.min(orderIndex,Math.max(0,orders().size()-1)):index);
            else orderIndex=index;
        }
        if(changedPage){tripIndex=0;selection=0;}
        if(selection!=0)for(int i=0;i<flights().size();i++)if(flights().getCompound(i).getLong("ID")==selection){tripIndex=i;break;}
        tripIndex=Math.min(tripIndex,Math.max(0,flights().size()-1));
        long id=flights().isEmpty()?0:flights().getCompound(tripIndex).getLong("ID");
        if(selection!=id)confirm=-1;
        selection=id;
    }
    @Override protected void init(){left=(width-W)/2;top=(height-H)/2;}
    @Override public boolean isPauseScreen(){return false;}
    private void send(int code,int page){
        var payload=draft.copy();payload.putUUID("Session",state.getUUID("Session"));
        FreightNet.send(-1,code,page,selection,payload);
    }
    @Override public void tick(){
        if(++ticks%20==0)send(0,state.getInt("Page"));
        if(ticks>=11980)onClose();
    }
    private Component address(String type){
        UUID id=key(draft,type);
        for(var p:places()){
            var row=(CompoundTag)p;
            if(key(row,"Key").equals(id))return num(row.getString("Name"));
        }
        return f(type.equals("Origin")?"no_source":"no_dest");
    }
    private void cycle(String type,int dir){
        var valid=new ArrayList<UUID>();
        for(var p:places()){
            var row=(CompoundTag)p;
            if(type.equals("Origin")&&!row.getBoolean("Loader"))continue;
            var id=key(row,"Key");
            if(!id.equals(key(draft,type.equals("Origin")?"Target":"Origin")))valid.add(id);
        }
        if(valid.isEmpty())return;
        int current=valid.indexOf(key(draft,type));
        draft.putUUID(type,valid.get(Math.floorMod(current+dir,valid.size())));edited=true;
    }
    private boolean mutable(){return draft.getLong("Ticket")==0&&!draft.getBoolean("Arrived");}
    @Override public boolean mouseClicked(double x,double y,int button){
        int id=ui.hit(x-left,y-top);
        if(id<0)return super.mouseClicked(x,y,button);
        int dir=button==1?-1:1,page=state.getInt("Page");
        if((id==4||id==6||id==7)&&confirm!=id){confirm=id;return true;}
        confirm=-1;
        switch(id){
            case 1,2,3,4,5,6,7->{edited=false;send(id,page);}
            case 8->{send(8,page);onClose();}
            case 10->tab=0;
            case 11->{tab=1;update(state);}
            case 12->select(orderIndex-1);
            case 13->select(orderIndex+1);
            case 14->{draft.putInt("Material",1-draft.getInt("Material"));edited=true;}
            case 15->{draft.putBoolean("Remote",!draft.getBoolean("Remote"));edited=true;}
            case 16->cycle("Origin",dir);
            case 17->cycle("Target",dir);
            case 18,19,20,21->{
                var k=id<20?"Quantity":"Reserve";
                int step=(hasShiftDown()?8:1)*(id%2==0?-1:1);
                draft.putInt(k,Math.clamp(draft.getInt(k)+step,id<20?1:0,id<20?64:4096));edited=true;
            }
            case 22->send(0,Math.max(0,page-1));
            case 23->send(0,page+1);
            default->{
                if(id>=30&&id<38&&id-30<flights().size()){
                    tripIndex=id-30;selection=flights().getCompound(tripIndex).getLong("ID");
                }
            }
        }
        return true;
    }
    private void button(int id,int x,int y,int w,String key,int color){
        ui.key(id,x,y,w,f(confirm==id?"sure":key),confirm==id?ROSE:color);
    }
    private void orders(GuiGraphics g){
        ui.key(12,8,27,17,num("◀"),BLUE);
        ui.key(13,94,27,17,num("▶"),BLUE);
        ui.text(num((orders().isEmpty()?0:orderIndex+1)+" / "+orders().size()),38,30,51,ICE);
        button(1,117,27,48,"new",TEAL);
        if(orders().isEmpty()){ui.text(f("none"),12,74,287,FAINT);return;}
        var actual=orders().getCompound(orderIndex);
        boolean mutable=mutable();
        button(2,168,27,47,"copy",BLUE);
        boolean signed=actual.getBoolean("Arrived");
        if(mutable)button(3,218,27,43,draft.getBoolean("Paused")?"resume":"pause",AMBER);
        if(mutable||signed)button(4,264,27,40,"archive",FAINT);
        ui.text(f("first"),9,49,132,ICE);
        ui.text(edited?f("dirty"):f("state_"+actual.getInt("Status")),144,49,160,edited?AMBER:TEAL);
        boolean remote=draft.getBoolean("Remote");
        var metal=ShuttleOrder.Material.get(draft.getInt("Material"));
        g.renderItem(metal.raw.getDefaultInstance(),9,64);
        g.renderItem(metal.product.getDefaultInstance(),121,64);
        Component mode=f(remote?"remote":"local");
        if(mutable){
            ui.key(14,29,65,85,metal.raw.getDescription(),BLUE);
            ui.key(15,141,65,163,mode,TEAL);
        }else{
            ui.text(metal.raw.getDescription(),29,68,85,ICE);ui.text(mode,141,68,163,FAINT);
        }
        for(int i=0;i<2;i++){
            int y=85+18*i;
            String type=i==0?"Origin":"Target";
            ui.text(f(i==0?"origin":"target"),9,y+3,52,FAINT);
            if(mutable)ui.key(16+i,63,y,241,14,address(type),BLUE,f("choose_place"));
            else ui.text(address(type),64,y+3,238,ICE);
        }
        int count=draft.getInt("Quantity");
        for(int i=0;i<2;i++){
            int x=9+151*i;
            ui.text(f(i==0?"quantity":"reserve"),x,126,64,ICE);
            if(mutable){
                ui.key(18+2*i,x+65,123,18,num("−"),FAINT);ui.key(19+2*i,x+120,123,18,num("+"),FAINT);
            }
            ui.text(num(i==0?count:draft.getInt("Reserve")),x+88,126,32,BLUE);
        }
        ui.line(9,142,294);
        for(int i=0;i<4;i++){
            int step=remote&&i==1?2:remote&&i==2?1:i;
            int n=switch(step){
                case 0->actual.getInt("Mined");case 1->actual.getInt("Made");
                case 2->actual.getLong("Ticket")==0?0:count;
                default->signed&&actual.getInt("Made")>=actual.getInt("Quantity")?count:0;
            };
            int x=9+75*i;int color=n>=count?TEAL:n==0?FAINT:AMBER;
            ui.text(f("milestone_"+step),x,149,68,color);
            ui.text(num(Math.min(n,count)+" / "+count),x,160,66,ICE);
            ui.bar(x,172,68,n,count,color);
        }
        ui.text(f(remote?"remote_help":"local_help",FreightOrders.RADIUS,LogisticsMath.SHORT_RANGE),9,182,295,FAINT);
        if(mutable)button(5,8,198,88,edited?"commit":"apply",edited?AMBER:TEAL);
        ui.text(f("fuel"),103,201,201,BLUE);
    }
    private void flights(GuiGraphics g){
        int page=state.getInt("Page"),total=state.getInt("Total");
        ui.key(22,8,26,16,num("◀"),BLUE);ui.key(23,101,26,16,num("▶"),BLUE);
        ui.text(num((page+1)+" / "+Math.max(1,Math.ceilDiv(total,FreightNet.PAGE))+" · "+total),30,29,69,ICE);
        if(state.contains("Anchor"))ui.text(num(state.getString("Anchor")),125,29,178,BLUE);
        if(flights().isEmpty()){ui.text(f("no_flights"),8,64,290,FAINT);return;}
        for(int i=0;i<flights().size();i++){
            var t=flights().getCompound(i);
            ui.key(30+i,8,46+19*i,109,16,num("#"+t.getLong("ID")+" · ").copy().append(f("vehicle_"+t.getInt("Vehicle"))),
                i==tripIndex?TEAL:t.getInt("Delay")>0?ROSE:FAINT,null);
        }
        var t=flights().getCompound(tripIndex);
        ui.text(f("leg_"+t.getInt("Leg")),125,48,95,TEAL);
        ui.text(num(t.getString("Lane")),223,48,80,BLUE);
        ui.text(f("origin"),125,64,177,FAINT);ui.text(num(t.getString("From")),125,75,177,ICE);
        ui.text(f("target"),125,89,177,FAINT);ui.text(num(t.getString("To")),125,100,177,ICE);
        int amount=t.getInt("Amount");
        var cargo=item(t.getString("Item"),t.getBoolean("Fluid"));
        ui.text(amount<1?f("empty"):f("payload",cargo,amount,t.getBoolean("Fluid")?" mB":""),125,118,177,AMBER);
        long now=minecraft.level.getGameTime(),end=t.getLong("End");
        int percent=(int)(100*LogisticsMath.progress(t.getLong("Start"),end,now));
        ui.bar(125,137,177,percent,100,TEAL);
        int delay=t.getInt("Delay");
        ui.text(delay==0?f("eta",Math.max(0,Math.ceilDiv(end-now,20))):f("delay_"+delay),125,146,177,delay>0?ROSE:BLUE);
        if(t.getBoolean("Mine")&&t.getInt("Leg")<=1)button(6,125,166,79,"recall",AMBER);
        if(delay>0&&state.contains("Anchor"))button(7,207,166,95,"divert",TEAL);
        ui.text(f("divert_tip"),122,188,181,FAINT);
        ui.text(f("unloaded"),9,205,294,BLUE);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        renderTransparentBackground(g);
        ui.start(g,left,top,W,H,mouseX,mouseY);
        ui.text(title,13,6,93,ICE);
        if(state.getBoolean("Terminal"))button(10,109,4,57,"orders",tab==0?TEAL:FAINT);
        button(11,169,4,66,"traffic",tab==1?TEAL:FAINT);
        if(state.getBoolean("Terminal"))button(8,238,4,66,"survey",BLUE);
        if(tab==0)orders(g);else flights(g);
        ui.finish();
        if(ui.hover!=null)g.renderTooltip(font,ui.hover,mouseX,mouseY);
    }
}
