package plan.sencly;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.configuration.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.login.*;
import net.minecraft.server.ServerLinks;
import net.minecraft.world.flag.FeatureFlags;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * Additional, non-rendering clients for the loopback load test. They negotiate mod channels,
 * decode play packets and acknowledge teleports, chunks and keep-alives. The two foreground
 * clients perform all gameplay. No accounts, remote addresses or real world saves are used.
 */
final class Observer {
    private final Connection conn;
    private final Minecraft game;
    private final ServerData data;
    private final String name;
    private volatile boolean playing;
    private volatile String failure;
    private volatile int batches;
    private int age;

    Observer(Minecraft game,int port,int index){
        if(!Fixture.PHASE.equals("fleet")||index<0||index>=6)throw new IllegalStateException();
        this.game=game;
        name="Survey"+(index+1);
        String local="127.0.0.1";
        data=new ServerData("IsolatedQA",local+":"+port,ServerData.Type.LAN);
        conn=Connection.connectToServer(new InetSocketAddress(local,port),false,null);
        conn.initiateServerboundPlayConnection(local,port,new Login());
        conn.send(new ServerboundHelloPacket(name,UUID.nameUUIDFromBytes(("OfflinePlayer:"+name).getBytes(StandardCharsets.UTF_8))));
    }
    private void failed(DisconnectionDetails details){failure=details.reason().getString();}
    private final class Login extends ClientHandshakePacketListenerImpl {
        Login(){super(conn,game,data,null,false,Duration.ZERO,msg->{},null);}
        @Override public void onDisconnect(DisconnectionDetails reason){failed(reason);}
        @Override public void handleGameProfile(ClientboundGameProfilePacket profile){
            var cookie=new CommonListenerCookie(profile.gameProfile(),
                game.getTelemetryManager().createWorldSessionManager(false,Duration.ZERO,null),
                ClientRegistryLayer.createRegistryAccess().compositeAccess(),FeatureFlags.DEFAULT_FLAGS,
                null,data,null,new HashMap<>(),null,profile.strictErrorHandling(),Map.of(),ServerLinks.EMPTY);
            conn.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND,new Config(cookie));
            conn.send(ServerboundLoginAcknowledgedPacket.INSTANCE);
            conn.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
            conn.send(new ServerboundCustomPayloadPacket(new BrandPayload("SenclyQA")));
            conn.send(new ServerboundClientInformationPacket(game.options.buildPlayerInformation()));
        }
    }
    private final class Config extends ClientConfigurationPacketListenerImpl {
        Config(CommonListenerCookie cookie){super(game,conn,cookie);}
        @Override public void onDisconnect(DisconnectionDetails reason){failed(reason);}
        @Override public void handleConfigurationFinished(ClientboundFinishConfigurationPacket done){
            PacketUtils.ensureRunningOnSameThread(done,this,game);
            if(getConnectionType()!=ConnectionType.NEOFORGE)throw new IllegalStateException("No NeoForge handshake");
            // The foreground client is on this same server. Reuse its immutable synced registry snapshot.
            var codec=RegistryFriendlyByteBuf.decorator(game.getConnection().registryAccess(),getConnectionType());
            conn.setupInboundProtocol(GameProtocols.CLIENTBOUND_TEMPLATE.bind(codec),listener());
            NetworkRegistry.onConfigurationFinished(this);
            conn.send(ServerboundFinishConfigurationPacket.INSTANCE);
            conn.setupOutboundProtocol(GameProtocols.SERVERBOUND_TEMPLATE.bind(codec));
        }
    }
    private ClientGamePacketListener listener(){
        return (ClientGamePacketListener)Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{ClientGamePacketListener.class},(proxy,method,args)->{
                return switch(method.getName()){
                    case "toString" -> name;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy==args[0];
                    case "flow" -> PacketFlow.CLIENTBOUND;
                    case "protocol" -> ConnectionProtocol.PLAY;
                    case "isAcceptingMessages","shouldHandleMessage" -> conn.isConnected();
                    case "getConnection" -> conn;
                    case "getConnectionType" -> ConnectionType.NEOFORGE;
                    case "getMainThreadEventLoop" -> game;
                    case "onDisconnect" -> {failed((DisconnectionDetails)args[0]);yield null;}
                    default -> {
                        if(args!=null&&args.length==1&&args[0] instanceof Packet<?> p&&method.getReturnType()==Void.TYPE){
                            accept(p);yield null;
                        }
                        if(method.isDefault())yield InvocationHandler.invokeDefault(proxy,method,args);
                        throw new IllegalArgumentException(method.toString());
                    }
                };
            });
    }
    private void accept(Packet<?> packet){
        if(packet instanceof ClientboundBundlePacket group)group.subPackets().forEach(this::accept);
        if(packet instanceof ClientboundLoginPacket)playing=true;
        if(packet instanceof ClientboundKeepAlivePacket p)conn.send(new ServerboundKeepAlivePacket(p.getId()));
        if(packet instanceof ClientboundPingPacket p)conn.send(new ServerboundPongPacket(p.getId()));
        if(packet instanceof ClientboundPlayerPositionPacket p)conn.send(new ServerboundAcceptTeleportationPacket(p.getId()));
        if(packet instanceof ClientboundChunkBatchFinishedPacket){
            batches++;
            conn.send(new ServerboundChunkBatchReceivedPacket(5.0f));
        }
        if(packet instanceof ClientboundDisconnectPacket p)failure=p.reason().getString();
    }
    boolean loaded(){return playing&&batches>0;}
    void tick(){
        conn.tick();age++;
        if(failure!=null||!conn.isConnected())throw new IllegalStateException(name+" disconnected: "+failure+" "+conn.getDisconnectionDetails());
        if(!loaded()&&age>1200)throw new IllegalStateException(name+" no chunk data");
        if(playing&&age%20==0)conn.send(new ServerboundMovePlayerPacket.StatusOnly(true));
    }
    void close(){if(conn.isConnected())conn.disconnect(Component.literal("QA finished"));}
}
