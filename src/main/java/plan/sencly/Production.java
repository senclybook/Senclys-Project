package plan.sencly;

import static plan.sencly.Words.tr;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** One production profile per save. Only the owning player or a server operator may edit it. */
record Production(int capacity, int period, boolean infinite, boolean fuel, boolean renew)
        implements CustomPacketPayload {
    static final Production STANDARD=new Production(10000,20,false,false,false);
    static final Production FREE=new Production(10000,20,true,false,false);
    static final Production HARD=new Production(2500,20,false,true,false);
    static final int MAX_ORE=999_999_999;
    static volatile Production client=STANDARD;
    static final Type<Production> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sencly","production"));
    static final StreamCodec<RegistryFriendlyByteBuf,Production> CODEC=StreamCodec.ofMember(
        Production::write, b->new Production(b.readInt(),b.readInt(),b.readBoolean(),b.readBoolean(),b.readBoolean()));
    private void write(RegistryFriendlyByteBuf b) {
        b.writeInt(capacity); b.writeInt(period); b.writeBoolean(infinite); b.writeBoolean(fuel); b.writeBoolean(renew);
    }
    @Override public Type<Production> type() { return TYPE; }
    boolean valid() {
        return capacity>0 && capacity<=MAX_ORE && (period==40||period==20||period==10||period==5);
    }
    String speed() { return period==40?"0.5":String.valueOf(20/period); }
    net.minecraft.network.chat.Component amount() { return infinite?tr("ore.unlimited"):net.minecraft.network.chat.Component.literal(number(capacity)); }
    static String number(int n) { return String.format(java.util.Locale.ROOT,"%,d",n); }

    static Production get(Level level) {
        return level.isClientSide ? client : Route.get(level.getServer().overworld()).production;
    }
    static void register(RegisterPayloadHandlersEvent e) {
        e.registrar("2").playBidirectional(TYPE,CODEC,(rules,ctx)->{
            if(!rules.valid()) return;
            if(ctx.flow()==PacketFlow.CLIENTBOUND) { client=rules; return; }
            if(!(ctx.player() instanceof ServerPlayer p)) return;
            if(!p.server.isSingleplayerOwner(p.getGameProfile())&&!p.hasPermissions(2)) {
                Sencly.tell(p,tr("settings.owner"));
                PacketDistributor.sendToPlayer(p,get(p.level()));
                return;
            }
            Route session=Route.get(p.server.overworld());
            session.production=rules;
            session.setDirty();
            PacketDistributor.sendToAllPlayers(rules);
            Sencly.tell(p,tr("settings.saved",rules.amount(),rules.speed(),tr(rules.fuel?"mine.coal":"mine.free")));
        });
    }
    void save(CompoundTag root) {
        root.putInt("capacity",capacity);
        root.putInt("period",period);
        root.putBoolean("unlimited",infinite);
        root.putBoolean("needsFuel",fuel);
        root.putBoolean("renew",renew);
    }
    static Production load(CompoundTag root) {
        var v=new Production(root.getInt("capacity"),root.getInt("period"),root.getBoolean("unlimited"),
            root.getBoolean("needsFuel"),root.getBoolean("renew"));
        return v.valid()?v:STANDARD;
    }
}
