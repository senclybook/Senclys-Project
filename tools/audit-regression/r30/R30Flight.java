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
public final class R30Flight {
    static void require(boolean b,String m) { if(!b) throw new AssertionError(m); }
    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if(!Boolean.getBoolean("sencly.r30Flight")) return;
        var server=e.getServer();
        if(!server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"))return;
        try {
            boolean stock=Boolean.getBoolean("sencly.r30Stock");
            var space=server.getLevel(StarshipEntity.STAR_SPACE_KEY);
            var p=new FakePlayer(space,new GameProfile(UUID.randomUUID(),"R30Warp")) {
                @Override public boolean isCreative(){return false;}
            };
            var w=plan.sencly.Sencly.WARPER.get();
            var inv=p.getInventory();
            var body=new StarspaceMath.Body("r30","Test","minecraft:overworld","",640.5,145,640.5,10,25,0,0,0,false,false);
            var pos=new BlockPos(640,145,703);
            var orig=space.getBlockState(pos);
            var ship=new StarshipEntity(space,640.5,145,900.5,0,73);
            var origin=ship.position();
            try{
                require(!ship.warpToTarget(p,space,body)&&ship.position().equals(origin),"no warper");
                var off=new net.minecraft.world.item.ItemStack(w);
                p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,off);
                int n=inv.countItem(w);
                space.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                require(!ship.warpToTarget(p,space,body)&&off.getCount()==1&&ship.position().equals(origin),"blocked");
                space.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
                boolean moved=ship.warpToTarget(p,space,body);
                System.out.println("R30_FLIGHT_RESULT invCount="+n+" moved="+moved+" offRemaining="+off.getCount());
                require(n==1&&moved!=stock&&off.getCount()==(stock?1:0)&&ship.getFuel()==73,"offhand");
                require(stock?ship.position().equals(origin):ship.position().distanceToSqr(new Vec3(640.5,145,703.5))<1e-8,"destination");
                var second=new StarshipEntity(space,640.5,145,900.5,0,73);
                var main=new net.minecraft.world.item.ItemStack(w);
                inv.setItem(0,main);
                p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,new net.minecraft.world.item.ItemStack(w));
                require(second.warpToTarget(p,space,body)&&main.isEmpty()&&p.getOffhandItem().getCount()==1,"main priority");
                second.discard();
            }finally{space.setBlockAndUpdate(pos,orig);ship.discard();}
            System.out.println("R30_FLIGHT_PASS stock="+stock);
        }catch(Throwable t){t.printStackTrace();System.out.println("R30_FLIGHT_FAIL "+t);}
    }
}
