package plan.sencly;
import java.util.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
@EventBusSubscriber(modid="sencly")
public final class JetpackProbe {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    @SubscribeEvent public static void run(ServerStartedEvent e){
        if(!"fresh".equals(System.getProperty("sencly.jetpackProbe")))return;
        try{
            var s=e.getServer();
            check(s.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"test world required");
            var l=s.overworld(); var at=l.getSharedSpawnPos().atY(l.getMaxBuildHeight()-14);
            var p=FakePlayerFactory.get(l,new GameProfile(UUID.randomUUID(),"JetpackFirstRun"));
            p.setPos(Vec3.atCenterOf(at));
            var state=Route.get(l);
            state.wreck=at;state.deferred=false;state.awaiting.add(p.getUUID());
            check(Sencly.recover(p,state)&&!Sencly.recover(p,state),"once-only native rescue award");
            check(p.getInventory().countItem(Jetpack.ITEM.get())==1,"wrong gift count");
            var pack=p.getInventory().items.stream().filter(x->x.is(Jetpack.ITEM.get())).findFirst().orElseThrow();
            var fe=pack.getCapability(Capabilities.EnergyStorage.ITEM);
            check(fe!=null&&fe.getEnergyStored()==4000&&fe.getMaxEnergyStored()==4000&&!fe.canExtract(),"starter power and no extraction");
            check(!JetpackFlight.allowed(p),"this pack must be worn");
            p.getInventory().removeItem(pack);
            p.setItemInHand(InteractionHand.MAIN_HAND,pack);
            Jetpack.ITEM.get().use(l,p,InteractionHand.MAIN_HAND);
            check(p.getItemBySlot(EquipmentSlot.CHEST).is(Jetpack.ITEM.get())&&JetpackFlight.allowed(p),"equip while grounded");
            check(p.getMainHandItem().isEmpty(),"duplicate on equip");
            p.getAbilities().flying=true;
            check(!JetpackFlight.allowed(p),"no stacking with creative flight");
            p.getAbilities().flying=false;
            var chest=Jetpack.equipped(p);
            var battery=new FieldKit.Battery(chest);
            var ctxClass=net.neoforged.neoforge.network.handling.IPayloadContext.class;
            var ctx=java.lang.reflect.Proxy.newProxyInstance(ctxClass.getClassLoader(),new Class<?>[]{ctxClass},(obj,m,a)->{
                if(m.getName().equals("player"))return p;
                throw new AssertionError(m);
            });
            var handler=JetpackFlight.class.getDeclaredMethod("lambda$payload$0",JetpackFlight.Input.class,ctxClass);
            handler.setAccessible(true);
            var post=new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p);
            var tick=JetpackFlight.class.getDeclaredMethod("tick",post.getClass());
            tick.setAccessible(true);
            var heldField=JetpackFlight.class.getDeclaredField("held");
            heldField.setAccessible(true);
            var map=(Map<?,?>)heldField.get(null);
            boolean mayfly=p.getAbilities().mayfly;
            class Simulation {
                void input(int n,boolean down)throws Exception {handler.invoke(null,new JetpackFlight.Input(n,down),ctx);}
                void step(int t,int expected,boolean ground, double lift)throws Exception{
                    p.tickCount=t;p.setOnGround(ground);p.setDeltaMovement(.17,0,-.25);
                    tick.invoke(null,post);
                    var v=p.getDeltaMovement();
                    check(!p.getAbilities().flying&&mayfly==p.getAbilities().mayfly,"flight flags "+t);
                    check(v.x==.17&&v.z==-.25&&Math.abs(v.y-lift)<.00001,"velocity "+t+" "+v);
                    check(battery.getEnergyStored()==expected,"FE "+t+" actual "+battery.getEnergyStored());
                }
            }
            var a=new Simulation();
            p.tickCount=1;a.input(1,true);
            for(int i=1;i<=5;i++)a.step(i,4000,true,0);
            a.input(2,false);a.step(6,4000,true,0);
            p.tickCount=7;a.input(3,true);
            for(int i=7;i<=11;i++)a.step(i,4000,true,0);
            p.tickCount=12;a.input(3,true);a.step(12,3900,true,.31);
            a.step(13,3900,true,0);a.step(14,3800,false,.145);
            a.input(4,false);a.step(15,3800,false,0);check(!map.containsKey(p),"release");
            p.tickCount=16;a.input(5,true);
            p.tickCount=21;a.input(5,true);
            for(int i=21;i<=29;i++)a.step(i,3800-(i-20)*100,false,.145);
            a.step(30,2900,false,0);check(!map.containsKey(p),"heartbeat expired");
            p.tickCount=31;a.input(6,true);
            p.tickCount=36;a.input(6,true);a.step(36,2800,false,.145);
            var replacement=chest.copy();p.setItemSlot(EquipmentSlot.CHEST,replacement);
            a.step(37,2800,false,0);check(!map.containsKey(p)&&new FieldKit.Battery(replacement).getEnergyStored()==2800,"swap");
            boolean ttl=!"swap".equals(System.getProperty("sencly.jetpackCase"));
            int press=ttl?7:6;
            p.tickCount=38;a.input(press,true);
            if (ttl) {
                p.tickCount=43;a.input(press,true);
                // No player tick dispatch in this interval: the next packet itself must notice expiry.
                p.tickCount=52;a.input(press,true);
                p.tickCount=57;a.input(press,true);
            } else {
                p.tickCount=43;a.input(press,true);
            }
            int now=ttl?57:43;
            p.tickCount=now;p.setOnGround(true);p.setDeltaMovement(.17,0,-.25);
            tick.invoke(null,post);
            var replacementFE=new FieldKit.Battery(replacement);
            check(replacementFE.getEnergyStored()==2800 && p.getDeltaMovement().y==0,
                (ttl?"heartbeat after expiry":"heartbeat after swap")+" rearmed a spent press; FE="+replacementFE.getEnergyStored());
            var unrelated=FakePlayerFactory.get(l,new GameProfile(UUID.randomUUID(),"JetpackSecond"));
            unrelated.setItemSlot(EquipmentSlot.CHEST,replacement.copy());
            check(!map.containsKey(unrelated),"hold carried to new player instance");
            p.tickCount=now+1; a.input(press+1,false);
            p.tickCount=now+2; a.input(press+2,true);
            p.tickCount=now+7; a.input(press+2,true);
            p.setDeltaMovement(.17,0,-.25);
            tick.invoke(null,post);
            check(replacementFE.getEnergyStored()==2700 && Math.abs(p.getDeltaMovement().y-.31)<.00001,
                    "fresh press failed to launch after a rejected stale heartbeat");
            System.out.println("AUDIT_JETPACK_PASS "+(ttl?"ttl":"swap")+" staleSamePress=0FE freshEdge=100FE");

        }catch(Throwable t){t.printStackTrace();System.out.println("AUDIT_JETPACK_FAIL "+t);}
    }
}
