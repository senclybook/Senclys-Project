package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;

/** Disposable world only; exercises actual machine ticks and waits for the vanilla sky engine. */
@EventBusSubscriber(modid="sencly")
public final class AuditR21DysonProbe {
    private static int phase, waiting;
    private static DysonSwarm.EjectorBE ejector;
    private static DysonSwarm.ReceiverBE receiver;
    private static BlockPos ep,rp,eHole,rHole,eSky,rSky;
    private static net.minecraft.world.level.block.state.BlockState eState,rState;

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if (!Boolean.getBoolean("sencly.auditR21Dyson") || phase<0) return;
        var w=event.getServer().overworld();
        try {
            if (phase==0) {
                var origin=w.getSharedSpawnPos();
                ep=new BlockPos((origin.getX()&~15)+8+64,250,(origin.getZ()&~15)+8);
                rp=ep.east(32);
                for (var at:new BlockPos[]{ep,rp}) {
                    w.setChunkForced(at.getX()>>4,at.getZ()>>4,true);
                    w.getChunkAt(at);
                }
                AuditFixCoreProbe.build(w,ep,MultiblockBlueprint.RAIL_EJECTOR);
                AuditFixCoreProbe.build(w,rp,MultiblockBlueprint.RAY_RECEIVER);
                ejector=(DysonSwarm.EjectorBE)w.getBlockEntity(ep);
                receiver=(DysonSwarm.ReceiverBE)w.getBlockEntity(rp);
                require(ejector!=null && receiver!=null,"Dyson machine fixture did not build");
                var e=ejector.checkAndUpdate(w);
                var r=receiver.checkAndUpdate(w);
                require(e.formed()&&r.formed(),"Dyson fixture not formed");
                eSky=worldPos(ep,e.facing(),0,4,1);
                rSky=worldPos(rp,r.facing(),0,4,1);
                eHole=chooseCasing(ep,MultiblockBlueprint.RAIL_EJECTOR,e.facing());
                rHole=chooseCasing(rp,MultiblockBlueprint.RAY_RECEIVER,r.facing());
                eState=w.getBlockState(eHole);rState=w.getBlockState(rHole);
                advance(1);
            } else if (phase==1) {
                if (!w.canSeeSky(eSky)||!w.canSeeSky(rSky)) {waitForLight("clear sky");return;}
                require(ejector.checkAndUpdate(w).formed()&&receiver.checkAndUpdate(w).formed(),"clear fixture lost formation");
                w.setBlockAndUpdate(eHole,Blocks.AIR.defaultBlockState());
                w.setBlockAndUpdate(rHole,Blocks.AIR.defaultBlockState());
                noEmission(w,"BROKEN",true);
                noEmission(w,"BROKEN",false);
                w.setBlockAndUpdate(eHole,eState);
                w.setBlockAndUpdate(rHole,rState);
                require(ejector.checkAndUpdate(w).formed()&&receiver.checkAndUpdate(w).formed(),"broken fixture not restored");
                roof(w,eSky,true);roof(w,rSky,true);
                noEmission(w,"SAME_TICK_ROOF",true);
                noEmission(w,"SAME_TICK_ROOF",false);
                advance(2);
            } else if (phase==2) {
                if (w.canSeeSky(eSky)||w.canSeeSky(rSky)) {waitForLight("actual roof shading");return;}
                noEmission(w,"SHADED",true);
                noEmission(w,"SHADED",false);
                roof(w,eSky,false);roof(w,rSky,false);
                advance(3);
            } else if (phase==3) {
                if (!w.canSeeSky(eSky)||!w.canSeeSky(rSky)) {waitForLight("roof removal");return;}
                require(ejector.checkAndUpdate(w).formed()&&receiver.checkAndUpdate(w).formed(),"fixture not restored after roof removal");
                primeEjector();
                int previous=DysonSwarm.getActiveSails(w.getServer());
                ejector.tickServer(w);
                require(DysonSwarm.getActiveSails(w.getServer())==previous+1 && ejector.getEnergyStored()==0
                    && ejector.countSails()==0, "clear ejector did not launch exactly one sail");
                primeReceiver();
                receiver.tickServer(w);
                require(receiver.getEnergyStored()==DysonMath.rayReceiverOutput(previous+1,true,true)
                    && receiver.getItem(0).isEmpty() && receiver.lensTicks==DysonMath.LENS_DURATION_TICKS-1,
                    "clear receiver did not mint exactly one boosted tick");
                System.out.println("AUDIT_R21_DYSON_NORMAL_PASS valid launch and receiver kept normal production");
                phase=-1;
            }
        } catch(Throwable t) {
            t.printStackTrace();
            System.out.println("AUDIT_R21_DYSON_FAIL "+t);
            phase=-1;
        }
    }

    private static void noEmission(ServerLevel w,String scenario,boolean rail) throws Exception {
        int sails=DysonSwarm.getActiveSails(w.getServer());
        if (rail) {
            primeEjector();
            ejector.tickServer(w);
            require(ejector.getEnergyStored()==DysonMath.EJECTOR_RATE && ejector.countSails()==1
                && num(ejector,"progress")==DysonMath.EJECTOR_CYCLE_TICKS-1
                && DysonSwarm.getActiveSails(w.getServer())==sails,
                "rail "+scenario+" spent FE or sail, changed batch, or launched despite blocked commit");
            ejector.setItem(0,ItemStack.EMPTY);
            number(ejector,"energy",0);
        } else {
            if (sails==0) {DysonSwarm.launchSail(w.getServer(),1); sails=1;}
            primeReceiver();
            receiver.tickServer(w);
            require(receiver.getEnergyStored()==0 && receiver.lastOutput==0 && receiver.lensTicks==0
                && receiver.getItem(0).getCount()==1 && DysonSwarm.getActiveSails(w.getServer())==sails,
                "receiver "+scenario+" minted FE or consumed lens despite invalid geometry");
            // Confirm that a previously activated lens isn't spent while paused either.
            primeReceiver();
            receiver.lensTicks=17;
            receiver.tickServer(w);
            require(receiver.getEnergyStored()==0 && receiver.lastOutput==0 && receiver.lensTicks==17
                && receiver.getItem(0).getCount()==1, "receiver "+scenario+" spent active lens or minted FE");
            receiver.setItem(0,ItemStack.EMPTY);
            receiver.lensTicks=0;
        }
        System.out.println("AUDIT_R21_"+(rail?"EJECTOR":"RECEIVER")+"_"+scenario+"_PASS invalid production preserved material and FE");
    }

    private static void primeEjector() throws Exception {
        ejector.formed=true; ejector.skyClear=true;
        number(ejector,"checkTicks",1); // Existing periodic refresh is not due this tick.
        number(ejector,"energy",DysonMath.EJECTOR_RATE);
        number(ejector,"progress",DysonMath.EJECTOR_CYCLE_TICKS-1);
        ejector.setItem(0,new ItemStack(DysonSwarm.SOLAR_SAIL.get()));
    }

    private static void primeReceiver() throws Exception {
        receiver.formed=true; receiver.skyClear=true;
        number(receiver,"checkTicks",1);
        number(receiver,"energy",0);
        receiver.lastOutput=0;receiver.lensTicks=0;
        receiver.setItem(0,new ItemStack(DysonSwarm.GRAVITON_LENS.get()));
    }

    private static BlockPos chooseCasing(BlockPos p,MultiblockBlueprint bp,MultiblockBlueprint.Facing facing) {
        return bp.slotsForTiers(1).stream()
            .filter(s->s.preferredBlockId().equals("sencly:dyson_casing"))
            .map(s->worldPos(p,facing,s.lx(),s.ly(),s.lz())).findFirst().orElseThrow();
    }
    private static BlockPos worldPos(BlockPos p,MultiblockBlueprint.Facing f,int x,int y,int z) {
        return MultiblockHost.toBlockPos(f.toWorld(MultiblockHost.toPos(p),x,y,z));
    }
    private static void roof(ServerLevel w,BlockPos sky,boolean added) {
        var state=added?Blocks.STONE.defaultBlockState():Blocks.AIR.defaultBlockState();
        // Opaque 5×5 canopy above the sample; no production shape slot is modified.
        for (int x=-2;x<=2;x++) for(int z=-2;z<=2;z++) w.setBlockAndUpdate(sky.offset(x,3,z),state);
    }
    private static void number(Object b,String name,int value) throws Exception {
        var f=b.getClass().getDeclaredField(name); f.setAccessible(true); f.setInt(b,value);
    }
    private static int num(Object b,String name) throws Exception {
        var f=b.getClass().getDeclaredField(name); f.setAccessible(true); return f.getInt(b);
    }
    private static void advance(int n){phase=n;waiting=0;}
    private static void waitForLight(String condition) {require(++waiting<140,"timed out waiting for "+condition);}
    private static void require(boolean ok,String why){if(!ok) throw new AssertionError(why);}
}
