package plan.sencly;

import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Aggregate loopback byte counts only. Record the previous tick from the vanilla completed-tick ring. */
final class RunMeter {
    private final LongAdder incoming=new LongAdder(),outgoing=new LongAdder();
    private final StringBuilder data=new StringBuilder("unix_ms,tick,stage,tick_us,heap_bytes,received_bytes,sent_bytes,active,departures,landings\n");
    private final Runtime runtime=Runtime.getRuntime();
    private long start;
    private String previous;
    void attach(ServerPlayer player){
        player.connection.getConnection().channel().pipeline().addFirst("senclyMetrics",new ChannelDuplexHandler(){
            @Override public void channelRead(ChannelHandlerContext ctx,Object message)throws Exception{
                if(message instanceof ByteBuf b)incoming.add(b.readableBytes());
                super.channelRead(ctx,message);
            }
            @Override public void write(ChannelHandlerContext ctx,Object message,ChannelPromise promise)throws Exception{
                if(message instanceof ByteBuf b)outgoing.add(b.readableBytes());
                super.write(ctx,message,promise);
            }
        });
    }
    long elapsed(){
        if(start==0)start=System.nanoTime();
        return (System.nanoTime()-start)/1_000_000L;
    }
    void tick(MinecraftServer s,String phase,int flights,long sent,long landed)throws IOException{
        int tick=s.getTickCount()-1;
        var ring=s.getTickTimesNanos();
        if(previous!=null){
            data.append(System.currentTimeMillis()).append(',').append(tick).append(',').append(previous)
                .append(',').append(ring[tick%ring.length]/1000).append(',').append(runtime.totalMemory()-runtime.freeMemory())
                .append(',').append(incoming.sum()).append(',').append(outgoing.sum()).append(',').append(flights)
                .append(',').append(sent).append(',').append(landed).append('\n');
            if(tick%200==0)write();
        }
        previous=phase;
    }
    void write()throws IOException{
        if(data.isEmpty())return;
        Files.writeString(Path.of("ticks.csv"),data,StandardOpenOption.CREATE,StandardOpenOption.APPEND);data.setLength(0);
    }
}
