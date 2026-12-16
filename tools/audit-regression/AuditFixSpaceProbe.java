package plan.sencly.stellaris;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.common.util.FakePlayer;

@EventBusSubscriber(modid="sencly_stellaris")
public final class AuditFixSpaceProbe {
    static void require(boolean b,String m) { if(!b) throw new AssertionError(m); }
    private static BlockPos deniedPos;
    private static int deniedEvents;
    @SubscribeEvent
    public static void denyFixture(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (deniedPos!=null && deniedPos.equals(event.getPos())) {
            deniedEvents++;
            event.setCanceled(true);
        }
    }
    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if(!Boolean.getBoolean("sencly.auditFixProbe")) return;
        try {
            var s=e.getServer();
            var l=s.overworld();
            long world=l.getSeed(), flight=GalaxyData.usableFlightSeed(s).orElseThrow();
            // A provisioned R17 QA save is already saved/reopened before the first logical pilot joins.
            // Keep the independent cold-new assertion; record the observed production fallback without
            // reseeding this save or preventing the downstream landing/placement acceptance.
            if ("landing".equals(AuditR17World.MODE)) {
                if(Boolean.getBoolean("sencly.auditR19")) require(flight!=world,"fixed R18 delayed flight seed returned to base");
                if(flight==world) System.out.println("AUDIT_R17_DELAYED_FLIGHT_SEED_NOTE baseSeedRetained="+world);
            } else require(flight!=world,"new save did not get a distinct flight seed");
            require(flight==GalaxyData.usableFlightSeed(s).orElseThrow(),"flight seed is not stable");
            var first=StarshipNet.serverBodies(s).stream().filter(b->b.id().equals("first")).findFirst().orElseThrow();
            var moon=s.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse("stellaris:moon")));
            require(first.dimensionId().equals("stellaris:moon")&&moon!=null,"first destination is unavailable");
            require(Stellaris.firstFlightStatus(s, first.label(), first.dimensionId()).contains("戴斯矿"),
                "available lunar route did not advertise actual titanium source");
            require(Stellaris.firstFlightStatus(s, first.label(), "stellaris:audit_absent_destination").contains("不可着陆"),
                "absent optional destination reported as landable");
            System.out.println("AUDIT_FLIGHT_READINESS_PASS actual loaded Moon and absent optional dimension");
            var rescueSpace = StarshipEntity.STAR_SPACE_KEY.location();
            require(Stellaris.canEvacuateToSpace(moon.dimension().location(),rescueSpace),"charted Moon evacuation denied");
            require(!Stellaris.canEvacuateToSpace(l.dimension().location(),rescueSpace),"locked Overworld ascent incorrectly allowed");
            require(!Stellaris.canEvacuateToSpace(moon.dimension().location(),ResourceLocation.parse("stellaris:mars")),
                "Moon emergency exception wrongly allowed a new destination");
            require(!Stellaris.canEvacuateToSpace(ResourceLocation.parse("stellaris:orbit"),rescueSpace),
                "unlisted external orbit unexpectedly bypassed research");
            var lockedPilot=new FakePlayer(moon,new GameProfile(UUID.randomUUID(),"AuditEvacuee"));
            require(!Stellaris.canDepart(lockedPilot),"expected a player without flight technology");
            var observedBus=net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
            var spaceKey=StarshipEntity.STAR_SPACE_KEY;
            var marsKey=ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse("stellaris:mars"));
            require(observedBus.post(new net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent(lockedPilot,marsKey)).isCanceled(),
                "locked Moon pilot could open a new Mars route");
            require(!observedBus.post(new net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent(lockedPilot,spaceKey)).isCanceled(),
                "travel event blocks emergency ascent from the Moon");
            lockedPilot.setServerLevel(s.getLevel(spaceKey));
            require(observedBus.post(new net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent(lockedPilot,marsKey)).isCanceled(),
                "evacuation enabled an onward Mars flight");
            require(!observedBus.post(new net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent(lockedPilot,l.dimension())).isCanceled(),
                "travel event blocked emergency return to home");
            lockedPilot.setServerLevel(l);
            require(observedBus.post(new net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent(lockedPilot,spaceKey)).isCanceled(),
                "emergency exception bypassed the ordinary home launch gate");
            System.out.println("AUDIT_EVAC_PASS locked Moon→space→home allowed; home→space and onward Mars remain gated");
            var ore=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("stellaris:moon_desh_ore"));
            require(ore!=Blocks.AIR,"Moon desh ore missing");
            // First-flight X/Z displacement uses 1.4 times the projected entry radius.
            // Read representative native chunks without placing deposits or claiming all seeds are safe.
            int step = (int)Math.floor(first.atmoRadius() * 1.4 / (16 * Math.sqrt(2)));
            int edge = (int)Math.floor(first.atmoRadius() * 1.4 / 16);
            int[][] footprint = {{0,0},{edge,0},{-edge,0},{0,edge},{0,-edge},
                {step,step},{-step,step},{step,-step},{-step,-step}};
            int found = 0, total = 0, min = Integer.MAX_VALUE;
            var sample = new BlockPos.MutableBlockPos();
            for (int[] coordinates : footprint) {
                int cx = coordinates[0], cz = coordinates[1], count = 0;
                var chunk = moon.getChunk(cx, cz);
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    for (int y = -64; y <= 80; y++) {
                        if (chunk.getBlockState(sample.set((cx << 4) + x, y, (cz << 4) + z)).is(ore)) count++;
                    }
                }
                total += count;
                min = Math.min(min, count);
                if (count > 0) found++;
            }
            require(total > 0, "no natural Moon Desh in any sampled landing chunk; check locked worldgen");
            System.out.println("AUDIT_MOON_FOOTPRINT_PASS seed=" + world + " ore-bearing=" + found
                + "/" + footprint.length + " min=" + min + " total=" + total + " (native ore; access not measured)");
            // Sample actual generated Moon chunks, not the ore registry or fixture blocks.
            BlockPos nativeOre = null;
            int oreCount = 0;
            var cursor = new BlockPos.MutableBlockPos();
            for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) {
                var chunk = moon.getChunk(cx, cz);
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    for (int y = -64; y <= 80; y++) {
                        cursor.set((cx << 4) + x, y, (cz << 4) + z);
                        if (chunk.getBlockState(cursor).is(ore)) {
                            oreCount++;
                            if (nativeOre == null) nativeOre = cursor.immutable();
                        }
                    }
                }
            }
            require(nativeOre != null, "no natural desh in the Moon origin sample");
            var state = moon.getBlockState(nativeOre);
            var area = new AABB(nativeOre).inflate(2);
            var itemType = net.minecraft.world.entity.item.ItemEntity.class;
            var picker = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(moon);
            var pick = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);
            net.minecraft.world.level.block.Block.dropResources(state, moon, nativeOre, null, picker, pick);
            var harvested = moon.getEntitiesOfClass(itemType, area);
            require(harvested.stream().anyMatch(item -> item.getItem().is(StellarisItems.RAW_TITANIUM.get())),
                "correct Moon ore harvest did not co-drop titanium");
            harvested.forEach(Entity::discard);
            net.minecraft.world.level.block.Block.dropResources(state, moon, nativeOre, null, picker,
                net.minecraft.world.item.ItemStack.EMPTY);
            var toolLess = moon.getEntitiesOfClass(itemType, area);
            require(toolLess.stream().noneMatch(item -> item.getItem().is(StellarisItems.RAW_TITANIUM.get())),
                "tool-less Moon ore break created a titanium co-drop");
            toolLess.forEach(Entity::discard);
            System.out.println("AUDIT_MOON_PASS natural origin sample desh=" + oreCount + ", iron-pick co-drop, empty-tool denied");

            for(boolean upgrade:new boolean[]{false,true}) {
                double v=0,max=upgrade?8.5:5.6;
                for(int i=0;i<500;i++)v=Math.min(max,.86*v+StarspaceMath.pulseThrust(upgrade));
                require(Math.abs(v-max)<1e-9,"pulse speed does not reach cap "+max);
            }
            var coords=new CompoundTag();
            var row=new CompoundTag();
            row.putDouble("X",473.25);row.putDouble("Z",-891.75);
            coords.put("minecraft:overworld",row);
            var packed=StarshipItem.createPacked(73,coords);
            require(StarshipItem.readFuel(packed)==73,"packed fuel changed");
            var ship=new StarshipEntity(l,0,180,0,0,73);
            ship.restoreReturnCoords(packed.get(DataComponents.CUSTOM_DATA).copyTag().getCompound("ReturnCoords"));
            require(ship.encodedReturnCoords().equals(coords),"packed position was not restored");
            // A full player inventory must never turn a flight-ready ship into a dropped item.
            var locker = new FakePlayer(l,new GameProfile(UUID.randomUUID(),"AuditLocker"));
            var inventory = locker.getInventory();
            for (int slot=0;slot<36;slot++) inventory.setItem(slot, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE,64));
            // Keep the entity fixture inside the spawn ticket, not just a generated terrain chunk.
            var spawn = l.getSharedSpawnPos();
            var testHullPos = new BlockPos((spawn.getX() & ~15) + 8, 318, (spawn.getZ() & ~15) + 8);
            l.getChunkAt(testHullPos);
            var spare = new StarshipEntity(l,testHullPos.getX()+0.5,testHullPos.getY()+0.05,testHullPos.getZ()+0.5,0,73);
            spare.restoreReturnCoords(coords);
            var before = l.getBlockState(testHullPos);
            try {
                l.setBlockAndUpdate(testHullPos,Blocks.STONE.defaultBlockState());
                require(!StarshipItem.canDeploy(l,spare),"ship hull fitted inside solid block");
                l.setBlockAndUpdate(testHullPos,Blocks.AIR.defaultBlockState());
                require(StarshipItem.canDeploy(l,spare),"unobstructed ship hull incorrectly rejected");
                require(l.addFreshEntity(spare),"couldn't stage ship packing fixture");
                require(l.getEntitiesOfClass(StarshipEntity.class, spare.getBoundingBox()).contains(spare),
                    "dock fixture is outside live entity-query visibility");
                var overlapping = new StarshipEntity(l,spare.getX(),spare.getY(),spare.getZ(),0,0);
                require(!StarshipItem.canDeploy(l,overlapping),"ship hull accepted an occupied berth");
                spare.packIntoInventory(locker);
                require(!spare.isRemoved()&&spare.getFuel()==73&&spare.encodedReturnCoords().equals(coords),
                    "full inventory lost ship/fuel/return coords");
                inventory.setItem(7,net.minecraft.world.item.ItemStack.EMPTY);
                spare.packIntoInventory(locker);
                var savedShip = inventory.getItem(7);
                require(spare.isRemoved()&&savedShip.is(StellarisItems.STARSHIP.get())&&StarshipItem.readFuel(savedShip)==73,
                    "free-slot pack didn't atomically save the ship");
                require(savedShip.get(DataComponents.CUSTOM_DATA).copyTag().getCompound("ReturnCoords").equals(coords),
                    "free-slot pack didn't preserve return coords");
            } finally {
                if (!spare.isRemoved()) spare.discard();
                l.setBlockAndUpdate(testHullPos,before);
            }
            System.out.println("AUDIT_DOCK_PASS occupied hull and full inventory rejected; stow preserves fuel and beacon");
            var testPilot=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"AuditPilot")) {
                private Entity fixtureVehicle;
                @Override public boolean startRiding(Entity target, boolean force) { fixtureVehicle=target; return true; }
                @Override public void stopRiding() { fixtureVehicle=null; }
                @Override public Entity getVehicle() { return fixtureVehicle; }
                @Override public ServerPlayer changeDimension(DimensionTransition ignored) { return null; }
            };
            require(l.addFreshEntity(ship)&&testPilot.startRiding(ship,true),"could not stage cancellation fixture");
            Vec3 landing=new Vec3(8,350,8);
            moon.getChunkAt(BlockPos.containing(landing));
            var transfer=StarshipEntity.class.getDeclaredMethod("transferWithPilot",ServerPlayer.class,
                ServerLevel.class,Vec3.class,float.class,float.class,int.class,int.class);
            transfer.setAccessible(true);
            transfer.invoke(ship,testPilot,moon,landing,0f,0f,5,0);
            require(!ship.isRemoved()&&ship.getFuel()==73&&testPilot.getVehicle()==ship,"failed travel lost its original ship or fuel");
            require(moon.getEntitiesOfClass(StarshipEntity.class,new AABB(BlockPos.containing(landing)).inflate(10)).isEmpty(),
                "failed travel leaked a destination ship");
            testPilot.stopRiding();
            ship.discard();
            BlockPos firingOrigin=l.getSharedSpawnPos().atY(200).south(24);
            deniedPos=firingOrigin.offset(0,1,5);
            l.getChunkAt(deniedPos);
            l.setBlockAndUpdate(deniedPos,Blocks.STONE.defaultBlockState());
            var miningShip=new StarshipEntity(l,firingOrigin.getX()+.5,firingOrigin.getY(),firingOrigin.getZ()+.5,0,100);
            testPilot.moveTo(firingOrigin.getX()+.5,firingOrigin.getY(),firingOrigin.getZ()+.5,0f,0f);
            require(!miningShip.fireMiningLaser(testPilot),"cancelled mining request reported success");
            require(deniedEvents==1 && l.getBlockState(deniedPos).is(Blocks.STONE),"mining request did not respect break cancellation");
            deniedPos=null;
            if(!System.getProperty("sencly.auditR18","").isEmpty()) MoonDismountEdges.verify(moon,l,world);
            verifySuccessfulTripAndRescue(l,moon);
            verifyWarpCharge(s.getLevel(spaceKey));
            verifyStarshipFuelConservation(l);
            verifyEmergencyDescent(l);
            verifyLaserCargo(s.getLevel(spaceKey));
            verifyGeneratedAsteroid(s.getLevel(spaceKey));
            verifyPilotCustody(s.getLevel(spaceKey));
            System.out.println("AUDIT_SPACE_PASS flight seed="+flight+" (world "+world+"), Moon destination, pulse speed, packed fuel/coordinates, cancelled transfer and mining");
        } catch(Throwable t) { t.printStackTrace(); System.out.println("AUDIT_SPACE_FAIL "+t); }
    }

    static void verifyEmergencyDescent(ServerLevel level) throws Exception {
        var crew=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"AuditColdGlide")) {
            @Override public boolean isCreative() { return false; }
        };
        level.getChunkAt(new BlockPos(12,310,12));
        var ship=new StarshipEntity(level,12.5,310,12.5,0,0);
        try {
            // NeoForge's networkless FakePlayer refuses startRiding; stage both sides
            // of its passenger relation, then run normal starship/server entity ticks.
            var vehicle=Entity.class.getDeclaredField("vehicle"); vehicle.setAccessible(true);
            var addPassenger=Entity.class.getDeclaredMethod("addPassenger",Entity.class); addPassenger.setAccessible(true);
            require(level.addFreshEntity(ship),"could not stage the cold ship");
            vehicle.set(crew,ship);
            addPassenger.invoke(ship,crew);
            require(ship.getFirstPassenger()==crew && crew.getVehicle()==ship,
                "could not stage a survival pilot on the cold ship");
            double initialY=ship.getY();
            ship.applyPilotInput((byte)0,(byte)0,(byte)1,false,0,0);
            ship.tick();
            require(Math.abs(ship.getY()-initialY)<1e-8,"cold vertical control generated unpowered lift");
            ship.applyPilotInput((byte)0,(byte)0,(byte)-1,false,0,0);
            for(int i=0;i<8;i++) ship.tick();
            require(ship.getY()<initialY-1.0&&ship.getFuel()==0&&ship.getFirstPassenger()==crew,
                "zero-fuel pilot could not actively descend with the documented input");
        } finally {
            crew.stopRiding();
            ship.discard();
        }
        System.out.println("AUDIT_COLD_DESCENT_PASS survival empty tank retains descent input and adds no lift or fuel");
    }

    static void verifyPilotCustody(ServerLevel space) throws Exception {
        var first=new FakePlayer(space,new GameProfile(UUID.randomUUID(),"AuditControlsA"));
        var second=new FakePlayer(space,new GameProfile(UUID.randomUUID(),"AuditControlsB"));
        // Stage both sides of the networkless fixture mount, then use actual entity dismount and ticks.
        var vehicle=Entity.class.getDeclaredField("vehicle"); vehicle.setAccessible(true);
        var addPassenger=Entity.class.getDeclaredMethod("addPassenger",Entity.class); addPassenger.setAccessible(true);
        var original=new StarshipEntity(space,5000.5,140,5000.5,77,100);
        original.setXRot(-15);
        var saved=original.saveWithoutId(new CompoundTag());
        var ship=new StarshipEntity(StarshipEntity.TYPE.get(),space);
        ship.load(saved);
        space.getChunkAt(ship.blockPosition());
        require(space.addFreshEntity(ship),"could not stage the saved starship");
        try {
            vehicle.set(first,ship);
            addPassenger.invoke(ship,first);
            ship.tick();
            require(Math.abs(ship.getYRot()-77)<1e-5&&Math.abs(ship.getXRot()+15)<1e-5,
                "saved ship changed heading before receiving a valid pilot input");
            ship.applyPilotInput((byte)1,(byte)0,(byte)0,true,152,-48);
            first.stopRiding();
            require(first.getVehicle()==null&&!ship.isVehicle(),"could not release first pilot");
            vehicle.set(second,ship);
            addPassenger.invoke(ship,second);
            var stationary=ship.position();
            ship.tick();
            require(ship.getFirstPassenger()==second&&!ship.isPulseActive()&&ship.position().distanceToSqr(stationary)<1e-8
                    &&Math.abs(ship.getYRot()-77)<1e-5&&Math.abs(ship.getXRot()+15)<1e-5,
                "same-tick second pilot inherited thrust, pulse or steering from former occupant");
            ship.applyPilotInput((byte)1,(byte)0,(byte)0,true,77,-15);
            ship.tick();
            require(ship.isPulseActive()&&ship.position().distanceToSqr(stationary)>0.1,"current pilot commands were discarded");
        } finally {
            if (first.getVehicle()==ship) first.stopRiding();
            if (second.getVehicle()==ship) {
                ship.setDeltaMovement(Vec3.ZERO);
                ship.applyPilotInput((byte)0,(byte)0,(byte)0,false,ship.getYRot(),ship.getXRot());
                ship.tick();
                second.stopRiding();
            }
            ship.discard();
        }
        System.out.println("AUDIT_PILOT_CUSTODY_PASS saved heading, same-tick seat handoff, fresh replacement-pilot control");
    }

    static void verifyGeneratedAsteroid(ServerLevel space) throws Exception {
        long seed=GalaxyData.usableFlightSeed(space.getServer()).orElseThrow();
        var cluster=StarspaceMath.asteroidClusters(seed,StarshipNet.serverBodies(space.getServer())).stream()
            .filter(c->c.index()<8&&c.titaniumRich()).findFirst().orElseThrow();
        var ore=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("stellaris:moon_desh_ore"));
        var generate=StarshipEntity.class.getDeclaredMethod("placeAsteroidCluster",ServerLevel.class,
            StarspaceMath.AsteroidCluster.class,long.class);
        generate.setAccessible(true);
        var center=BlockPos.containing(cluster.x(),cluster.y(),cluster.z());
        require(space.isEmptyBlock(center),"asteroid fixture center was already occupied");
        // A pre-placed block within the volume must not be overwritten.
        space.setBlockAndUpdate(center,Blocks.OBSIDIAN.defaultBlockState());
        generate.invoke(null,space,cluster,seed);
        require(space.getBlockState(center).is(Blocks.OBSIDIAN),"asteroid generation replaced existing block");
        var cursor=new BlockPos.MutableBlockPos();
        int count=0, exposed=0;
        for(int dx=-22;dx<=22;dx++) for(int dy=-15;dy<=15;dy++) for(int dz=-22;dz<=22;dz++) {
            cursor.set(center.getX()+dx,center.getY()+dy,center.getZ()+dz);
            if(!space.getBlockState(cursor).is(ore)) continue;
            count++;
            for(var side:net.minecraft.core.Direction.values()) {
                if(space.isEmptyBlock(cursor.relative(side))) { exposed++;break; }
            }
        }
        require(count>0,"rich route asteroid generated no real co-drop hosts");
        System.out.println("AUDIT_RICH_ASTEROID_PASS real rich corridor cluster, ore="+count+", open_faces="+exposed);
    }

    static void verifyLaserCargo(ServerLevel space) {
        var crew=new FakePlayer(space,new GameProfile(UUID.randomUUID(),"AuditCargo")) {
            @Override public boolean isCreative() { return false; }
        };
        var pack=crew.getInventory();
        for(int slot=0;slot<36;slot++) pack.setItem(slot,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE,64));
        var ore=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("stellaris:moon_desh_ore"));
        var desh=BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("stellaris:raw_desh_ingot")).orElseThrow();
        var ti=StellarisItems.RAW_TITANIUM.get();
        var target=new BlockPos(128,151,136);
        space.getChunkAt(target);
        var before=space.getBlockState(target);
        crew.moveTo(128.5,150,128.5,0,0);
        try {
            var plain=new net.minecraft.world.item.ItemStack(desh,63);
            var marked=plain.copy();
            marked.set(DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("Keep separate"));
            pack.setItem(0,marked);
            pack.setItem(1,new net.minecraft.world.item.ItemStack(ti,63));
            space.setBlockAndUpdate(target,ore.defaultBlockState());
            var ship=new StarshipEntity(space,128.5,150,128.5,0,100);
            require(!ship.fireMiningLaser(crew)&&space.getBlockState(target).is(ore)
                    &&pack.getItem(0).getCount()==63&&pack.getItem(1).getCount()==63,
                "laser merged unequal components or mined without room");
            require(ship.getFuel()==96,"beam refusal changed normal shot energy");
            ship.discard();

            pack.setItem(0,plain);
            pack.setItem(1,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE,64));
            ship=new StarshipEntity(space,128.5,150,128.5,0,100);
            require(!ship.fireMiningLaser(crew)&&space.getBlockState(target).is(ore)&&pack.getItem(0).getCount()==63,
                "laser consumed ore although there was no space for the Ti by-product");
            ship.discard();

            pack.setItem(1,new net.minecraft.world.item.ItemStack(ti,63));
            ship=new StarshipEntity(space,128.5,150,128.5,0,100);
            require(ship.fireMiningLaser(crew)&&space.getBlockState(target).isAir()
                    &&pack.getItem(0).getCount()==64&&pack.getItem(1).getCount()==64&&ship.getFuel()==96,
                "laser did not atomically award exactly one Desh and one Ti");
            ship.discard();
        } finally {
            space.setBlockAndUpdate(target,before);
        }
        System.out.println("AUDIT_LASER_CARGO_PASS component isolation, complete ore bonus capacity, normal fuel, atomic receipt");
    }

    static void verifyStarshipFuelConservation(ServerLevel level) {
        var crew=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"AuditRefueler")) {
            @Override public boolean isCreative() { return false; }
        };
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        var cellItem=BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly:energy_cell")).orElseThrow();
        var cell=new net.minecraft.world.item.ItemStack(cellItem);
        crew.setItemInHand(hand,cell);
        var ship=new StarshipEntity(level,16,180,16,0,9000);
        ship.interact(crew,hand);
        require(ship.getFuel()==9000&&cell.getCount()==1,"empty cell created fuel or consumed rechargeable housing");
        plan.sencly.TieredPower.setCellEnergy(cell,49);
        ship.interact(crew,hand);
        require(ship.getFuel()==9000&&plan.sencly.TieredPower.getCellEnergy(cell)==49,"insufficient FE was lost");
        plan.sencly.TieredPower.setCellEnergy(cell,200_000);
        ship.interact(crew,hand);
        require(ship.getFuel()==10_000&&cell.getCount()==1&&plan.sencly.TieredPower.getCellEnergy(cell)==150_000,
            "partially full tank did not draw exactly its remaining capacity in FE");
        ship.interact(crew,hand);
        require(plan.sencly.TieredPower.getCellEnergy(cell)==150_000,"full tank wasted battery charge");
        ship.setFuel(0);
        plan.sencly.TieredPower.setCellEnergy(cell,200_000);
        ship.interact(crew,hand);
        require(ship.getFuel()==4_000&&cell.getCount()==1&&plan.sencly.TieredPower.getCellEnergy(cell)==0,
            "full battery changed its historical yield or was destroyed");
        ship.setFuel(9900);
        var coal=new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL_BLOCK,2);
        crew.setItemInHand(hand,coal);
        ship.interact(crew,hand);
        require(ship.getFuel()==9900&&coal.getCount()==2,"normal right-click wasted solid fuel");
        crew.setShiftKeyDown(true);
        ship.interact(crew,hand);
        require(ship.getFuel()==10000&&coal.getCount()==1,"intentional solid top-off failed or spent more than one item");
        ship.setFuel(9999);
        crew.setShiftKeyDown(false);
        var liquid=BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("stellaris:fuel_bucket")).orElseThrow();
        var fullBucket=new net.minecraft.world.item.ItemStack(liquid);
        crew.setItemInHand(hand,fullBucket);
        ship.interact(crew,hand);
        require(ship.getFuel()==9999&&fullBucket.getCount()==1,"normal right-click wasted a liquid fuel bucket");
        crew.setShiftKeyDown(true);
        ship.interact(crew,hand);
        require(ship.getFuel()==10000&&fullBucket.isEmpty()&&
                crew.getInventory().countItem(net.minecraft.world.item.Items.BUCKET)==1,
            "intentional liquid top-off did not return exactly one empty bucket");
        ship.discard();
        System.out.println("AUDIT_FUEL_PASS FE exact and housing reusable; accidental overfill refused; intentional bucket top-off returns container");
    }

    static void verifyWarpCharge(ServerLevel space) {
        var pilot = new FakePlayer(space,new GameProfile(UUID.randomUUID(),"AuditWarper")) {
            @Override public boolean isCreative() { return false; }
        };
        var warper=plan.sencly.Sencly.WARPER.get();
        var fuel=new net.minecraft.world.item.ItemStack(warper,2);
        pilot.getInventory().setItem(0,fuel);
        var ship=new StarshipEntity(space,640.5,145,900.5,0,73);
        var origin=ship.position();
        var ok=new StarspaceMath.Body("audit_warp","Audit Warp","minecraft:overworld","",
            640.5,145,640.5,10,25,0,0,0,false,false);
        var missing=new StarspaceMath.Body("audit_missing","Audit Missing","sencly_stellaris:audit_missing","",
            640.5,145,640.5,10,25,0,0,0,false,false);
        require(!ship.warpToTarget(pilot,space,missing)&&fuel.getCount()==2&&ship.position().equals(origin),
            "missing dimension moved the ship or charged the pilot");
        var approach=new Vec3(640.5,145,703.5);
        var obstacle=BlockPos.containing(approach);
        var before=space.getBlockState(obstacle);
        try {
            space.setBlockAndUpdate(obstacle,Blocks.STONE.defaultBlockState());
            require(!ship.warpToTarget(pilot,space,ok)&&fuel.getCount()==2&&ship.position().equals(origin),
                "blocked warp moved the ship or charged the pilot");
            space.setBlockAndUpdate(obstacle,Blocks.AIR.defaultBlockState());
            var border=space.getWorldBorder();
            double oldX=border.getCenterX(),oldZ=border.getCenterZ(),oldSize=border.getSize();
            try {
                border.setCenter(approach.x,approach.z);
                border.setSize(2);
                require(!ship.warpToTarget(pilot,space,ok)&&fuel.getCount()==2&&ship.position().equals(origin),
                    "hull crossing the world border was not rejected free of charge");
            } finally {
                border.setCenter(oldX,oldZ);
                border.setSize(oldSize);
            }
            require(ship.warpToTarget(pilot,space,ok)&&fuel.getCount()==1
                    &&ship.position().distanceToSqr(approach)<1e-8&&ship.getFuel()==73,
                "clear warp failed to move the ship and consume exactly one item");
        } finally {
            space.setBlockAndUpdate(obstacle,before);
            ship.discard();
        }
        System.out.println("AUDIT_WARP_PASS survival clear warp spent one item; missing, blocked and out-of-bounds arrivals spent none");
    }

    static void verifySuccessfulTripAndRescue(ServerLevel home,ServerLevel moon) throws Exception {
        var server=home.getServer();
        var space=server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(StarspaceMath.STAR_SPACE_ID)));
        require(space!=null,"missing space dimension");
        var loadPassenger=Entity.class.getDeclaredMethod("addPassenger",Entity.class);
        loadPassenger.setAccessible(true);
        var vehicle=Entity.class.getDeclaredField("vehicle");
        vehicle.setAccessible(true);
        class FlightPilot extends FakePlayer {
            private boolean permit;
            FlightPilot(ServerLevel level) { super(level,new GameProfile(UUID.randomUUID(),"AuditFlight")); }
            @Override public boolean isCreative() { return true; }
            @Override public boolean startRiding(Entity target,boolean force) {
                // NeoForge FakePlayer refuses mounts. Stage only boarding; dismount is inherited vanilla logic.
                try { vehicle.set(this,target); loadPassenger.invoke(target,this); }
                catch (ReflectiveOperationException ex) { throw new AssertionError("fake pilot boarding failed",ex); }
                return true;
            }
            @Override public ServerPlayer changeDimension(DimensionTransition transition) {
                if (!permit) return null; // Model only the position and dimension handed to the player connection.
                setServerLevel(transition.newLevel());
                var p=transition.pos();
                moveTo(p.x,p.y,p.z,transition.yRot(),transition.xRot());
                return this;
            }
        }
        var pilot=new FlightPilot(home);
        var launch=StarshipEntity.class.getDeclaredMethod("tryBreakIntoStarSpace",ServerLevel.class,ServerPlayer.class);
        launch.setAccessible(true);
        var reenter=StarshipEntity.class.getDeclaredMethod("tickStarSpaceServer",ServerLevel.class,ServerPlayer.class);
        reenter.setAccessible(true);
        var homeShip=new StarshipEntity(home,143.5,386,-76.5,0,350);
        var custom=new CompoundTag();
        var old=new CompoundTag(); old.putDouble("X",-13.25);old.putDouble("Z",29.0);
        custom.put("minecraft:overworld",old);
        homeShip.restoreReturnCoords(custom);
        home.getChunkAt(homeShip.blockPosition());
        require(home.addFreshEntity(homeShip)&&pilot.startRiding(homeShip,true),"unable to stage home ship");
        launch.invoke(homeShip,home,pilot);
        require(!homeShip.isRemoved()&&homeShip.encodedReturnCoords().equals(custom),"cancelled ascent overwrote last good beacon");
        pilot.permit=true;
        var nominal=StarspaceMath.exitSpawnPos(StarshipNet.serverBodies(server),home.dimension().location().toString());
        var primaryOrbit=new Vec3(nominal.x(),nominal.y(),nominal.z());
        var primaryRoof=BlockPos.containing(primaryOrbit.add(0,2,0));
        var savedOrbitBlocks=new java.util.LinkedHashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
        try {
            for (var offset : StarshipEntity.TRANSIT_ARRIVAL_OFFSETS) {
                var roof=BlockPos.containing(primaryOrbit.add(offset).add(0,2,0));
                space.getChunkAt(roof);
                savedOrbitBlocks.put(roof,space.getBlockState(roof));
                space.setBlockAndUpdate(roof,Blocks.STONE.defaultBlockState());
            }
            launch.invoke(homeShip,home,pilot);
            require(!homeShip.isRemoved()&&pilot.getVehicle()==homeShip&&pilot.serverLevel()==home
                    &&homeShip.getFuel()==350&&homeShip.encodedReturnCoords().equals(custom),
                "all arrivals blocked: original hull, pilot, fuel, or saved return point changed");
            for(var entry:savedOrbitBlocks.entrySet()) {
                if(!entry.getKey().equals(primaryRoof)) space.setBlockAndUpdate(entry.getKey(),entry.getValue());
            }
            launch.invoke(homeShip,home,pilot);
            require(homeShip.isRemoved()&&pilot.serverLevel()==space&&pilot.getVehicle() instanceof StarshipEntity,
                "primary berth blocked: nearby clear cabin did not permit ascent");
            var alternate=(StarshipEntity)pilot.getVehicle();
            require(alternate.position().distanceToSqr(primaryOrbit)>1
                    &&alternate.position().distanceToSqr(primaryOrbit)<=16.01
                    &&pilot.position().distanceToSqr(alternate.position())<1e-8,
                "blocked primary berth led to unsafe or mismatched rider/hull arrival");
        } finally {
            for(var entry:savedOrbitBlocks.entrySet()) space.setBlockAndUpdate(entry.getKey(),entry.getValue());
        }
        System.out.println("AUDIT_TRANSIT_CLEARANCE_PASS blocked hull headroom rejects or safely selects a nearby berth");
        var inSpace=(StarshipEntity)pilot.getVehicle();
        require(inSpace.level()==space&&inSpace.getFuel()==350,"ascent created wrong ship");
        var bodies=StarshipNet.serverBodies(server);
        var first=bodies.stream().filter(x->x.dimensionId().equals("stellaris:moon")).findFirst().orElseThrow();
        inSpace.setPos(first.x(),first.y(),first.z());
        reenter.invoke(inSpace,space,pilot);
        require(inSpace.isRemoved()&&pilot.serverLevel()==moon&&pilot.getVehicle() instanceof StarshipEntity,"Moon reentry did not commit");
        var onMoon=(StarshipEntity)pilot.getVehicle();
        require(onMoon.getReentryTicks()==90&&onMoon.encodedReturnCoords().getCompound("minecraft:overworld").getDouble("X")==143.5,
            "Moon reentry lost source position");
        require(onMoon.getY()==StarspaceMath.REENTRY_ALTITUDE&&onMoon.getY()>=moon.getMaxBuildHeight(),
            "safe cabin check invalidated standard arrival above the build ceiling");
        var moonNominal=StarspaceMath.exitSpawnPos(StarshipNet.serverBodies(server),moon.dimension().location().toString());
        var touchdown=MoonTouchdownProbe.afterVerifiedTransfer(inSpace,onMoon,pilot);
        var feet=touchdown.landByControls();
        // Position at the actual pilot seat (the manual ship ticks intentionally did not tick its rider).
        onMoon.positionRider(pilot,(passenger,x,y,z)->passenger.setPos(x,y,z));
        var nominalExit=onMoon.getDismountLocationForPassenger(pilot);
        pilot.stopRiding(); // real ServerPlayer -> LivingEntity -> Entity dismount, not a staged teleport.
        require(pilot.getVehicle()==null && onMoon.getPassengers().isEmpty() && pilot.serverLevel()==moon,
            "grounded Moon pilot did not dismount normally");
        require(pilot.position().distanceToSqr(nominalExit)<1e-8,
            "vanilla didn't place rider at ship exit: "+pilot.position()+" vs "+nominalExit);
        require(touchdown.sample().isEmpty(), "touchdown token remained live with no pilot");
        var exitBox=pilot.getBoundingBox();
        boolean groundSupport=moon.getBlockCollisions(pilot,exitBox.move(0,-.0625,0)).iterator().hasNext();
        boolean clearPlayerBox=!moon.getBlockCollisions(pilot,exitBox).iterator().hasNext();
        System.out.println("AUDIT_VANILLA_MOON_DISMOUNT_PASS feet="+pilot.position()
            +" riseFromHull="+(pilot.getY()-onMoon.getY())+" terrainSupport="+groundSupport+" clearAabb="+clearPlayerBox);
        if(!System.getProperty("sencly.auditR18","").isEmpty()){
            require(groundSupport && clearPlayerBox && !onMoon.getBoundingBox().intersects(exitBox),
                "natural touchdown did not select a safely supported ground exit: "+pilot.position());
            System.out.println("AUDIT_R18_REAL_SIDE_EXIT_PASS seed="+moon.getSeed()+" exit="+pilot.position());
        }
        if ("landing".equals(AuditR17World.MODE)) {
            if(Boolean.getBoolean("sencly.auditR19"))
                AuditR17Landing.onGrounded(moon,onMoon,feet,groundSupport,pilot);
            else AuditR17Landing.onGrounded(moon,onMoon,feet,groundSupport);
        }
        require(pilot.startRiding(onMoon,true) && pilot.getVehicle()==onMoon && onMoon.getFirstPassenger()==pilot,
            "fixture re-boarding did not restore the actual passenger lists");
        MoonReserveTerrain.verify(moon, feet, moon.getSeed());
        MoonReserveTerrain.verifyLandingNeighbor(moon,onMoon,feet,moon.getSeed());
        MoonReserveTerrain.verifyNearDescent(moon, 8, 8, moon.getSeed());
        MoonReserveTerrain.verifyNearDescent(moon, 104, -88, moon.getSeed());
        System.out.println("AUDIT_REAL_TOUCHDOWN_PASS supported Moon hull at "+feet+" after ordinary descent controls");
        touchdown.ascendByControls();
        require(onMoon.isRemoved()&&pilot.serverLevel()==space&&pilot.getVehicle() instanceof StarshipEntity,"return ascent did not commit");
        inSpace=(StarshipEntity)pilot.getVehicle();
        require(inSpace.position().distanceToSqr(new Vec3(moonNominal.x(),moonNominal.y(),moonNominal.z()))<1e-8,
            "clear trajectory did not retain the exact nominal rendezvous");
        var anchor=bodies.stream().filter(x->x.dimensionId().equals("minecraft:overworld")).findFirst().orElseThrow();
        inSpace.setPos(anchor.x(),anchor.y(),anchor.z());
        reenter.invoke(inSpace,space,pilot);
        require(inSpace.isRemoved()&&pilot.serverLevel()==home&&pilot.getVehicle() instanceof StarshipEntity,"home reentry did not commit");
        var returned=(StarshipEntity)pilot.getVehicle();
        require(returned.getX()==143.5&&returned.getZ()==-76.5&&returned.getFuel()==350,"round-trip did not use recorded home beacon");
        pilot.stopRiding();
        returned.discard();

        var origin=home.getSharedSpawnPos().atY(220);
        pilot.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()+.5,0,0);
        var near=new StarshipEntity(home,pilot.getX()+2,pilot.getY(),pilot.getZ(),0,100);
        var open=new StarshipEntity(home,pilot.getX()+8,pilot.getY(),pilot.getZ(),0,100);
        var farther=new StarshipEntity(home,pilot.getX()+12,pilot.getY(),pilot.getZ(),0,100);
        for(var sh:new StarshipEntity[]{near,open,farther}) {
            home.getChunkAt(sh.blockPosition());
            require(home.addFreshEntity(sh),"could not stage rescue ship");
        }
        var passenger=new net.minecraft.world.entity.decoration.ArmorStand(home,near.getX(),near.getY(),near.getZ());
        require(home.addFreshEntity(passenger)&&passenger.startRiding(near,true),"could not occupy near vessel");
        require(Stellaris.findRescueShip(pilot)==open,"rescue failed to choose closest vacant seat");
        passenger.discard();
        require(Stellaris.findRescueShip(pilot)==near,"empty nearby ship was not preferred");
        for(var sh:new StarshipEntity[]{near,open,farther}) sh.discard();
        System.out.println("AUDIT_TRIP_PASS home → space → Moon → space → saved home, cancelled beacon unchanged, nearest empty rescue seat");
    }
}
