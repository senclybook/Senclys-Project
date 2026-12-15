package plan.sencly.stellaris;

import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

final class MoonDismountEdges {
    private static void require(boolean ready,String message) {
        if(!ready) throw new AssertionError(message);
    }
    private static Vec3 legacy(StarshipEntity ship) {
        return new Vec3(ship.getX(),ship.getBoundingBox().maxY,ship.getZ());
    }
    private static Vec3 exit(FakePlayer pilot,StarshipEntity ship) throws Exception {
        // FakePlayer has no network session. Stage the mount, then call the real dismount path.
        var vehicle=Entity.class.getDeclaredField("vehicle"); vehicle.setAccessible(true);
        var add=Entity.class.getDeclaredMethod("addPassenger",Entity.class); add.setAccessible(true);
        vehicle.set(pilot,ship);
        add.invoke(ship,pilot);
        pilot.setPos(ship.getX(),ship.getY()+0.35,ship.getZ());
        var planned=ship.getDismountLocationForPassenger(pilot);
        pilot.stopRiding();
        require(pilot.getVehicle()==null&&!ship.isVehicle(),"pilot remained mounted");
        require(pilot.position().distanceToSqr(planned)<1.0e-7,
            "normal stopRiding did not use selected location: planned="+planned+" actual="+pilot.position());
        return planned;
    }
    private static void platform(ServerLevel w,BlockPos center) {
        for(int dx=-6;dx<=6;dx++) for(int dz=-6;dz<=6;dz++)
            w.setBlockAndUpdate(center.offset(dx,-1,dz),Blocks.STONE.defaultBlockState());
    }
    static void verify(ServerLevel moon,ServerLevel home,long seed) throws Exception {
        var p=new BlockPos(1528,moon.getMaxBuildHeight()-18,1528); // remote one-chunk fixture
        moon.getChunkAt(p);
        var pilot=new FakePlayer(moon,new GameProfile(UUID.randomUUID(),"AuditMoonExit"));
        var ship=new StarshipEntity(moon,p.getX()+0.5,p.getY(),p.getZ()+0.5,0,900);
        require(moon.addFreshEntity(ship),"could not stage test ship");
        try {
            ship.setOnGround(false);
            var airborne=ship.getDismountLocationForPassenger(pilot);
            require(airborne.distanceToSqr(legacy(ship))<1.0e-7,"airborne exit moved pilot to terrain");
            platform(moon,p);
            ship.setOnGround(true);
            var safe=exit(pilot,ship);
            var feet=BlockPos.containing(safe);
            require(!feet.equals(p)&&moon.isEmptyBlock(feet)&&moon.isEmptyBlock(feet.above())
                && moon.getBlockState(feet.below()).is(Blocks.STONE)
                && !ship.getBoundingBox().intersects(pilot.getBoundingBox()),"chosen Moon exit is not a clear supported cell");
            // Remove the surrounding support and keep only the ship's own footing.
            // This leaves no safe player-sized exit cell outside the hull.
            for(int dx=-6;dx<=6;dx++) for(int dz=-6;dz<=6;dz++)
                if(dx!=0||dz!=0) moon.setBlockAndUpdate(p.offset(dx,-1,dz),Blocks.AIR.defaultBlockState());
            var blocked=ship.getDismountLocationForPassenger(pilot);
            require(blocked.distanceToSqr(legacy(ship))<1.0e-7,"blocked/no-footing exit teleported to a different cell");
        } finally { ship.discard(); }

        // A chunk far away must not become loaded as a side effect of the location query.
        var cold=new BlockPos(2336,moon.getMaxBuildHeight()-18,2336);
        require(!moon.hasChunkAt(cold),"unloaded fixture unexpectedly loaded");
        var unloaded=new StarshipEntity(moon,cold.getX()+0.5,cold.getY(),cold.getZ()+0.5,0,900);
        unloaded.setOnGround(true);
        require(unloaded.getDismountLocationForPassenger(pilot).distanceToSqr(legacy(unloaded))<1.0e-7
            && !moon.hasChunkAt(cold),"dismount query forced an unloaded Moon chunk");
        unloaded.discard();

        var h=new BlockPos(1528,home.getMaxBuildHeight()-18,1528);
        home.getChunkAt(h);
        platform(home,h);
        var homeShip=new StarshipEntity(home,h.getX()+0.5,h.getY(),h.getZ()+0.5,0,900);
        var homePilot=new FakePlayer(home,new GameProfile(UUID.randomUUID(),"AuditHomeExit"));
        homeShip.setOnGround(true);
        require(homeShip.getDismountLocationForPassenger(homePilot).distanceToSqr(legacy(homeShip))<1.0e-7,
            "non-Moon exit changed");
        homeShip.discard();
        System.out.println("AUDIT_MOON_DISMOUNT_EDGES_PASS seed="+seed+" normal stopRiding, unsupported and unloaded fallback, home unchanged");
    }
}
