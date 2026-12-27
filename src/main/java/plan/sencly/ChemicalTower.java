package plan.sencly;

import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.multiblock.TierBenefits;

/** Stable products and casing registry. Process orders are loaded from data packs. */
public final class ChemicalTower {
    private ChemicalTower(){}
    static int channels(int revision,int tier){
        return revision==1?(tier>=3?2:1):TierBenefits.lanes(tier);
    }
    static int cost(ProcessPlant plant,int rate,int quoted){
        if(!plant.station.equals("chemical_reactor")||!(plant instanceof MultiblockHost host)
                ||MultiblockHost.version(host)==1)return rate;
        return TierBenefits.workCost(rate,plant.tiers,quoted);
    }
    static final DeferredBlock<ProcessMachines.Controller> REACTOR=ProcessMachines.BLOCKS.get("chemical_reactor");
    static final DeferredBlock<Block> CHEM_CASING = Industry.BLOCKS.registerBlock("chem_casing", Block::new,
        Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    static final DeferredItem<BlockItem> CHEM_CASING_ITEM = Sencly.ITEMS.registerItem("chem_casing",
        p -> ItemHints.block(CHEM_CASING.get(), p, "chem_casing"));
    public static final DeferredItem<Item> GRAPHITE = Sencly.part("graphite");
    public static final DeferredItem<Item> SULFUR_DUST = Sencly.part("sulfur_dust");
    public static final DeferredItem<Item> SULFURIC_ACID = Sencly.part("sulfuric_acid");
    public static final DeferredItem<Item> REFINED_FUEL = Sencly.part("refined_fuel");
    public static final DeferredItem<Item> PLASTIC_SHEET = Sencly.part("plastic_sheet");
    public static final DeferredItem<Item> SILICON_WAFER = Sencly.part("silicon_wafer");

    static void register(IEventBus bus){ProcessMachines.register(bus);}
}
