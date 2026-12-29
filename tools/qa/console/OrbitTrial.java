package plan.sencly;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import org.lwjgl.glfw.GLFW;
import static plan.sencly.Fixture.*;

/** Client-only QA. Drive the production screen with snapshots from a disposable in-memory ring.
 * The random session has no controller. Only the normal read-only layer queries are sent. */
final class OrbitTrial {
    private static final UUID SESSION=UUID.randomUUID();
    private static int step, delay, wait;
    private static OrbitScreen screen;

    private static CompoundTag snapshot(Minecraft mc,int ring,boolean open){
        var project=new DysonLedger.Ring(ring,1250);
        require(project.draw(DysonMath.nominalRadius(ring),42,22),"demo shape");
        project.target(90,true);
        for(int n=0;n<45;n++)require(project.launch(mc.level.getGameTime(),true),"demo sail");
        for(int site:new int[]{0,3,6,10,14,18,22,26,30,34,38,42}){
            require(project.designate(site,-1,false),"demo node "+site);
            int remaining=project.pending().remaining();
            for(int i=0;i<remaining;i++)require(project.rocket(),"demo support");
        }
        require(project.designate(20,18,false)&&project.rocket(),"demo construction");
        var t=OrbitData.layout(project,true);
        t.putLong("Revision",project.designRevision);
        t.putBoolean("Open",open);t.putUUID("Session",SESSION);
        t.putString("Name","G-437");t.putInt("Choices",4);t.putInt("Linked",1);t.putInt("Kind",2);
        t.putBoolean("AllowAuto",true);t.putBoolean("Relay",true);
        var ray=DysonMath.optics(true,.81,1330,825,280,true,true,false,false);
        t.putIntArray("Path",new int[]{1000,ray.angle(),ray.air(),ray.distance(),ray.tracking(),ray.signal(),ray.efficiency()});
        var station=new CompoundTag();
        station.putBoolean("Sky",true);station.putInt("Input",project.power()/2);
        station.putInt("Output",ray.delivered(project.power()/2));station.putInt("Lens",5300);
        station.putInt("Fuel",4);station.putInt("FE",1367600);station.putInt("Cap",DysonMath.RECEIVER_CAPACITY);
        station.putInt("Peers",2);t.put("Machine",station);
        return t;
    }

    private static int value(String name)throws ReflectiveOperationException{
        var field=OrbitScreen.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(screen);
    }
    private record Button(int x,int y) {
        void click(){require(screen.mouseClicked(x,y,0),"unhandled button at "+x+","+y);}
    }
    private static Button find(int id){
        for(int y=2;y<screen.height;y+=5)for(int x=2;x<screen.width;x+=5)
            if(screen.buttonAt(x,y)==id)return new Button(x+3,y+3);
        return null;
    }
    private static void press(int key){
        require(screen.keyPressed(key,0,0),"unhandled key "+key);
    }

    static boolean tick(Minecraft mc)throws Exception{
        if(delay>0){delay--;return false;}
        if(step==0){
            require(PHASE.equals("console")&&mc.hasSingleplayerServer(),"isolated console trial required");
            OrbitScreen.receive(snapshot(mc,1,true));
            require(mc.screen instanceof OrbitScreen,"lost orbit screen");
            screen=(OrbitScreen)mc.screen;
            delay=10;step++;return false;
        }
        require(mc.screen==screen,"unexpectedly left orbit console at "+step);
        int expected=switch(step){case 1,8,9,10,11->29;case 5,6->18;default->21;};
        var button=find(expected);
        if(button==null){require(++wait<60,"missing tab or orbit control "+expected+" at step "+step);return false;}
        wait=0;
        switch(step){
            case 1 -> {
                require(value("tab")==2,"receiver tab");
                press(GLFW.GLFW_KEY_TAB);
                require(value("tab")==0,"forward wrap");
            }
            case 2 -> {
                int radius=value("radius");
                button.click();
                OrbitScreen.receive(snapshot(mc,1,false));
                require(value("radius")==radius+1,"poll reset radius draft");
                var other=snapshot(mc,2,false);other.putUUID("Session",UUID.randomUUID());
                OrbitScreen.receive(other);
                require(value("radius")==radius+1,"another session displaced a draft");
                ConsoleTrial.preview("orbit-layer",2,2);
                delay=11;
            }
            case 3 -> {
                require(value("confirm")==-1,"unexpected confirmation");
                find(8).click();
                require(value("confirm")==8,"recovery was not armed");
                press(GLFW.GLFW_KEY_ESCAPE);
                require(mc.screen==screen&&value("confirm")==-1,"Esc did not disarm recovery");
                var layer=find(32);layer.click();
                require(value("requested")==2,"direct layer click");
                OrbitScreen.receive(snapshot(mc,1,false));
                require(value("requested")==2,"earlier poll stole layer");
                OrbitScreen.receive(snapshot(mc,2,false));
                require(value("radius")==DysonMath.nominalRadius(2)&&value("requested")==-1,"layer response");
                ConsoleTrial.preview("orbit-switch",layer.x,layer.y);
                delay=11;
            }
            case 4 -> {
                var layer=find(32);
                require(screen.mouseScrolled(layer.x,layer.y,0,1)&&value("requested")==1,"layer wheel");
                OrbitScreen.receive(snapshot(mc,1,false));
                press(GLFW.GLFW_KEY_PAGE_UP);require(value("requested")==0,"previous layer");
                press(GLFW.GLFW_KEY_PAGE_DOWN);require(value("requested")==1,"next layer");
                OrbitScreen.receive(snapshot(mc,1,false));
                require(screen.mouseClicked(screen.socketX(7),screen.socketY(7),0),"socket selection");
                require(screen.mouseClicked(screen.socketX(3),screen.socketY(3),1),"anchor selection");
                OrbitScreen.receive(snapshot(mc,1,false));
                require(value("chosen")==7&&value("support")==3&&value("tab")==1,"poll displaced anchor");
                pass("Orbit drafts, session isolation, layer clicks, stale poll, wheel and PgUp/PgDn; Esc disarmed recovery");
            }
            case 5 -> {
                ConsoleTrial.preview("orbit-node",screen.socketX(3),screen.socketY(3));
                delay=11;
            }
            case 6 -> {
                press(GLFW.GLFW_KEY_RIGHT);require(value("chosen")==8&&value("support")==-1,"next node");
                press(GLFW.GLFW_KEY_LEFT);require(value("chosen")==7,"previous node");
                require(screen.keyPressed(GLFW.GLFW_KEY_TAB,0,GLFW.GLFW_MOD_SHIFT)&&value("tab")==0,"reverse tab");
            }
            case 7 -> require(screen.keyPressed(GLFW.GLFW_KEY_TAB,0,GLFW.GLFW_MOD_SHIFT)&&value("tab")==2,"reverse wrap");
            case 8 -> {
                ConsoleTrial.preview("orbit-flow",2,2);
                delay=11;
            }
            case 9 -> {
                mc.getWindow().setWidth(640);mc.getWindow().setHeight(480);mc.resizeDisplay();
                delay=8;
            }
            case 10 -> {
                require(screen.width>=314&&screen.height>=226&&screen.width<398,"compact orbit layout");
                require(value("tab")==2&&value("chosen")==7,"resize lost the node or tab");
                ConsoleTrial.preview("orbit-small",2,2);
            }
            case 11 -> {
                press(GLFW.GLFW_KEY_ESCAPE);
                mc.getWindow().setWidth(1120);mc.getWindow().setHeight(684);mc.resizeDisplay();
                require(mc.screen!=screen,"Esc did not close orbit");
                pass("Orbit real GUI: socket and support, node arrows, Tab / Shift+Tab, receiver and normal Esc");
                screen=null;
                return true;
            }
        }
        step++;
        if(delay==0)delay=3;
        return false;
    }
}
