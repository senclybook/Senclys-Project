/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Vec3i
 *  net.minecraft.core.particles.ParticleOptions
 *  net.minecraft.core.particles.ParticleTypes
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerBossEvent
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.BossEvent$BossBarColor
 *  net.minecraft.world.BossEvent$BossBarOverlay
 *  net.minecraft.world.Difficulty
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.EntityType
 *  net.minecraft.world.entity.ai.attributes.Attributes
 *  net.minecraft.world.entity.monster.Husk
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.level.BlockGetter
 *  net.minecraft.world.level.ItemLike
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.Vec3
 */
package plan.sencly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import plan.sencly.Route;
import plan.sencly.Sencly;

final class Raid {
    static final String TAG = "sencly.outpost";
    static final int[] WAVES = new int[]{2, 3, 4};
    final BlockPos front;
    final ServerBossEvent bar = new ServerBossEvent((Component)Component.literal((String)"\u661f\u6f6e\u5c06\u81f3"), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_6);
    final List<Husk> mobs = new ArrayList<Husk>();
    int wave = 0;
    int hull = 3;
    int shield = 1;
    int ticks = 0;
    int delay = 40;
    int lifetime = 0;
    boolean shortage;

    Raid(BlockPos blockPos) {
        this.front = blockPos;
    }

    static BlockPos locate(ServerLevel serverLevel, BlockPos blockPos, int n) {
        double d = (double)n * Math.PI / 8.0;
        BlockPos blockPos2 = blockPos.offset((int)Math.round(Math.cos(d) * 14.0), 0, (int)Math.round(Math.sin(d) * 14.0));
        if (!serverLevel.hasChunkAt(blockPos2) || !serverLevel.getWorldBorder().isWithinBounds(blockPos2)) {
            return null;
        }
        for (int n2 : new int[]{0, 1, -1, 2, -2, 3, -3}) {
            BlockPos blockPos3 = blockPos2.above(n2);
            if (!serverLevel.getBlockState(blockPos3.below()).isCollisionShapeFullBlock((BlockGetter)serverLevel, blockPos3.below()) || !serverLevel.isEmptyBlock(blockPos3) || !serverLevel.isEmptyBlock(blockPos3.above())) continue;
            return blockPos3;
        }
        return null;
    }

    static boolean canDeploy(ServerLevel serverLevel, BlockPos blockPos) {
        for (int i = 0; i < 16; ++i) {
            if (Raid.locate(serverLevel, blockPos, i) == null) continue;
            return true;
        }
        return false;
    }

    void spawn(ServerLevel serverLevel) {
        int n = WAVES[this.wave++];
        for (int i = 0; i < n; ++i) {
            BlockPos blockPos = null;
            for (int j = 0; j < 16 && blockPos == null; ++j) {
                blockPos = Raid.locate(serverLevel, this.front, (this.wave * 3 + 16 * i / n + j) % 16);
            }
            if (blockPos == null) break;
            Husk husk = (Husk)EntityType.HUSK.create((Level)serverLevel);
            if (husk == null) continue;
            husk.moveTo((double)blockPos.getX() + 0.5, (double)blockPos.getY(), (double)blockPos.getZ() + 0.5, 0.0f, 0.0f);
            husk.addTag(TAG);
            husk.setCustomName((Component)Component.literal((String)("\u6f6e\u6c50\u4fb5\u5165\u8005  " + this.wave)));
            husk.setPersistenceRequired();
            husk.setGlowingTag(true);
            husk.setCanPickUpLoot(false);
            husk.goalSelector.removeAllGoals(goal -> true);
            husk.targetSelector.removeAllGoals(goal -> true);
            husk.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0.0);
            husk.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.18);
            husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(8.0);
            husk.setHealth(8.0f);
            if (!serverLevel.addFreshEntity((Entity)husk)) continue;
            this.mobs.add(husk);
        }
        this.lifetime = 120;
        this.delay = 0;
    }

    List<ServerPlayer> nearby(ServerLevel serverLevel) {
        return serverLevel.players().stream().filter(serverPlayer -> serverPlayer.isAlive() && !serverPlayer.isSpectator() && serverPlayer.position().distanceToSqr(Vec3.atCenterOf((Vec3i)this.front)) <= 1600.0).toList();
    }

    void tick(ServerLevel serverLevel, Route route) {
        Object object;
        List<ServerPlayer> list = this.nearby(serverLevel);
        if (list.isEmpty() || serverLevel.getDifficulty() == Difficulty.PEACEFUL) {
            this.finish(serverLevel, route, "\u9632\u5b88\u5df2\u505c\u6b62\u3002\u8bf7\u5728\u975e\u548c\u5e73\u96be\u5ea6\u4e0b\u7559\u5728\u524d\u54e8 40 \u683c\u5185\u3002", false);
            return;
        }
        for (ServerPlayer serverPlayer : List.copyOf(this.bar.getPlayers())) {
            if (list.contains(serverPlayer)) continue;
            this.bar.removePlayer(serverPlayer);
        }
        for (ServerPlayer serverPlayer : list) {
            if (this.bar.getPlayers().contains(serverPlayer)) continue;
            this.bar.addPlayer(serverPlayer);
        }
        if (++this.ticks % 16 == 0 && this.shield < 3) {
            boolean bl = this.shortage = !route.takePlate(serverLevel);
            if (!this.shortage) {
                ++this.shield;
            }
        }
        if (this.delay > 0) {
            if (--this.delay == 0) {
                this.spawn(serverLevel);
                if (this.mobs.isEmpty()) {
                    this.finish(serverLevel, route, "\u6ca1\u6709\u53ef\u7528\u843d\u70b9\uff0c\u8bf7\u6362\u5230\u5e73\u5730\u3002", false);
                    return;
                }
                for (ServerPlayer serverPlayer : list) {
                    Sencly.tell(serverPlayer, "\u7b2c " + this.wave + " \u6ce2\u62b5\u8fbe\uff0c\u62e6\u4e0b " + this.mobs.size() + " \u540d\u4fb5\u5165\u8005\uff01");
                }
            }
        } else {
            object = this.mobs.iterator();
            while (object.hasNext()) {
                ServerPlayer serverPlayer;
                serverPlayer = (Husk)object.next();
                if (!serverPlayer.isAlive()) {
                    object.remove();
                    continue;
                }
                if (serverPlayer.position().distanceToSqr(Vec3.atCenterOf((Vec3i)this.front)) <= 5.0625) {
                    if (this.shield > 0) {
                        --this.shield;
                    } else {
                        --this.hull;
                    }
                    serverLevel.sendParticles((ParticleOptions)ParticleTypes.ELECTRIC_SPARK, serverPlayer.getX(), serverPlayer.getY() + 1.0, serverPlayer.getZ(), 14, 0.4, 0.4, 0.4, 0.2);
                    serverPlayer.discard();
                    object.remove();
                    continue;
                }
                if (this.ticks % 4 != 0 && !serverPlayer.getNavigation().isDone()) continue;
                serverPlayer.getNavigation().moveTo((double)this.front.getX() + 0.5, (double)(this.front.getY() + 1), (double)this.front.getZ() + 0.5, 1.0);
            }
            if (this.hull <= 0) {
                this.finish(serverLevel, route, "\u524d\u54e8\u505c\u673a\u3002\u7ad9\u70b9\u4fdd\u7559\uff0c\u8865\u5145\u94dc\u677f\u540e\u53ef\u91cd\u8bd5\u3002", false);
                return;
            }
            if (--this.lifetime == 0) {
                this.clear();
            }
            if (this.mobs.isEmpty()) {
                if (this.wave == WAVES.length) {
                    this.finish(serverLevel, route, "\u4e09\u6ce2\u5df2\u5b88\u4f4f\uff01\u56de\u6536 1 \u661f\u6838\u788e\u7247\uff0c\u53ef\u8f8a\u538b\u6216\u5408\u6210\u3002", true);
                    return;
                }
                this.delay = 36;
            }
        }
        this.bar.setProgress((float)(this.hull + this.shield) / 6.0f);
        this.bar.setColor(this.shortage ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.BLUE);
        object = this.delay > 0 ? "\u7b2c " + (this.wave + 1) + " \u6ce2 \u00b7 " + (this.delay + 3) / 4 + " \u79d2" : "\u7b2c " + this.wave + "/3 \u6ce2 \u00b7 \u5269\u4f59 " + this.mobs.size();
        this.bar.setName((Component)Component.literal((String)((String)object + "  |  \u62a4\u76fe " + this.shield + "  \u8010\u4e45 " + this.hull + (this.shortage ? "  \u7f3a\u94dc\u677f" : ""))));
    }

    void clear() {
        this.mobs.forEach(husk -> {
            if (husk.isAlive()) {
                husk.discard();
            }
        });
        this.mobs.clear();
    }

    void finish(ServerLevel serverLevel, Route route, String string, boolean bl) {
        this.clear();
        this.bar.removeAllPlayers();
        route.active = null;
        if (bl) {
            ++route.wins;
            route.setDirty();
            Sencly.give((ServerPlayer)this.nearby(serverLevel).getFirst(), new ItemStack((ItemLike)Sencly.CORE.get()));
            serverLevel.sendParticles((ParticleOptions)ParticleTypes.FIREWORK, (double)this.front.getX() + 0.5, (double)this.front.getY() + 1.5, (double)this.front.getZ() + 0.5, 45, 0.6, 0.5, 0.6, 0.16);
        }
        for (ServerPlayer serverPlayer : serverLevel.players()) {
            Sencly.tell(serverPlayer, string);
        }
    }
}

