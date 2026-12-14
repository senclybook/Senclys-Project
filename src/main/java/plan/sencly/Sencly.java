/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.ChatFormatting
 *  net.minecraft.core.Vec3i
 *  net.minecraft.core.component.DataComponents
 *  net.minecraft.core.registries.BuiltInRegistries
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.protocol.common.custom.CustomPacketPayload
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.server.network.Filterable
 *  net.minecraft.world.InteractionHand
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.MobSpawnType
 *  net.minecraft.world.entity.monster.Enemy
 *  net.minecraft.world.entity.monster.Husk
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.Item$Properties
 *  net.minecraft.world.item.Item$TooltipContext
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.Items
 *  net.minecraft.world.item.TooltipFlag
 *  net.minecraft.world.item.component.WrittenBookContent
 *  net.minecraft.world.level.ItemLike
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.LevelAccessor
 *  net.minecraft.world.level.ServerLevelAccessor
 *  net.minecraft.world.level.block.Blocks
 *  net.minecraft.world.level.block.Rotation
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.state.BlockState
 *  net.neoforged.bus.api.IEventBus
 *  net.neoforged.fml.common.Mod
 *  net.neoforged.neoforge.common.NeoForge
 *  net.neoforged.neoforge.event.entity.EntityJoinLevelEvent
 *  net.neoforged.neoforge.event.entity.living.MobSpawnEvent$PositionCheck
 *  net.neoforged.neoforge.event.entity.living.MobSpawnEvent$PositionCheck$Result
 *  net.neoforged.neoforge.event.entity.player.PlayerEvent$PlayerLoggedInEvent
 *  net.neoforged.neoforge.event.entity.player.PlayerInteractEvent$RightClickBlock
 *  net.neoforged.neoforge.event.entity.player.PlayerInteractEvent$RightClickItem
 *  net.neoforged.neoforge.event.tick.ServerTickEvent$Post
 *  net.neoforged.neoforge.network.PacketDistributor
 *  net.neoforged.neoforge.registries.DeferredItem
 *  net.neoforged.neoforge.registries.DeferredRegister
 *  net.neoforged.neoforge.registries.DeferredRegister$Items
 */
package plan.sencly;

import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import plan.sencly.Industry;
import plan.sencly.Machine;
import plan.sencly.MachineBlock;
import plan.sencly.OreCell;
import plan.sencly.Production;
import plan.sencly.Route;

@Mod(value="sencly")
public final class Sencly {
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems((String)"sencly");
    static final DeferredItem<Item> TERMINAL = ITEMS.registerItem("terminal", properties -> new TipItem((Item.Properties)properties, "I \u8c03\u8282\u91c7\u8fd0\u96be\u5ea6 \u00b7 J \u4efb\u52a1\u4e66", "\u5bf9\u7a7a\u53f3\u952e\u52d8\u63a2 \u00b7 \u53f3\u952e\u673a\u5668\u8f6c\u5411", "\u53f3\u952e\u6728\u6876\u8bbe\u7f6e\u822a\u7ebf \u00b7 \u518d\u70b9\u524d\u54e8\u542f\u52a8", "\u6f5c\u884c\u70b9\u7ad9\u64a4\u9500 \u00b7 \u6f5c\u884c\u5bf9\u7a7a\u8865\u4e66"));
    static final DeferredItem<Item> CORE = ITEMS.registerItem("star_core", properties -> new TipItem((Item.Properties)properties, "\u8f8a\u538b\u83b7\u5f97 12 \u5b89\u5c71\u5408\u91d1", "\u52a0\u7ebf\u6362 8 \u4f20\u9001\u5e26 \u00b7 \u52a0\u91d1\u952d\u6362 2 \u7cbe\u5bc6\u6784\u4ef6"));

    public Sencly(IEventBus iEventBus) {
        Industry.register(iEventBus);
        iEventBus.addListener(Production::register);
        ITEMS.register(iEventBus);
        IEventBus iEventBus2 = NeoForge.EVENT_BUS;
        iEventBus2.addListener(this::login);
        iEventBus2.addListener(this::useBlock);
        iEventBus2.addListener(this::useAir);
        iEventBus2.addListener(this::tick);
        iEventBus2.addListener(this::cleanup);
        iEventBus2.addListener(this::safeZone);
    }

    static Item createItem(String string) {
        return (Item)BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath((String)"create", (String)string)).orElseThrow();
    }

    static void give(ServerPlayer serverPlayer, ItemStack itemStack) {
        if (!serverPlayer.addItem(itemStack)) {
            serverPlayer.drop(itemStack, false);
        }
    }

    static void tell(ServerPlayer serverPlayer, String string) {
        serverPlayer.sendSystemMessage((Component)Component.literal((String)"\u25c6 \u5929\u4e66\u5de5\u7a0b  ").withStyle(ChatFormatting.GOLD).append((Component)Component.literal((String)string).withStyle(ChatFormatting.AQUA)));
    }

    private void login(PlayerEvent.PlayerLoggedInEvent playerLoggedInEvent) {
        Object object = playerLoggedInEvent.getEntity();
        if (!(object instanceof ServerPlayer)) {
            return;
        }
        ServerPlayer serverPlayer = (ServerPlayer)object;
        object = Route.get(serverPlayer.server.overworld());
        PacketDistributor.sendToPlayer((ServerPlayer)serverPlayer, (CustomPacketPayload)((Route)((Object)object)).production, (CustomPacketPayload[])new CustomPacketPayload[0]);
        if (((Route)((Object)object)).enrolled.add(serverPlayer.getUUID())) {
            object.setDirty();
            Sencly.give(serverPlayer, new ItemStack((ItemLike)TERMINAL.get()));
            Sencly.give(serverPlayer, Sencly.guide());
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Industry.MINER.get()));
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Industry.BELT.get(), 16));
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Items.BARREL, 4));
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Items.COAL, 8));
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Items.FURNACE));
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Items.COPPER_INGOT, 12));
            for (String string : List.of("mechanical_press", "depot", "hand_crank", "water_wheel")) {
                Sencly.give(serverPlayer, new ItemStack((ItemLike)Sencly.createItem(string)));
            }
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Sencly.createItem("shaft"), 8));
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Sencly.createItem("belt_connector"), 2));
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Sencly.createItem("andesite_funnel"), 2));
            Sencly.give(serverPlayer, new ItemStack((ItemLike)Items.BREAD, 8));
            Sencly.tell(serverPlayer, "I \u91c7\u8fd0\u8bbe\u7f6e \u00b7 J \u4efb\u52a1\u4e66 \u00b7 M \u5730\u56fe \u00b7 N \u6807\u8bb0\u3002\u624b\u6301\u8c03\u5ea6\u5668\u5bf9\u7a7a\u53f3\u952e\u627e\u77ff\u3002");
        } else {
            Sencly.tell(serverPlayer, ((Route)((Object)object)).home == null ? "I \u91c7\u8fd0\u8bbe\u7f6e \u00b7 \u8c03\u5ea6\u5668\u5bf9\u7a7a\u53f3\u952e\u627e\u77ff\uff0c\u53f3\u952e\u673a\u5668\u8c03\u6574\u51fa\u53e3\u3002" : ((Route)((Object)object)).status());
        }
    }

    private void useBlock(PlayerInteractEvent.RightClickBlock rightClickBlock) {
        if (!rightClickBlock.getItemStack().is((Item)TERMINAL.get())) {
            return;
        }
        BlockState blockState = rightClickBlock.getLevel().getBlockState(rightClickBlock.getPos());
        if (!(blockState.is(Blocks.BARREL) || blockState.getBlock() instanceof MachineBlock || blockState.getBlock() instanceof Industry.Deposit)) {
            return;
        }
        rightClickBlock.setCanceled(true);
        rightClickBlock.setCancellationResult(InteractionResult.SUCCESS);
        Object object = rightClickBlock.getEntity();
        if (!(object instanceof ServerPlayer)) {
            return;
        }
        ServerPlayer serverPlayer = (ServerPlayer)object;
        if (serverPlayer.isSpectator()) {
            return;
        }
        if (blockState.getBlock() instanceof MachineBlock) {
            serverPlayer.level().setBlockAndUpdate(rightClickBlock.getPos(), blockState.rotate((LevelAccessor)serverPlayer.level(), rightClickBlock.getPos(), Rotation.CLOCKWISE_90));
            BlockEntity blockEntity = serverPlayer.level().getBlockEntity(rightClickBlock.getPos());
            if (blockEntity instanceof Machine) {
                object = (Machine)blockEntity;
                ((Machine)((Object)object)).describe((Player)serverPlayer);
            }
            return;
        }
        if (blockState.getBlock() instanceof Industry.Deposit) {
            BlockEntity blockEntity = serverPlayer.level().getBlockEntity(rightClickBlock.getPos());
            if (blockEntity instanceof OreCell) {
                object = (OreCell)blockEntity;
                Sencly.tell(serverPlayer, "\u672c\u683c " + ((OreCell)((Object)object)).display(Production.get(serverPlayer.level()), serverPlayer.level().getGameTime()) + " \u00b7 \u628a\u77ff\u673a\u653e\u5728\u6b63\u4e0a\u65b9");
            }
            return;
        }
        if (serverPlayer.level().dimension() != Level.OVERWORLD) {
            Sencly.tell(serverPlayer, "\u8bf7\u5728\u4e3b\u4e16\u754c\u4ee5\u975e\u65c1\u89c2\u6a21\u5f0f\u64cd\u4f5c\u3002");
            return;
        }
        Route.get(serverPlayer.serverLevel()).interact(serverPlayer, rightClickBlock.getPos().immutable(), serverPlayer.isShiftKeyDown());
    }

    private void useAir(PlayerInteractEvent.RightClickItem rightClickItem) {
        ServerPlayer serverPlayer;
        Object object;
        block9: {
            block8: {
                object = rightClickItem.getEntity();
                if (!(object instanceof ServerPlayer)) break block8;
                serverPlayer = (ServerPlayer)object;
                if (rightClickItem.getHand() == InteractionHand.MAIN_HAND && rightClickItem.getItemStack().is((Item)TERMINAL.get())) break block9;
            }
            return;
        }
        if (serverPlayer.isShiftKeyDown()) {
            if (!serverPlayer.getInventory().contains(Sencly.guide())) {
                Sencly.give(serverPlayer, Sencly.guide());
            } else {
                Sencly.tell(serverPlayer, "\u300a\u91c7\u8fd0\u624b\u518c\u300b\u5df2\u7ecf\u5728\u80cc\u5305\u4e2d\u3002");
            }
        } else {
            Industry.survey(serverPlayer);
            object = Route.get(serverPlayer.server.overworld());
            if (((Route)((Object)object)).home != null) {
                Sencly.tell(serverPlayer, ((Route)((Object)object)).status());
            }
        }
    }

    private void tick(ServerTickEvent.Post post) {
        ServerLevel serverLevel = post.getServer().overworld();
        if (serverLevel.getGameTime() % 5L == 0L) {
            Route.get(serverLevel).tick(serverLevel);
        }
    }

    private void cleanup(EntityJoinLevelEvent entityJoinLevelEvent) {
        Husk husk;
        Entity entity;
        if (entityJoinLevelEvent.loadedFromDisk() && (entity = entityJoinLevelEvent.getEntity()) instanceof Husk && (husk = (Husk)entity).getTags().contains("sencly.outpost")) {
            entityJoinLevelEvent.setCanceled(true);
        }
    }

    private void safeZone(MobSpawnEvent.PositionCheck positionCheck) {
        ServerLevel serverLevel;
        ServerLevelAccessor serverLevelAccessor;
        if (positionCheck.getSpawnType() != MobSpawnType.NATURAL || !(positionCheck.getEntity() instanceof Enemy) || !((serverLevelAccessor = positionCheck.getLevel()) instanceof ServerLevel) || (serverLevel = (ServerLevel)serverLevelAccessor).dimension() != Level.OVERWORLD) {
            return;
        }
        serverLevelAccessor = Route.get((ServerLevel)serverLevel).home;
        if (serverLevelAccessor != null && serverLevelAccessor.distSqr((Vec3i)positionCheck.getEntity().blockPosition()) <= 1024.0) {
            positionCheck.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    static ItemStack guide() {
        String[] stringArray = new String[]{"\u00a71\u00a7l\u5929\u4e66\u5de5\u7a0b\u00a7r\n\u00a78\u7b2c\u4e00\u6761\u91c7\u77ff\u7ebf\u00a7r\n\n\u8c03\u5ea6\u5668\u5bf9\u7a7a\u53f3\u952e\u627e\u77ff\uff0c\n\u5148\u627e\u9732\u5929\u94dc\u77ff\u3002\n\u53f3\u952e\u77ff\u5757\u67e5\u770b\u4f59\u91cf\u3002\n\n\u5728\u77ff\u9762\u4e0a\u6446\u91c7\u77ff\u673a\uff0c\n\u987a\u7740\u9876\u9762\u7bad\u5934\u65b9\u5411\u63a5\n\u57fa\u7840\u8fd0\u8f93\u5e26\u548c\u6728\u6876\u3002\n\u4e09\u8005\u5e95\u90e8\u8981\u5728\u540c\u4e00\u5c42\u3002\n\u6807\u51c6\u6a21\u5f0f\u81ea\u52a8\u5f00\u91c7\u3002", "\u00a71\u00a7l\u6bcf\u683c\u4e00\u53f0\u77ff\u673a\u00a7r\n\n\u6807\u51c6\u6a21\u5f0f\u6bcf\u683c\u4e00\u4e07\u4efd\u3002\n\u77ff\u673a\u53ea\u91c7\u6b63\u4e0b\u65b9\u4e00\u683c\uff0c\n\u6bcf\u79d2\u4e00\u4efd\uff0c\u65e0\u9700\u52a0\u7164\u3002\n\u673a\u5185\u53ef\u6682\u5b5864\u4efd\uff0c\n\u7a7a\u624b\u53f3\u952e\u53ef\u6536\u53d6\u3002\n\n\u6309 I \u8c03\u8282\u91c7\u8fd0\u96be\u5ea6\uff0c\n\u53ef\u5f00\u542f\u65e0\u9650\u77ff\u6216\u518d\u751f\u3002\n\u5f00\u542f\u8017\u7164\u540e\u53ef\u5728\u673a\u9876\n\u653e\u6728\u6876\u81ea\u52a8\u7eed\u7164\u3002", "\u00a71\u00a7l\u57fa\u7840\u8fd0\u8f93\u5e26\u00a7r\n\n\u653e\u7f6e\u65f6\u671d\u5411\u4f60\u7684\u89c6\u7ebf\u3002\n\u8c03\u5ea6\u5668\u53f3\u952e\u65cb\u8f6c\u673a\u5668\uff0c\n\u6bcf\u79d2\u6700\u591a\u901a\u8fc74\u4ef6\u3002\n\u56db\u53f0\u6807\u51c6\u77ff\u673a\u53ef\u5408\u6d41\u3002\n\u7bad\u5934\u671d\u4e0b\u4e00\u4e2a\u65b9\u5757\u3002\n\n\u672b\u7aef\u63a5\u7bb1\u5b50\u6216\u6728\u6876\uff0c\n\u4e5f\u53ef\u63a5\u88c5\u597d\u7164\u7684\u7194\u7089\u3002\n\u5835\u4f4f\u65f6\u8d27\u7269\u505c\u5728\u5e26\u4e0a\uff0c\n\u7a7a\u624b\u53f3\u952e\u53ef\u53d6\u56de\u3002\n\u5408\u6210\u914d\u65b9\u8bf7\u67e5 JEI\u3002", "\u00a71\u00a7l\u53ef\u9009 \u00b7 \u4e00\u53f7\u524d\u54e8\u00a7r\n\n\u91c7\u77ff\u65e0\u9700\u5f00\u6218\u3002\n\u8981\u5f00\u8f9f\u524d\u54e8\u65f6\uff0c\u5148\u5728\n\u4e3b\u4e16\u754c\u53e6\u653e\u4e00\u4e2a\u6728\u6876\u3002\n\u8c03\u5ea6\u5668\u53f3\u952e\u8bbe\u4e3a\u6bcd\u6e2f\u3002\n\n\u5468\u56f432\u683c\u6291\u5236\u81ea\u7136\n\u5237\u602a\uff0c\u522b\u5fd8\u4e86\u56f4\u597d\u5899\u3002\n\u666e\u901a\u53f3\u952e\u6728\u6876\u65f6\uff0c\n\u624b\u4e2d\u8bf7\u6362\u522b\u7684\u7269\u54c1\u3002", "\u00a71\u00a7l\u5f00\u52a8\u751f\u4ea7\u7ebf\u00a7r\n\u00a78\u94dc\u952d \u2192 \u94dc\u677f\u00a7r\n\n\u5730\u4e0a\u6446\u7f6e\u7269\u53f0\uff0c\u6b63\u4e0a\u65b9\n\u7a7a\u4e00\u683c\uff0c\u88c5\u52a8\u529b\u51b2\u538b\u673a\u3002\n\u4fa7\u9762\u7684\u8f74\u63a5\u624b\u6447\u66f2\u67c4\u3002\n\u628a\u94dc\u952d\u653e\u5230\u7f6e\u7269\u53f0\uff0c\n\u6309\u4f4f\u53f3\u952e\u8f6c\u52a8\u66f2\u67c4\u3002\n\n\u5148\u538b\u51fa 9 \u5757\u94dc\u677f\uff0c\n\u5b58\u8fdb\u6bcd\u6e2f\u6728\u6876\u3002", "\u00a71\u00a7l\u8ba9\u6c34\u6d41\u505a\u5de5\u00a7r\n\n\u628a\u66f2\u67c4\u6362\u6210\u6c34\u8f66\uff0c\n\u7528\u6c34\u6d41\u5e26\u52a8\u8f6e\u7f18\u3002\n\n\u8f8a\u538b\u81ea\u52a8\u5316\u8981\u4f7f\u7528\n\u673a\u68b0\u52a8\u529b\u7684\u4f20\u9001\u5e26\uff0c\n\u914d\u5b89\u5c71\u6f0f\u6597\u63a5\u6bcd\u6e2f\u3002\n\n\u9f20\u6807\u6307\u5411\u673a\u68b0\u52a8\u529b\n\u7269\u54c1\u65f6\uff0c\u6309\u4f4f W \u67e5\u770b\n\u5bf9\u5e94\u7684\u52a8\u753b\u6559\u7a0b\u3002", "\u00a71\u00a7l\u5f00\u8f9f\u524d\u54e8\u00a7r\n\n\u5f80\u5e73\u5730\u8d70 48\uff5e80 \u683c\u3002\n\u653e\u4e0b\u7b2c\u4e8c\u4e2a\u6728\u6876\uff0c\n\u7528\u8c03\u5ea6\u5668\u53f3\u952e\u7ed1\u5b9a\u3002\n\u5468\u56f4\u7559 16 \u683c\u7a7a\u5730\u3002\n\n\u518d\u70b9\u4e00\u6b21\u524d\u54e8\u624d\u5f00\u6218\u3002\n\u5f00\u6218\u540e\uff0c\u6bcf 4 \u79d2\u81f3\u591a\n\u6d88\u8017 1 \u94dc\u677f\u8865 1 \u62a4\u76fe\uff0c\n\u4f18\u5148\u4ece\u524d\u54e8\u53d6\u8d27\uff0c\n\u518d\u4ece\u6bcd\u6e2f\u8c03\u8fd0\u3002", "\u00a71\u00a7l\u5b88\u4f4f\u4e09\u6ce2\u00a7r\n\n\u654c\u7fa4\u53ea\u5411\u524d\u54e8\u79fb\u52a8\u3002\n\u6bcf\u6f0f\u8fc7\u4e00\u53ea\u6263 1 \u62a4\u76fe\uff0c\n\u62a4\u76fe\u8017\u5c3d\u540e\u6263\u8010\u4e45\u3002\n\u53ef\u62e6\u622a\uff0c\u4e5f\u53ef\u7b51\u5899\u3002\n\n\u5b88\u4f4f\u540e\u83b7\u5f97\u661f\u6838\u788e\u7247\u3002\n\u8f8a\u538b\u53ef\u5f97\u5b89\u5c71\u5408\u91d1\uff0c\n\u914d\u7ebf\u505a\u4f20\u9001\u5e26\uff0c\u914d\u91d1\u952d\n\u505a\u7cbe\u5bc6\u6784\u4ef6\u3002\n\u8fd4\u7a0b\u6269\u4ea7\u540e\u53ef\u518d\u6311\u6218\u3002", "\u00a71\u00a7l\u8c03\u5ea6\u5668\u5907\u5fd8\u00a7r\n\n\u5bf9\u7a7a\u53f3\u952e\u67e5\u770b\u822a\u7ebf\u3002\n\u6f5c\u884c\u5bf9\u7a7a\u53f3\u952e\u8865\u9886\u4e66\u3002\n\u94dc\u952d\u52a0\u6728\u68cd\u53ef\u8865\u505a\n\u8c03\u5ea6\u5668\u3002\n\n\u6f5c\u884c\u70b9\u7ad9\u53ef\u4e2d\u6b62\u9632\u5b88\uff0c\n\u7a7a\u95f2\u65f6\u7528\u4e8e\u89e3\u9664\u7ed1\u5b9a\u3002\n\u4e0d\u7834\u574f\u6728\u6876\u548c\u5de5\u5382\u3002\n\u79bb\u5f00\u524d\u54e8 40 \u683c\u6216\u9000\u51fa\n\u4f1a\u7ed3\u675f\u672c\u8f6e\uff0c\u5df2\u7528\u94dc\u677f\n\u4e0d\u8fd4\u8fd8\u3002"};
        ItemStack itemStack = new ItemStack((ItemLike)Items.WRITTEN_BOOK);
        List<Filterable> list = Arrays.stream(stringArray).map(string -> Filterable.passThrough((Object)Component.literal((String)string))).toList();
        itemStack.set(DataComponents.WRITTEN_BOOK_CONTENT, (Object)new WrittenBookContent(Filterable.passThrough((Object)"\u91c7\u8fd0\u624b\u518c"), "Sencly", 0, list, true));
        return itemStack;
    }

    private static class TipItem
    extends Item {
        final String[] lines;

        TipItem(Item.Properties properties, String ... stringArray) {
            super(properties);
            this.lines = stringArray;
        }

        public void appendHoverText(ItemStack itemStack, Item.TooltipContext tooltipContext, List<Component> list, TooltipFlag tooltipFlag) {
            for (String string : this.lines) {
                list.add((Component)Component.literal((String)string).withStyle(ChatFormatting.AQUA));
            }
        }
    }
}

