package plan.sencly.stellaris;

import com.mojang.serialization.Codec;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="sencly_stellaris")
public final class AuditMoonAttachmentProbe {
    static final String MODE=System.getProperty("sencly.auditMoonAttachment","");
    static final AttachmentType<Integer> PROCESSED=AttachmentType.builder((Supplier<Integer>)()->0).serialize(Codec.INT).build();
    static final int VERSION=913;
    static final BlockPos SITE=new BlockPos(16392,180,16392);
    static final BlockPos WITNESS=SITE.east();
    static void require(boolean ok,String msg) {if(!ok)throw new AssertionError(msg);}

    @EventBusSubscriber(modid="sencly_stellaris",bus=EventBusSubscriber.Bus.MOD)
    public static final class TestRegistration {
        @SubscribeEvent public static void register(RegisterEvent e) {
            if(!MODE.isEmpty()) e.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES,
                ResourceLocation.parse("sencly_stellaris:audit_moon_attachment_fixture"),()->PROCESSED);
        }
    }

    @SubscribeEvent public static void verify(ServerStartedEvent e) {
        if(MODE.isEmpty())return;
        try {
            ServerLevel moon=e.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse("stellaris:moon")));
            require(moon!=null,"moon absent");
            var chunk=moon.getChunkAt(SITE);
            require(chunk==moon.getChunkAt(WITNESS),"cross-chunk fixture");
            var desh=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("stellaris:moon_desh_ore")).orElseThrow();
            boolean seeded=seedOnce(moon,desh);
            if(MODE.equals("fresh")) {
                require(seeded&&moon.getBlockState(SITE).is(desh),"first placement did not take");
                require(moon.setBlockAndUpdate(SITE,Blocks.AIR.defaultBlockState()),"fixture could not remove ore");
            } else if(MODE.equals("restart")) {
                require(!seeded,"unexpected refill after restart");
            } else throw new AssertionError("unknown mode "+MODE);
            require(chunk.hasData(PROCESSED)&&chunk.getData(PROCESSED)==VERSION,"missing stored marker");
            require(moon.getBlockState(WITNESS).is(Blocks.OBSIDIAN)&&moon.isEmptyBlock(SITE),"persistent witness or removed ore incorrect");
            System.out.println("AUDIT_MOON_ATTACHMENT_PASS "+MODE+" processed marker and removed ore");
        } catch(Throwable error) {
            error.printStackTrace();
            System.out.println("AUDIT_MOON_ATTACHMENT_FAIL "+error);
        }
    }

    static boolean seedOnce(ServerLevel moon,net.minecraft.world.level.block.Block desh) {
        var chunk=moon.getChunkAt(SITE);
        if(chunk.hasData(PROCESSED))return false;
        require(MODE.equals("fresh"),"restart saw unmarked chunk; refusing fixture writes");
        require(moon.isEmptyBlock(SITE)&&moon.isEmptyBlock(WITNESS),"nonempty fixture plot");
        require(moon.setBlockAndUpdate(SITE,desh.defaultBlockState()),"write ore failed");
        require(moon.setBlockAndUpdate(WITNESS,Blocks.OBSIDIAN.defaultBlockState()),"write witness failed");
        chunk.setData(PROCESSED,VERSION);
        chunk.setUnsaved(true);
        return true;
    }
}
