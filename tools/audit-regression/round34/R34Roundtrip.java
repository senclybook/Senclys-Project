package plan.sencly.stellaris;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.common.util.FakePlayer;

@EventBusSubscriber(modid="sencly_stellaris")
public final class R34Roundtrip {
 static class Pilot extends FakePlayer {
   Entity seat;
   Pilot next;
   Pilot(ServerLevel l,GameProfile p){super(l,p);}
   @Override public boolean isCreative(){return true;}
   @Override public boolean startRiding(Entity t,boolean force){seat=t;return true;}
   @Override public void stopRiding(){seat=null;}
   @Override public Entity getVehicle(){return seat;}
   @Override public ServerPlayer changeDimension(DimensionTransition dt){
     next=new Pilot(dt.newLevel(),getGameProfile());
     next.setPos(dt.pos());return next;
   }
 }
 static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}
 @SubscribeEvent public static void start(ServerStartedEvent e){
   if(!Boolean.getBoolean("sencly.r34Roundtrip")||!"audit-probe".equals(e.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize().getFileName().toString()))return;
   try{
     var s=e.getServer();var home=s.overworld();var space=s.getLevel(StarshipEntity.STAR_SPACE_KEY);
     var bodies=StarshipNet.serverBodies(s);
     var body=StarspaceMath.findByDimension(bodies,"minecraft:overworld").orElseThrow();
     var lift=StarshipEntity.class.getDeclaredMethod("tryBreakIntoStarSpace",ServerLevel.class,ServerPlayer.class);
     var enter=StarshipEntity.class.getDeclaredMethod("tickStarSpaceServer",ServerLevel.class,ServerPlayer.class);
     lift.setAccessible(true);enter.setAccessible(true);
     for(int i=0;i<2;i++){
       double x=i==0?-153.625:183.25,z=i==0?85.5:-95.5;
       Pilot p=new Pilot(home,new GameProfile(UUID.randomUUID(),"R34Roundtrip"));
       var ship=new StarshipEntity(home,x,381,z,0f,2500);
       home.getChunkAt(ship.blockPosition());check(home.addFreshEntity(ship),"home ship");
       p.setPos(ship.position());p.startRiding(ship,true);lift.invoke(ship,home,p);
       check(ship.isRemoved()&&p.next!=null,"launch");
       var orbit=(StarshipEntity)p.next.seat;
       check(orbit.level()==space&&orbit.getFuel()==2500,"orbit");
       check(StarspaceMath.reentryTarget(bodies,orbit.getX(),orbit.getY(),orbit.getZ()).isEmpty(),"spawn already reentering");
       orbit.setPos(body.x()+8,body.y(),body.z()-4);p.next.setPos(orbit.position());
       enter.invoke(orbit,space,p.next);
       check(orbit.isRemoved()&&p.next.next!=null,"reentry");
       var back=(StarshipEntity)p.next.next.seat;
       check(back.level()==home&&back.getReentryTicks()==90&&back.getFuel()==2500,"return");
       check(back.getX()==x+2&&back.getZ()==z-1&&back.getY()==StarspaceMath.REENTRY_ALTITUDE,"lost beacon "+back.position());
       back.discard();
     }
     System.out.println("R34_ROUNDTRIP_PASS two signed home coordinates with orbit departure, reentry offsets, 90 ticks, creative fuel retained");
   }catch(Throwable t){System.out.println("R34_ROUNDTRIP_FAIL "+t);t.printStackTrace();}
 }
}
