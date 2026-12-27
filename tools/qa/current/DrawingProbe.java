package plan.sencly;

import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import plan.sencly.research.Research;
import plan.sencly.research.TeamSeed;
import static net.minecraft.world.InteractionHand.*;
import static plan.sencly.Fixture.*;

/** Exercise the survival item and its real place events in the ticking QA chunk. */
public final class DrawingProbe {
    private static final UUID OWNER=UUID.fromString("7ffe118f-c756-4411-b5fa-732515348c89");
    private static final List<Direction> FACES=List.of(Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.NORTH);
    private final ServerPlayer builder;
    private final ServerLevel world;
    private boolean changeSlot;
    private int snapshots;

    private static BlockPos ore(int turn){
        return new BlockPos(turn==1||turn==2?13:2,315,turn>=2?13:2);
    }

    DrawingProbe(ServerLevel level){
        world=level;
        ((TeamManagerImpl)FTBTeamsAPI.api().getManager()).playerLoggedIn(null,OWNER,"Builder");
        builder=new ServerPlayer(level.getServer(),level,new GameProfile(OWNER,"Builder"),ClientInformation.createDefault());
        builder.connection=new ServerGamePacketListenerImpl(level.getServer(),new Connection(PacketFlow.SERVERBOUND),
            builder,CommonListenerCookie.createInitial(builder.getGameProfile(),false)){
            @Override public void send(Packet<?> packet){}
            @Override public void send(Packet<?> packet,PacketSendListener callback){}
        };
        require(OWNER.equals(Research.teamId(builder))&&!builder.isCreative()&&builder.mayBuild(),"survival builder");
        TeamSeed.prepare(world,OWNER,"mechanization");
        builder.setItemInHand(MAIN_HAND,stack("factory_blueprint",1));
        builder.setShiftKeyDown(true);
        require(Research.record(world,OWNER,"short_haul"),"first haul");
        BlueprintTool.ITEM.get().use(world,builder,MAIN_HAND);
        require(BlueprintTool.data(builder.getMainHandItem()).isEmpty(),"first haul unlocked the template");
        require(Research.record(world,OWNER,"standing_order"),"standing order");
        for(int turn=0;turn<FACES.size();turn++)build(turn);
        require(Research.hasEvent(world,OWNER,"blueprint_pasted"),"no drawing receipt");
        pass("Survival drawing: malformed book and packed stock rejected, late veto and slot mutation rolled back, four paid rotations");
    }

    private void click(BlockPos pos){
        var hit=new BlockHitResult(pos.getCenter(),Direction.UP,pos,false);
        BlueprintTool.ITEM.get().useOn(new UseOnContext(builder,MAIN_HAND,hit));
    }

    @SubscribeEvent public void interfere(BlockEvent.EntityMultiPlaceEvent event){
        if(event.getEntity()!=builder)return;
        snapshots=event.getReplacedBlockSnapshots().size();
        if(changeSlot)builder.getOffhandItem().set(DataComponents.CUSTOM_NAME,Component.literal("Reserved"));
        else event.setCanceled(true);
    }

    private void rejection(BlockPos seam){
        var inv=builder.getInventory();
        var book=builder.getMainHandItem();
        var invalid=BlueprintTool.data(book);
        invalid.getList("Cells",Tag.TAG_COMPOUND).getCompound(1).putString("id","sencly:missing_machine");
        var corrupt=book.copy();
        corrupt.set(DataComponents.CUSTOM_DATA,CustomData.of(invalid));
        builder.setItemInHand(MAIN_HAND,corrupt);
        click(seam);
        require(BlueprintTool.readBlueprint(corrupt)==null&&BlueprintTool.data(corrupt).equals(invalid)
            &&world.isEmptyBlock(seam.above()),"corrupt book overwritten or pasted");
        builder.setItemInHand(MAIN_HAND,book);

        var packed=stack("miner",1);
        packed.set(DataComponents.CUSTOM_DATA,CustomData.of(invalid));
        inv.setItem(5,packed);
        inv.setItem(1,ItemStack.EMPTY);
        click(seam);
        require(BlueprintTool.available(builder,packed.getItem())==0&&world.isEmptyBlock(seam.above()),"used packed drill");
        inv.setItem(1,stack("miner",1));
        NeoForge.EVENT_BUS.register(this);
        try{
            for(boolean change:new boolean[]{false,true}){
                snapshots=0;
                changeSlot=change;
                builder.setItemInHand(OFF_HAND,stack("belt",2));
                click(seam);
                require(snapshots==5&&!world.captureBlockSnapshots&&!world.restoringBlockSnapshots
                    &&world.capturedBlockSnapshots.isEmpty(),"incomplete drawing journal");
                for(int x=0;x<5;x++){
                    var pos=seam.above().east(x);
                    require(world.isEmptyBlock(pos)&&world.getBlockEntity(pos)==null,"partial drawing at "+pos);
                }
                for(int i=1;i<=4;i++)require(inv.getItem(i).getCount()==1,"rollback charged slot "+i);
                require(builder.getOffhandItem().getCount()==2&&builder.getOffhandItem().has(DataComponents.CUSTOM_NAME)==change,
                    "overwrote offhand change");
                require(!Research.hasEvent(world,OWNER,"blueprint_pasted"),"rollback issued receipt");
            }
        }finally{NeoForge.EVENT_BUS.unregister(this);}
    }

    private void build(int turn){
        var seam=ore(turn);
        var dir=FACES.get(turn);
        builder.setPos(seam.above().getCenter());
        place(world,seam,turn%2==0?"sencly:iron_deposit":"sencly:copper_deposit");
        BlueprintTool.ITEM.get().use(world,builder,MAIN_HAND);
        var book=builder.getMainHandItem();
        var plan=BlueprintTool.readBlueprint(book);
        require(plan!=null&&plan.oreAnchor&&plan.cells.size()==5&&BlueprintTool.rotation(book)==turn,"starter "+turn);
        var inv=builder.getInventory();
        inv.setItem(1,stack("miner",1));
        inv.setItem(2,stack("belt",1));
        inv.setItem(3,stack("smelter",1));
        inv.setItem(4,stack("warehouse",1));
        builder.setItemInHand(OFF_HAND,stack("belt",1));
        if(turn==0)rejection(seam);
        builder.setItemInHand(OFF_HAND,stack("belt",2));
        click(seam);
        for(int i=1;i<=4;i++)require(inv.getItem(i).isEmpty(),"survival bill "+turn+"/"+i);
        require(builder.getOffhandItem().getCount()==1&&inv.getItem(5).getCount()==1
            &&inv.getItem(5).has(DataComponents.CUSTOM_DATA),"incorrect slot split");
        for(int i=0;i<4;i++){
            var machine=(Machine)entity(world,seam.above().relative(dir,i));
            require(machine.direction()==dir&&OWNER.equals(machine.operator)&&!machine.extract,"orientation "+turn+"/"+i);
        }
        var fuel=(Warehouse.Stock)place(world,seam.above(2).relative(dir,2),"sencly:warehouse");
        require(fuel.getContainerSize()==54 && fuel.isEmpty(),"industrial overhead store "+turn);
        fuel.getPersistentData().putUUID("BuilderTeam",OWNER);
        fuel.setItem(53,new ItemStack(Items.COAL));
    }

    void verify(){
        for(int turn=0;turn<FACES.size();turn++){
            var start=ore(turn).above();
            var dir=FACES.get(turn);
            var warehouse=(Warehouse.Stock)entity(world,start.relative(dir,4));
            int delivered=warehouse.countItem(turn%2==0?Items.IRON_INGOT:Items.COPPER_INGOT);
            int mined=((OreCell)entity(world,ore(turn))).mined;
            int buffered=0;
            for(int i=0;i<4;i++){
                var part=(Machine)entity(world,start.relative(dir,i));
                buffered+=part.head.getCount()+part.cargo.getCount();
            }
            require(delivered>=2&&mined==delivered+buffered,"unbalanced drawing "+dir+" "+mined+" != "+delivered+" + "+buffered);
        }
        pass("Four blueprint lines: automatic furnace fuel, iron and copper ingots in storage, mined stock balanced");
    }
}
