package plan.sencly;

import static plan.sencly.Words.tr;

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
        registry.registerBlockDataProvider(ChemReadout.INSTANCE, ProcessPlant.class);
        registry.registerBlockDataProvider(LogisticsReadout.INSTANCE, LogisticsTower.TowerBE.class);
        registry.registerBlockDataProvider(DysonReadout.INSTANCE, DysonSwarm.EjectorBE.class);
        registry.registerBlockDataProvider(DysonReadout.INSTANCE, DysonSwarm.ReceiverBE.class);
        registry.registerBlockDataProvider(DysonReadout.INSTANCE, DysonSwarm.SiloBE.class);
        registry.registerBlockDataProvider(PowerReadout.INSTANCE, TieredPower.GeneratorBE.class);
        registry.registerBlockDataProvider(PowerReadout.INSTANCE, TieredPower.ExchangerBE.class);
        registry.registerBlockDataProvider(CoalGenReadout.INSTANCE, CoalGenerator.Engine.class);
        registry.registerBlockDataProvider(AccumulatorReadout.INSTANCE, PowerGrid.Bank.class);
        registry.registerBlockDataProvider(TankReadout.INSTANCE, LiquidTank.Reservoir.class);
        registry.registerBlockDataProvider(PumpReadout.INSTANCE, LiquidPipes.Motor.class);
        registry.registerBlockDataProvider(WarehouseReadout.INSTANCE, Warehouse.Stock.class);
        registry.registerBlockDataProvider(SubstationReadout.INSTANCE, Substation.Unit.class);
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
                tip.add(tr("info.lab",tiers,speed)
                    .withStyle(ChatFormatting.GREEN));
            } else {
                tip.add(tr("info.bench",status.getInt("Missing"))
                    .withStyle(ChatFormatting.GOLD));
            }
            boolean research = mode.equals("research");
            tip.add(Component.translatable("jade.sencly.lab." + mode)
                .withStyle(research || mode.equals("working") ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            if (status.contains("LockedProduct")) {
                tip.add(MatrixManufacturer.item(status.getString("LockedProduct")).getDescription()
                    .copy().withStyle(ChatFormatting.YELLOW));
            }
            if (research) {
                int fe = status.getInt("FE");
                int stored = status.getInt("StoredMatrices");
                if (status.contains("TargetId")) {
                    int pct = status.getInt("ResearchPct");
                    int eta = status.getInt("ResearchEta");
                    boolean active = status.getBoolean("ResearchActive");
                    int missing = status.getInt("ResearchMissing");
                    String etaText;
                    if (fe < MatrixManufacturer.RATE) etaText = tr("tech.lab_unpowered").getString();
                    else if (missing != 0) {
                        var colors = new java.util.StringJoiner("/");
                        for (int i = 0; i < 6; i++) if ((missing & (1 << i)) != 0)
                            colors.add(tr("tech.currency." + i).getString().replace("矩阵", ""));
                        etaText = tr("tech.lab_missing", colors + "矩阵").getString();
                    } else if (eta > 0) etaText = eta >= 60 ? eta / 60 + "分" + eta % 60 + "秒" : eta + "秒";
                    else etaText = tr("tech.lab_sync").getString();
                    active &= fe >= MatrixManufacturer.RATE;
                    tip.add(Component.literal(active ? "正在研究：" : "已选课题：")
                        .append(plan.sencly.research.Research.targetTitle(status.getString("TargetId")))
                        .append("  " + pct + "% · " + etaText)
                        .withStyle(active ? ChatFormatting.AQUA : ChatFormatting.GOLD));
                }
                tip.add(Component.literal("矩阵缓存 " + stored + " 个 · " + fe + " FE")
                    .withStyle(stored > 0 ? ChatFormatting.WHITE : ChatFormatting.GRAY));
            } else {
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
                    tip.add(tr("info.wind",out,info.getInt("Y"))
                        .withStyle(out > 0 ? ChatFormatting.AQUA : ChatFormatting.GOLD));
                    tip.add(tr("info.wind_cap",fe,cap));
                }
                case "solar" -> {
                    int out = info.getInt("Out");
                    tip.add(tr("info.solar",out)
                        .withStyle(out > 0 ? ChatFormatting.AQUA : ChatFormatting.GOLD));
                    tip.add(tr("info.solar_cap",fe,cap));
                }
                case "thermal" -> {
                    int out = info.getInt("Out");
                    tip.add(tr("info.thermal",out,info.getInt("Fuel"),info.getInt("Burn"))
                        .withStyle(out > 0 ? ChatFormatting.AQUA : ChatFormatting.GOLD));
                    tip.add(tr("dock.buffer",fe,cap));
                }
                case "geothermal" -> {
                    int out = info.getInt("Out");
                    tip.add(Component.translatable("message.sencly.geothermal.status", out, fe, cap)
                        .withStyle(out > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY));
                }
                case "exchanger" -> {
                    boolean dis = info.getBoolean("Discharge");
                    int cellFe = info.getInt("CellFE");
                    tip.add(tr(dis?"info.discharge":"info.charge",TieredPower.EXCHANGER_RATE)
                        .withStyle(dis ? ChatFormatting.GOLD : ChatFormatting.AQUA));
                    tip.add(tr("info.cell",cellFe<0?tr("dock.missing"):cellFe+" / "+TieredPower.CELL_CAP+" FE",fe));
                    tip.add(tr("info.toggle"));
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
            if (target.getBlockEntity() instanceof ProcessPlant be) {
                var status = new net.minecraft.nbt.CompoundTag();
                be.writeJade(status);
                data.put("SenclyChem", status);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var status = target.getServerData().getCompound("SenclyChem");
            if(!status.contains("Mode"))return;
            tip.add(Component.translatable("plant.sencly.state."+status.getString("Mode")));
            tip.add(Component.translatable("plant.sencly.live",status.getInt("FE"),status.getInt("Heat"),
                status.getInt("Pressure"),status.getInt("Channels")));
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
            if(!info.getBoolean("Formed")){
                tip.add(Component.translatable("freight.sencly.offline",info.getInt("Missing")).withStyle(ChatFormatting.GOLD));
                return;
            }
            tip.add(Component.translatable("freight.sencly.readout",info.getInt("Supply"),info.getInt("Demand"),
                info.getInt("Trips")).withStyle(ChatFormatting.AQUA));
            tip.add(Component.translatable("freight.sencly.fleet",info.getInt("Drones"),info.getInt("Vessels")));
            tip.add(Component.literal(info.getInt("Energy")+" / "+info.getInt("Capacity")+" FE").withStyle(ChatFormatting.YELLOW));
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
            if(info.isEmpty())return;
            if(!info.getBoolean("Formed")){
                tip.add(Component.translatable("orbit.sencly.offline",info.getInt("Missing")).withStyle(ChatFormatting.GOLD));
                return;
            }
            if(!info.getBoolean("Sky"))tip.add(Component.translatable("orbit.sencly.blocked").withStyle(ChatFormatting.RED));
            tip.add(Component.translatable("orbit.sencly.readout",info.getInt("Ring")+1,info.getInt("Sails"),
                info.getInt("Nodes")).withStyle(ChatFormatting.GOLD));
            tip.add(Component.translatable("orbit.sencly.stock",info.getInt("Fuel"),info.getInt("FE"),info.getInt("Progress")));
            if(info.getInt("Kind")==2){
                tip.add(Component.translatable("orbit.sencly.output",info.getInt("Output"),
                    info.getInt("Lens")/20).withStyle(ChatFormatting.AQUA));
                if(info.getBoolean("Photons")){
                    if(info.getBoolean("Full"))
                        tip.add(Component.translatable("orbit.sencly.beam_full").withStyle(ChatFormatting.RED));
                    else if(info.getInt("Lens")==0&&info.getInt("Fuel")==0)
                        tip.add(Component.translatable("orbit.sencly.beam_lens").withStyle(ChatFormatting.GOLD));
                    else
                        tip.add(Component.translatable("orbit.sencly.beam_collect").withStyle(ChatFormatting.LIGHT_PURPLE));
                }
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
            var state=tr(redstone?"dock.pause":working?"info.generating":"info.idle",CoalGenerator.RATE);
            tip.add(state.withStyle(working?ChatFormatting.AQUA:ChatFormatting.GOLD));
            tip.add(tr("info.coal",info.getInt("FE"),info.getInt("Cap"),info.getInt("Fuel"),info.getInt("Burn")));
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
            tip.add(tr("info.bank",fe,cap,pct)
                .withStyle(pct > 20 ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            tip.add(tr("info.rate",info.getInt("Rate")));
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
                tip.add(tr("info.tank",cap).withStyle(ChatFormatting.GRAY));
            } else {
                tip.add(Component.translatable(info.getString("Fluid")).append(" · " + amt + " / " + cap + " mB")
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
            tip.add(tr(powered?"info.pump":"info.signal",tr("dir."+info.getString("Dir")),LiquidPipes.RATE)
                .withStyle(powered ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            int amt = info.getInt("Amount");
            if (amt > 0) {
                tip.add(tr("info.volume",Component.translatable(info.getString("Fluid")),amt));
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
            tip.add(tr("info.stock",info.getInt("Used"),info.getInt("Cap"),info.getInt("Total")).withStyle(ChatFormatting.AQUA));
        }
    }

    private enum SubstationReadout implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.fromNamespaceAndPath("sencly", "substation"); }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if (target.getBlockEntity() instanceof Substation.Unit unit) {
                var info = new net.minecraft.nbt.CompoundTag();
                unit.writeJade(info);
                data.put("SenclySubstation", info);
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var info = target.getServerData().getCompound("SenclySubstation");
            if (info.isEmpty()) return;
            if (info.getBoolean("Transformer")) {
                tip.add(Component.translatable("grid.sencly.transformer",
                    info.getInt("InV"), info.getInt("OutV"), info.getInt("Sent"), tr("dir." + info.getString("Face")))
                    .withStyle(ChatFormatting.AQUA));
            } else {
                boolean formedStar = info.getBoolean("Star") && info.getBoolean("Formed");
                tip.add(Component.translatable(formedStar ? "grid.sencly.star_reactor" : "grid.sencly.generation",
                    info.getInt("Gen"), info.getInt("Sent"), info.getInt("FE"), info.getInt("Fuel"))
                    .withStyle(formedStar ? ChatFormatting.GOLD : ChatFormatting.AQUA));
                tip.add(tr("dock.buffer", info.getInt("FE"), info.getInt("Cap")));
            }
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
                tip.add(tr("info.bound",info.getString("Ctrl")).withStyle(ChatFormatting.GREEN));
            } else {
                tip.add(tr("info.loose").withStyle(ChatFormatting.GOLD));
            }
            if (kind.equals("energy")) {
                if (info.getBoolean("Output")) {
                    tip.add(tr("info.generator",info.getInt("FE"),info.getInt("Cap"),Production.number(info.getInt("Rate")))
                        .withStyle(ChatFormatting.GOLD));
                } else {
                    tip.add(tr("info.inlet",info.getInt("FE"),info.getInt("Cap"),Production.number(info.getInt("Rate")))
                        .withStyle(ChatFormatting.AQUA));
                }
            } else if (linked) {
                tip.add(tr("info.side",Component.translatable(info.getString("Role")),
                    info.contains("Dir")?tr("dir."+info.getString("Dir")):"*").withStyle(ChatFormatting.AQUA));
                if(info.contains("Sort"))tip.add(Component.translatable("media.sencly.filter",Component.translatable(info.getString("Sort"))));
                if(info.contains("Slots"))tip.add(tr("info.slots",info.getInt("Used"),info.getInt("Slots")));
                if(info.contains("Slots")||info.contains("Tanks"))
                    tip.add(tr(info.contains("Tanks")?"info.fluid_rate":"info.goods_rate",info.getInt("Moved")));
                for(int i=0;i<Math.min(8,info.getInt("Tanks"));i++)if(info.getInt("Amount"+i)>0)
                    tip.add(tr("info.volume",Component.translatable(info.getString("Type"+i)),info.getInt("Amount"+i)));
            }
        }
    }

    @Override public void registerClient(IWailaClientRegistration registry) {
        registry.registerBlockComponent(LabReadout.INSTANCE, MatrixContent.Lab.class);
        registry.registerBlockComponent(ChemReadout.INSTANCE, ProcessMachines.Controller.class);
        registry.registerBlockComponent(LogisticsReadout.INSTANCE, LogisticsTower.TowerBlock.class);
        registry.registerBlockComponent(DysonReadout.INSTANCE, DysonSwarm.EjectorBlock.class);
        registry.registerBlockComponent(DysonReadout.INSTANCE, DysonSwarm.ReceiverBlock.class);
        registry.registerBlockComponent(DysonReadout.INSTANCE, DysonSwarm.SiloBlock.class);
        registry.registerBlockComponent(PowerReadout.INSTANCE, TieredPower.WindBlock.class);
        registry.registerBlockComponent(PowerReadout.INSTANCE, TieredPower.SolarBlock.class);
        registry.registerBlockComponent(PowerReadout.INSTANCE, TieredPower.ThermalBlock.class);
        registry.registerBlockComponent(PowerReadout.INSTANCE, TieredPower.GeothermalBlock.class);
        registry.registerBlockComponent(PowerReadout.INSTANCE, TieredPower.ExchangerBlock.class);
        registry.registerBlockComponent(CoalGenReadout.INSTANCE, CoalGenerator.GeneratorBlock.class);
        registry.registerBlockComponent(AccumulatorReadout.INSTANCE, PowerGrid.Accumulator.class);
        registry.registerBlockComponent(TankReadout.INSTANCE, LiquidTank.TankBlock.class);
        registry.registerBlockComponent(PumpReadout.INSTANCE, LiquidPipes.Pump.class);
        registry.registerBlockComponent(WarehouseReadout.INSTANCE, Warehouse.WarehouseBlock.class);
        registry.registerBlockComponent(SubstationReadout.INSTANCE, Substation.Plant.class);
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
                tip.add(tr("info.ore",cell.display(rules,time)).withStyle(ChatFormatting.AQUA));
                return;
            }
            if(!(target.getBlockEntity() instanceof Machine m)) return;
            if(m instanceof Dock dock) {
                tip.add(tr("info.side",dock.status(),dock.side()).withStyle(ChatFormatting.AQUA));
                if(!m.cargo.isEmpty()) tip.add(m.cargo.getHoverName());
                tip.add(dock.energy());
                tip.add(tr("info.dock"));
            } else if(m instanceof Assembler a) {
                tip.add(tr("info.side",a.job(),a.side()).withStyle(ChatFormatting.AQUA));
                tip.add(a.status());
                tip.add(tr("info.material",a.buffered()));
                tip.add(tr("info.plan"));
            } else if(m instanceof Smelter || m instanceof Refiner) {
                var mode=m instanceof Smelter smelter?smelter.status():((Refiner)m).status();
                tip.add(tr("info.side",mode,m.side()).withStyle(ChatFormatting.AQUA));
                var raw=m.cargo.isEmpty()?tr("info.raw"):m.cargo.getHoverName();
                var product=m.head.isEmpty()?tr("info.result"):m.head.getHoverName();
                tip.add(tr("info.recipe",raw,m.cargo.getCount(),product,m.head.getCount(),m.charge));
            } else if(m instanceof BundleStation) {
                tip.add(tr("info.pair",m.side(),m.cargo.getCount()).withStyle(ChatFormatting.AQUA));
                if(!m.cargo.isEmpty())tip.add(m.cargo.getHoverName());
            } else if(m instanceof Sorter sorter) {
                tip.add(sorter.mode().copy().withStyle(ChatFormatting.AQUA));
                tip.add(tr("info.sort"));
                if(m.blocked) tip.add(tr("info.outlet").withStyle(ChatFormatting.GOLD));
            } else if(m instanceof PrioritySplitter ps) {
                tip.add(ps.mode().copy().withStyle(ChatFormatting.AQUA));
                if(m.blocked) tip.add(tr("info.outlet").withStyle(ChatFormatting.GOLD));
                tip.add(Component.translatable("tip.sencly.priority_splitter.2").withStyle(ChatFormatting.GRAY));
            } else if(m instanceof Splitter s) {
                tip.add(s.mode().copy().withStyle(ChatFormatting.AQUA));
                if(m.blocked) tip.add(tr("info.outlet").withStyle(ChatFormatting.GOLD));
                tip.add(tr("info.split"));
            } else if(m.belt) {
                if(m.extract) tip.add(tr("belt.auto").withStyle(ChatFormatting.AQUA));
                var item=m.head.isEmpty()?m.cargo:m.head;
                tip.add(tr("info.belt",m.side(),m.rate,item.isEmpty()?tr("info.empty"):item.getHoverName()));
                if(m.blocked) tip.add(tr("info.jam").withStyle(ChatFormatting.GOLD));
            } else {
                OreCell cell=m.ore();
                var ore=cell==null?tr("mine.below"):cell.display(rules,time);
                tip.add(tr("info.reserve",ore,m.cargo.getCount()).withStyle(ChatFormatting.AQUA));
                tip.add(tr("info.miner",m.speed(rules),m.side(),m.powerStatus(rules)));
                if(m.cargo.getCount()>=Machine.CAPACITY) tip.add(tr("info.full").withStyle(ChatFormatting.GOLD));
                else if(rules.fuel()&&m.getBlockState().is(Industry.MINER.get())&&m.charge==0) tip.add(tr("info.refuel"));
            }
        }
    }
}
