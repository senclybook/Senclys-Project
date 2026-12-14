package plan.sencly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import org.joml.Vector3f;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class SurveyHud {
    record Contact(BlockPos pos,String name,int color,String reserve) {}
    static final int HOLD=7;
    static Contact pinned;
    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;
    private static boolean same(Contact a, Contact b) {
        return a!=null && b!=null && a.pos.equals(b.pos) && a.color==b.color;
    }
    static int held,radius;
    static final List<Contact> contacts=new ArrayList<>();

    private static void clear() { held=radius=0; contacts.clear(); }
    @SubscribeEvent public static void exit(ClientPlayerNetworkEvent.LoggingOut event) { clear(); pinned=null; dimension=null; }

    @SubscribeEvent public static void scroll(InputEvent.MouseScrollingEvent e) {
        if(held<HOLD || Minecraft.getInstance().screen!=null || e.getScrollDeltaY()==0) return;
        int current=0;
        for(int i=0;i<contacts.size();i++) if(same(contacts.get(i),pinned)) current=i+1;
        int choice=Math.floorMod(current+(e.getScrollDeltaY()<0?1:-1),contacts.size()+1);
        pinned=choice==0?null:contacts.get(choice-1);
        e.setCanceled(true);
    }

    // Consume vanilla swap clicks only with a visor equipped. A tap sends the vanilla
    // swap action on release. Reading the binding also respects custom controls.
    @SubscribeEvent public static void input(ClientTickEvent.Pre event) {
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(mc.level==null || mc.level.dimension()!=dimension) {
            pinned=null;
            dimension=mc.level==null?null:mc.level.dimension();
        }
        if(p==null || mc.level==null || !p.isAlive() || p.isSpectator() || Opening.elapsed()>=0 || OpeningCue.pending ||
            !(p.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof FieldKit.Visor visor)) {
            clear(); pinned=null; return;
        }
        if(mc.screen!=null) { clear(); return; }
        if(pinned!=null && (pinned.pos.closerToCenterThan(p.position(),3) ||
            mc.level.hasChunkAt(pinned.pos) && (!(mc.level.getBlockEntity(pinned.pos) instanceof OreCell cell)
                || cell.left(Production.client,mc.level.getGameTime())==0))) pinned=null;
        var key=mc.options.keySwapOffhand;
        boolean click=key.consumeClick();
        if(held==0 && !click) return;
        if(!key.isDown()) {
            if(held<HOLD) p.connection.send(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,BlockPos.ZERO,Direction.DOWN));
            clear(); return;
        }
        if(++held>=HOLD && ((held-HOLD)%15==0 || radius!=visor.radius)) refresh(mc,visor.radius);
    }
    static void refresh(Minecraft mc,int distance) {
        radius=distance;
        contacts.clear();
        var found=Industry.scan(mc.level,mc.player.blockPosition(),radius,Production.client);
        var ores=List.of(Industry.REDSTONE.get(),Industry.IRON.get(),Industry.COPPER.get(),Industry.COAL.get());
        int[] colors={0xffff7184,0xffffb25b,0xff56f5de,0xffc1d3e9};
        for(int i=0;i<ores.size();i++) {
            var ore=ores.get(i);
            var pos=found.get(ore);
            if(pos==null) continue;
            String reserve=mc.level.getBlockEntity(pos) instanceof OreCell cell ?
                cell.display(Production.client,mc.level.getGameTime()):"";
            contacts.add(new Contact(pos,ore.getName().getString().replace("露天",""),colors[i],reserve));
        }
    }

    @SubscribeEvent public static void render(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if((held<HOLD && pinned==null) || mc.options.hideGui || mc.screen!=null || mc.player==null || mc.level==null ||
            Opening.elapsed()>=0 || OpeningCue.pending) return;
        var g=event.getGuiGraphics();
        var camera=mc.gameRenderer.getMainCamera();
        int w=g.guiWidth(),h=g.guiHeight(), row=radius>64?23:13;
        if(held<HOLD) {
            var delta=pinned.pos.getCenter().subtract(camera.getPosition());
            double target=Math.toDegrees(Math.atan2(-delta.x,delta.z));
            float turn=net.minecraft.util.Mth.wrapDegrees((float)target-camera.getYRot());
            String indicator=Math.abs(turn)<8?"↑":Math.abs(turn)>165?"↓":turn>0?"→":"←";
            String label=indicator+"  "+pinned.name+"   "+Math.round(delta.length())+" m";
            int half=mc.font.width(label)/2+7;
            // Keep navigation in the survey column, clear of the vanilla action bar.
            int right=w-6,top=Math.max(68,h/4);
            g.fill(right-half*2,top,right,top+15,0xd009192b);
            g.fill(right-half*2,top,right-half*2+2,top+15,pinned.color);
            g.drawCenteredString(mc.font,label,right-half,top+3,pinned.color);
            return;
        }
        int x=w-(radius>64?157:124),y=Math.max(28,h/4);
        int bottom=y+40+Math.max(1,contacts.size())*row;
        g.fill(x,y,w-6,bottom,0xd009192b);
        g.fill(x,y,x+2,bottom,0xff42e3d7);
        g.drawString(mc.font,"矿脉勘测  /  "+radius+" m",x+8,y+6,0xffaafcf4);
        g.drawString(mc.font,pinned==null?"滚轮选矿 · 松开导航":"滚轮切换 · 空档取消",x+8,bottom-13,0xff95bdce);
        y+=21;
        if(contacts.isEmpty()) g.drawString(mc.font,"未发现露天矿",x+8,y,0xffafc4d9);
        double scale=h*.5/Math.tan(Math.toRadians(mc.options.fov().get()*.5));
        for(var c:contacts) {
            var d=c.pos.getCenter().subtract(camera.getPosition());
            var v=new Vector3f((float)d.x,(float)d.y,(float)d.z);
            int index=Math.floorMod((int)Math.round(Math.atan2(d.x,-d.z)*4/Math.PI),8);
            String dir=new String[]{"北","东北","东","东南","南","西南","西","西北"}[index];
            String label=c.name+"  "+dir+"  "+Math.round(d.length())+" m";
            if(same(c,pinned)) {
                g.fill(x+3,y-2,w-7,y+row-2,0xff284961);
                g.fill(x+2,y-2,x+5,y+row-2,c.color);
            }
            g.drawString(mc.font,label,x+8,y,c.color);
            if(radius>64) {
                String info=c.pos.toShortString()+"  "+c.reserve.split(" / ")[0];
                g.drawString(mc.font,mc.font.plainSubstrByWidth(info,w-x-18),x+8,y+11,0xffa4bfd1);
            }
            y+=row;
            double z=v.dot(camera.getLookVector());
            if(z<=0) continue;
            int sx=(int)Math.round(w*.5-scale*v.dot(camera.getLeftVector())/z);
            int sy=(int)Math.round(h*.5-scale*v.dot(camera.getUpVector())/z);
            if(sx<15 || sx>=x-10 || sy<20 || sy>h-35) continue;
            g.fill(sx-3,sy-3,sx+4,sy+4,0xcc10283c);
            g.fill(sx-2,sy-2,sx+3,sy+3,c.color);
            g.fill(sx-1,sy-1,sx+2,sy+2,0xff142331);
            g.drawCenteredString(mc.font,c.name,sx,sy-14,c.color);
        }
    }
}
