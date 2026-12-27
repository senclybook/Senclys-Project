package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class SurveyHud {
    record Contact(BlockPos pos,String name,int color,String reserve,net.minecraft.world.level.block.Block expected) {}
    static final int HOLD=7, WAVE=32, LIFE=240;
    static Contact pinned;
    static int held,radius;
    static final List<Contact> contacts=new ArrayList<>(4);
    private static final List<Contact> waiting=new ArrayList<>(4);
    private static final Matrix4f projection=new Matrix4f();
    private static net.minecraft.client.multiplayer.ClientLevel world;
    private static net.minecraft.client.player.LocalPlayer owner;
    private static BlockPos origin;
    private static int sequence,age,delay;
    private static boolean replied,fired,pinged;

    private static void ping(float volume, float pitch) {
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(p!=null && mc.screen==null && mc.isWindowActive())
            world.playLocalSound(p.getX(),p.getY(),p.getZ(),FxSounds.SCAN.get(),
                    net.minecraft.sounds.SoundSource.PLAYERS,volume,pitch,false);
    }

    private static void clear() {
        held=radius=age=delay=0; fired=false;
        contacts.clear(); waiting.clear();
        pinned=null; origin=null; VisorScan.latest=null;
    }
    @SubscribeEvent public static void exit(ClientPlayerNetworkEvent.LoggingOut event) { clear(); world=null; owner=null; }

    @SubscribeEvent public static void scroll(InputEvent.MouseScrollingEvent e) {
        if(held<HOLD || !fired || contacts.isEmpty() || !visible(Minecraft.getInstance()) || e.getScrollDeltaY()==0) return;
        int current=contacts.indexOf(pinned)+1;
        int choice=Math.floorMod(current+(e.getScrollDeltaY()<0?1:-1),contacts.size()+1);
        pinned=choice==0?null:contacts.get(choice-1);
        e.setCanceled(true);
    }

    @SubscribeEvent public static void input(ClientTickEvent.Pre event) {
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(mc.level!=world || p!=owner) { clear(); world=mc.level; owner=p; }
        var visor=p==null?null:VisorScan.equipped(p);
        if(visor==null || world==null || !p.isAlive() || p.isSpectator() || SenclyHooks.isCutsceneActive()) {
            clear(); return;
        }
        if(radius!=0 && radius!=visor.radius) clear();
        if(delay>0) --delay;
        if(origin!=null) advance();
        // Losing focus releases the key too. Do not turn that into an offhand swap.
        if(mc.screen!=null || !mc.isWindowActive()) { held=0; return; }
        var key=mc.options.keySwapOffhand;
        boolean click=key.consumeClick();
        while(key.consumeClick()) click=true;
        if(held==0 && !click) return;
        if(!key.isDown()) {
            if(held<HOLD) p.connection.send(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,BlockPos.ZERO,Direction.DOWN));
            held=0; return;
        }
        // One pulse per press. A quick repeat waits out the server cooldown.
        if(held==0) fired=false;
        if(held<HOLD) ++held;
        if(held==HOLD && !fired && delay==0) {
            fired=true;
            radius=visor.radius; origin=p.blockPosition(); age=0; delay=22;
            contacts.clear(); waiting.clear(); pinned=null; replied=false;
            pinged=false;
            VisorScan.request(++sequence);
            ping(.22F,.92F);
        }
    }

    private static double distance(BlockPos pos) {
        return Math.hypot(pos.getX()-origin.getX(),pos.getZ()-origin.getZ());
    }
    private static boolean gone(Contact c) {
        if(!world.hasChunkAt(c.pos)) return false;
        // Don't rely on a client block entity for discovery: chunk data may arrive late.
        var state=world.getBlockState(c.pos);
        return state.getBlock()!=c.expected ||
                world.getBlockEntity(c.pos) instanceof OreCell cell && cell.left(Production.client,world.getGameTime())==0;
    }
    private static void advance() {
        ++age;
        var result=VisorScan.latest;
        if(!replied && result!=null && result.sequence()==sequence &&
                result.dimension().equals(world.dimension().location()) && result.radius()==radius) {
            replied=true; origin=result.origin();
            for(var hit:result.hits()) {
                if(waiting.size()>=VisorScan.MAX_HITS) break;
                if(hit.remaining()<=0 || distance(hit.pos())>radius) continue;
                String amount=hit.remaining()==Integer.MAX_VALUE?tr("ore.unlimited").getString():Production.number(hit.remaining());
                var id=net.minecraft.resources.ResourceLocation.tryBuild("sencly",hit.kind()+"_deposit");
                if(id==null || !(net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(id) instanceof Industry.Deposit deposit)) continue;
                int color=switch(hit.kind()) {
                    case "iron" -> 0xffffb25b;
                    case "copper" -> 0xff56f5de;
                    case "coal" -> 0xffc1d3e9;
                    case "redstone" -> 0xffff7184;
                    case "titanium" -> 0xffd3acff;
                    case "banded" -> 0xffe17853;
                    case "sulfide" -> 0xffb7eb70;
                    case "auriferous" -> 0xffffdc64;
                    case "oil" -> 0xff9cbaee;
                    case "ironsand" -> 0xffc9a795;
                    case "prism" -> 0xfffc8def;
                    case "fire_ice" -> 0xff6ef0ff;
                    case "optical_grating" -> 0xffffe066;
                    case "spiniform" -> 0xff66ffa8;
                    case "unipolar" -> 0xffe07aff;
                    default -> 0xffeffffe;
                };
                waiting.add(new Contact(hit.pos(),deposit.getName().getString(),color,amount,deposit));
            }
        }
        contacts.removeIf(SurveyHud::gone);
        if(pinned!=null && (!contacts.contains(pinned) ||
            pinned.pos.closerToCenterThan(Minecraft.getInstance().player.position(),3))) pinned=null;
        for(var iter=waiting.iterator();iter.hasNext();) {
            var c=iter.next();
            if(distance(c.pos)<=radius*Math.min(age,WAVE)/(double)WAVE) {
                iter.remove();
                if(gone(c)) continue;
                contacts.add(c);
                if(!pinged) {
                    pinged=true;
                    ping(.16F,1.32F);
                }
            }
        }
        if(age>=LIFE+WAVE) {
            contacts.removeIf(c->c!=pinned);
            if(pinned==null) origin=null;
        }
    }
    private static boolean visible(Minecraft mc) {
        return origin!=null && world==mc.level && owner==mc.player && !mc.options.hideGui && mc.screen==null &&
                mc.player!=null && mc.player.isAlive() && !mc.player.isSpectator() &&
                VisorScan.equipped(mc.player)!=null &&
                !SenclyHooks.isCutsceneActive();
    }

    // Use the actual world projection (dynamic FOV, view bob and third person included).
    @SubscribeEvent public static void wave(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc=Minecraft.getInstance();
        if(!visible(mc)) return;
        projection.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        if(age>=WAVE) return;
        var offset=origin.getCenter().subtract(event.getCamera().getPosition());
        float t=(age+event.getPartialTick().getGameTimeDeltaPartialTick(false))/WAVE;
        var source=mc.renderBuffers().bufferSource();
        var lines=RenderType.lines();
        var buffer=source.getBuffer(lines);
        var pose=event.getPoseStack().last();
        for(int band=0;band<2;band++) {
            float r=radius*t-band*1.35f;
            if(r<.1f) continue;
            int alpha=(int)((band==0?230:110)*Math.min(1,(1-t)*7));
            float y=(float)offset.y+band*.25f;
            float x=(float)offset.x+r,z=(float)offset.z;
            for(int i=1;i<=128;i++) {
                double a=i*Math.PI/64;
                float nx=(float)(offset.x+r*Math.cos(a)),nz=(float)(offset.z+r*Math.sin(a));
                float len=(float)Math.hypot(nx-x,nz-z);
                float dx=(nx-x)/len,dz=(nz-z)/len;
                buffer.addVertex(pose,x,y,z).setColor(62,244,228,alpha).setNormal(pose,dx,0,dz);
                buffer.addVertex(pose,nx,y,nz).setColor(62,244,228,alpha).setNormal(pose,dx,0,dz);
                x=nx; z=nz;
            }
        }
        source.endBatch(lines);
    }

    @SubscribeEvent public static void render(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(!visible(mc)) return;
        var g=event.getGuiGraphics();
        int w=g.guiWidth(),h=g.guiHeight();
        if(age<WAVE+54) {
            var status=age<WAVE?tr("visor.scan",age*radius/WAVE,radius):
                    !replied?tr(age<65?"visor.wait":"visor.retry"):
                    contacts.isEmpty()?tr("visor.empty"):tr("visor.count",contacts.size());
            int y=h-64;
            g.drawCenteredString(mc.font,status,w/2,y,0xffaafcf4);
            if(age<WAVE) {
                g.fill(w/2-45,y+11,w/2+45,y+13,0x9909192b);
                g.fill(w/2-45,y+11,w/2-45+90*age/WAVE,y+13,0xff42e3d7);
            }
        }
        var labels=new ArrayList<int[]>(4);
        if(pinned!=null) mark(mc,g,pinned,labels);
        for(var c:contacts) if(c!=pinned) mark(mc,g,c,labels);
    }
    private static void mark(Minecraft mc,GuiGraphics g,Contact c,List<int[]> labels) {
        int w=g.guiWidth(),h=g.guiHeight();
        var delta=c.pos.getCenter().subtract(mc.gameRenderer.getMainCamera().getPosition());
        var v=projection.transform(new Vector4f((float)delta.x,(float)delta.y,(float)delta.z,1));
        float dx=v.x*w*.5f,dy=-v.y*h*.5f;
        float mx=w*.5f-10,my=h*.5f-45;
        boolean edge=v.w<=0 || Math.abs(dx)>mx*v.w || Math.abs(dy)>my*v.w;
        String arrow="";
        if(edge) {
            if(Math.abs(dx)+Math.abs(dy)<.0001f) dy=1;
            float factor=Math.max(Math.abs(dx)/mx,Math.abs(dy)/my);
            dx/=factor; dy/=factor;
            arrow=Math.abs(dx/mx)>Math.abs(dy/my)?(dx<0?"← ":"→ "):(dy<0?"↑ ":"↓ ");
        } else { dx/=v.w; dy/=v.w; }
        int x=Math.round(w*.5f+dx),y=Math.round(h*.5f+dy);
        int meters=(int)Math.round(c.pos.getCenter().distanceTo(mc.player.position()));
        String label=arrow+(c==pinned?"◆ ":"")+c.name+" "+meters+" m";
        if(radius>64 && (held>=HOLD || c==pinned)) label+="  "+tr("visor.reserve",c.pos.toShortString(),c.reserve).getString();
        if(mc.font.width(label)>w-12)label=arrow+c.name+" "+meters+" m";
        int width=mc.font.width(label)+6;
        int left=Math.clamp(x-width/2,3,Math.max(3,w-width-3)),top=y-19;
        boolean placed=false;
        for(int i=0;i<Math.min(26,Math.max(8,h/7));i++) {
            int test=top+(i%2==0?-i:i+1)*7;
            if(test<4 || test>h-46) continue;
            boolean overlap=false;
            for(var r:labels) if(left<r[1] && left+width>r[0] && Math.abs(test-r[2])<14) overlap=true;
            if(!overlap) { top=test; placed=true;break; }
        }
        if(!placed) {g.fill(x-2,y-2,x+3,y+3,c.color);return;}
        labels.add(new int[]{left,left+width,top});
        g.fill(left,top,left+width,top+12,c==pinned?0xe1284961:0xb009192b);
        g.drawString(mc.font,label,left+3,top+2,c.color);
        g.fill(x-3,y-3,x+4,y+4,0xd010283c);
        g.fill(x-2,y-2,x+3,y+3,c.color);
        g.fill(x-1,y-1,x+2,y+2,0xff142331);
    }
}
