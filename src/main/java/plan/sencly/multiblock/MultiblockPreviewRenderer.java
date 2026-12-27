package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import plan.sencly.multiblock.BuildPlanner.State;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.multiblock.MultiblockNet.*;
import static plan.sencly.multiblock.AssemblyView.*;
import static net.minecraft.network.chat.Component.translatable;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class MultiblockPreviewRenderer {
    private static long session;
    private static int mode;
    private static String focus="";
    private static long lastTick=Long.MIN_VALUE;
    private record Mark(Ghost ghost,State state,int color){}
    private static final ArrayList<Mark> visible=new ArrayList<>();
    private static final Map<BlockPos,Slot> positions=new HashMap<>();
    private static List<Ghost> additions=List.of();
    private static Mark first;
    private static int left,total,wrong;
    static void select(Hologram h,int chosen,String material){
        if(session!=h.session()){
            positions.clear();
            var base=MultiblockHost.toPos(h.origin());
            var bp=h.design();
            for(var s:bp.slotsForTiers(h.tiers()))
                positions.put(MultiblockHost.toBlockPos(s.place(base,h.facing())),s);
            // Only poll the new positions. A player may place/remove a new part while the overlay is open.
            additions=h.delta()?h.ghosts().stream().filter(g->PreviewRules.addition(bp,h.baseTier(),
                h.tiers(),positions.get(g.pos()))).toList():List.of();
        }
        session=h.session();mode=chosen;focus=material;lastTick=Long.MIN_VALUE;
    }
    private static Hologram update(Minecraft mc){
        var h=MultiblockNet.latest;
        if(h==null||mc.level==null||mc.options.hideGui||mc.screen!=null||mc.player==null)return null;
        if(!mc.level.dimension().location().equals(h.dimension())||System.currentTimeMillis()-MultiblockNet.receivedAtMs>120_000
                ||!mc.player.blockPosition().closerThan(h.origin(),72)){MultiblockNet.clearPreview();return null;}
        if(session!=h.session())select(h,h.delta()?DELTA:SLICE,"");
        long tick=mc.level.getGameTime();
        if(tick==lastTick)return h;
        lastTick=tick;visible.clear();left=total=wrong=0;first=null;
        var bp=h.design();
        for(var ghost:mode==DELTA?additions:h.ghosts()){
            var p=ghost.pos();
            if(!focus.isEmpty()&&!ghost.expected().equals(focus))continue;
            int height=p.getY()-h.origin().getY();
            if(mode==SLICE&&height!=h.layer()||mode==CUT&&height>h.layer())continue;
            State state=ghost.state();
            if(!mc.level.hasChunkAt(p))state=State.UNLOADED;
            else {
                String id=BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(p).getBlock()).toString();
                var slot=positions.get(p);
                if(state!=State.ORIENTATION&&state!=State.DENIED&&(ghost.expected().equals(id)||slot!=null&&h.choices().pinned(slot)==null
                        &&bp.accepts(slot,id)
                        &&!(ghost.role()==Role.HEAT_COIL&&state==State.OCCUPIED)))state=State.PRESENT;
                else if(!id.equals(ghost.old())||state==State.PRESENT)
                    state=MultiblockBlueprint.isAir(id)?State.MISSING:State.OCCUPIED;
            }
            if(ghost.role()!=Role.CONTROLLER)total++;
            if(state==State.PRESENT){
                if(mode==MISSING||mode==DELTA||!ghost.role().port()&&ghost.role()!=Role.CONTROLLER)continue;
            }else left++;
            int color=switch(state){
                case DENIED,UNLOADED -> 0xffde9bfc;
                case OCCUPIED,ORIENTATION -> 0xffff594f;
                case RECOVER,REPLACE,SHORT -> 0xffffbb4a;
                case PRESENT -> 0xff7a9d99;
                default -> AssemblyView.color(ghost.role());
            };
            var m=new Mark(ghost,state,color);visible.add(m);
            if(state!=State.PRESENT){
                if(state.blocked()&&state!=State.SHORT)wrong++;
                if(first==null||PreviewRules.priority(state)<PreviewRules.priority(first.state))first=m;
            }
        }
        return h;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
        MultiblockNet.clearPreview();AssemblyView.forget();positions.clear();additions=List.of();visible.clear();first=null;
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();var h=update(mc);
        if(h==null)return;
        var pose=event.getPoseStack();var cam=event.getCamera().getPosition();
        var source=mc.renderBuffers().bufferSource();
        var fill=RenderType.debugFilledBox();
        var faces=source.getBuffer(fill);
        for(var m:visible){
            if(m.state==State.PRESENT||m!=first&&mode!=SLICE&&mode!=DELTA&&!m.ghost.role().port())continue;
            var v=Vec3.atLowerCornerOf(m.ghost.pos()).subtract(cam).add(.06,.06,.06);
            int k=m.color;
            LevelRenderer.addChainedFilledBoxVertices(pose,faces,v.x,v.y,v.z,v.x+.88,v.y+.88,v.z+.88,
                (k>>16&255)/255f,(k>>8&255)/255f,(k&255)/255f,m==first?.42f:.10f);
        }
        source.endBatch(fill);
        var lines=source.getBuffer(RenderType.lines());
        for(var m:visible){
            boolean active=m==first,known=m.state==State.PRESENT;
            var v=Vec3.atLowerCornerOf(m.ghost.pos()).subtract(cam).add(known||m.state.blocked()?-.012:.035,
                known||m.state.blocked()?-.012:.035,known||m.state.blocked()?-.012:.035);
            int c=m.color;
            float r=(c>>16&255)/255f,g=(c>>8&255)/255f,b=(c&255)/255f;
            float a=active?1f:known?.22f:mode==SLICE||mode==DELTA?.78f:.44f;
            double d=known||m.state.blocked()?1.024:.93;
            LevelRenderer.renderLineBox(pose,lines,v.x,v.y,v.z,v.x+d,v.y+d,v.z+d,r,g,b,a);
            if(m.state==State.OCCUPIED||m.state==State.ORIENTATION){
                for(float z:new float[]{0,1.024f}){
                    var pt=pose.last();
                    lines.addVertex(pt,(float)v.x,(float)v.y,(float)v.z+z).setColor(r,g,b,a).setNormal(pt,1,1,0);
                    lines.addVertex(pt,(float)v.x+1,(float)v.y+1,(float)v.z+z).setColor(r,g,b,a).setNormal(pt,1,1,0);
                    lines.addVertex(pt,(float)v.x+1,(float)v.y,(float)v.z+z).setColor(r,g,b,a).setNormal(pt,-1,1,0);
                    lines.addVertex(pt,(float)v.x,(float)v.y+1,(float)v.z+z).setColor(r,g,b,a).setNormal(pt,-1,1,0);
                }
            }
            if(m.state==State.DENIED||m.state==State.UNLOADED){
                LevelRenderer.renderLineBox(pose,lines,v.x+.22,v.y+.2,v.z+.22,v.x+.78,v.y+.6,v.z+.78,r,g,b,1);
                LevelRenderer.renderLineBox(pose,lines,v.x+.33,v.y+.6,v.z+.36,v.x+.67,v.y+.86,v.z+.64,r,g,b,1);
            }
        }
        source.endBatch(RenderType.lines());
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        var mc=Minecraft.getInstance();var h=update(mc);
        if(h==null)return;
        GuiGraphics g=event.getGuiGraphics();int w=Math.min(168,g.guiWidth()/2-6),x=g.guiWidth()-w-6;
        // Keep the heading below vanilla recipe toasts, common when gathering the last parts.
        g.pose().pushPose();g.pose().translate(0,36,0);
        g.fill(x,8,x+w,69,0xdd0b1f2e);
        g.fill(x,8,x+2,69,wrong>0?0xfff8795f:0xff5ce4ce);
        var direction=translatable("direction.sencly."+h.facing().name().toLowerCase(Locale.ROOT));
        text(g,mode==DELTA?translatable("multiblock.sencly.tier.delta_hud",h.baseTier(),h.tiers(),direction):
            translatable("build.sencly.hud",translatable("build.sencly.view_"+mode),h.layer()+2,direction),x+6,12,w-10,0xffd1eff6);
        text(g,translatable("build.sencly.remaining",left,total,wrong),x+6,23,w-10,0xff91cce7);
        if(first!=null){
            var gh=first.ghost;String id=gh.role()==Role.AIR?gh.old():gh.expected();
            g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))),x+6,35);
            text(g,translatable("build.sencly.hint",translatable(PreviewRules.hint(gh.role(),first.state)),name(id)),
                x+26,34,w-30,first.color);
            text(g,Component.literal(gh.pos().toShortString()),x+26,45,w-30,0xffc5e2ec);
        }else text(g,translatable("build.sencly.done"),x+6,39,w-10,0xff73efba);
        text(g,translatable("build.sencly.air"),x+6,57,w-10,0xffabc1cc);
        g.pose().popPose();
    }
}
