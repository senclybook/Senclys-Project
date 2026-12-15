package plan.sencly;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid="sencly")
public final class R28Lens {
 static void check(boolean b,String s) {if(!b)throw new AssertionError(s);}
 static ItemStack lens(int n,String name,int cost){
   var stack=new ItemStack(DysonSwarm.GRAVITON_LENS.get(),n);
   if(name!=null)stack.set(DataComponents.CUSTOM_NAME,Component.literal(name));
   if(cost>0)stack.set(DataComponents.REPAIR_COST,cost);
   return stack;
 }
 @SubscribeEvent public static void start(ServerStartedEvent ev){
  if(!Boolean.getBoolean("sencly.r28Lens"))return;
  try {
   check(ev.getServer().getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"fixture only");
   boolean stock=Boolean.getBoolean("sencly.r28Stock");
   var l=ev.getServer().overworld();
   var pos=l.getSharedSpawnPos().atY(255); l.getChunkAt(pos);
   var block=DysonSwarm.RAY_RECEIVER.get();
   var state=block.defaultBlockState();
   l.setBlockAndUpdate(pos,state);
   var be=(DysonSwarm.ReceiverBE)l.getBlockEntity(pos);
   var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false);
   var f=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"LensTester")); f.setPos(pos.getX(),256,pos.getZ());
   var hand=InteractionHand.MAIN_HAND;
   var cap=l.getCapability(Capabilities.ItemHandler.BLOCK,pos,Direction.NORTH);
   for(int i=0;i<6;i++){
    f.getInventory().clearContent(); f.setShiftKeyDown(false);
    var held=switch(i){
     case 0 -> lens(3,null,0);
     case 1 -> lens(3,"Focus",0);
     case 2 -> lens(3,null,7);
     case 3 -> lens(3,"Different",7);
     case 4 -> lens(3,"Focus",4);
     default -> lens(3,"Focus",7);
    };
    var prior=lens(i==5?63:5,"Focus",7);
    if(i>=3)check(cap.insertItem(0,prior.copy(),false).isEmpty(),"auto insert");
    f.setItemInHand(hand,held.copy());
    block.useItemOn(f.getMainHandItem(),state,l,pos,f,hand,hit);
    int left=f.getMainHandItem().getCount();
    int total=held.getCount()+(i>=3?prior.getCount():0);
    var returned=be.getItem(0).copy();
    boolean identity=ItemStack.isSameItemSameComponents(returned,i>=3?prior:held);
    System.out.println("R28_LENS case="+i+" identity="+identity+" stored="+returned.getCount()+" left="+left);
    check(identity==!(stock&&(i==1||i==2)),"component retained "+i);
    check(left==(i==5?2:(!stock&&(i==3||i==4)?3:0)),"manual remainder "+i);
    if(left>0)check(ItemStack.isSameItemSameComponents(held,f.getMainHandItem()),"wrong remainder");
    check(total==left+returned.getCount(),"stock total");
    f.setItemInHand(hand,ItemStack.EMPTY);f.setShiftKeyDown(true);
    block.useWithoutItem(state,l,pos,f,hit);
    check(be.getItem(0).isEmpty(),"not emptied");
    int count=0;
    for(var slot:f.getInventory().items)if(!slot.isEmpty()){
     check(ItemStack.isSameItemSameComponents(slot,returned),"return type");count+=slot.getCount();
    }
    check(count==returned.getCount(),"return count");
   }
   System.out.println("R28_LENS_PASS stock="+stock);
  }catch(Throwable t){t.printStackTrace();System.out.println("R28_LENS_FAIL "+t);}
 }
}
