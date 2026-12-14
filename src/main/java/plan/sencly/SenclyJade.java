/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.ChatFormatting
 *  net.minecraft.network.chat.Component
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  snownee.jade.api.BlockAccessor
 *  snownee.jade.api.IBlockComponentProvider
 *  snownee.jade.api.IComponentProvider
 *  snownee.jade.api.ITooltip
 *  snownee.jade.api.IWailaClientRegistration
 *  snownee.jade.api.IWailaPlugin
 *  snownee.jade.api.WailaPlugin
 *  snownee.jade.api.config.IPluginConfig
 */
package plan.sencly;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import plan.sencly.Industry;
import plan.sencly.Machine;
import plan.sencly.MachineBlock;
import plan.sencly.OreCell;
import plan.sencly.Production;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class SenclyJade
implements IWailaPlugin {
    public void registerClient(IWailaClientRegistration iWailaClientRegistration) {
        iWailaClientRegistration.registerBlockComponent((IComponentProvider)new Readout("deposit"), Industry.Deposit.class);
        iWailaClientRegistration.registerBlockComponent((IComponentProvider)new Readout("machine"), MachineBlock.class);
    }

    private record Readout(String name) implements IBlockComponentProvider
    {
        public ResourceLocation getUid() {
            return ResourceLocation.fromNamespaceAndPath((String)"sencly", (String)this.name);
        }

        public void appendTooltip(ITooltip iTooltip, BlockAccessor blockAccessor, IPluginConfig iPluginConfig) {
            Production production = Production.get(blockAccessor.getLevel());
            long l = blockAccessor.getLevel().getGameTime();
            BlockEntity blockEntity = blockAccessor.getBlockEntity();
            if (blockEntity instanceof OreCell) {
                OreCell oreCell = (OreCell)blockEntity;
                iTooltip.add((Component)Component.literal((String)("\u672c\u683c\u50a8\u91cf  " + oreCell.display(production, l))).withStyle(ChatFormatting.AQUA));
                return;
            }
            blockEntity = blockAccessor.getBlockEntity();
            if (!(blockEntity instanceof Machine)) {
                return;
            }
            Machine machine = (Machine)blockEntity;
            if (machine.belt) {
                blockEntity = machine.head.isEmpty() ? machine.cargo : machine.head;
                iTooltip.add((Component)Component.literal((String)("\u671d" + machine.side() + " \u00b7 4 \u4ef6/\u79d2 \u00b7 ")).append((Component)(blockEntity.isEmpty() ? Component.literal((String)"\u7a7a\u8f7d") : blockEntity.getHoverName())));
                if (machine.blocked) {
                    iTooltip.add((Component)Component.literal((String)"\u7b49\u5f85\u4e0b\u6e38\u63a5\u6536\uff0c\u68c0\u67e5\u65b9\u5411\u548c\u4ed3\u5bb9").withStyle(ChatFormatting.GOLD));
                }
            } else {
                blockEntity = machine.ore();
                String string = blockEntity == null ? "\u6b63\u4e0b\u65b9\u6ca1\u6709\u9732\u5929\u77ff" : blockEntity.display(production, l);
                iTooltip.add((Component)Component.literal((String)("\u4f59\u91cf " + string + " \u00b7 \u6682\u5b58 " + machine.cargo.getCount() + "/64")).withStyle(ChatFormatting.AQUA));
                iTooltip.add((Component)Component.literal((String)(production.speed() + " \u4efd/\u79d2 \u00b7 \u671d" + machine.side() + " \u00b7 " + (String)(production.fuel() ? "\u71c3\u6599 " + machine.charge + " \u6b21" : "\u514d\u71c3\u6599"))));
                if (machine.cargo.getCount() >= 64) {
                    iTooltip.add((Component)Component.literal((String)"\u6ee1\u4ed3\u6682\u505c \u00b7 \u7a7a\u624b\u53f3\u952e\u6536\u53d6").withStyle(ChatFormatting.GOLD));
                } else if (production.fuel() && machine.charge == 0) {
                    iTooltip.add((Component)Component.literal((String)"\u53f3\u952e\u52a0\u7164\u6216\u4ece\u673a\u9876\u5bb9\u5668\u8865\u7ed9"));
                }
            }
        }
    }
}

