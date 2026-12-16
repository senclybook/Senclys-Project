package plan.sencly.stellaris;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Runs separately from the healthy flight probe, in a newly staged disposable world only. */
@EventBusSubscriber(modid="sencly_stellaris")
public final class AuditR22ChartProbe {
    @SubscribeEvent public static void start(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.auditR22Chart")) return;
        try {
            var server=event.getServer();
            var home=server.overworld();
            long worldSeed=home.getSeed();
            long storedSeed=762318859125L;
            var identity=new ByteArrayOutputStream();
            StarterGalaxy.Identity.fresh(worldSeed).write(new DataOutputStream(identity));
            var valid=new CompoundTag();
            valid.putByteArray("Identity",identity.toByteArray());
            require(GalaxyData.decode(valid,worldSeed).save(new CompoundTag(),home.registryAccess()).getLong("FlightSeed")==worldSeed,
                "legacy missing field did not preserve raw world seed");
            valid.putLong("FlightSeed",storedSeed);
            require(GalaxyData.decode(valid,worldSeed).save(new CompoundTag(),home.registryAccess()).getLong("FlightSeed")==storedSeed,
                "well-typed saved long was not preserved");
            require(StarshipNet.bodiesFromSync(new StarshipNet.SystemSync(storedSeed,"audit",0)).size()==6 &&
                StarshipNet.bodiesFromSync(new StarshipNet.SystemSync(0,"",0)).isEmpty(),
                "valid and invalid wire payloads did not produce appropriate client body lists");

            var invalid=valid.copy(); invalid.putString("FlightSeed",Long.toString(storedSeed));
            var file=server.getWorldPath(LevelResource.ROOT).resolve("data/sencly_stellaris.dat");
            Files.createDirectories(file.getParent());
            require(!Files.exists(file),"test refused to replace existing identity file");
            var enclosing=new CompoundTag();
            enclosing.put("data",invalid);
            enclosing.putInt("DataVersion",3955);
            NbtIo.writeCompressed(enclosing,file);
            var before=Files.readAllBytes(file);
            var fixtureHash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(before));
            System.out.println("AUDIT_R22_CHART_DISK_BEFORE "+fixtureHash);
            require(GalaxyData.usableFlightSeed(server).isEmpty() && StarshipNet.serverBodies(server).isEmpty(),
                "corrupt field remapped the chart");

            var s=server.getLevel(StarshipEntity.STAR_SPACE_KEY);
            var moon=server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse("stellaris:moon")));
            require(s!=null && moon!=null,"disposable test needs installed locked dimensions");
            var arming=Entity.class.getDeclaredField("vehicle"); arming.setAccessible(true);
            var boarding=Entity.class.getDeclaredMethod("addPassenger",Entity.class); boarding.setAccessible(true);
            class Pilot extends FakePlayer {
                Pilot(ServerLevel l) {super(l,new GameProfile(UUID.randomUUID(),"AuditCorruptChart"));}
                @Override public boolean isCreative(){return true;}
                @Override public boolean startRiding(Entity e,boolean force){
                    try{arming.set(this,e);boarding.invoke(e,this);return true;}
                    catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
                }
                @Override public ServerPlayer changeDimension(DimensionTransition t){
                    setServerLevel(t.newLevel());var pos=t.pos();moveTo(pos.x,pos.y,pos.z,t.yRot(),t.xRot());return this;
                }
            }
            var depart=StarshipEntity.class.getDeclaredMethod("tryBreakIntoStarSpace",ServerLevel.class,ServerPlayer.class);
            depart.setAccessible(true);
            var reenter=StarshipEntity.class.getDeclaredMethod("tickStarSpaceServer",ServerLevel.class,ServerPlayer.class);
            reenter.setAccessible(true);

            var pilot=new Pilot(home);
            var homeShip=new StarshipEntity(home,104.5,386,72.5,0,37);
            home.getChunkAt(homeShip.blockPosition());
            require(home.addFreshEntity(homeShip)&&pilot.startRiding(homeShip,true),"test could not stage home hull");
            depart.invoke(homeShip,home,pilot);
            var commands=server.getCommands().getDispatcher();
            require(pilot.getVehicle()==homeShip&&!homeShip.isRemoved()&&homeShip.getFuel()==37 &&
                    commands.execute("sencly_stellaris return",pilot.createCommandSourceStack())==0,
                "corrupt chart allowed launch or home recovery");
            pilot.stopRiding();homeShip.discard();

            for (ServerLevel from:new ServerLevel[]{moon,s}) {
                pilot.setServerLevel(from);
                var ship=new StarshipEntity(from,1.5,140,8.5,0,37);
                var saved=new CompoundTag();var coords=new CompoundTag();
                coords.putDouble("X",104.5); coords.putDouble("Z",72.5);
                saved.put("minecraft:overworld",coords);ship.restoreReturnCoords(saved);
                from.getChunkAt(ship.blockPosition());
                require(from.addFreshEntity(ship)&&pilot.startRiding(ship,true),"couldn't stage stranded fixture");
                if (from==s) {
                    reenter.invoke(ship,s,pilot);
                    pilot.getInventory().setItem(0,new net.minecraft.world.item.ItemStack(plan.sencly.Sencly.WARPER.get()));
                    require(!ship.hyperdriveWarp(pilot) && pilot.getInventory().getItem(0).getCount()==1 &&
                        pilot.getVehicle()==ship && !ship.isRemoved(),"invalid chart accepted warp or reentry");
                }
                var border=home.getWorldBorder();
                double oldX=border.getCenterX(),oldZ=border.getCenterZ(),oldSize=border.getSize();
                try {
                    border.setCenter(400,400);border.setSize(1);
                    int denied=commands.execute("sencly_stellaris return",pilot.createCommandSourceStack());
                    require(denied==0 && pilot.getVehicle()==ship && !ship.isRemoved() && ship.getFuel()==37
                        && saved.equals(ship.encodedReturnCoords()), "narrow border: command="+denied+" keptRider="+
                            (pilot.getVehicle()==ship)+" removed="+ship.isRemoved()+" fuel="+ship.getFuel()
                            +" beacon="+ship.encodedReturnCoords());
                    System.out.println("AUDIT_R22_CHART_BLOCKED_PASS source="+from.dimension().location());
                } finally {border.setCenter(oldX,oldZ);border.setSize(oldSize);}
                require(commands.execute("sencly_stellaris return",pilot.createCommandSourceStack())==1 &&
                    ship.isRemoved()&&pilot.serverLevel()==home &&
                    pilot.getVehicle() instanceof StarshipEntity arrived && arrived.getFuel()==37 &&
                    arrived.getX()==104.5 && arrived.getZ()==72.5,"stranded pilot couldn't recover ship/fuel/beacon");
                var arrived=(StarshipEntity)pilot.getVehicle();
                pilot.stopRiding();arrived.discard();
            }
            require(java.util.Arrays.equals(before,Files.readAllBytes(file)),"malformed NBT was modified");
            System.out.println("AUDIT_R22_CHART_PASS legacy and valid retain seeds; invalid disables chart; Moon/orbit mounted rescue preserved ship, fuel, and beacon");
        } catch(Throwable fail) {
            fail.printStackTrace(); System.out.println("AUDIT_R22_CHART_FAIL "+fail);
        }
    }
    private static void require(boolean yes,String why){if(!yes)throw new AssertionError(why);}
}
