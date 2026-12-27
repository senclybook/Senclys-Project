package plan.sencly;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Keep the pack's own equipment together without hiding third-party ingredients or recipes. */
final class CreativeTabs {
    private static final DeferredRegister<CreativeModeTab> TABS =
        DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "sencly");

    static {
        TABS.register("factory", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.sencly.factory"))
            .icon(() -> new ItemStack(Industry.ASSEMBLER.get()))
            .withTabsBefore(ResourceLocation.withDefaultNamespace("spawn_eggs"))
            .withSearchBar()
            .displayItems((parameters, output) -> {
                // Get equipped and set up a mine.
                add(output, "sencly", "terminal", "wrench", "power_cell", "visor", "extractor",
                    "jetpack", "vector_jetpack", "charging_dock", "visor_mk2", "extractor_mk2", "extractor_mk3", "eva_helmet", "eva_chest", "eva_legs", "eva_boots", "miner", "miner_mk2", "miner_mk3",
                    "prism_deposit","fire_ice_deposit","optical_grating_deposit","spiniform_deposit","unipolar_deposit","geothermal_vent","meteoric_ore","copper_deposit", "iron_deposit", "coal_deposit", "redstone_deposit");
                if (BuiltInRegistries.ITEM.containsKey(Industry.RAW_TITANIUM))
                    add(output, "sencly", "titanium_deposit");
                // Generate power, distribute it, then run a processing line.
                add(output, "sencly", "coal_generator", "power_pole", "wire_spool", "power_cable", "plant_cable", "grid_cable", "transit_cable", "superconducting_link",
                    "plant_cell","grid_cell","transit_cell","transformer","gas_turbine","combined_cycle","stellar_generator",
                    "accumulator", "line_probe", "wind_turbine", "solar_panel", "thermal_generator", "geothermal_generator",
                    "energy_cell", "energy_exchanger", "smelter", "crusher", "refiner", "assembler", "mute_button");
                // Solid and liquid transport.
                add(output, "sencly", "belt", "timing_belt", "maglev_belt", "pair_loader", "pair_unloader", "splitter", "priority_splitter", "sorter", "factory_blueprint", "warehouse", "handoff", "jam_alarm",
                    "fluid_tank", "fluid_pipe", "fluid_pump");
                // Intermediate materials in production order, then matrix research and chemistry.
                add(output, "sencly", "copper_wire", "coil", "machine_frame", "circuit", "motor",
                    "vacuum_tube", "circuit_board", "coated_board", "micro_crystal", "processor",
                    "turbine", "particle_container", "crystal_lattice", "matrix_lab",
                    "energy_substrate", "structure_substrate", "power_data", "material_data",
                    "fabrication_data", "routing_data", "orbital_data", "deep_space_data", "machine_casing",
                    "research_glass", "energy_hatch", "plant_power_inlet", "grid_power_inlet", "transit_power_inlet", "item_hatch", "structure_projector",
                    "chem_casing", "chemical_reactor", "graphite", "sulfur_dust", "sulfuric_acid",
                    "refined_fuel", "plastic_sheet", "silicon_wafer");
                add(output, "sencly", "steel_gear", "reinforced_frame", "servo_motor", "relay_board",
                    "alloy_steel", "silicon_boule", "photoresist", "sealed_frame",
                    "focus_lens", "logic_die", "flight_computer", "vector_motor",
                    "induction_furnace", "lithography_array", "induction_coil", "clean_filter",
                    "focus_array", "clean_casing");
                add(output,"sencly","gas_turbine","combined_cycle","stellar_generator","plant_cell","grid_cell","transit_cell",
                    "plant_cable","grid_cable","transit_cable","superconducting_link","transformer","construction_crate");
                for(var role:plan.sencly.multiblock.MultiblockBlocks.KIT.keySet())
                    add(output,"sencly",role.material.substring(7));
                add(output,"sencly","gas_holder","gas_pipe","gas_pump","liquid_drum","gas_cylinder",
                    "banded_deposit","sulfide_deposit","ironsand_deposit","oil_deposit","auriferous_deposit");
                for(var machine:ProcessMachines.DEVICES)if(!machine.equals("chemical_reactor"))add(output,"sencly",machine);
                // Manufacturing components and feedstock.
                add(output, "sencly", ProductionParts.ALL);
            })
            .build());
        TABS.register("space", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.sencly.space"))
            .icon(() -> new ItemStack(DysonSwarm.RAIL_EJECTOR_ITEM.get()))
            .withTabsAfter(ResourceLocation.fromNamespaceAndPath("sencly", "factory"))
            .withTabsBefore(ResourceLocation.withDefaultNamespace("spawn_eggs"))
            .withSearchBar()
            .displayItems((parameters, output) -> {
                // The core also runs without the optional Stellaris and Outpost modules.
                add(output, "sencly_stellaris", "star_chart", "orbital_thruster", "starship",
                    "raw_titanium", "titanium_dust", "titanium_ingot", "titanium_alloy",
                    "pulse_cannon_module", "warp_stabilizer", "heavy_hold_module");
                add(output, "sencly", "space_warper", "orbital_collector", "logistics_casing", "planetary_tower",
                    "logistics_drone", "interstellar_tower", "logistics_vessel", "dyson_casing",
                    "rail_ejector", "solar_sail", "ray_receiver", "graviton_lens", "vertical_silo",
                    "carrier_rocket");
                add(output, "sencly", "titanium_frame", "maglev_motor", "photonic_core", "warp_drive",
                    "superconducting_ring", "quantum_core", "stellar_alloy", "stellar_frame",
                    "photon_film", "orbital_line", "phase_coil", "line_rail",
                    "line_arm", "ejector_rail", "receiver_mirror", "silo_brace");
                if (ModList.get().isLoaded("sencly_outpost")) {
                    add(output, "sencly", "star_core");
                    add(output, "sencly_outpost", "relay", "arc_sentry", "coil_round", "laser_turret", "mortar_silo", "he_shell", "shield_generator");
                }
            }).build());
    }

    private CreativeTabs() {}

    static void register(IEventBus bus) {
        TABS.register(bus);
    }

    private static void add(CreativeModeTab.Output output, String namespace, String... ids) {
        for (String id : ids) {
            BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(namespace, id))
                .ifPresent(output::accept);
        }
    }
}
