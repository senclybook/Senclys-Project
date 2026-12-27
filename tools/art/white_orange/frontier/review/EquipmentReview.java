package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static net.minecraft.world.item.ItemDisplayContext.*;

/** Camera-only checks in the isolated assembly yard. Never shipped with the resource pack. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class EquipmentReview {
    private static final String[] NAMES={"extractor","extractor_mk2","extractor_mk3","wrench","line_probe","structure_projector","visor","visor_mk2"};
    private record Shot(String name,int slot,int visor,boolean portrait,int fov){}
    private static final List<Shot> PHOTOS=List.of(
        new Shot("tool-copper",0,-1,false,70),
        new Shot("tool-cooling",1,-1,false,70),
        new Shot("tool-focus",2,-1,false,70),
        new Shot("tool-wrench",3,-1,false,70),
        new Shot("tool-probe",4,-1,false,70),
        new Shot("tool-projector",5,-1,false,70),
        new Shot("tool-first",0,6,true,35),
        new Shot("tool-last",2,7,true,35),
        new Shot("tool-helmet",5,7,true,30),
        new Shot("tool-slots",3,-1,false,70));
    private static volatile boolean hide;
    private static int frames;
    private static final List<String> failed=new ArrayList<>();
    static int size(){return PHOTOS.size();}
    static void verify(){if(!failed.isEmpty())throw new AssertionError("Equipment: "+failed);}
    private static ItemStack stack(int i){
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly:"+NAMES[i])).orElseThrow());
    }
    static void stage(ServerPlayer p,int index){
        var w=p.serverLevel();
        var shot=PHOTOS.get(index);
        boolean inventory=index==size()-1;
        p.setGameMode(inventory?GameType.SURVIVAL:GameType.CREATIVE);
        p.getAbilities().flying=false;
        p.onUpdateAbilities();
        w.setDayTime(3300);
        if(shot.portrait){
            p.teleportTo(w,1.5,169,-16.5,index==8?148:179,index==8?-2:-6);
        }else p.teleportTo(w,-18.5,169,-26.5,0,0);
        p.fallDistance=0;
        var bag=p.getInventory();
        for(int i=0;i<NAMES.length;i++)bag.setItem(i,i==shot.visor?ItemStack.EMPTY:stack(i));
        p.setItemSlot(EquipmentSlot.HEAD,shot.visor<0?ItemStack.EMPTY:stack(shot.visor));
        bag.selected=shot.slot;
        p.connection.send(new ClientboundSetCarriedItemPacket(shot.slot));
        bag.setChanged();
        p.inventoryMenu.broadcastChanges();
    }
    private static void inspect(Minecraft mc){
        var random=RandomSource.create(803L);
        int count=0;
        for(int i=0;i<NAMES.length;i++){
            var obj=stack(i);
            var model=mc.getItemRenderer().getModel(obj,mc.level,mc.player,0);
            for(var context:List.of(GUI,GROUND,FIXED,FIRST_PERSON_LEFT_HAND,FIRST_PERSON_RIGHT_HAND,
                                    THIRD_PERSON_LEFT_HAND,THIRD_PERSON_RIGHT_HAND,HEAD)){
                var pose=new PoseStack();
                boolean left=context==FIRST_PERSON_LEFT_HAND||context==THIRD_PERSON_LEFT_HAND;
                var baked=model.applyTransform(context,pose,left);
                int stock=0,gear=0,missing=0;
                var faces=baked.getQuads(null,null,random);
                for(var q:faces){
                    String id=q.getSprite().contents().name().toString();
                    if(id.equals("sencly:item/"+NAMES[i]))stock++;
                    if(id.startsWith("sencly:item/gear/"))gear++;
                    if(id.contains("missingno"))missing++;
                }
                boolean physical=switch(context){
                    case GUI,GROUND,FIXED->false;
                    case HEAD->i>=6;
                    default->true;
                };
                if(missing!=0||(physical?gear<25||stock!=0:stock==0||gear!=0))
                    failed.add(NAMES[i]+" "+context+" original="+stock+" 3D="+gear+" missing="+missing);
                count++;
            }
        }
        System.out.println("[Equipment] "+count+" perspectives checked, faults "+failed);
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Pre ev){
        if(hide&&"expansion".equals(System.getProperty("sencly.qa")))ev.setCanceled(true);
    }
    @SubscribeEvent public static void frame(ViewportEvent.ComputeCameraAngles event){
        var mc=Minecraft.getInstance();
        if(hide&&mc.options.getCameraType()==CameraType.THIRD_PERSON_FRONT)
            event.setPitch(event.getPitch()+(mc.options.fov().get()==30?4f:8f));
    }
    static String focus(Minecraft mc,int index){
        var shot=PHOTOS.get(index);
        boolean inventory=index==size()-1;
        hide=!inventory;
        var camera=shot.portrait?CameraType.THIRD_PERSON_FRONT:CameraType.FIRST_PERSON;
        if(mc.options.getCameraType()!=camera){
            mc.options.setCameraType(camera);
            mc.levelRenderer.needsUpdate();
        }
        mc.options.hideGui=shot.portrait;
        if(mc.options.fov().get()!=shot.fov)mc.options.fov().set(shot.fov);
        if(!mc.player.getMainHandItem().is(stack(shot.slot).getItem()))return null;
        if(shot.visor>=0&&!mc.player.getItemBySlot(EquipmentSlot.HEAD).is(stack(shot.visor).getItem()))return null;
        if(inventory){
            if(mc.player.isCreative())return null;
            if(mc.options.guiScale().get()!=4){
                mc.options.guiScale().set(4);
                mc.resizeDisplay();
            }
            if(!(mc.screen instanceof InventoryScreen))mc.setScreen(new InventoryScreen(mc.player));
        }else if(mc.screen!=null){mc.setScreen(null);return null;}
        if(++frames<48)return null;
        if(index==0)inspect(mc);
        frames=0;
        return shot.name;
    }
    static void leave(Minecraft mc){hide=false;mc.setScreen(null);}
}
