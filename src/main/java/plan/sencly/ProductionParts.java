package plan.sencly;

/** Stable identifiers shared by work orders and the creative inventory. */
final class ProductionParts {
    private ProductionParts() {}
    static final String[] ALL = {
        "pallet_reaction_tray",
        "pallet_research_glass",
        "pallet_guidance_beacon",
        "pallet_power_spine",
        "pallet_pipe_rack",
        "pallet_freight_trunk",
        "pallet_berth_deck",
        "pallet_logistics_casing",
        "pallet_chem_casing",
        "pallet_machine_casing",
        "pallet_lift_shaft",
        "pallet_load_beam",
        "ducted_fan",
        "roller_set",
        "timing_tensioner",
        "guide_rail",
        "feed_pump",
        "circulation_pump",
        "cryopump",
        "press_ram",
        "hydraulic_clamp",
        "pick_head",
        "alignment_stage",
        "gantry_hoist",
        "process_board",
        "nav_module",
        "routing_chip",
        "stellar_chip",
        "pressure_frame",
        "copper_bus",
        "graphene",
        "carbon_nanotube",
        "organic_crystal",
        "titanium_crystal",
        "casimir_crystal",
        "strange_matter",
        "antimatter",
        "critical_photon",
        "annihilation_sphere",
        "antimatter_fuel_rod",
        "magnet",
        "magnetic_coil",
        "artificial_star_core",
    };

    static void init() {
        for (String id : ALL) Sencly.part(id);
        LegacyNames.bind();
    }
}
