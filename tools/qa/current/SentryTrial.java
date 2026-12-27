package plan.sencly;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.lwjgl.glfw.GLFW;
import plan.sencly.outpost.*;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Only included in the disposable client. No arbitrary commands, external worlds or persistent saves. */
final class SentryTrial {
    private static final BlockPos FRONT = new BlockPos(6,214,6);
    private static final BlockPos HOME = FRONT.east(48);
    private static final Direction[] SIDES = { Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST };
    private static volatile boolean clientReady, ordered, finished;
    private static volatile int phase, wave, shots;
    private static int clock, started, menuTime, warmup, wonAt, baseline, maxWave, seen, shotAt, frames;
    private static Raid battle;
    private static Vec3 spawn;
    private static ItemStack main, off;
    private static int selected;
    private static float yaw,pitch;
    private static long originalTime;

    private static void check(boolean ok,String message){Fixture.require(ok,message);}
    static void click(ServerPlayer p,BlockPos pos) { click(p,pos,false); }

    static void click(ServerPlayer p,BlockPos pos,boolean sneak) {
        // Re-equip the terminal after inspecting a supply station.
        p.getInventory().selected=0;
        p.setShiftKeyDown(sneak);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Sencly.TERMINAL.get()));
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false);
        var event=new PlayerInteractEvent.RightClickBlock(p,InteractionHand.MAIN_HAND,pos,hit);
        NeoForge.EVENT_BUS.post(event);
        check(event.isCanceled(),"terminal did not handle "+pos+" sneak="+sneak);
    }
    static Machine place(ServerLevel l,BlockPos pos,MachineBlock block) {
        l.setBlockAndUpdate(pos,block.defaultBlockState().setValue(MachineBlock.FACING,Direction.EAST));
        return (Machine)l.getBlockEntity(pos);
    }
    private static void capture(Minecraft mc,String file) {
        Screenshot.grab(mc.gameDirectory,file+".png",mc.getMainRenderTarget(),c->{});
    }

    static void client(Minecraft mc) {
        if (mc.player==null || mc.level==null || mc.getOverlay()!=null || SenclyHooks.isCutsceneActive()) return;
        if (mc.screen==null) clientReady=true;
        if (mc.screen instanceof CommandScreen panel) {
            if (++menuTime==8) capture(mc,"relay-console");
            if (menuTime==13) panel.keyPressed(GLFW.GLFW_KEY_LEFT,0,0);
            if (menuTime==18) capture(mc,"relay-normal");
            if (menuTime==20) panel.keyPressed(GLFW.GLFW_KEY_RIGHT,0,0);
            if (menuTime==24) { ordered=true; panel.keyPressed(GLFW.GLFW_KEY_ENTER,0,0); }
        } else if (phase==1) {
            mc.options.hideGui=true;
            if (++warmup==36) capture(mc,"relay-deck");
        } else if (phase==2) {
            mc.options.hideGui=false;
        } else if (phase==3 && mc.screen==null) {
            mc.options.hideGui=wave>=2 && wave<=3;
            if (++frames==75) capture(mc,"relay-radar");
            if (shots>seen) {
                seen=shots;
                shotAt=2;
            }
            if (shotAt>0 && --shotAt==0 && (seen<=4 || wave==2 || wave==3 || wave==5)) capture(mc,"relay-burst-"+seen);
        } else if (phase==4) {
            mc.options.hideGui=false;
            if (++wonAt==22) capture(mc,"relay-log");
        } else if (phase==5) mc.options.hideGui=false;
    }

    private static void put(ServerLevel level,BlockPos pos,Block block) {
        level.setBlockAndUpdate(pos,block.defaultBlockState());
    }

    private static ArcSentry.Battery gun(ServerLevel l,BlockPos pos) {
        put(l,pos,ArcSentry.BLOCK.get());
        return (ArcSentry.Battery)l.getBlockEntity(pos);
    }

    private static void floor(ServerLevel l) {
        for (int x=-18;x<=18;x++) for (int z=-18;z<=18;z++) {
            int a=Math.abs(x),b=Math.abs(z),r=Math.max(a,b),m=Math.min(a,b);
            if (r+m>28) continue;
            var base=r<5 ? Blocks.POLISHED_DEEPSLATE : Blocks.SMOOTH_STONE;
            if (r==18 || r+m==28 || r==5 || r==12) base=Blocks.DEEPSLATE_TILES;
            if (r==6 || r==17 || r+m==27) base=Blocks.POLISHED_ANDESITE;
            if (r<=4 && m<=1) base=Blocks.IRON_BLOCK;
            if ((r==5 || r==12) && m%3==0) base=Blocks.OCHRE_FROGLIGHT;
            if (m==0 && r>4 && r%3!=0) base=Blocks.WAXED_CUT_COPPER;
            if (r==4 && m>=2) base=Blocks.WAXED_CUT_COPPER;
            if (a==b && r>0 && r<5) base=Blocks.SEA_LANTERN;
            put(l,FRONT.offset(x,-1,z),base);
        }
    }

    private static ItemStack componentChecks(ServerLevel l,ServerPlayer player,Route r) {
        put(l,HOME.below(),Blocks.POLISHED_DEEPSLATE);
        put(l,HOME,Relay.BLOCK.get());
        put(l,FRONT,Relay.BLOCK.get());
        var base=(Relay.Station)l.getBlockEntity(HOME);
        player.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        player.teleportTo(l,HOME.getX()+.5,HOME.getY()+1,HOME.getZ()+.5,0,75);
        click(player,HOME);
        player.teleportTo(l,FRONT.getX()+3.55,FRONT.getY(),FRONT.getZ()+3.64,136f,15f);
        click(player,FRONT);
        var restored=Route.load(r.save(new net.minecraft.nbt.CompoundTag(),l.registryAccess()),l.registryAccess());
        check(FRONT.equals(restored.front) && HOME.equals(restored.home),"relay endpoints survive NBT");
        RelayOrderProbe.start(player,r,false);
        check(FRONT.equals(r.front) && HOME.equals(r.home) && r.activeRaid==null,"linked relays reject empty defense");
        base.setItem(0,new ItemStack(Sencly.createItem("copper_sheet"),16));
        var pos=FRONT.east(4);
        var gun=gun(l,pos);
        var ammo=l.getCapability(Capabilities.ItemHandler.BLOCK,pos,Direction.WEST);
        var energy=l.getCapability(Capabilities.EnergyStorage.BLOCK,pos,Direction.DOWN);
        var rounds=new ItemStack(ArcSentry.ROUND.get(),64);
        check(ammo!=null && energy!=null && ammo.getSlots()==1 && energy.getMaxEnergyStored()==16000
            && !ammo.isItemValid(0,new ItemStack(Items.IRON_NUGGET))
            && ammo.insertItem(0,rounds,true).isEmpty() && ammo.getStackInSlot(0).isEmpty()
            && energy.receiveEnergy(400,true)==256 && energy.getEnergyStored()==0,"sentry sided capability and simulation are non-mutating");
        RelayOrderProbe.start(player,r,false);
        var defense=OutpostService.active(r);
        check(defense!=null && !defense.surge && base.getItem(0).getCount()==15,"relay draws from the home reserve when the front has no plates");
        defense.delay=1;
        defense.tick(l,r);
        check(defense.mobs.size()==2,"classic opening still contains two opponents");
        var near=defense.mobs.get(0);
        near.moveTo(FRONT.getX()+10.5,FRONT.getY(),FRONT.getZ()+.5,0f,0f);
        var far=defense.mobs.get(1);
        far.moveTo(FRONT.getX()-13.5,FRONT.getY(),FRONT.getZ()+.5,0f,0f);
        var belt=place(l,pos.west(),Industry.BELT.get());
        check(belt.push(rounds,l.getGameTime()) && gun.getStackInSlot(0).getCount()==1,"belt delivers exactly one magnetic round");
        defense.tick(l,r);
        check(defense.shots==0 && near.isAlive(),"no unpowered shots");
        int fed=PowerGrid.distribute(l,pos.below(),200)+PowerGrid.distribute(l,pos.below(),200);
        check(fed==400 && gun.getEnergyStored()==400,"existing FE grid powers a sentry");
        put(l,pos.north(),Blocks.REDSTONE_BLOCK);
        defense.tick(l,r);
        check(defense.shots==0 && near.isAlive(),"emergency redstone cut-off");
        put(l,pos.north(),Blocks.AIR);
        put(l,pos.east(),Blocks.STONE);
        put(l,pos.east().above(),Blocks.STONE);
        defense.tick(l,r);
        check(defense.shots==0 && gun.getEnergyStored()==400 && gun.getStackInSlot(0).getCount()==1,"wall and range hold fire without consuming stock");
        put(l,pos.east(),Blocks.AIR);
        put(l,pos.east().above(),Blocks.AIR);
        near.removeTag(Raid.TAG);
        defense.tick(l,r);
        check(defense.shots==0,"tag loss fails closed");
        near.addTag(Raid.TAG);
        defense.tick(l,r);
        check(!near.isAlive() && far.isAlive() && defense.shots==1 && gun.getEnergyStored()==0 && gun.getStackInSlot(0).isEmpty(),
            "one unobstructed hit costs exactly one round and 400 FE");
        far.moveTo(FRONT.getX()+10.5,FRONT.getY(),FRONT.getZ()+.5,0f,0f);
        for (int i=0;i<70;i++) energy.receiveEnergy(256,false);
        defense.tick(l,r);
        check(far.isAlive() && energy.getEnergyStored()==16000,"empty chamber waits and FE capacity is bounded");
        ammo.insertItem(0,rounds,false);
        defense.tick(l,r);
        check(far.isAlive() && defense.shots==1 && !ammo.insertItem(0,rounds,false).isEmpty() && ammo.extractItem(0,64,false).isEmpty(),
            "cooldown, magazine capacity and automation extraction guard");
        var copy=BlockEntity.loadStatic(pos,gun.getBlockState(),gun.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
        check(copy instanceof ArcSentry.Battery saved && saved.getEnergyStored()==16000 && saved.getStackInSlot(0).getCount()==64,
            "sentry inventory and FE survive NBT reload");
        click(player,FRONT,true);
        player.setShiftKeyDown(false);
        check(r.activeRaid==null && !far.isAlive() && r.wins==0 && r.front.equals(FRONT),"abort clears only the encounter and preserves stations");
        put(l,pos.west(),Blocks.AIR);
        put(l,pos,Blocks.AIR);
        // The decommissioned gun must drop its complete magazine. Reuse that exact
        // stack in the next phase so a missing drop cannot be hidden by a refill.
        var drops=l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
            new net.minecraft.world.phys.AABB(pos).inflate(1),e->e.getItem().is(ArcSentry.ROUND.get()));
        check(drops.size()==1 && drops.getFirst().getItem().getCount()==64,"decommissioning returned the full magazine");
        var recovered=drops.getFirst().getItem().copy();
        drops.getFirst().discard();
        check(energy.receiveEnergy(1,false)==0 && !ammo.insertItem(0,rounds,false).isEmpty(),"removed battery rejects stale capabilities");
        // Exercise five-wave failure without waiting out a real thirty-second timer.
        player.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Sencly.CORE.get()));
        RelayOrderProbe.start(player,r,true);
        var timed=OutpostService.active(r);
        check(timed!=null && timed.surge,"strong defense accepted with key");
        timed.delay=1;
        timed.tick(l,r);
        timed.lifetime=1;
        timed.tick(l,r);
        check(r.activeRaid==null && r.wins==0 && timed.mobs.isEmpty(),"uncleared strong tide times out without loot");
        click(player,FRONT,true);
        player.setShiftKeyDown(false);
        check(r.front==null && r.home.equals(HOME),"unlinking the forward relay keeps the hub");
        player.teleportTo(l,HOME.getX()+.5,HOME.getY()+1,HOME.getZ()+.5,0,75);
        click(player,HOME,true);
        player.setShiftKeyDown(false);
        check(r.front==null && r.home==null && r.activeRaid==null,"sneak use can unlink the old home");
        check(base.countItem(Sencly.createItem("copper_sheet"))>0,"remaining plates stay at the industrial supply station");
        Fixture.pass("Two relay inventories, route NBT, empty stock, sentry controls, recovered magazine, abort, timeout and unlink");
        return recovered;
    }

    private static void setup(ServerLevel l,ServerPlayer player,Route r) {
        l.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        l.setChunkForced(HOME.getX()>>4,HOME.getZ()>>4,true);
        spawn=player.position();
        yaw=player.getYRot(); pitch=player.getXRot();
        selected=player.getInventory().selected;
        main=player.getInventory().getItem(0).copy();
        off=player.getOffhandItem().copy();
        originalTime=l.getDayTime();
        player.teleportTo(l,FRONT.getX()+3.55,FRONT.getY(),FRONT.getZ()+3.64,136f,15f);
        floor(l);
        var magazine=componentChecks(l,player,r);
        // Rebind the same two stations via actual player events and operate the console.
        click(player,HOME);
        check(HOME.equals(r.home) && r.front==null && r.activeRaid==null,
            "first relay registers as home without starting a raid");
        player.teleportTo(l,FRONT.getX()+3.55,FRONT.getY(),FRONT.getZ()+3.64,136f,15f);
        for (String name: new String[]{"arc_sentry","coil_round","relay"})
            check(l.getRecipeManager().byKey(ResourceLocation.parse("sencly_outpost:"+name)).isPresent(),"live outpost recipe: "+name);
        var station=(Relay.Station)l.getBlockEntity(FRONT);
        click(player,FRONT);
        check(r.front.equals(FRONT) && r.home.equals(HOME) && r.activeRaid==null && station.getContainerSize()==27,
            "dispatcher binds station to the home terminal without auto-launch");
        Fixture.pass("Terminal connected two relay sites 48 blocks apart");
        var plates=new ItemStack(Sencly.createItem("copper_sheet"),24);
        station.setItem(0,plates);
        station.setItem(1,magazine);
        var side=l.getCapability(Capabilities.ItemHandler.BLOCK,FRONT,Direction.SOUTH);
        var bottom=l.getCapability(Capabilities.ItemHandler.BLOCK,FRONT,Direction.DOWN);
        check(side.extractItem(0,1,true).isEmpty() && side.extractItem(1,1,true).getCount()==1 && bottom.extractItem(0,1,true).getCount()==1,
            "side extraction reserves plates and bottom remains accessible");
        for (var dir:SIDES) {
            for (int i=1;i<3;i++) {
                var pos=FRONT.relative(dir,i);
                l.setBlockAndUpdate(pos,Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,dir));
                ((Machine)l.getBlockEntity(pos)).extract=i==1;
            }
            var pos=FRONT.relative(dir,3);
            var gun=gun(l,pos);
            for (int i=0;i<64;i++) gun.receiveEnergy(256,false);
        }
        l.setDayTime(11440);
        player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        baseline=player.getInventory().countItem(Sencly.CORE.get());
        phase=1;
    }

    static boolean done() { return finished; }
    static void server(ServerLevel l,ServerPlayer p) {
        if (!clientReady || p.tickCount<250 || MatrixJei.runtime==null || finished) return;
        var r=Route.get(l);
        if (++clock>2400) throw new AssertionError("trial stalled at phase "+phase+", wave "+wave+", shots "+shots);
        if (phase==0) { setup(l,p,r); return; }
        if (phase==1 && clock>=130) {
            int moved=0;
            for (var dir:SIDES) {
                var gun=(ArcSentry.Battery)l.getBlockEntity(FRONT.relative(dir,3));
                moved+=gun.getStackInSlot(0).getCount();
            }
            var station=(Relay.Station)l.getBlockEntity(FRONT);
            check(moved==64 && station.getItem(1).isEmpty() && station.getItem(0).getCount()==24,"real four-way belt feed delivers 64 rounds and preserves 24 plates");
            phase=2;
            click(p,FRONT);
            check(r.activeRaid==null && station.getItem(0).getCount()==24,"opening an operations console never bills the player");
        }
        if (phase==2 && r.activeRaid!=null) {
            battle=OutpostService.active(r);
            check(ordered && battle.surge && p.getOffhandItem().is(Sencly.CORE.get()),"client preview, keyboard selection and server-confirmed surge, key retained");
            phase=3;
            started=clock;
            p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        }
        if (phase==2 && clock>380) throw new AssertionError("no order received from combat console");
        if (phase==3) {
            wave=battle.wave;
            shots=battle.shots;
            if (clock-started==20) p.teleportTo(l,FRONT.getX()+4.4,FRONT.getY(),FRONT.getZ()+4.6,136f,11f);
            if (wave>maxWave) {
                maxWave=wave;
                int n=switch(wave) { case 1 -> 3; case 2 -> 4; case 3 -> 5; case 4 -> 6; default -> 8; };
                check(battle.mobs.size()==n,"natural wave "+wave+" arrives with "+n+" raiders");
                if (wave==5) check(battle.mobs.stream().anyMatch(m->m.getMaxHealth()==56f),"named heavy commander on final approach");
            }
            if (r.activeRaid==null) {
                var proof=l.getServer().getAdvancements().get(ResourceLocation.parse("sencly_outpost:stormbreak"));
                check(maxWave==5 && r.wins==1 && battle.shots>=26 && battle.mobs.isEmpty(),
                    "autonomous five-wave win, hits="+battle.shots+" breaches="+battle.breaches);
                check(p.getInventory().countItem(Sencly.CORE.get())==baseline+3 && proof!=null
                    && p.getAdvancements().getOrStartProgress(proof).isDone(),"surge pays three fragments once and issues the quest credential");
                int stock=0,energy=0;
                for (var dir:SIDES) {
                    var gun=(ArcSentry.Battery)l.getBlockEntity(FRONT.relative(dir,3));
                    stock+=gun.getStackInSlot(0).getCount();
                    energy+=gun.getEnergyStored();
                }
                check(stock==64-battle.shots && energy==64000-battle.shots*400,"live magazine and power totals balance");
                var station=(Relay.Station)l.getBlockEntity(FRONT);
                var restore=BlockEntity.loadStatic(FRONT,station.getBlockState(),station.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
                check(restore instanceof Relay.Station saved && saved.getItem(0).getCount()==24-battle.plates &&
                    saved.log().equals(station.log()) && saved.log().startsWith("v2/1/1/5/"),"report and copper reserve survive NBT reload");
                battle.tick(l,r);
                check(r.wins==1 && p.getInventory().countItem(Sencly.CORE.get())==baseline+3,"end-of-raid replay is idempotent");
                phase=4;
                started=clock;
            }
        }
        if (phase==4 && clock-started>=50) {
            phase=5;
            click(p,HOME,true);
            p.setShiftKeyDown(false);
            check(r.front==null && r.home==null && ((Relay.Station)l.getBlockEntity(FRONT)).getItem(0).getCount()>0,
                "unlinking both stations leaves supplies in the warehouse");
            p.getInventory().setItem(0,main);
            p.getInventory().selected=selected;
            p.setItemInHand(InteractionHand.OFF_HAND,off);
            l.setDayTime(originalTime);
            p.teleportTo(l,spawn.x,spawn.y,spawn.z,yaw,pitch);
            l.setChunkForced(HOME.getX()>>4,HOME.getZ()>>4,false);
            Fixture.pass("Five waves, four belt-fed turrets, "+battle.shots+" shots and verified reward, log and FE balance");
            finished=true;
        }
    }
}
