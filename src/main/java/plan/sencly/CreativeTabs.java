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
                    "jetpack", "charging_dock", "visor_mk2", "extractor_mk2", "miner", "miner_mk2",
                    "copper_deposit", "iron_deposit", "coal_deposit", "redstone_deposit");
                if (BuiltInRegistries.ITEM.containsKey(Industry.RAW_TITANIUM))
                    add(output, "sencly", "titanium_deposit");
                // Generate power, distribute it, then run a processing line.
                add(output, "sencly", "coal_generator", "power_pole", "wire_spool", "power_cable",
                    "accumulator", "line_probe", "wind_turbine", "solar_panel", "thermal_generator",
                    "energy_cell", "energy_exchanger", "smelter", "crusher", "refiner", "assembler", "mute_button");
                // Solid and liquid transport.
                add(output, "sencly", "belt", "splitter", "sorter", "warehouse", "jam_alarm",
                    "fluid_tank", "fluid_pipe", "fluid_pump");
                // Intermediate materials in production order, then matrix research and chemistry.
                add(output, "sencly", "copper_wire", "coil", "machine_frame", "circuit", "motor",
                    "vacuum_tube", "circuit_board", "coated_board", "micro_crystal", "processor",
                    "turbine", "particle_container", "crystal_lattice", "matrix_lab",
                    "energy_substrate", "structure_substrate", "matrix_blue", "matrix_red",
                    "matrix_yellow", "matrix_purple", "matrix_green", "machine_casing",
                    "research_glass", "energy_hatch", "item_hatch", "structure_projector",
                    "chem_casing", "chemical_reactor", "graphite", "sulfur_dust", "sulfuric_acid",
                    "refined_fuel", "plastic_sheet", "silicon_wafer");
                add(output, "sencly", "steel_gear", "reinforced_frame", "servo_motor", "relay_board",
                    "alloy_steel", "silicon_boule", "photoresist", "sealed_frame",
                    "focus_lens", "logic_die", "flight_computer", "vector_motor",
                    "induction_furnace", "lithography_array", "induction_coil", "clean_filter",
                    "focus_array", "clean_casing");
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
                    "raw_titanium", "titanium_dust", "titanium_ingot", "titanium_alloy");
                add(output, "sencly", "space_warper", "logistics_casing", "planetary_tower",
                    "logistics_drone", "interstellar_tower", "logistics_vessel", "dyson_casing",
                    "rail_ejector", "solar_sail", "ray_receiver", "graviton_lens", "vertical_silo",
                    "carrier_rocket");
                add(output, "sencly", "titanium_frame", "maglev_motor", "photonic_core", "warp_drive",
                    "superconducting_ring", "quantum_core", "stellar_alloy", "stellar_frame",
                    "photon_film", "orbital_line", "phase_coil", "line_rail",
                    "line_arm", "ejector_rail", "receiver_mirror", "silo_brace");
                if (ModList.get().isLoaded("sencly_outpost")) {
                    add(output, "sencly", "star_core");
                    add(output, "sencly_outpost", "relay", "arc_sentry", "coil_round");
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
