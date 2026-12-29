package plan.sencly.stellaris;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import plan.sencly.SectorAtlas;
import plan.sencly.stellaris.StarspaceMath.Body;

/** Only heap pixels cross threads. Atlas replacement, GL uploads and disposal run on the client. */
final class PlanetTextures {
    private PlanetTextures() {}
    private static SectorAtlas owner;
    private static ExecutorService worker;
    private static final Map<String,Entry> cache=new HashMap<>();
    private static Entry galaxy;

    record Maps(DynamicTexture day, DynamicTexture clouds, DynamicTexture night) implements AutoCloseable {
        @Override public void close() {
            day.close();
            if (clouds!=null) clouds.close();
            if (night!=null) night.close();
        }
    }

    private static final class Entry {
        private CompletableFuture<PlanetMap.Layers> pending;
        private Maps gpu;
        private final boolean softFilter;

        Entry(PlanetMap.Seed seed) {
            softFilter=seed==null;
            pending=CompletableFuture.supplyAsync(()->seed==null
                ? new PlanetMap.Layers(PlanetMap.milkyWay(),null,null) : PlanetMap.generate(seed),worker);
        }
        Maps resolve() {
            if (pending!=null && pending.isDone()) {
                if (pending.isCompletedExceptionally() || pending.isCancelled()) {
                    pending=null;
                    return gpu;
                }
                var map=pending.join();
                DynamicTexture day=upload(map.albedo(),softFilter);
                DynamicTexture clouds=null;
                try {
                    clouds=upload(map.clouds(),false);
                    gpu=new Maps(day,clouds,upload(map.emission(),false));
                } catch (Throwable t) {
                    day.close();
                    if (clouds!=null) clouds.close();
                    throw t;
                }
                pending=null;
            }
            return gpu;
        }
        void release() {
            if (pending!=null) pending.cancel(false);
            if (gpu!=null) gpu.close();
        }
    }

    private static DynamicTexture upload(int[] pixels,boolean smooth) {
        if (pixels==null) return null;
        NativeImage image=new NativeImage(PlanetMap.WIDTH,PlanetMap.HEIGHT,false);
        DynamicTexture texture=null;
        try {
            for(int i=0;i<pixels.length;i++) {
                int c=pixels[i];
                // NativeImage stores ABGR, whereas the procedural palette is ARGB.
                image.setPixelRGBA(i%PlanetMap.WIDTH,i/PlanetMap.WIDTH,
                    (c&0xff00ff00)|((c&255)<<16)|((c>>>16)&255));
            }
            texture=new DynamicTexture(image);
            // Retain nearest-neighbour pixels up close. A distant planet can be only
            // five pixels wide: mip levels keep mountain and cloud samples from flickering.
            texture.bind();
            int levels=Integer.numberOfTrailingZeros(PlanetMap.HEIGHT);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D,GL12.GL_TEXTURE_MAX_LEVEL,levels);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D,GL12.GL_TEXTURE_MAX_LOD,levels);
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            texture.setFilter(smooth,true);
            return texture;
        } catch (Throwable t) {
            if (texture!=null) texture.close(); else image.close();
            throw t;
        }
    }

    private static PlanetMap.Seed seed(SectorAtlas atlas, Body body) {
        int system=StarspaceMath.systemOf(body.x());
        long s=SectorAtlas.mix(atlas.seed() ^ body.id().hashCode());
        if (body.star()) return new PlanetMap.Seed(s,null,null,atlas.stars().get(system).starClass(),0);
        if (body.gasGiant()) return new PlanetMap.Seed(s,null,atlas.gasGiant(system).orElseThrow().kind(),null,1000);
        var p=atlas.find(body.dimensionId()).orElseThrow();
        return new PlanetMap.Seed(p.terrain(),p.landscape(),null,null,p.atmosphere());
    }

    static void prepare(SectorAtlas atlas, List<Body> bodies, int system, String priority) {
        if (atlas==null) return;
        if (owner!=atlas) {
            clear();
            owner=atlas;
            worker=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("Sencly planet maps").factory());
            galaxy=new Entry(null);
        }
        if (priority!=null) for (var b:bodies)
            if (priority.equals(b.dimensionId())) request(atlas,b);
        for (var b:bodies) if (StarspaceMath.systemOf(b.x())==system) request(atlas,b);
    }

    private static void request(SectorAtlas atlas, Body body) {
        if (!cache.containsKey(body.id())) cache.put(body.id(),new Entry(seed(atlas,body)));
    }
    static Maps maps(Body b) {
        var entry=cache.get(b.id());
        return entry==null?null:entry.resolve();
    }
    static DynamicTexture milkyWay() {
        var maps=galaxy==null?null:galaxy.resolve();
        return maps==null?null:maps.day;
    }
    static void clear() {
        if (galaxy!=null) galaxy.release();
        for (var entry:cache.values()) entry.release();
        cache.clear();
        if (worker!=null) worker.shutdownNow();
        owner=null;
        worker=null;
        galaxy=null;
    }
}
