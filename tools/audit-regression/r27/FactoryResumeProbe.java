package plan.sencly;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.world.level.ChunkPos;

/** Disposable dedicated-server test: world audit-probe with tools/audit-regression/factory-recipes, -Dsencly.r27Factory=true. */
@EventBusSubscriber(modid="sencly")
public final class FactoryResumeProbe {
    private static BlockPos pos;
    private static boolean finished;
    private static int wait;
    private static void check(boolean ok,String s) { if(!ok) throw new AssertionError(s); }

    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if(!Boolean.getBoolean("sencly.r27Factory") ||
            !e.getServer().getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe")) return;
        var l=e.getServer().overworld();
        var spawn=l.getSharedSpawnPos();
        pos=new BlockPos((spawn.getX()&~15)+7,285,(spawn.getZ()&~15)+7);
        l.setChunkForced(pos.getX()>>4,pos.getZ()>>4,true);
        l.getChunkAt(pos);
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if(pos==null || finished) return;
        var l=event.getServer().overworld();
        if(++wait<120 && !l.shouldTickBlocksAt(ChunkPos.asLong(pos))) return;
        finished=true;
        try {
            check(l.shouldTickBlocksAt(ChunkPos.asLong(pos)),"fixture not ticking");
            l.setBlockAndUpdate(pos, Industry.ASSEMBLER.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.NORTH));
            l.setBlockAndUpdate(pos.west(),Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.EAST));
            l.setBlockAndUpdate(pos.east(),Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.WEST));
            var a=(Assembler) l.getBlockEntity(pos);
            var left=(Machine)l.getBlockEntity(pos.west());
            var right=(Machine)l.getBlockEntity(pos.east());
            long t=l.getGameTime();
            check(!a.accept(new ItemStack(Items.REDSTONE)), "unconfigured accepted");
            a.recipeId="minecraft:redstone_torch";
            check(l.getRecipeManager().byKey(ResourceLocation.parse(a.recipeId)).isPresent(), "torch recipe missing");
            var red=new ItemStack(Items.REDSTONE);
            var stick=new ItemStack(Items.STICK);
            int n=0;
            while(n<600 && left.push(red,t+=5)) n++;
            var snap=a.saveWithoutMetadata(l.registryAccess());
            a.loadWithComponents(snap,l.registryAccess());
            check(a.buffered()==n && a.recipeId.equals("minecraft:redstone_torch"),"reload");
            boolean second=right.push(stick,t+=5);
            l.setBlockAndUpdate(pos.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            for(int i=0;i<8;i++) a.process(t+=5);
            check(a.cargo.isEmpty() && a.buffered()==n+(second?1:0),"pause");
            l.removeBlock(pos.above(),false);
            for(int i=0;i<8;i++) a.process(t+=5);
            System.out.printf("R27_FACTORY mixed intake=%d second=%s crafted=%s remaining=%d%n",n,second,a.cargo.is(Items.REDSTONE_TORCH),a.buffered());
            check(n==512 && second && a.cargo.is(Items.REDSTONE_TORCH) && a.cargo.getCount()==1 && a.buffered()==511,"belt starvation");
            check(right.push(stick,t+=5),"feed blocked output");
            for(int i=0;i<12;i++) a.process(t+=5);
            check(a.buffered()==512 && a.cargo.getCount()==1, "blocked output consumed input");
            var jam=a.saveWithoutMetadata(l.registryAccess());
            a.loadWithComponents(jam,l.registryAccess());
            l.setBlockAndUpdate(pos.north(),Blocks.BARREL.defaultBlockState());
            for(int i=0;i<10;i++) a.process(t+=5);
            var out=(net.minecraft.world.level.block.entity.BarrelBlockEntity)l.getBlockEntity(pos.north());
            check(out.getItem(0).is(Items.REDSTONE_TORCH) && out.getItem(0).getCount()==2 && a.buffered()==510 && a.cargo.isEmpty(), "resume exactly twice");
            // Single-material, repeated stackable, non-stackable, shapeless, and overlapping tag inputs.
            a.input.clear();
            a.recipeId="minecraft:stick";
            var boards=new ItemStack(Items.OAK_PLANKS);
            int single=0;
            while(single<600 && left.push(boards,t+=5)) single++;
            check(single==576, "single-material capacity "+single);
            a.input.clear();
            a.recipeId="minecraft:golden_apple";
            int apples=0;
            while(apples<600 && left.push(new ItemStack(Items.APPLE),t+=5)) apples++;
            check(apples==512, "repeated gold cells need one missing stack, apples="+apples);
            for(int i=0;i<8;i++) check(right.push(new ItemStack(Items.GOLD_INGOT),t+=5),"reserve gold");
            for(int i=0;i<8;i++) a.process(t+=5);
            check(a.cargo.is(Items.GOLDEN_APPLE) && a.buffered()==511,"repeated-cell craft");
            a.input.clear();
            a.cargo=ItemStack.EMPTY;
            a.recipeId="minecraft:flint_and_steel";
            int flint=0;
            while(flint<600 && left.push(new ItemStack(Items.FLINT),t+=5)) flint++;
            check(flint==512 && right.push(new ItemStack(Items.IRON_INGOT),t+=5), "shapeless allocation "+flint);
            for(int i=0;i<8;i++) a.process(t+=5);
            check(a.cargo.is(Items.FLINT_AND_STEEL) && a.buffered()==511, "shapeless craft");
            a.input.clear();
            a.cargo=ItemStack.EMPTY;
            a.recipeId="minecraft:dispenser";
            int bows=0;
            while(bows<12 && left.push(new ItemStack(Items.BOW),t+=5)) bows++;
            check(bows==7, "one slot per bow and one per other ingredient, bows="+bows);
            for(int i=0;i<7;i++) check(right.push(new ItemStack(Items.COBBLESTONE),t+=5),"stone");
            check(right.push(red,t+=5),"dust");
            for(int i=0;i<8;i++) a.process(t+=5);
            check(a.cargo.is(Items.DISPENSER) && a.buffered()==6, "non-stackable craft");
            a.input.clear();
            a.cargo=ItemStack.EMPTY;
            a.recipeId="audit_regression:plank_allocation";
            int birch=0;
            while(birch<600 && left.push(new ItemStack(Items.BIRCH_PLANKS),t+=5)) birch++;
            check(birch==512 && right.push(boards,t+=5), "tag/exact allocation "+birch);
            for(int i=0;i<8;i++) a.process(t+=5);
            check(a.cargo.is(Items.ECHO_SHARD) && a.buffered()==511,"tag/exact craft");
            a.recipeId="audit_regression:missing_recipe";
            check(!a.accept(boards) && a.buffered()==511,"missing recipe");
            System.out.printf("R27_FACTORY capacity single=%d apple=%d flint=%d bow=%d birch=%d%n",single,apples,flint,bows,birch);
            System.out.println("R27_FACTORY_PASS");
        } catch(Throwable ex) {
            ex.printStackTrace();
            System.out.println("R27_FACTORY_FAIL "+ex);
        } finally {System.out.println("R27_FACTORY_END");}
    }
}
