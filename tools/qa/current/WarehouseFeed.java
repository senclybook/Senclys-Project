package plan.sencly;

import static plan.sencly.Fixture.*;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Runtime only. Step the real machines on an isolated shelf of the already ticking QA chunk. */
final class WarehouseFeed {
    private static final BlockPos BENCH=new BlockPos(2,308,3);
    private static final String WAREHOUSE="sencly:warehouse", CRATE="sencly:construction_crate";

    static void inspect(ServerLevel world) {
        require(PHASE.equals("runtime") && world.getServer().isSameThread(),"warehouse trial outside runtime");
        for(int x=0;x<=12;x+=3) {
            var pos=BENCH.east(x);
            require(world.isEmptyBlock(pos) && world.isEmptyBlock(pos.above()),"warehouse test overlap "+pos);
        }
        assembly(world);
        heat(world,BENCH.east(6),"sencly:smelter",WAREHOUSE,Items.RAW_IRON,Items.IRON_INGOT);
        heat(world,BENCH.east(9),"sencly:refiner",WAREHOUSE,Items.SAND,Items.GLASS);
        heat(world,BENCH.east(12),"sencly:smelter",CRATE,Items.RAW_COPPER,Items.COPPER_INGOT);
        pass("Industrial overhead feed: rear slots through 54, no partial debit, team and specialist isolation, smelter and refiner fuel");
    }

    private static void owner(Warehouse.Stock stock,UUID team) {
        stock.getPersistentData().putUUID("BuilderTeam",team);
        stock.setChanged();
    }

    private static Assembler bench(ServerLevel world,BlockPos pos,ResourceLocation id) {
        var a=(Assembler)place(world,pos,"sencly:assembler");
        a.operator=TEAM;
        a.rebindResearchTeam(TEAM);
        require(a.authorized() && a.choose(id) && a.power.receiveEnergy(16000,false)==16000,"select "+id);
        return a;
    }

    private static void cycle(Assembler a,AssemblyRecipe recipe) {
        for(int t=0;t<recipe.ticks();t+=Machine.STEP) a.process(a.getLevel().getGameTime()+t);
    }

    private static void assembly(ServerLevel w) {
        var id=ResourceLocation.parse("sencly:belt_powered");
        var recipe=(AssemblyRecipe)w.getRecipeManager().byKey(id).orElseThrow().value();
        var parts=recipe.getIngredients().stream().map(i->i.getItems()[0].copyWithCount(1)).toList();
        var expected=recipe.getResultItem(w.registryAccess());
        int cost=recipe.ticks()*20;
        var a=bench(w,BENCH,id);
        var stock=(Warehouse.Stock)place(w,BENCH.above(),WAREHOUSE);
        owner(stock,TEAM);
        require(stock.getContainerSize()==54 && a.load(parts.get(0))==1,"industrial size and hand input");
        stock.setItem(0,new ItemStack(Items.STICK));
        stock.setItem(28,parts.get(1).copy());
        stock.setItem(45,parts.get(2).copy());
        cycle(a,recipe);
        require(a.cargo.isEmpty() && a.power.getEnergyStored()==16000 && a.buffered()==1
            && ItemStack.matches(parts.get(1),stock.getItem(28)) && ItemStack.matches(parts.get(2),stock.getItem(45)),
            "short batch consumed materials or energy");
        stock.setItem(53,parts.get(3).copy());
        owner(stock,OTHER);
        cycle(a,recipe);
        require(a.cargo.isEmpty() && a.buffered()==1 && a.power.getEnergyStored()==16000
            && ItemStack.matches(parts.get(3),stock.getItem(53)),"foreign warehouse debited");
        owner(stock,TEAM);
        cycle(a,recipe);
        require(ItemStack.matches(a.cargo,expected) && a.buffered()==0 && a.power.getEnergyStored()==16000-cost
            && stock.getItem(0).is(Items.STICK) && stock.getItem(28).isEmpty()
            && stock.getItem(45).isEmpty() && stock.getItem(53).isEmpty(),"wrong assembly debit or product");

        var pos=BENCH.east(3);
        var reserved=bench(w,pos,id);
        for(String block:new String[]{CRATE,"sencly:handoff","sencly_outpost:relay"}) {
            var top=(Container)place(w,pos.above(),block);
            for(int i=0;i<parts.size();i++) top.setItem(i,parts.get(i).copy());
            cycle(reserved,recipe);
            require(reserved.cargo.isEmpty() && reserved.power.getEnergyStored()==16000,"reserved inventory used "+block);
            for(int i=0;i<parts.size();i++)
                require(ItemStack.matches(top.getItem(i),parts.get(i)),"specialist stock changed "+block);
            top.clearContent();
            w.removeBlock(pos.above(),false);
        }
    }

    private static void heat(ServerLevel w,BlockPos pos,String type,String box,Item input,Item expected) {
        var m=(Machine)place(w,pos,type);
        m.operator=TEAM;
        var stock=(Warehouse.Stock)place(w,pos.above(),box);
        stock.setItem(53,new ItemStack(Items.COAL,2));
        require(m.authorized(),"furnace access "+type);
        for(int i=0;i<=Machine.PER_COAL;i++)
            require(m.accept(new ItemStack(input)),"furnace input "+type);
        owner(stock,OTHER);
        m.process(w.getGameTime());
        require(stock.getItem(53).getCount()==2 && m.charge==0 && m.progress==0,"foreign fuel "+type+" / "+box);
        owner(stock,TEAM);
        int t=0;
        while(t<400*Machine.PER_COAL && m.head.getCount()<Machine.PER_COAL) {
            m.process(w.getGameTime()+t);
            t+=Machine.STEP;
        }
        require(m.charge==0 && stock.getItem(53).getCount()==1 && m.cargo.getCount()==1
            && m.head.getCount()==Machine.PER_COAL,"first fuel balance "+type+" / "+box);
        for(int end=t+400;t<end && !m.cargo.isEmpty();t+=Machine.STEP) m.process(w.getGameTime()+t);
        require(m.cargo.isEmpty() && m.head.is(expected) && m.head.getCount()==Machine.PER_COAL+1
            && m.charge==Machine.PER_COAL-1 && stock.getItem(53).isEmpty(),"automatic refuel "+type+" / "+box);
    }
}
