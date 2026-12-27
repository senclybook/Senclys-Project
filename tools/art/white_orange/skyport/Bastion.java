package plan.sencly;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import plan.sencly.outpost.ArcSentry;
import plan.sencly.outpost.OutpostService;
import plan.sencly.outpost.Relay;

/** Skyport's permanent, unstarted five-wave site. No tick hooks or replenishment. */
final class Bastion {
    static final BlockPos HOME = new BlockPos(-2,169,13);
    static final BlockPos FRONT = new BlockPos(-2,169,61);
    static final BlockPos SUPPLY = new BlockPos(-7,169,43);
    private static final BlockPos KIT_SIGN = SUPPLY.north(), RAID_SIGN = new BlockPos(3,169,42);
    private static final Direction[] ARMS = {Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    // Outer radius and Manhattan cut at successive levels below the landing surface.
    private static final int[] R = {19,19,18,17,14,11,8,7,5,5,4,3};
    private static final int[] CUT = {27,27,26,24,20,16,12,10,7,7,6,4};

    private static void require(boolean ok,String message) {
        if (!ok) throw new IllegalStateException("Skyport bastion / "+message);
    }

    private static Block paving(int x,int z) {
        int a=Math.abs(x), b=Math.abs(z), r=Math.max(a,b), m=Math.min(a,b);
        int edge=Math.min(19-r,27-a-b);
        if (r<=3) return m==0 ? Blocks.IRON_BLOCK : Blocks.POLISHED_DEEPSLATE;
        if (r==4) return m==4 ? Blocks.SEA_LANTERN : m<=1 ? Blocks.WAXED_CUT_COPPER : Blocks.DEEPSLATE_TILES;
        if (r==5 && m>=2) return Blocks.SMOOTH_QUARTZ;
        // The nine-wide bridge continues as an unobstructed approach with two guide stripes.
        if (z<=-6 && a<=4) {
            if (a==4) return b==17 ? Blocks.SEA_LANTERN : Blocks.ORANGE_CONCRETE;
            if (a==3) return Blocks.SMOOTH_QUARTZ;
            if (a==0 && b%4==0) return Blocks.WAXED_CUT_COPPER;
        }
        if (edge==0) return m<=2 ? Blocks.ORANGE_CONCRETE : Blocks.SMOOTH_QUARTZ;
        if (edge==1) return m==6 ? Blocks.SEA_LANTERN : Blocks.DEEPSLATE_TILES;
        if (edge==2) return Blocks.POLISHED_ANDESITE;
        // Mark the real sixteen entry bearings flush with the deck.
        if ((r==14 && m==0) || (r==13 && m==5) || (r==10 && m==10)) return Blocks.WAXED_CUT_COPPER;
        if (r==12 && m<=5 || r+m==17 && m>=5) return Blocks.POLISHED_ANDESITE;
        if (m==1 && r<=9 || r==6 && m>=2 && m<=4) return Blocks.SMOOTH_QUARTZ;
        if (m==0 && r<=9) return Blocks.CHISELED_STONE_BRICKS;
        return r%6==0 && m>=2 ? Blocks.STONE_BRICKS : Blocks.SMOOTH_STONE;
    }

    private static Block hull(int x,int z,int d) {
        if (d==0) return paving(x,z);
        int a=Math.abs(x), b=Math.abs(z), r=Math.max(a,b), m=Math.min(a,b);
        // Four suspended engine collars share the structural cross under the deck.
        if (d>=3 && d<=9) {
            int u=Math.abs(r-12), radius=d<=4 ? 4 : d<=7 ? 3 : 2;
            if (Math.max(u,m)<=radius && u+m<=radius+1) {
                if (d==9 && u+m<=1) return Blocks.SEA_LANTERN;
                if (d==6) return Blocks.ORANGE_CONCRETE;
                if (d==5 || d==8) return Blocks.SMOOTH_QUARTZ;
                return d==4 ? Blocks.WAXED_CUT_COPPER : Blocks.DEEPSLATE_TILES;
            }
        }
        if (r>R[d] || r+m>CUT[d]) return null;
        int edge=Math.min(R[d]-r,CUT[d]-r-m);
        // Retain the stepped outer skin, ribs and centre, leaving the hidden interior hollow.
        if (d<8 && r<R[d+1]-1 && r+m<CUT[d+1]-1 && m>1 && r-m>1) return null;
        if (d==11) return r<=1 ? Blocks.SEA_LANTERN : Blocks.POLISHED_DEEPSLATE;
        if (edge==0 && (d==2 || d==8)) return m<=2 ? Blocks.ORANGE_CONCRETE : Blocks.SMOOTH_QUARTZ;
        if (edge==0 && (d==1 || d==7)) return Blocks.DEEPSLATE_TILES;
        if (m<=1 && d>=4 && d<=7) return Blocks.POLISHED_ANDESITE;
        return d==10 ? Blocks.WAXED_CUT_COPPER : Blocks.DEEPSLATE_BRICKS;
    }

    private static Map<BlockPos,BlockState> plan() {
        var blocks=new LinkedHashMap<BlockPos,BlockState>();
        for (int d=11;d>=0;d--) for (int x=-19;x<=19;x++) for (int z=-19;z<=19;z++) {
            if (Math.abs(x)+Math.abs(z)>27) continue;
            Block block=hull(x,z,d);
            if (block!=null) blocks.put(FRONT.offset(x,-1-d,z),block.defaultBlockState());
        }
        blocks.put(HOME,Relay.BLOCK.get().defaultBlockState());
        blocks.put(FRONT,Relay.BLOCK.get().defaultBlockState());
        for (Direction dir:ARMS) {
            var belt=Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,dir);
            blocks.put(FRONT.relative(dir),belt);
            blocks.put(FRONT.relative(dir,2),belt);
            blocks.put(FRONT.relative(dir,3),ArcSentry.BLOCK.get().defaultBlockState());
        }
        blocks.put(SUPPLY,Warehouse.CRATE.get().defaultBlockState());
        var sign=Blocks.DARK_OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION,8);
        blocks.put(KIT_SIGN,sign);
        blocks.put(RAID_SIGN,sign);
        return blocks;
    }

    private static void label(ServerLevel w,BlockPos pos,String... lines) {
        var sign=(SignBlockEntity)w.getBlockEntity(pos);
        var text=new SignText().setColor(DyeColor.WHITE).setHasGlowingText(true);
        for (int i=0;i<lines.length;i++) text=text.setMessage(i,Component.literal(lines[i]));
        sign.setText(text,true);
        sign.setText(text,false);
        sign.setWaxed(true);
    }

    private static ItemStack[] kit() {
        return new ItemStack[]{new ItemStack(Sencly.TERMINAL.get()),new ItemStack(Sencly.CORE.get()),
            new ItemStack(ArcSentry.ROUND.get(),64),new ItemStack(Sencly.createItem("copper_sheet"),24)};
    }

    static int build(ServerPlayer p) {
        var w=p.serverLevel();
        var route=Route.get(w);
        require(w.dimension()==Level.OVERWORLD && !p.isSpectator() && p.mayBuild()
            && w.mayInteract(p,HOME) && w.mayInteract(p,FRONT),"builder or dimension");
        require(route.home==null && route.front==null && route.activeRaid==null,"existing route");
        var blocks=plan();
        for (BlockPos pos:blocks.keySet()) {
            require(pos.equals(HOME) || (pos.getX()>=-21 && pos.getX()<=17 && pos.getY()>=157
                && pos.getY()<=169 && pos.getZ()>=42 && pos.getZ()<=80),"out of bounds "+pos);
            require(w.hasChunkAt(pos) && w.isEmptyBlock(pos),"unavailable or occupied "+pos);
        }
        int installed=0;
        for (var entry:blocks.entrySet()) {
            require(w.setBlock(entry.getKey(),entry.getValue(),Block.UPDATE_CLIENTS),"could not place "+entry.getKey());
            installed++;
        }
        OutpostService.interact(route,p,HOME,false);
        require(HOME.equals(route.home) && route.front==null,"home handshake");
        OutpostService.interact(route,p,FRONT,false);
        require(FRONT.equals(route.front) && route.activeRaid==null,"front handshake");
        var station=(Relay.Station)w.getBlockEntity(FRONT);
        station.setItem(0,new ItemStack(Sencly.createItem("copper_sheet"),24));
        station.setItem(1,new ItemStack(ArcSentry.ROUND.get(),64));
        for (Direction dir:ARMS) {
            var intake=(Machine)w.getBlockEntity(FRONT.relative(dir));
            intake.extract=true;
            intake.sync();
            var gun=(ArcSentry.Battery)w.getBlockEntity(FRONT.relative(dir,3));
            for (int i=0;i<64;i++) gun.receiveEnergy(256,false);
            require(gun.getEnergyStored()==16000 && gun.getStackInSlot(0).isEmpty(),"initial charge "+dir);
        }
        var crate=(Warehouse.Stock)w.getBlockEntity(SUPPLY);
        var kit=kit();
        for (int i=0;i<kit.length;i++) crate.setItem(i,kit[i]);
        label(w,KIT_SIGN,"防区补给","空手开周转箱","主手星港调度器","副手星核碎片");
        label(w,RAID_SIGN,"五波防守","右键中央基站","选择启动强潮","潜行会解绑");
        return installed;
    }

    private static Relay.Station station(ServerLevel w,BlockPos pos,int expected) {
        var state=w.getBlockState(pos);
        require(state.is(Relay.BLOCK.get()) && w.getBlockEntity(pos) instanceof Relay.Station
            && state.getBlock().getStateDefinition().getProperty("role") instanceof IntegerProperty role
            && state.getValue(role)==expected,"relay state "+pos);
        return (Relay.Station)w.getBlockEntity(pos);
    }

    /** Read-only after the belt warm-up and again with a new visitor on the exported save. */
    static void check(ServerLevel w) {
        var route=Route.get(w);
        require(HOME.equals(route.home) && FRONT.equals(route.front) && route.activeRaid==null,"idle route");
        station(w,HOME,1);
        var station=station(w,FRONT,2);
        require(station.countItem(Sencly.createItem("copper_sheet"))==24 && station.countItem(ArcSentry.ROUND.get())==0,
            "copper reserve or feed");
        int rounds=0,energy=0;
        for (Direction dir:ARMS) {
            for (int i=1;i<=2;i++) {
                var pos=FRONT.relative(dir,i);
                var state=w.getBlockState(pos);
                require(state.is(Industry.BELT.get()) && state.getValue(MachineBlock.FACING)==dir
                    && w.getBlockEntity(pos) instanceof Machine belt && belt.extract==(i==1)
                    && belt.cargo.isEmpty() && belt.head.isEmpty(),"belt "+pos);
            }
            var pos=FRONT.relative(dir,3);
            require(w.getBlockState(pos).is(ArcSentry.BLOCK.get()) && !w.hasNeighborSignal(pos)
                && w.getBlockEntity(pos) instanceof ArcSentry.Battery,"sentry "+dir);
            var gun=(ArcSentry.Battery)w.getBlockEntity(pos);
            var ammo=gun.getStackInSlot(0);
            require(ammo.is(ArcSentry.ROUND.get()) && ammo.getCount()>0 && gun.getEnergyStored()==16000,"feed "+dir);
            rounds+=ammo.getCount();
            energy+=gun.getEnergyStored();
        }
        require(rounds==64 && energy==64000,"magazines "+rounds+" / FE "+energy);
        for (int i=0;i<16;i++) {
            var pos=FRONT.offset((int)Math.round(Math.cos(i*Math.PI/8)*14),0,(int)Math.round(Math.sin(i*Math.PI/8)*14));
            require(w.getBlockState(pos.below()).isCollisionShapeFullBlock(w,pos.below())
                && w.isEmptyBlock(pos) && w.isEmptyBlock(pos.above()),"landing site "+i);
        }
        require(w.getBlockState(SUPPLY).is(Warehouse.CRATE.get()) && w.getBlockEntity(SUPPLY) instanceof Warehouse.Stock,
            "field supplies");
        var crate=(Warehouse.Stock)w.getBlockEntity(SUPPLY);
        var kit=kit();
        for (int i=0;i<kit.length;i++) {
            var stack=kit[i];
            var sample=crate.inventory().extractItem(i,stack.getCount(),true);
            require(ItemStack.matches(stack,sample) && ItemStack.matches(stack,crate.getItem(i)),"supply slot "+i);
        }
    }
}
