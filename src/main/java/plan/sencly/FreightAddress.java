package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/** A new controller at the same coordinates cannot silently inherit a shipment. */
record FreightAddress(String world, long pos, UUID seal, UUID team){
    static FreightAddress of(BlockEntity be,UUID owner){
        var data=be.getPersistentData();
        if(!data.hasUUID("PortSeal")){data.putUUID("PortSeal",UUID.randomUUID());be.setChanged();}
        return new FreightAddress(be.getLevel().dimension().location().toString(),
            be.getBlockPos().asLong(),data.getUUID("PortSeal"),owner);
    }
    BlockPos block(){return BlockPos.of(pos);}
    double distance(FreightAddress to){
        return world.equals(to.world)?Math.sqrt(block().distSqr(to.block())):0;
    }
    ServerLevel level(MinecraftServer s){
        return s.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(world)));
    }
    boolean active(MinecraftServer s){
        var l=level(s);
        return l!=null&&l.hasChunkAt(block())&&l.shouldTickBlocksAt(ChunkPos.asLong(block()));
    }
    BlockEntity resolve(MinecraftServer s){
        if(!active(s))return null;
        var be=level(s).getBlockEntity(block());
        if(be==null||be.isRemoved()||!be.getPersistentData().hasUUID("PortSeal")
                ||!seal.equals(be.getPersistentData().getUUID("PortSeal")))return null;
        return be instanceof LogisticsTower.TowerBE tower&&team.equals(tower.factoryTeam())
            ||be instanceof Warehouse.Stock stock&&team.equals(stock.owner())?be:null;
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putString("World",world);t.putLong("Position",pos);t.putUUID("Seal",seal);t.putUUID("Team",team);
        return t;
    }
    static FreightAddress load(CompoundTag t){
        String w=t.getString("World");
        if(ResourceLocation.tryParse(w)==null||!t.hasUUID("Team")||!t.hasUUID("Seal")||!t.contains("Position"))return null;
        return new FreightAddress(w,t.getLong("Position"),t.getUUID("Seal"),t.getUUID("Team"));
    }
    String label(MinecraftServer s){
        var atlas=WorldAtlas.get(s);
        String sector=atlas==null?world:atlas.find(world).map(SectorAtlas.Planet::code).orElse(world);
        return sector+" · "+block().toShortString();
    }
}
