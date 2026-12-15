package plan.sencly.stellaris;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Integrated disposable acceptance. Test evidence contains coordinates, not grant state. */
@EventBusSubscriber(modid="sencly_stellaris")
public final class AuditR17Landing {
    private static final ResourceLocation MOON=ResourceLocation.parse("stellaris:moon");
    private static final ResourceLocation DESH=ResourceLocation.parse("stellaris:moon_desh_ore");

    private static void require(boolean yes,String msg){if(!yes)throw new AssertionError(msg);}
    private static Path evidence(ServerLevel moon){
        return moon.getServer().getWorldPath(LevelResource.ROOT).resolve("audit-r17-plot-evidence.txt");
    }
    private static boolean admit(ServerLevel moon,List<BlockPos> ores,BlockPos lantern,
            java.util.function.BooleanSupplier visibleAndReachable,int failAfter){
        // Only the stored explicit creation provenance can allow this test mutation. Absence isn't eligibility.
        return AuditR17World.eligible(moon.getServer()) &&
            AuditMoonReserveTransaction.commit(moon,ores,lantern,null,visibleAndReachable,failAfter);
    }
    static void onGrounded(ServerLevel moon,StarshipEntity ship,BlockPos ground,boolean dismountGround) throws IOException {
        onGrounded(moon,ship,ground,dismountGround,null);
    }
    static void onGrounded(ServerLevel moon,StarshipEntity ship,BlockPos ground,boolean dismountGround,ServerPlayer pilot) throws IOException {
        require(AuditR17World.eligible(moon.getServer())&&!AuditMoonReserveTransaction.processed(moon),
            "expected an eligible, never-placed disposable world");
        var hull=ship.getBoundingBox();
        final BlockPos anchor,marker;
        final List<BlockPos> oreCells;
        final int nativeCount;
        final java.util.function.BooleanSupplier reachable;
        final Runnable walk;
        if(pilot!=null){
            require(dismountGround && !pilot.isPassenger() && pilot.level()==moon
                && !hull.intersects(pilot.getBoundingBox()),"no actual supported exit for the walking fixture");
            var p=MoonReserveLandingFromExit.plan(moon,pilot.blockPosition(),hull);
            require(p!=null,"no loaded canonical Moon route from actual exit "+pilot.position());
            anchor=p.anchor();marker=p.marker();oreCells=p.oreCells();nativeCount=p.nativeCount();
            reachable=()->MoonReserveLandingFromExit.reachableAfterPlacement(moon,p,hull);
            walk=()->{
                MoonWalkProbe.roundTrip(pilot,p.markerRoute());
                for(var path:p.oreRoutes().values())MoonWalkProbe.roundTrip(pilot,path);
                System.out.println("AUDIT_R19_EXIT_TO_RESERVE_PASS seed="+moon.getSeed()+" exit="+pilot.position()
                    +" marker="+marker+" creditedFaces="+p.oreRoutes().size());
            };
        }else{
            var p=MoonReserveLanding.plan(moon,ground,hull);
            require(p!=null,"no canonical moon plot near the landed hull: "+ground);
            anchor=p.anchor();marker=p.marker();oreCells=p.oreCells();nativeCount=p.nativeCount();
            reachable=()->MoonReserveLanding.reachableAfterPlacement(moon,p,hull);
            walk=()->{};
        }
        require(!oreCells.isEmpty()&&nativeCount+oreCells.size()==4,
            "expected first-ore sample with a verified four-block floor");
        var coords=new java.util.ArrayList<BlockPos>(oreCells);
        coords.add(marker);
        var original=coords.stream().map(moon::getBlockState).toList();
        require(!admit(moon,List.of(new BlockPos(16,marker.getY(),marker.getZ())),marker,null,-1),
            "accepted a cross-chunk supplement");
        require(!admit(moon,oreCells,marker,reachable,2),"fault-injected partial write reported success");
        require(!AuditMoonReserveTransaction.processed(moon)&&
            coords.stream().map(moon::getBlockState).toList().equals(original),"partial-write rollback changed terrain or grant");
        require(!admit(moon,oreCells,marker,()->false,-1),"failed path validator reported success");
        require(!AuditMoonReserveTransaction.processed(moon)&&
            coords.stream().map(moon::getBlockState).toList().equals(original),"complete-write rollback changed terrain or grant");
        require(admit(moon,oreCells,marker,()->{
            if(!reachable.getAsBoolean())return false;
            walk.run(); // A failed physical route aborts before the per-chunk processed bit.
            return true;
        },-1),"candidate failed bounded write or reachability");
        require(AuditMoonReserveTransaction.processed(moon)&&moon.getBlockState(marker).is(Blocks.SOUL_LANTERN)
                && reachable.getAsBoolean(),"successful plot didn't retain accessible marker and ore");
        var desh=BuiltInRegistries.BLOCK.getOptional(DESH).orElseThrow();
        StringBuilder b=new StringBuilder().append(marker.asLong()).append('\n');
        for(var slot:oreCells){
            require(moon.getBlockState(slot).is(desh),"expected supplemental Desh in planned voxel");
            require(moon.setBlock(slot,Blocks.AIR.defaultBlockState(),2),"failed to simulate mining the test reserve");
            b.append(slot.asLong()).append('\n');
        }
        // File is an assertion oracle only, never consulted before or during a grant.
        Files.writeString(evidence(moon),b.toString(),java.nio.file.StandardOpenOption.CREATE_NEW);
        verifySpent(moon);
        System.out.println("AUDIT_R17_LANDING_PASS seed="+moon.getSeed()+" hull="+ground+" anchor="+anchor
             +" marker="+marker+" supplemental="+oreCells.size()+" native="+nativeCount
             +" rollback=mid-write+validator repeat-refused=true dismountTerrainSupport="+dismountGround);
    }
    private static void verifySpent(ServerLevel moon) throws IOException {
        var positions=Files.readAllLines(evidence(moon)).stream().map(Long::parseLong).map(BlockPos::of).toList();
        require(positions.size()>1 && AuditMoonReserveTransaction.processed(moon),"expected sole canonical processed mark");
        BlockPos light=positions.getFirst();
        var cleared=positions.subList(1,positions.size());
        require(moon.getBlockState(light).is(Blocks.SOUL_LANTERN) && cleared.stream().allMatch(moon::isEmptyBlock),
            "expected saved lantern and cleared mine cells");
        // Make the exact originally written cells available again. A fresh world without the chunk mark could place them.
        require(moon.setBlock(light,Blocks.AIR.defaultBlockState(),2),"could not reopen marker fixture slot");
        try {
            require(!admit(moon,cleared,light,null,-1) && moon.isEmptyBlock(light) &&
                cleared.stream().allMatch(moon::isEmptyBlock),"already-processed chunk refilled cleared fixture slots");
        } finally {
            moon.setBlock(light,Blocks.SOUL_LANTERN.defaultBlockState(),2);
        }
        require(moon.getBlockState(light).is(Blocks.SOUL_LANTERN),"visible marker was not restored after refusal check");
        // A different arrival need not target the same plot. Try otherwise usable fresh
        // cells, not present in the old evidence list, in the very same loaded chunk.
        var next = new java.util.ArrayList<BlockPos>();
        for (int dy=0; dy<8 && next.size()<2; dy++)
            for (int z=1; z<15 && next.size()<2; z++)
                for (int x=1; x<15 && next.size()<2; x++) {
                    var cell = new BlockPos(x, moon.getMaxBuildHeight()-4-dy, z);
                    if (!positions.contains(cell) && moon.isEmptyBlock(cell)) next.add(cell);
                }
        require(next.size()==2,"no distinct empty test plot in the canonical Moon chunk");
        boolean[] called={false};
        require(!admit(moon,List.of(next.getFirst()),next.getLast(),()->{called[0]=true;return true;},-1)
                && !called[0] && next.stream().allMatch(moon::isEmptyBlock)
                && cleared.stream().allMatch(moon::isEmptyBlock)
                && moon.getBlockState(light).is(Blocks.SOUL_LANTERN)
                && AuditMoonReserveTransaction.processed(moon),
            "different plot bypassed per-chunk spent marker or reached placement phase");
        System.out.println("AUDIT_R19_CANONICAL_SPENT_PASS alternate coordinates rejected; both plots unchanged");
    }
    @SubscribeEvent public static void verifyServerStarted(ServerStartedEvent e){
        String mode=AuditR17World.MODE;
        if(!mode.equals("restart")&&!mode.equals("legacy"))return;
        try{
            var moon=e.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,MOON));
            require(moon!=null,"locked Moon not available");
            if(mode.equals("restart")){
                require(AuditR17World.eligible(e.getServer()),"new-world proof disappeared after normal save");
                // Moon is not active when the Overworld server starts. For a saved QA site, explicitly read
                // its canonical chunk before verifying; gameplay planning/commit do not load chunks for writes.
                require(Files.isRegularFile(evidence(moon)), "missing saved site test evidence");
                moon.getChunk(0,0);
                verifySpent(moon);
            }else{
                require(!AuditR17World.eligible(e.getServer()),"unmarked existing world became eligible");
                var slot=new BlockPos(7,moon.getMaxBuildHeight()-12,7);var light=slot.east();
                var orig=List.of(moon.getBlockState(slot),moon.getBlockState(light));
                require(!admit(moon,List.of(slot),light,null,-1)&&!AuditMoonReserveTransaction.processed(moon)
                    &&List.of(moon.getBlockState(slot),moon.getBlockState(light)).equals(orig),"old save was modified");
            }
            System.out.println("AUDIT_R17_SITE_PASS mode="+mode+" seed="+moon.getSeed());
        }catch(Throwable t){t.printStackTrace();System.out.println("AUDIT_R17_SITE_FAIL "+t);}
    }
}
