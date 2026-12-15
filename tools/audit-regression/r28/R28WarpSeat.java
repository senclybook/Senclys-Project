package plan.sencly.stellaris;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Disposable audit-probe server only. */
@EventBusSubscriber(modid="sencly_stellaris")
public final class R28WarpSeat {
    private static void check(boolean ok,String message) {if(!ok)throw new AssertionError(message);}
    @SubscribeEvent public static void run(ServerStartedEvent event) {
        if(!Boolean.getBoolean("sencly.r28WarpSeat"))return;
        var s=event.getServer();
        check(s.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"disposable only");
        try {
            var space=s.getLevel(StarshipEntity.STAR_SPACE_KEY);
            check(space!=null,"missing space");
            var pilot=new FakePlayer(space,new GameProfile(UUID.randomUUID(),"SeatProbe")) {
                @Override public boolean isCreative(){return false;}
            };
            var stack=new ItemStack(plan.sencly.Sencly.WARPER.get(),2);
            pilot.getInventory().setItem(0,stack);
            var target=new StarspaceMath.Body("seat","Seat","minecraft:overworld","",640.5,145.3,640.5,10,25,0,0,0,false,false);
            var dest=new Vec3(640.5,145.3,703.5);
            var roof=BlockPos.containing(dest).above(2);
            var before=space.getBlockState(roof);
            var side=space.getBlockState(roof.east());
            var ship=new StarshipEntity(space,640.5,145.3,900.5,0,73);
            var origin=ship.position();
            try {
                space.getChunkAt(ship.blockPosition());
                check(space.addFreshEntity(ship),"ship");
                pilot.setPos(origin);
                // NeoForge FakePlayer refuses mounts. Mirror AuditFixSpaceProbe's test-only boarding.
                var vehicle=Entity.class.getDeclaredField("vehicle");
                vehicle.setAccessible(true);
                var addPassenger=Entity.class.getDeclaredMethod("addPassenger",Entity.class);
                addPassenger.setAccessible(true);
                vehicle.set(pilot,ship);
                addPassenger.invoke(ship,pilot);
                check(ship.hasPassenger(pilot)&&pilot.getVehicle()==ship,"mount");
                ship.positionRider(pilot);
                space.setBlockAndUpdate(roof,Blocks.STONE.defaultBlockState());
                var d=dest.subtract(origin);
                check(!space.getBlockCollisions(ship,ship.getBoundingBox().move(d)).iterator().hasNext(),"hull obstructed");
                check(space.getBlockCollisions(pilot,pilot.getBoundingBox().move(d)).iterator().hasNext(),"fixture misses rider");
                boolean jumped=ship.warpToTarget(pilot,space,target);
                ship.positionRider(pilot);
                boolean clipped=space.getBlockCollisions(pilot,pilot.getBoundingBox()).iterator().hasNext();
                System.out.printf("R28_SEAT roof jumped=%s warpers=%d riderCollision=%s%n",jumped,stack.getCount(),clipped);
                if(Boolean.getBoolean("sencly.r28Stock")) {
                    check(jumped && stack.getCount()==1 && clipped,"stock not reproduced");
                    System.out.println("R28_SEAT_STOCK");
                    return;
                }
                check(!jumped && stack.getCount()==2 && !clipped && ship.position().equals(origin) && ship.getFuel()==73,"blocked warp charged or moved");
                space.setBlockAndUpdate(roof,Blocks.AIR.defaultBlockState());
                space.setBlockAndUpdate(roof.east(),Blocks.STONE.defaultBlockState());
                check(ship.warpToTarget(pilot,space,target),"clear pilot beneath overhang");
                ship.positionRider(pilot);
                check(!space.getBlockCollisions(pilot,pilot.getBoundingBox()).iterator().hasNext() && ship.position().distanceToSqr(dest)<1e-8
                    && stack.getCount()==1 && ship.getFuel()==73 && pilot.getVehicle()==ship,"clear warp accounting");
                System.out.println("R28_SEAT_PASS");
            } finally {
                space.setBlockAndUpdate(roof,before);
                space.setBlockAndUpdate(roof.east(),side);
                pilot.stopRiding();
                ship.discard();
            }
        } catch(Throwable t){t.printStackTrace();System.out.println("AUDIT_SEAT_FAIL "+t);}
    }
}
