package plan.sencly;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

/** Uses the machine and block states already synchronized to the player. */
@WailaPlugin
public final class SenclyJade implements IWailaPlugin {
    @Override public void register(IWailaCommonRegistration registry) {
        registry.registerBlockDataProvider(LabReadout.INSTANCE, MatrixManufacturer.class);
        registry.registerBlockDataProvider(ChemReadout.INSTANCE, ChemicalTower.ReactorBE.class);
        registry.registerBlockDataProvider(LogisticsReadout.INSTANCE, LogisticsTower.TowerBE.class);
        registry.registerBlockDataProvider(DysonReadout.INSTANCE, DysonSwarm.EjectorBE.class);
        registry.registerBlockDataProvider(DysonReadout.INSTANCE, DysonSwarm.ReceiverBE.class);
        registry.registerBlockDataProvider(PowerReadout.INSTANCE, TieredPower.GeneratorBE.class);
        registry.registerBlockDataProvider(PowerReadout.INSTANCE, TieredPower.ExchangerBE.class);
        registry.registerBlockDataProvider(CoalGenReadout.INSTANCE, CoalGenerator.Engine.class);
        registry.registerBlockDataProvider(AccumulatorReadout.INSTANCE, PowerGrid.Bank.class);
        registry.registerBlockDataProvider(TankReadout.INSTANCE, LiquidTank.Reservoir.class);
        registry.registerBlockDataProvider(PumpReadout.INSTANCE, LiquidPipes.Motor.class);
        registry.registerBlockDataProvider(WarehouseReadout.INSTANCE, Warehouse.Stock.class);
        registry.registerBlockDataProvider(HatchReadout.INSTANCE, plan.sencly.multiblock.MultiblockBlocks.EnergyHatchBE.class);
        registry.registerBlockDataProvider(HatchReadout.INSTANCE, plan.sencly.multiblock.MultiblockBlocks.ItemHatchBE.class);
    }

    private enum LabReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() {
            return ResourceLocation.fromNamespaceAndPath("sencly", "matrix_lab");
        }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if (target.getBlockEntity() instanceof MatrixManufacturer lab) {
                var status = new net.minecraft.nbt.CompoundTag();
                lab.writeStatus(status);
                data.put("SenclyLab", status);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var status = target.getServerData().getCompound("SenclyLab");
            String mode = status.getString("Mode");
            if (mode.isBlank()) return;
            boolean formed = status.getBoolean("Formed");
            int tiers = status.getInt("Tiers");
            if (formed) {
                double speed = plan.sencly.multiblock.MultiblockBlueprint.speedNumerator(tiers) / 2.0;
                tip.add(Component.literal(String.format("多方块已成型 · %d 层（速度 %.1fx）", tiers, speed))
                    .withStyle(ChatFormatting.GREEN));
            } else {
                tip.add(Component.literal("多方块未成型 · 缺 " + status.getInt("Missing") + " 处（右键投影蓝图）")
                    .withStyle(ChatFormatting.GOLD));
            }
            boolean research = mode.equals("research");
            tip.add(Component.translatable("jade.sencly.lab." + mode)
                .withStyle(research || mode.equals("working") ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            if (status.contains("LockedProduct")) {
                tip.add(MatrixManufacturer.item(status.getString("LockedProduct")).getDescription()
                    .copy().withStyle(ChatFormatting.YELLOW));
            }
            if (!research && formed) {
                var line = Component.literal(status.getInt("FE") + " FE");
                if (status.contains("Product")) {
                    line.append(" · ").append(MatrixManufacturer.item(status.getString("Product")).getDescription())
                        .append(" " + status.getInt("Progress") + "%");
                }
                tip.add(line);
            }
        }
    }

    private enum PowerReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() {
            return ResourceLocation.fromNamespaceAndPath("sencly", "tiered_power");
        }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            var info = new net.minecraft.nbt.CompoundTag();
            if (target.getBlockEntity() instanceof TieredPower.GeneratorBE gen) gen.writeJade(info);
            else if (target.getBlockEntity() instanceof TieredPower.ExchangerBE ex) ex.writeJade(info);
            if (!info.isEmpty()) data.put("SenclyPower", info);
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclyPower");
            String kind = info.getString("Kind");
            if (kind.isBlank()) return;
            int fe = info.getInt("FE"), cap = info.getInt("Cap");
            switch (kind) {
                case "wind" -> {
                    int out = info.getInt("Out");
                    tip.add(Component.literal("风电出力 " + out + " FE/t · 海拔 Y=" + info.getInt("Y"))
                        .withStyle(out > 0 ? ChatFormatting.AQUA : ChatFormatting.GOLD));
                    tip.add(Component.literal("存电 " + fe + " / " + cap + " FE · 露天高处更高效"));
                }
                case "solar" -> {
                    int out = info.getInt("Out");
                    tip.add(Component.literal("光伏出力 " + out + " FE/t")
                        .withStyle(out > 0 ? ChatFormatting.AQUA : ChatFormatting.GOLD));
                    tip.add(Component.literal("存电 " + fe + " / " + cap + " FE · 白天露天自动发电"));
                }
                case "thermal" -> {
                    int out = info.getInt("Out");
                    tip.add(Component.literal("热电出力 " + out + " FE/t · 燃料 " + info.getInt("Fuel") + " · 余燃 " + info.getInt("Burn") + "t")
                        .withStyle(out > 0 ? ChatFormatting.AQUA : ChatFormatting.GOLD));
                    tip.add(Component.literal("存电 " + fe + " / " + cap + " FE · 支持煤/石墨/精炼燃油/煤块/烈焰棒"));
                }
                case "exchanger" -> {
                    boolean dis = info.getBoolean("Discharge");
                    int cellFe = info.getInt("CellFE");
                    tip.add(Component.literal(dis ? "放电模式 · 向电网输出 400 FE/t" : "充电模式 · 为蓄电池充能 400 FE/t")
                        .withStyle(dis ? ChatFormatting.GOLD : ChatFormatting.AQUA));
                    tip.add(Component.literal("蓄电池：" + (cellFe < 0 ? "空槽" : cellFe + " / " + TieredPower.CELL_CAP + " FE")
                        + " · 缓存 " + fe + " FE"));
                    tip.add(Component.literal("空手潜行右键切换充/放电模式"));
                }
            }
        }
    }

    private enum ChemReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() {
            return ResourceLocation.fromNamespaceAndPath("sencly", "chemical_reactor");
        }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if (target.getBlockEntity() instanceof ChemicalTower.ReactorBE be) {
                var status = new net.minecraft.nbt.CompoundTag();
                be.writeJade(status);
                data.put("SenclyChem", status);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var status = target.getServerData().getCompound("SenclyChem");
            String mode = status.getString("Mode");
            if (mode.isBlank()) return;
            boolean formed = status.getBoolean("Formed");
            if (formed) {
                int tiers = status.getInt("Tiers");
                double speed = plan.sencly.multiblock.MultiblockBlueprint.speedNumerator(tiers) / 2.0;
                tip.add(Component.literal(String.format("化工塔已成型 · %d 层（速度 %.1fx）", tiers, speed))
                    .withStyle(ChatFormatting.GREEN));
            } else {
                tip.add(Component.literal("化工塔未成型 · 缺 " + status.getInt("Missing") + " 处（右键投影蓝图）")
                    .withStyle(ChatFormatting.GOLD));
            }
            tip.add(Component.translatable("jade.sencly.chem." + mode)
                .withStyle(mode.equals("working") ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            if (formed) {
                var line = Component.literal(status.getInt("FE") + " FE");
                if (status.contains("Product")) {
                    line.append(" · ").append(ChemicalTower.item(status.getString("Product")).getDescription())
                        .append(" " + status.getInt("Progress") + "%");
                }
                tip.add(line);
            }
        }
    }

    private enum LogisticsReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() {
            return ResourceLocation.fromNamespaceAndPath("sencly", "logistics_tower");
        }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if (target.getBlockEntity() instanceof LogisticsTower.TowerBE be) {
                var info = new net.minecraft.nbt.CompoundTag();
                be.writeJade(info);
                data.put("SenclyLogistics", info);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclyLogistics");
            if (info.isEmpty()) return;
            boolean ils = info.getBoolean("ILS");
            boolean formed = info.getBoolean("Formed");
            String kind = ils ? "星际物流塔 ILS（7×7×8）" : "行星物流塔 PLS（DSP 小尖塔）";
            if (!formed) {
                tip.add(Component.literal(kind + " 未成型 · 缺 " + info.getInt("Missing") + " 处（右键全息投影）")
                    .withStyle(ChatFormatting.GOLD));
                return;
            }
            tip.add(Component.literal(kind + " · 频道 #" + info.getInt("Channel") + " 【" + info.getString("Mode") + "】")
                .withStyle(ChatFormatting.AQUA));
            String fleet = "无人机 " + info.getInt("Drones") + "/" + LogisticsMath.MAX_DRONES
                + (ils ? (" · 运输船 " + info.getInt("Vessels") + "/" + LogisticsMath.MAX_VESSELS) : "");
            tip.add(Component.literal(fleet + " · 存电 " + info.getInt("FE") + "/" + info.getInt("Cap") + " FE")
                .withStyle(ChatFormatting.GREEN));
            String filter = info.getString("Filter");
            int peers = info.getInt("Peers");
            tip.add(Component.literal("锁定货品：" + (filter.isEmpty() ? "全部兼容物料" : filter)
                + " · 在线对端 " + peers + " 座 · 调运 " + info.getInt("Trips") + " 次")
                .withStyle(peers > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY));
            if (info.contains("BulkOnly")) {
                tip.add(Component.literal("跨星起运 · " + (info.getBoolean("BulkOnly") ? "至少 16 件" : "有货即发")
                    + " · 调度器右键切换").withStyle(ChatFormatting.AQUA));
                if (info.contains("TitaniumReceived")) {
                    int count = info.getInt("TitaniumReceived");
                    tip.add(Component.literal("本队母港 · 首批粗钛 " + count + "/" + LogisticsMath.VESSEL_BATCH
                        + (count == LogisticsMath.VESSEL_BATCH ? " · 已到港" : " · 月球 / 火星来货"))
                        .withStyle(count == LogisticsMath.VESSEL_BATCH ? ChatFormatting.GREEN : ChatFormatting.LIGHT_PURPLE));
                }
            }
            tip.add(Component.literal(!info.getBoolean("Claimed") ? "未绑定 · 空手潜行右键认领"
                : (info.getBoolean("Public") ? "公共频道" : "仅队内") + " · 空手潜行点侧面底部切换公开状态"));
            tip.add(Component.literal("空手潜行点其余位置切模式 · 扳手右键切频道"));
        }
    }

    private enum DysonReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() {
            return ResourceLocation.fromNamespaceAndPath("sencly", "dyson_swarm");
        }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            var info = new net.minecraft.nbt.CompoundTag();
            if (target.getBlockEntity() instanceof DysonSwarm.EjectorBE ej) ej.writeJade(info);
            else if (target.getBlockEntity() instanceof DysonSwarm.ReceiverBE rx) rx.writeJade(info);
            else if (target.getBlockEntity() instanceof DysonSwarm.SiloBE silo) silo.writeJade(info);
            if (!info.isEmpty()) data.put("SenclyDyson", info);
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclyDyson");
            String kind = info.getString("Kind");
            if (kind.isBlank()) return;
            boolean formed = info.getBoolean("Formed");
            String title = kind.equals("ejector") ? "电磁轨道弹射器（5×3×5）"
                : kind.equals("silo") ? "垂直发射井（3×3×8）" : "射线接收站（5×5×4）";
            if (!formed) {
                tip.add(Component.literal(title + " 未成型 · 缺 " + info.getInt("Missing") + " 处（右键投影蓝图）")
                    .withStyle(ChatFormatting.GOLD));
                return;
            }
            boolean sky = info.getBoolean("Sky");
            int swarm = info.getInt("Swarm");
            int nodes = info.getInt("Nodes");
            if (!sky) {
                tip.add(Component.literal("⚠ 顶部发射/接收口被遮挡，需保持露天！").withStyle(ChatFormatting.RED));
            }
            if (kind.equals("ejector")) {
                tip.add(Component.literal("戴森云在轨太阳帆：" + swarm + " / " + DysonMath.MAX_SWARM_SAILS
                    + "（" + DysonMath.swarmProgressPercent(swarm) + "%）").withStyle(ChatFormatting.GOLD));
                tip.add(Component.literal("装弹 " + info.getInt("Sails") + " 帆 · 充能 "
                    + info.getInt("FE") + "/" + info.getInt("Cap") + " FE · 发射 " + info.getInt("Progress") + "%")
                    .withStyle(ChatFormatting.AQUA));
            } else if (kind.equals("silo")) {
                tip.add(Component.literal("戴森球结构节点：" + nodes + " / " + DysonMath.MAX_SHELL_NODES
                    + "（" + DysonMath.shellProgressPercent(nodes) + "%）").withStyle(ChatFormatting.GOLD));
                tip.add(Component.literal("装填 " + info.getInt("Rockets") + " 枚火箭 · 充能 "
                    + info.getInt("FE") + "/" + info.getInt("Cap") + " FE · 发射 " + info.getInt("Progress") + "%")
                    .withStyle(ChatFormatting.AQUA));
            } else {
                int out = info.getInt("Out");
                int lensTicks = info.getInt("LensTicks");
                tip.add(Component.literal("恒星射线出力：" + out + " FE/t" + (lensTicks > 0 ? "（引力透镜 1.5x）" : ""))
                    .withStyle(out > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY));
                tip.add(Component.literal("太阳帆 " + swarm + "/" + DysonMath.MAX_SWARM_SAILS
                    + " · 球体结构 " + nodes + "/" + DysonMath.MAX_SHELL_NODES
                    + " · 存电 " + info.getInt("FE") + "/" + info.getInt("Cap") + " FE")
                    .withStyle(ChatFormatting.AQUA));
                tip.add(Component.literal("引力透镜余量 " + info.getInt("LensReserve")
                    + "（手持透镜右键装入，潜行空手取出）"));
            }
        }
    }

    private enum CoalGenReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.fromNamespaceAndPath("sencly", "coal_generator"); }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if (target.getBlockEntity() instanceof CoalGenerator.Engine eng) {
                var info = new net.minecraft.nbt.CompoundTag();
                eng.writeJade(info);
                data.put("SenclyCoalGen", info);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclyCoalGen");
            if (info.isEmpty()) return;
            boolean redstone = info.getBoolean("Redstone");
            boolean working = info.getBoolean("Working");
            String state = redstone ? "红石暂停燃烧" : working ? "发电中 · 40 FE/t" : "待机 · 缺燃料或满电";
            tip.add(Component.literal(state).withStyle(working ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            tip.add(Component.literal("存电 " + info.getInt("FE") + " / " + info.getInt("Cap")
                + " FE · 煤炭 " + info.getInt("Fuel") + " · 余燃 " + info.getInt("Burn") + "t"));
        }
    }

    private enum AccumulatorReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.fromNamespaceAndPath("sencly", "accumulator"); }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if (target.getBlockEntity() instanceof PowerGrid.Bank bank) {
                var info = new net.minecraft.nbt.CompoundTag();
                bank.writeJade(info);
                data.put("SenclyAcc", info);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclyAcc");
            if (info.isEmpty()) return;
            int fe = info.getInt("FE"), cap = Math.max(1, info.getInt("Cap"));
            int pct = fe * 100 / cap;
            tip.add(Component.literal("蓄电 " + fe + " / " + cap + " FE（" + pct + "%）")
                .withStyle(pct > 20 ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            tip.add(Component.literal("充/放上限 " + info.getInt("Rate") + " FE/t · 支持比较器读数"));
        }
    }

    private enum TankReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.fromNamespaceAndPath("sencly", "fluid_tank"); }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if (target.getBlockEntity() instanceof LiquidTank.Reservoir tank) {
                var info = new net.minecraft.nbt.CompoundTag();
                tank.writeJade(info);
                data.put("SenclyTank", info);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclyTank");
            if (info.isEmpty()) return;
            int amt = info.getInt("Amount"), cap = info.getInt("Cap");
            if (amt <= 0) {
                tip.add(Component.literal("空罐 · 容量 " + cap + " mB").withStyle(ChatFormatting.GRAY));
            } else {
                tip.add(Component.literal(info.getString("Fluid") + " · " + amt + " / " + cap + " mB")
                    .withStyle(ChatFormatting.AQUA));
            }
        }
    }

    private enum PumpReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.fromNamespaceAndPath("sencly", "fluid_pump"); }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if (target.getBlockEntity() instanceof LiquidPipes.Motor motor) {
                var info = new net.minecraft.nbt.CompoundTag();
                motor.writeJade(info);
                data.put("SenclyPump", info);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclyPump");
            if (info.isEmpty()) return;
            boolean powered = info.getBoolean("Powered");
            tip.add(Component.literal(powered
                    ? ("红石激活 · 朝" + info.getString("Dir") + "泵送 250 mB/0.5s")
                    : ("未通红石 · 朝" + info.getString("Dir") + "（需红石信号驱动）"))
                .withStyle(powered ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            int amt = info.getInt("Amount");
            if (amt > 0) {
                tip.add(Component.literal("泵内暂存：" + info.getString("Fluid") + " " + amt + " mB"));
            }
        }
    }

    private enum WarehouseReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.fromNamespaceAndPath("sencly", "warehouse"); }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if (target.getBlockEntity() instanceof Warehouse.Stock stock) {
                var info = new net.minecraft.nbt.CompoundTag();
                stock.writeJade(info);
                data.put("SenclyWarehouse", info);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclyWarehouse");
            if (info.isEmpty()) return;
            tip.add(Component.literal("仓储已用 " + info.getInt("Used") + " / " + info.getInt("Cap")
                + " 格 · 共 " + info.getInt("Total") + " 件").withStyle(ChatFormatting.AQUA));
        }
    }

    private enum HatchReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.fromNamespaceAndPath("sencly", "multiblock_hatch"); }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            var info = new net.minecraft.nbt.CompoundTag();
            if (target.getBlockEntity() instanceof plan.sencly.multiblock.MultiblockBlocks.EnergyHatchBE eh) eh.writeJade(info);
            else if (target.getBlockEntity() instanceof plan.sencly.multiblock.MultiblockBlocks.ItemHatchBE ih) ih.writeJade(info);
            if (!info.isEmpty()) data.put("SenclyHatch", info);
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclyHatch");
            String kind = info.getString("Kind");
            if (kind.isBlank()) return;
            boolean linked = info.getBoolean("Linked");
            if (linked) {
                tip.add(Component.literal("✓ 已绑定主控 (" + info.getString("Ctrl") + ")").withStyle(ChatFormatting.GREEN));
            } else {
                tip.add(Component.literal("未绑定主控 · 请置于多方块底层外壳位").withStyle(ChatFormatting.GOLD));
            }
            if (kind.equals("energy")) {
                if (info.getBoolean("Output")) {
                    tip.add(Component.literal("发电输出仓 · 主控存电 " + info.getInt("FE") + " / " + info.getInt("Cap") + " FE")
                        .withStyle(ChatFormatting.GOLD));
                } else {
                    tip.add(Component.literal("仓内存电 " + info.getInt("FE") + " / " + info.getInt("Cap") + " FE · 速率 1,000 FE/t")
                        .withStyle(ChatFormatting.AQUA));
                }
            } else if (linked) {
                tip.add(Component.literal("代理主控槽位：" + info.getInt("Used") + " / " + info.getInt("Slots") + " 格已占")
                    .withStyle(ChatFormatting.AQUA));
            }
        }
    }

    @Override public void registerClient(IWailaClientRegistration registry) {
        registry.registerBlockComponent(LabReadout.INSTANCE, MatrixContent.Lab.class);
        registry.registerBlockComponent(ChemReadout.INSTANCE, ChemicalTower.ReactorBlock.class);
        registry.registerBlockComponent(LogisticsReadout.INSTANCE, LogisticsTower.TowerBlock.class);
        registry.registerBlockComponent(DysonReadout.INSTANCE, DysonSwarm.EjectorBlock.class);
        registry.registerBlockComponent(DysonReadout.INSTANCE, DysonSwarm.ReceiverBlock.class);
        registry.registerBlockComponent(DysonReadout.INSTANCE, DysonSwarm.SiloBlock.class);
        registry.registerBlockComponent(PowerReadout.INSTANCE, TieredPower.WindBlock.class);
        registry.registerBlockComponent(PowerReadout.INSTANCE, TieredPower.SolarBlock.class);
        registry.registerBlockComponent(PowerReadout.INSTANCE, TieredPower.ThermalBlock.class);
        registry.registerBlockComponent(PowerReadout.INSTANCE, TieredPower.ExchangerBlock.class);
        registry.registerBlockComponent(CoalGenReadout.INSTANCE, CoalGenerator.GeneratorBlock.class);
        registry.registerBlockComponent(AccumulatorReadout.INSTANCE, PowerGrid.Accumulator.class);
        registry.registerBlockComponent(TankReadout.INSTANCE, LiquidTank.TankBlock.class);
        registry.registerBlockComponent(PumpReadout.INSTANCE, LiquidPipes.Pump.class);
        registry.registerBlockComponent(WarehouseReadout.INSTANCE, Warehouse.WarehouseBlock.class);
        registry.registerBlockComponent(HatchReadout.INSTANCE, plan.sencly.multiblock.MultiblockBlocks.EnergyHatchBlock.class);
        registry.registerBlockComponent(HatchReadout.INSTANCE, plan.sencly.multiblock.MultiblockBlocks.ItemHatchBlock.class);
        registry.registerBlockComponent(new Readout("deposit"),Industry.Deposit.class);
        registry.registerBlockComponent(new Readout("machine"),MachineBlock.class);
    }

    private record Readout(String name) implements IBlockComponentProvider {
        @Override public ResourceLocation getUid() {
            return ResourceLocation.fromNamespaceAndPath("sencly",name);
        }
        @Override public void appendTooltip(ITooltip tip,BlockAccessor target,IPluginConfig config) {
            var rules=Production.get(target.getLevel());
            long time=target.getLevel().getGameTime();
            if(target.getBlockEntity() instanceof OreCell cell) {
                tip.add(Component.literal("本格储量  "+cell.display(rules,time)).withStyle(ChatFormatting.AQUA));
                return;
            }
            if(!(target.getBlockEntity() instanceof Machine m)) return;
            if(m instanceof Dock dock) {
                tip.add(Component.literal(dock.status()+" · 朝"+dock.side()).withStyle(ChatFormatting.AQUA));
                if(!m.cargo.isEmpty()) tip.add(m.cargo.getHoverName());
                tip.add(Component.literal(dock.energy()));
                tip.add(Component.literal("空手取回 · 顶部供煤 · 红石暂停"));
            } else if(m instanceof Assembler a) {
                tip.add(Component.literal(a.job()+" · 出口朝"+a.side()).withStyle(ChatFormatting.AQUA));
                tip.add(a.status());
                tip.add(Component.literal("输入 "+a.buffered()+" 件 · 传送带或机顶木桶投料"));
                tip.add(Component.literal("调度器潜行右键切换 · 副手样品直选"));
            } else if(m instanceof Smelter f) {
                tip.add(Component.literal(f.status()+" · 出口朝"+m.side()).withStyle(ChatFormatting.AQUA));
                var raw=m.cargo.isEmpty()?Component.literal("原料"):m.cargo.getHoverName().copy();
                var product=m.head.isEmpty()?Component.literal("成品"):m.head.getHoverName().copy();
                tip.add(raw.append(" "+m.cargo.getCount()+" → ").append(product).append(" "+m.head.getCount()+" · 余热 "+m.charge+" 次"));
            } else if(m instanceof Refiner r) {
                tip.add(Component.literal(r.status()+" · 出口朝"+m.side()).withStyle(ChatFormatting.AQUA));
                var raw=m.cargo.isEmpty()?Component.literal("原料"):m.cargo.getHoverName().copy();
                var product=m.head.isEmpty()?Component.literal("成品"):m.head.getHoverName().copy();
                tip.add(raw.append(" "+m.cargo.getCount()+" → ").append(product).append(" "+m.head.getCount()+" · 余热 "+m.charge+" 次"));
            } else if(m instanceof Sorter sorter) {
                tip.add(sorter.mode().copy().withStyle(ChatFormatting.AQUA));
                tip.add(Component.literal("背面和左侧进货 · 调度器潜行右键设置副手样品"));
                if(m.blocked) tip.add(Component.literal("等待指定出口接收").withStyle(ChatFormatting.GOLD));
            } else if(m instanceof Splitter s) {
                tip.add(s.mode().copy().withStyle(ChatFormatting.AQUA));
                if(m.blocked) tip.add(Component.literal("等待出口接收").withStyle(ChatFormatting.GOLD));
                tip.add(Component.literal("带箭头指向本机为入，其余为出 · 堵塞自动跳过"));
            } else if(m.belt) {
                if(m.extract) tip.add(Component.literal("后方取货已开启").withStyle(ChatFormatting.AQUA));
                var item=m.head.isEmpty()?m.cargo:m.head;
                tip.add(Component.literal("朝"+m.side()+" · 4 件/秒 · ").append(
                    item.isEmpty()?Component.literal("空载"):item.getHoverName()));
                if(m.blocked) tip.add(Component.literal("等待下游接收，检查方向和仓容").withStyle(ChatFormatting.GOLD));
            } else {
                OreCell cell=m.ore();
                String ore=cell==null?"正下方没有露天矿":cell.display(rules,time);
                tip.add(Component.literal("余量 "+ore+" · 暂存 "+m.cargo.getCount()+"/64").withStyle(ChatFormatting.AQUA));
                tip.add(Component.literal(m.speed(rules)+" 份/秒 · 朝"+m.side()+" · "+
                    (rules.fuel()?"燃料 "+m.charge+" 次":"免燃料")));
                if(m.cargo.getCount()>=Machine.CAPACITY) tip.add(Component.literal("满仓暂停 · 空手右键收取").withStyle(ChatFormatting.GOLD));
                else if(rules.fuel() && m.charge==0) tip.add(Component.literal("右键加煤或从机顶容器补给"));
            }
        }
    }
}
