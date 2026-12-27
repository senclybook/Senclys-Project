package plan.sencly;

import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import static plan.sencly.Fixture.*;

/** Isolated Chinese client only. No save, choose, research or factory-setting packet is sent. */
final class DeckTrial {
    private DeckTrial(){}
    private static int step;
    private static long opened;
    private static Production original;
    private static ProductionScreen settings;

    private static void escape(Minecraft mc){
        require(mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE,0,0)&&mc.screen==null,"ESC did not return to game");
    }
    private static void tap(Screen screen,int x,int y){
        ControlDeck.Input.down(new ScreenEvent.MouseButtonPressed.Pre(screen,x,y,0));
        try {
            require(screen.mouseClicked(x,y,0),"inactive control at "+x+","+y);
            screen.mouseReleased(x,y,0);
        }finally {
            ControlDeck.Input.up(new ScreenEvent.MouseButtonReleased.Pre(screen,x,y,0));
        }
    }
    private static void firstFrame(Minecraft mc){
        var g=new GuiGraphics(mc,mc.renderBuffers().bufferSource());
        var pose=new Matrix4f(g.pose().last().pose());
        var tint=RenderSystem.getShaderColor().clone();
        var button=settings.btnHard;
        int x=button.getX(),y=button.getY(),w=button.getWidth(),h=button.getHeight();
        settings.preset(Production.STANDARD);
        opened=Util.getMillis();
        try(var panel=ControlDeck.enter(g,x+4,y+5)){
            require(g.pose().last().pose().m31()==pose.m31()+4&&RenderSystem.getShaderColor()[3]==0,
                    "opening pose or initial alpha");
            // Physical widget coordinates stay fixed even at the very first transparent frame.
            tap(settings,x+4,y+5);
            require(settings.settings().equals(Production.HARD),"preset callback during enter");
            require(ControlDeck.press(g,x,y,w,h)==1&&ControlDeck.press(g,x-w-4,y,w,h)==0,"button dip");
            float glow=ControlDeck.glow(g,x,y,w,h,true);
            require(glow>0&&glow<1,"initial hover");
        }
        require(pose.equals(g.pose().last().pose())&&Arrays.equals(tint,RenderSystem.getShaderColor()),"GUI state leak");
        pass("Deck accepted the first transparent frame, 4 px lift, 1 px down, local callback and shader restore");
    }

    private static long nextClick()throws ReflectiveOperationException{
        var field=FxSounds.Client.class.getDeclaredField("nextClick");
        field.setAccessible(true);
        return field.getLong(null);
    }
    private static void mute(Minecraft mc)throws Exception{
        // Flag 18 keeps this temporary client-side block local. Never ask the server to place anything.
        var pos=new BlockPos((mc.player.getBlockX()&~15)+8,mc.level.getMaxBuildHeight()-4,(mc.player.getBlockZ()&~15)+8);
        var at=pos.east();
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
        var old=mc.level.getBlockState(at);
        require(old.isAir()&&mc.level.hasChunkAt(at),"no disposable mute sample");
        var switchState=FactoryMute.BUTTON.get().defaultBlockState().setValue(BlockStateProperties.FACING,Direction.EAST);
        var off=(BooleanProperty)switchState.getBlock().getStateDefinition().getProperty("muted");
        var widget=ControlDeck.widget(2,2,58,14,Component.literal("QA"),ignored->{},()->true,pos);
        long before=nextClick();
        require(before<=Util.getMillis(),"click debounce still active");
        try {
            mc.level.setBlock(at,switchState.setValue(off,true),flags);
            require(FxSounds.Client.muted(pos),"client mute not detected");
            widget.playDownSound(mc.getSoundManager());
            require(nextClick()==before,"muted click was played");
            mc.level.setBlock(at,switchState.setValue(off,false),flags);
            require(!FxSounds.Client.muted(pos),"client click still muted");
            widget.playDownSound(mc.getSoundManager());
            require(nextClick()>before,"unmuted click not dispatched");
        }finally{
            mc.level.setBlock(at,old,flags);
        }
        require(mc.level.getBlockState(at)==old,"mute sample not restored");
        pass("Machine-local FactoryMute suppressed the real widget cue and unmute reopened it");
    }

    private static Object activeRecipe(Screen screen)throws ReflectiveOperationException{
        var field=AssemblyScreen.class.getDeclaredField("active");
        field.setAccessible(true);
        return field.get(screen);
    }
    static boolean tick(Minecraft mc)throws Exception{
        switch(step){
            case 0 -> {
                require("console".equals(PHASE)&&Files.readString(Path.of(".sencly-qa")).strip().equals(PHASE),"isolated deck fixture only");
                original=Production.client;
                settings=new ProductionScreen();
                mc.setScreen(settings);
                firstFrame(mc);
            }
            case 1 -> {
                if(Util.getMillis()-opened<120)return false;
                require(mc.screen==settings&&ControlDeck.enterProgress(opened)==1,"unfinished deck enter");
                tap(settings,settings.stock.getX()+5,settings.stock.getY()+5);
                require(settings.infinite&&!settings.recovery.active,"preset row and disabled recovery");
                tap(settings,settings.btnStd.getX()+5,settings.btnStd.getY()+5);
                require(settings.settings().equals(Production.STANDARD),"preset restore");
                ConsoleTrial.preview("deck-settings",settings.rate.getX()+18,settings.rate.getY()+8);
            }
            case 2 -> {
                if(Util.getMillis()<nextClick())return false;
                require(mc.screen==settings,"settings unexpectedly closed");
                escape(mc);
                require(Production.client.equals(original),"settings committed on ESC");
                mute(mc);
                var manager=mc.level.getRecipeManager();
                List<String> jobs=Stream.of(AssemblyRecipe.TYPE,RecipeType.CRAFTING)
                    .flatMap(type->manager.getAllRecipesFor(type).stream().filter(job->job.id().getNamespace().equals("sencly"))
                        .map(job->job.id().toString()).sorted()).distinct().toList();
                require(jobs.size()>=2,"assembly catalog missing");
                AssemblyScreen.show(new AssemblyCatalog.Open(UUID.randomUUID(),jobs.getFirst(),jobs));
                require(mc.screen instanceof AssemblyScreen,"no assembly panel");
                opened=Util.getMillis();
            }
            case 3 -> {
                if(Util.getMillis()-opened<150)return false;
                var screen=mc.screen;
                require(screen instanceof AssemblyScreen,"assembly panel lost");
                int left=(screen.width-312)/2,top=(screen.height-210)/2;
                var first=activeRecipe(screen);
                tap(screen,left+39,top+58);
                require(first!=null&&activeRecipe(screen)!=null&&activeRecipe(screen)!=first,"recipe card selection");
                ConsoleTrial.preview("deck-assembly",left+215,top+34);
            }
            case 4 -> {
                escape(mc);
                pass("Preset hover and callbacks, disabled control, assembly selection and ESC without saving");
                return true;
            }
        }
        step++;
        return false;
    }
}
