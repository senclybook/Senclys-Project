package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import plan.sencly.multiblock.*;
import plan.sencly.research.*;
import static plan.sencly.Fixture.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;

/** Walkable test decks with clear headroom, entirely within the dedicated trial world. */
final class Showcase {
    private final MultiblockHost[] reactors=new MultiblockHost[2];
    private final ItemStack[] vessels=new ItemStack[2];
    private static void view(ServerPlayer p,BlockPos feet,float yaw,float pitch){
        var w=p.serverLevel();
        for(var q:BlockPos.betweenClosed(feet.offset(-2,-1,-2),feet.offset(2,-1,2)))
            w.setBlock(q,Blocks.SMOOTH_STONE.defaultBlockState(),18);
        p.teleportTo(w,feet.getX()+.5,feet.getY(),feet.getZ()+.5,yaw,pitch);
        p.fallDistance=0;
    }
    void prepare(ServerPlayer p,int i){
        var world=p.serverLevel();
        var point=new BlockPos(i==0?-36:36,203,8);
        view(p,point.offset(0,0,-6),0,-18);
        var pos=point.offset(6,0,0);
        var lab=(MatrixManufacturer)place(world,pos,MATRIX_TOWER.controllerId());
        lab.bindResearchTeam(p);
        MultiblockHost.stamp(lab,VERSION);
        SiteProbe.verifyGate(p,pos,lab);
        var team=Research.teamId(p);
        TeamSeed.prepare(world,team,"interstellar_flight","wet_separation");
        var reactor=(ProcessPlant.Structure)place(world,point,CHEMICAL_TOWER.controllerId());
        reactor.rebind(team);
        MultiblockHost.stamp(reactor,VERSION);
        reactors[i]=reactor;
        SiteProbe.survey(p,point,reactor);
    }
    void check(ServerPlayer p,int i){
        require(SiteProbe.complete(p,reactors[i]),"not formed "+i);
        TeamTechNet.open(p);
    }
    void display(ServerPlayer a,ServerPlayer b){
        var w=a.serverLevel();
        // Separate display account. Neither first-flight pilot receives interstellar logistics.
        TeamSeed.prepare(w,TEAM);
        var port=new BlockPos(-28,231,52);
        TrialSite.draw(w,port,INTERSTELLAR_TOWER,1,TEAM);
        TrialSite.draw(w,port.offset(-22,0,2),PLANETARY_TOWER,1,TEAM);
        view(a,port.offset(10,13,-27),25,8);
        var yard=new BlockPos(44,221,48);
        vessels[0]=ShipyardProbe.assemble(w,yard.offset(-27,0,0),Research.teamId(a));
        vessels[1]=ShipyardProbe.assemble(w,yard,Research.teamId(b));
        view(b,yard.offset(12,8,-9),39,18);
    }
    ShipProbe launch(ServerPlayer p,int i){
        var pad=new BlockPos(i==0?-32:32,ShipProbe.PAD_HEIGHT,-14);
        return new ShipProbe(p,i,pad,vessels[i]);
    }
}
