package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import plan.sencly.research.TeamSeed;
import static plan.sencly.Fixture.*;
import static plan.sencly.multiblock.MultiblockBlueprint.RAY_RECEIVER;

/** Real sky columns and formed arrays. Use a private dispatcher to run the cases within one server tick. */
final class OrbitProbe {
    private static OrbitalUnit receiver(ServerLevel w,BlockPos at){
        w.getChunkAt(at);
        var unit=(OrbitalUnit)TrialSite.draw(w,at,RAY_RECEIVER,1,PILOT);
        require(unit.skyClear&&unit.formed,"blocked initial aperture "+at);
        return unit;
    }
    static OrbitalUnit inspect(ServerLevel w){
        var s=w.getServer();
        TeamSeed.prepare(w,PILOT,"dyson_swarm");
        var db=OrbitData.get(s);
        var atlas=WorldAtlas.get(s);
        require(atlas!=null,"atlas missing at dedicated start");
        var home=atlas.stars().getFirst();
        var first=db.project(PILOT,home,0,true);
        var other=db.project(OTHER,home,0,true);
        var far=db.project(PILOT,atlas.stars().get(1),0,true);
        long now=w.getGameTime(),time=w.getDayTime();
        first.target(140,false);
        for(int i=0;i<140;i++)require(first.launch(now,false),"sail "+i);
        require(first.power()>0&&other.power()==0&&far.power()==0&&first!=far,"system or team contamination");
        var a=receiver(w,new BlockPos(-24,248,3));
        var b=receiver(w,new BlockPos(-40,248,3));
        require(a.project(w,db,false)==first&&b.project(w,db,false)==first,"owner");
        var test=new OrbitDispatch();
        try{
            w.setDayTime(6000);
            test.submit(w,first,a);test.submit(w,first,a);test.submit(w,first,b);
            test.settle(db,now);test.settle(db,now);
            int paid=a.energy+b.energy;
            require(a.ports==2&&a.energy>0&&b.energy>0&&Math.abs(a.lastDraw-b.lastDraw)<=1
                    &&a.lastDraw+b.lastDraw==first.power()&&paid<=first.power(),"over-allocation");
            var noon=a.path;
            w.setDayTime(18000);
            test.submit(w,first,a);test.submit(w,first,b);test.settle(db,++now);
            require(a.energy+b.energy==paid&&a.lastOutput==0&&b.lastOutput==0,"night without relay");
            w.setDayTime(6000);
            test.submit(w,first,a);test.submit(w,first,b);
            var shade=a.getBlockPos().offset(0,15,4);
            int held=a.energy;
            w.setBlock(shade,Blocks.STONE.defaultBlockState(),18);
            test.settle(db,++now);
            require(a.energy==held&&b.lastOutput>0&&a.lastDraw==0,"last-moment occlusion");
            w.removeBlock(shade,false);
            test.submit(w,first,a);test.settle(db,++now);
            require(a.energy>held&&a.ports==1,"reacquisition");
            var body=atlas.slot(1);
            var neighbour=s.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(body.dimension())));
            var c=receiver(neighbour,new BlockPos(8,235,3));
            require(c.project(neighbour,db,false)==first,"same system ownership");
            test.submit(neighbour,first,c);test.settle(db,++now);
            require(c.energy>0&&c.energy<=first.power(),"off-world transmission");
            var expected=DysonMath.optics(true,Math.cos(neighbour.getSunAngle(1)),body.orbit(),body.atmosphere(),
                    0,false,false,neighbour.isRaining(),neighbour.isThundering());
            require(c.path.equals(expected),"wrong environment");
            var copy=OrbitData.read(db.save(new net.minecraft.nbt.CompoundTag(),w.registryAccess()),w.registryAccess());
            require(copy.writable()&&copy.project(PILOT,home,0,false).power()==first.power()
                &&copy.project(OTHER,home,0,false).power()==0,"orbital persistence");
            pass("Shared "+first.power()+" FE/t between two apertures, delivered "+paid+
                " FE, checked midnight, obstruction and reacquisition. Optical efficiency "+noon.efficiency()+
                "/1000 home, "+c.path.efficiency()+"/1000 on "+body.code());
            return a;
        }finally{w.setDayTime(time);}
    }
}
