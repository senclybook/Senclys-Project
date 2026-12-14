/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.HolderLookup$Provider
 *  net.minecraft.core.particles.ParticleOptions
 *  net.minecraft.core.particles.ParticleTypes
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.Difficulty
 *  net.minecraft.world.level.block.Blocks
 *  net.minecraft.world.level.block.entity.BarrelBlockEntity
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.saveddata.SavedData
 *  net.minecraft.world.level.saveddata.SavedData$Factory
 */
package plan.sencly;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import plan.sencly.Production;
import plan.sencly.Raid;
import plan.sencly.Sencly;

final class Route
extends SavedData {
    static final SavedData.Factory<Route> FACTORY = new SavedData.Factory(Route::new, Route::load);
    final Set<UUID> enrolled = new HashSet<UUID>();
    BlockPos home;
    BlockPos front;
    int wins;
    Production production = Production.STANDARD;
    Raid active;

    Route() {
    }

    static Route get(ServerLevel serverLevel) {
        return (Route)serverLevel.getDataStorage().computeIfAbsent(FACTORY, "sencly_route");
    }

    static Route load(CompoundTag compoundTag, HolderLookup.Provider provider) {
        Route route = new Route();
        route.production = Production.load(compoundTag);
        if (compoundTag.contains("home")) {
            route.home = BlockPos.of((long)compoundTag.getLong("home"));
        }
        if (compoundTag.contains("front")) {
            route.front = BlockPos.of((long)compoundTag.getLong("front"));
        }
        route.wins = compoundTag.getInt("wins");
        for (String string : compoundTag.getCompound("players").getAllKeys()) {
            route.enrolled.add(UUID.fromString(string));
        }
        return route;
    }

    public CompoundTag save(CompoundTag compoundTag, HolderLookup.Provider provider) {
        this.production.save(compoundTag);
        if (this.home != null) {
            compoundTag.putLong("home", this.home.asLong());
        }
        if (this.front != null) {
            compoundTag.putLong("front", this.front.asLong());
        }
        compoundTag.putInt("wins", this.wins);
        CompoundTag compoundTag2 = new CompoundTag();
        for (UUID uUID : this.enrolled) {
            compoundTag2.putBoolean(uUID.toString(), true);
        }
        compoundTag.put("players", (Tag)compoundTag2);
        return compoundTag;
    }

    String status() {
        String string;
        String string2 = string = this.home == null ? "\u7528\u8c03\u5ea6\u5668\u53f3\u952e\u6728\u6876\u8bbe\u7acb\u6bcd\u6e2f" : "\u6bcd\u6e2f " + this.home.toShortString();
        Object object = this.front == null ? (this.home == null ? "" : "  /  \u5728\u6c34\u5e73\u8ddd\u79bb 48\uff5e80 \u683c\u5904\u9009\u524d\u54e8") : "  /  \u524d\u54e8 " + this.front.toShortString();
        return string + (String)object + "  /  \u80dc\u573a " + this.wins + (this.active == null ? "" : "  /  \u9632\u5b88\u4e2d");
    }

    void interact(ServerPlayer serverPlayer, BlockPos blockPos, boolean bl) {
        ServerLevel serverLevel = serverPlayer.serverLevel();
        boolean bl2 = blockPos.equals((Object)this.home);
        boolean bl3 = blockPos.equals((Object)this.front);
        if (this.active != null) {
            if (bl && (bl3 || bl2)) {
                this.active.finish(serverLevel, this, "\u9632\u5b88\u5df2\u4e2d\u6b62\u3002", false);
            } else {
                Sencly.tell(serverPlayer, this.status());
            }
            return;
        }
        if (bl) {
            if (!bl2 && !bl3) {
                Sencly.tell(serverPlayer, "\u4ec5\u53ef\u89e3\u9664\u5df2\u7ed1\u5b9a\u7684\u7ad9\u70b9\u3002");
                return;
            }
            if (bl2) {
                this.home = null;
            }
            this.front = null;
            this.setDirty();
            Sencly.tell(serverPlayer, bl2 ? "\u822a\u7ebf\u5df2\u89e3\u9664\uff0c\u6728\u6876\u548c\u5e93\u5b58\u4fdd\u7559\u3002" : "\u524d\u54e8\u5df2\u89e3\u9664\uff0c\u53ef\u6362\u5740\u91cd\u5efa\u3002");
        } else if (this.home == null) {
            this.home = blockPos;
            this.setDirty();
            Sencly.tell(serverPlayer, "\u6bcd\u6e2f\u4e0a\u7ebf\uff01\u628a\u94dc\u677f\u653e\u8fdb\u8fd9\u4e2a\u6876\uff0c\u518d\u5728 48\uff5e80 \u683c\u5916\u7684\u5e73\u5730\u8bbe\u524d\u54e8\u3002");
        } else if (bl2) {
            Sencly.tell(serverPlayer, this.status());
        } else if (this.front == null) {
            double d = Math.hypot(blockPos.getX() - this.home.getX(), blockPos.getZ() - this.home.getZ());
            if (d < 48.0 || d > 80.0) {
                Sencly.tell(serverPlayer, "\u6c34\u5e73\u8ddd\u79bb\u9700\u4e3a 48\uff5e80 \u683c\uff0c\u5f53\u524d\u7ea6 " + Math.round(d) + " \u683c\u3002");
                return;
            }
            this.front = blockPos;
            this.setDirty();
            Sencly.tell(serverPlayer, "\u524d\u54e8\u4e0a\u7ebf\uff01\u5148\u5b58\u597d\u94dc\u677f\uff0c\u518d\u7528\u8c03\u5ea6\u5668\u53f3\u952e\u524d\u54e8\u5f00\u542f\u4e09\u6ce2\u9632\u5b88\u3002\u6f5c\u884c\u70b9\u9009\u53ef\u89e3\u7ed1\u3002");
        } else if (bl3) {
            if (serverLevel.getDifficulty() == Difficulty.PEACEFUL) {
                Sencly.tell(serverPlayer, "\u9632\u5b88\u9700\u8981\u7b80\u5355\u6216\u66f4\u9ad8\u96be\u5ea6\u3002");
                return;
            }
            if (!Raid.canDeploy(serverLevel, this.front)) {
                Sencly.tell(serverPlayer, "\u524d\u54e8\u9644\u8fd1\u6ca1\u6709\u843d\u70b9\u3002\u8bf7\u6362\u5230\u5468\u56f4 16 \u683c\u8f83\u5e73\u5766\u7684\u5730\u9762\u3002");
                return;
            }
            if (!this.takePlate(serverLevel)) {
                Sencly.tell(serverPlayer, "\u4e24\u7ad9\u5747\u65e0\u53ef\u7528\u94dc\u677f\u3002\u8bf7\u7ed9\u524d\u54e8\u8865\u8d27\uff0c\u6216\u68c0\u67e5\u6bcd\u6e2f\u662f\u5426\u5728\u52a0\u8f7d\u8303\u56f4\u5185\u3002");
                return;
            }
            this.active = new Raid(this.front);
            Sencly.tell(serverPlayer, "\u9632\u5b88\u542f\u52a8\uff01\u8bf7\u7559\u5728\u524d\u54e8 40 \u683c\u5185\u3002\u62a4\u76fe\u4e0a\u9650 3\uff0c\u7f3a\u8d27\u65f6\u53ef\u76f4\u63a5\u5f80\u524d\u54e8\u6728\u6876\u8865\u94dc\u677f\u3002");
        } else {
            Sencly.tell(serverPlayer, this.status() + "\u3002\u6f5c\u884c\u53f3\u952e\u539f\u524d\u54e8\u53ef\u89e3\u7ed1\u3002");
        }
    }

    boolean takePlate(ServerLevel serverLevel) {
        for (BlockPos blockPos : new BlockPos[]{this.front, this.home}) {
            BlockEntity blockEntity;
            if (!serverLevel.hasChunkAt(blockPos) || !((blockEntity = serverLevel.getBlockEntity(blockPos)) instanceof BarrelBlockEntity)) continue;
            BarrelBlockEntity barrelBlockEntity = (BarrelBlockEntity)blockEntity;
            for (int i = 0; i < barrelBlockEntity.getContainerSize(); ++i) {
                if (!barrelBlockEntity.getItem(i).is(Sencly.createItem("copper_sheet"))) continue;
                barrelBlockEntity.removeItem(i, 1);
                barrelBlockEntity.setChanged();
                serverLevel.sendParticles((ParticleOptions)ParticleTypes.END_ROD, (double)this.front.getX() + 0.5, (double)this.front.getY() + 1.2, (double)this.front.getZ() + 0.5, 7, 0.35, 0.1, 0.35, 0.02);
                return true;
            }
        }
        return false;
    }

    private boolean missing(ServerLevel serverLevel, BlockPos blockPos) {
        return blockPos != null && serverLevel.hasChunkAt(blockPos) && !serverLevel.getBlockState(blockPos).is(Blocks.BARREL);
    }

    void tick(ServerLevel serverLevel) {
        if (this.home == null) {
            return;
        }
        if (this.missing(serverLevel, this.home) || this.missing(serverLevel, this.front)) {
            if (this.active != null) {
                this.active.finish(serverLevel, this, "\u7ad9\u70b9\u88ab\u79fb\u9664\uff0c\u9632\u5b88\u4e2d\u6b62\u3002", false);
            }
            if (this.missing(serverLevel, this.home)) {
                this.home = null;
            }
            this.front = null;
            this.setDirty();
            for (ServerPlayer serverPlayer : serverLevel.players()) {
                Sencly.tell(serverPlayer, "\u7ad9\u70b9\u5df2\u79fb\u9664\u3002" + this.status());
            }
            return;
        }
        if (serverLevel.getGameTime() % 20L == 0L) {
            for (BlockPos blockPos : new BlockPos[]{this.home, this.front}) {
                if (blockPos == null || !serverLevel.hasChunkAt(blockPos)) continue;
                serverLevel.sendParticles((ParticleOptions)(blockPos == this.home ? ParticleTypes.WAX_OFF : ParticleTypes.WAX_ON), (double)blockPos.getX() + 0.5, (double)blockPos.getY() + 1.22, (double)blockPos.getZ() + 0.5, 4, 0.23, 0.1, 0.23, 0.12);
            }
        }
        if (this.active != null) {
            this.active.tick(serverLevel, this);
        }
    }
}

