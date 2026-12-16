package plan.sencly;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid="sencly")
public final class DockHandProbe {
    private static void check(boolean ok,String msg) { if(!ok) throw new AssertionError(msg); }
    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if(!Boolean.getBoolean("sencly.r34dock")) return;
        try {
            check(e.getServer().getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"scratch only");
            var l=e.getServer().overworld();
            var pos=l.getSharedSpawnPos().atY(226);
            var block=Industry.DOCK.get();
            var state=block.defaultBlockState();
            l.setBlockAndUpdate(pos,state);
            Dock d=(Dock)l.getBlockEntity(pos);
            var p=FakePlayerFactory.get(l,new GameProfile(UUID.randomUUID(),"R34Dock"));
            p.setPos(pos.south().getCenter());
            check(p.mayBuild()&&!p.isCreative()&&!p.isSpectator(),"survival");
            var hand=InteractionHand.MAIN_HAND;
            var hit=new BlockHitResult(pos.getCenter(),Direction.SOUTH,pos,false);
            var title=Component.literal("测试背包");
            var pack=new ItemStack(Jetpack.ITEM.get());
            pack.set(DataComponents.CUSTOM_NAME,title);
            check(new FieldKit.Battery(pack).spend(600),"drain");
            String hint=d.status();
            block.useWithoutItem(state,l,pos,p,hit);
            p.setItemInHand(hand,pack);
            block.useItemOn(pack,state,l,pos,p,hand,hit);
            check(p.getMainHandItem().isEmpty()&&d.cargo.is(Jetpack.ITEM.get())&&d.cargo.getCount()==1,"insert");
            var cell=new ItemStack(FieldKit.CELL.get());
            p.setItemInHand(hand,cell);
            block.useItemOn(cell,state,l,pos,p,hand,hit);
            check(cell.getCount()==1&&d.cargo.is(Jetpack.ITEM.get()),"occupied");
            p.setItemInHand(hand,ItemStack.EMPTY);
            p.getInventory().add(cell);
            p.getInventory().selected=6;
            var coal=new ItemStack(Items.COAL,2);
            p.setItemInHand(hand,coal);
            block.useItemOn(coal,state,l,pos,p,hand,hit);
            check(coal.getCount()==1&&d.charge==4000,"coal");
            var battery=new FieldKit.Battery(d.cargo);
            l.setBlockAndUpdate(pos.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            d.process(5);
            check(battery.getEnergyStored()==3400&&d.charge==4000,"pause");
            l.removeBlock(pos.above(),false);
            d.process(10);
            check(battery.getEnergyStored()==3900&&d.charge==3500,"resume");
            d.process(15);
            d.process(20);
            check(battery.getEnergyStored()==4000&&d.charge==3400,"top off");
            p.setItemInHand(hand,ItemStack.EMPTY);
            p.getInventory().add(coal);
            p.getInventory().selected=7;
            check(p.getMainHandItem().isEmpty(),"empty hand");
            block.useWithoutItem(state,l,pos,p,hit);
            block.useWithoutItem(state,l,pos,p,hit);
            int packs=0;
            for(var item:p.getInventory().items) if(item.is(Jetpack.ITEM.get())) {
                packs+=item.getCount();
                check(title.equals(item.get(DataComponents.CUSTOM_NAME))&&new FieldKit.Battery(item).getEnergyStored()==4000,"returned data");
            }
            check(packs==1&&d.cargo.isEmpty()&&p.getInventory().countItem(Items.COAL)==1&&p.getInventory().countItem(FieldKit.CELL.get())==1,"inventory");
            System.out.println("R34_DOCK_HAND pack=3400/3400/3900/4000 dock=4000/4000/3500/3400 returned=1 cell=1 coal=1 idle="+hint);
            check(hint.contains("喷气背包")==!Boolean.getBoolean("sencly.r34dockStock"),"jetpack hint mismatch");
            System.out.println("R34_DOCK_PASS");
        } catch(Throwable t) { System.out.println("R34_DOCK_FAIL "+t); t.printStackTrace(); }
    }
}
