package plan.sencly.outpost;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import plan.sencly.Route;

/** Exercise the server's refusal and timeout branches before the live keyboard order. */
public final class RelayOrderProbe {
    private RelayOrderProbe() {}

    public static void start(ServerPlayer player, Route route, boolean surge) {
        var world = player.serverLevel();
        var phase = System.getProperty("sencly.qa","");
        if (!(phase.equals("opening") || phase.equals("fleet"))
                || world.getServer().isDedicatedServer() || route.home == null || route.front == null
                || !(world.getBlockEntity(route.home) instanceof Relay.Station)
                || !(world.getBlockEntity(route.front) instanceof Relay.Station))
            throw new IllegalStateException("Two real relay stations are required for the outpost trial");
        // Exercise the same validation as an order without opening another client screen.
        var quote=new DefenseNet.Session(world,route);
        if(!DefenseNet.valid(player,route,quote)) throw new AssertionError("live relay preview refused");
        var front=quote.frontStore();
        var home=quote.homeStore();
        var replacedFront=new DefenseNet.Session(quote.id(),route.front,route.home,quote.until(),
            world.dimension(),new Relay.Station(route.front,world.getBlockState(route.front)),home);
        var replacedHome=new DefenseNet.Session(quote.id(),route.front,route.home,quote.until(),
            world.dimension(),front,new Relay.Station(route.home,world.getBlockState(route.home)));
        var otherWorld=new DefenseNet.Session(quote.id(),route.front,route.home,quote.until(),Level.NETHER,front,home);
        var expired=new DefenseNet.Session(quote.id(),route.front,route.home,world.getGameTime(),world.dimension(),front,home);
        if(DefenseNet.valid(player,route,replacedFront) || DefenseNet.valid(player,route,replacedHome)
                || DefenseNet.valid(player,route,otherWorld) || DefenseNet.valid(player,route,expired)
                || route.activeRaid!=null) throw new AssertionError("stale preview or implicit launch");
        OutpostService.start(player, route, surge);
    }
}
