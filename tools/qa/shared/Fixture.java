package plan.sencly;

import java.nio.file.*;
import java.util.*;
import java.io.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.util.FakePlayer;
import com.mojang.authlib.GameProfile;
import plan.sencly.multiblock.MultiblockBlueprint;
import static plan.sencly.multiblock.MultiblockBlueprint.*;

/** Coordinates reserved exclusively inside a disposable QA save. Shared by both builds. */
final class Fixture {
    static final UUID TEAM=UUID.fromString("742c6984-dcf7-41b0-bf78-a6a18c327da7");
    static final UUID PILOT=UUID.fromString("3eea28ee-b852-4429-94b8-111f012b1fd5");
    static final UUID OTHER=UUID.fromString("37bd2677-e3b2-447f-9dbe-94b3735ec2b7");
    static final String PHASE=System.getProperty("sencly.qa","");
    static final BlockPos BASE=new BlockPos(4,240,4);
    static final List<MultiblockBlueprint> SITES=List.of(MATRIX_TOWER,CHEMICAL_TOWER,PLANETARY_TOWER,
        INTERSTELLAR_TOWER,INDUCTION_FURNACE,LITHOGRAPHY_ARRAY,ORBITAL_LINE,RAIL_EJECTOR,RAY_RECEIVER,VERTICAL_SILO);
    static BlockPos at(int index){return BASE.offset(index%4*16,0,index/4*16);}
    static Facing facing(int index){return List.of(Facing.NORTH,Facing.SOUTH,Facing.WEST,Facing.EAST).get(index%4);}
    static BlockPos storage(int i){return BASE.offset(i*2,0,-16);}
    static final StringBuilder LOG=new StringBuilder();
    static void require(boolean ok,String msg){
        if(!ok)throw new AssertionError(msg);
    }
    static void pass(String msg){
        System.out.println("[Candidate] PASS "+msg);
        LOG.append(msg).append('\n');
    }
    static Path guard(MinecraftServer server) throws IOException {
        Path root=Path.of(".").toRealPath();
        require(!PHASE.isBlank()&&Files.readString(root.resolve(".sencly-qa")).strip().equals(PHASE),"No QA marker");
        require(server.getWorldPath(LevelResource.ROOT).toRealPath().equals(root.resolve("trial")),"Unexpected world");
        return root;
    }
    static void finish(MinecraftServer server,Throwable problem){
        try{
            if(problem==null){
                server.saveEverything(true,true,true);
                Files.writeString(Path.of("SERVER-PASS"),LOG.toString(),StandardOpenOption.CREATE_NEW);
            }else{
                problem.printStackTrace();
                var err=new StringWriter();problem.printStackTrace(new PrintWriter(err));
                Files.writeString(Path.of("SERVER-FAIL"),LOG.toString()+err,StandardOpenOption.CREATE_NEW);
            }
        }catch(Throwable ex){ex.printStackTrace();}
        finally{server.halt(false);}
    }
    static List<String> aliases()throws IOException{
        return Files.readAllLines(Path.of("names.tsv")).stream().map(line->line.split("\t")[0]).toList();
    }
    static ItemStack stack(String name,int count){
        var id=ResourceLocation.parse(name.contains(":")?name:"sencly:"+name);
        var i=BuiltInRegistries.ITEM.getOptional(id).orElseThrow(()->new AssertionError("no item "+id));
        return new ItemStack(i,count);
    }
    static BlockEntity place(ServerLevel l,BlockPos p,String id){
        var b=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElseThrow(()->new AssertionError("no block "+id));
        require(!b.equals(Blocks.AIR),"do not place air");
        require(l.setBlock(p,b.defaultBlockState(),18),"placement "+p+" "+id);
        return l.getBlockEntity(p);
    }
    static FakePlayer player(ServerLevel l){return new FakePlayer(l,new GameProfile(PILOT,"CargoBuyer"));}
    static BlockEntity entity(ServerLevel w,BlockPos pos){
        w.getChunkAt(pos);
        return Objects.requireNonNull(w.getBlockEntity(pos),"no device "+pos);
    }
    static CompoundTag saved(ServerLevel w,BlockPos pos){return entity(w,pos).saveWithoutMetadata(w.registryAccess());}
    static void restore(ServerLevel w,BlockPos pos,CompoundTag data){
        var entity=entity(w,pos);
        entity.loadWithComponents(data,w.registryAccess());entity.setChanged();
    }
}
