package plan.sencly.stellaris;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
@EventBusSubscriber(modid="sencly_stellaris")
public final class R27Berth {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    @SubscribeEvent public static void run(ServerStartedEvent e){
        if(!Boolean.getBoolean("sencly.r27Berth"))return;
        var s=e.getServer();
        check(s.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"disposable only");
        var l=s.overworld(); var b=l.getWorldBorder();
        double x=b.getCenterX(),z=b.getCenterZ(),size=b.getSize();
        try {
            var p=l.getSharedSpawnPos().atY(245);
            b.setCenter(p.getX(),p.getZ());b.setSize(32);
            var pilot=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"BerthPilot"));
            var hand=InteractionHand.MAIN_HAND;
            for(int edge:new int[]{15,-16,10}){
                var q=p.offset(edge,0,0);
                check(b.isWithinBounds(q),"click inside border");
                l.setBlockAndUpdate(q,Blocks.STONE.defaultBlockState());
                pilot.setPos(q.getX()+.5,246,q.getZ()+.5);
                var stack=StarshipItem.createWithFuel(173);
                pilot.setItemInHand(hand,stack);
                var hit=new BlockHitResult(Vec3.atCenterOf(q).add(0,.5,0),Direction.UP,q,false);
                var result=stack.getItem().useOn(new UseOnContext(pilot,hand,hit));
                var ships=l.getEntitiesOfClass(StarshipEntity.class,new AABB(q).inflate(2));
                System.out.println("R27_BERTH offset="+edge+" result="+result+" remaining="+stack.getCount()+" ships="+ships.size());
                if(edge==10)check(ships.size()==1&&ships.get(0).getFuel()==173&&stack.isEmpty(),"open berth");
                else if(Boolean.getBoolean("sencly.r27Stock")) check(ships.size()==1&&stack.isEmpty(),"reproduce");
                else check(ships.isEmpty()&&result==InteractionResult.FAIL&&stack.getCount()==1&&StarshipItem.readFuel(stack)==173,"border must preserve ship");
                ships.forEach(StarshipEntity::discard);
            }
            System.out.println("R27_BERTH_PASS");
        }catch(Throwable t){t.printStackTrace(); System.out.println("AUDIT_BERTH_FAIL "+t);}
        finally{b.setSize(size);b.setCenter(x,z);}
    }
}
