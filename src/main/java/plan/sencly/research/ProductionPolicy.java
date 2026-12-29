package plan.sencly.research;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import plan.sencly.multiblock.MultiblockBlueprint;

/** Product and structure requirements shared with the offline industrial index. */
public final class ProductionPolicy {
    private ProductionPolicy() {}
    private static final Map<String,String> GATES=new LinkedHashMap<>();
    private static void bind(String technology,String paths) {
        if(!ResearchTree.NODES.containsKey(technology)) throw new IllegalArgumentException(technology);
        for(String path:paths.split(" ")){
            String key=path.contains(":")?path:"sencly:"+path;
            if(GATES.putIfAbsent(key,technology)!=null) throw new IllegalStateException(key);
        }
    }
    static {
        bind("energy","vacuum_furnace liquid_drum coke service_kit coal_tar mixed_tailings");
        bind("mechanization","sealed_bearing iron_concentrate nickel_concentrate recovery_pellet");
        bind("metallurgy","reduction_nozzle graphite pure_silicon sponge_silicon washed_sand");
        bind("chemistry","pitch fuel_pellet solar_panel crude_oil synthesis_gas hydrogen silica_slurry distillate heavy_oil spent_wash");
        bind("wet_separation","contact_bed nickel_mesh pump_rotor leach_residue nickel_oxide nickel_ingot sulfur_dust copper_concentrate spent_catalyst oxygen sulfur_dioxide sulfur_trioxide sulfuric_solution nickel_solution copper_solution");
        bind("structure","organic_crystal graphene coolant");
        bind("precision","jam_alarm photoresist sencly_outpost:laser_turret");
        bind("shipbuilding","propellant");
        bind("interstellar_flight","titanium_concentrate");
        bind("titanium_metallurgy","sencly_stellaris:titanium_dust titanium_crystal");
        bind("orbital_fabrication","carbon_nanotube vector_jetpack sencly_stellaris:pulse_cannon_module");
        bind("distillation","cracking_catalyst light_fraction");
        bind("continuous_chemistry","polymer_catalyst polyethylene ethylene");
        bind("cold_chain","deuterium");
        bind("gravity_matrix","birefringent_grain sencly_stellaris:warp_stabilizer");
        bind("fusion","fusion_pellet helium");
        bind("energy","sencly_outpost:arc_sentry");
        bind("flight_gear","thermal_jacket regulator sealed_liner magnetic_sole");
        bind("titanium_metallurgy","extractor_mk3 pulse_head cargo_brace");
        bind("planetary_logistics","sencly_outpost:mortar_silo sencly_outpost:he_shell");
        bind("interstellar_logistics","cargo_carousel sencly_outpost:shield_generator sencly_stellaris:heavy_hold_module");
        bind("precision","sensor_head radiator_panel thermal_tile flight_cell heat_exchanger sealed_manifold valve_bank clean_casing");
        bind("structure","insulating_tape process_seal energy_cell energy_exchanger");
        bind("shipbuilding","launch_cradle structural_rib fuel_injector magnetic_nozzle vacuum_joint");
        bind("information_matrix","control_rack graviton_lens casimir_crystal");
        bind("gravity_matrix","strange_matter");
        bind("chemistry","oil_derrick gas_pipe gas_pump gas_holder gas_cylinder");
        bind("mechanization","mineral_separator");
        bind("precision","equipment_bench");
        bind("energy","material_data energy_substrate accumulator thermal_generator copper_bus load_beam lift_shaft guidance_beacon power_spine cooling_loop exhaust_duct service_panel input_bus output_bus silencer");
        bind("mechanization","timing_tensioner timing_belt miner_mk2 sequencer priority_splitter factory_blueprint");
        bind("metallurgy","induction_furnace induction_coil alloy_steel silicon_boule refractory_lining");
        bind("chemistry","chemical_reactor chem_casing liquid_inlet liquid_outlet gas_inlet gas_outlet pipe_rack reaction_tray circulation_pump focus_lens plastic_sheet silicon_wafer refined_fuel");
        bind("structure","process_board structure_substrate fabrication_data crystal_lattice");
        bind("grid_engineering","plant_cable plant_power_inlet transformer plant_cell gas_turbine");
        bind("wet_separation","wash_plant electrolyzer");
        bind("precision","alignment_stage sealed_frame vector_motor particle_container servo_press");
        bind("lithography","lithography_array logic_die flight_computer clean_filter focus_array");
        bind("orbital_survey","sencly_stellaris:star_chart");
        bind("flight_gear","jetpack visor_mk2 extractor_mk2 eva_helmet eva_chest eva_legs eva_boots");
        bind("shipbuilding","shipyard keel_section propellant_tank avionics_bay thruster_pair attitude_pack heat_shield keel_clamp berth_deck hydraulic_clamp sencly_stellaris:orbital_thruster");
        bind("interstellar_flight","geothermal_generator");
        bind("titanium_metallurgy","sencly_stellaris:titanium_alloy titanium_frame miner_mk3");
        bind("orbital_fabrication","maglev_motor photonic_core ducted_fan line_arm line_rail orbital_line logistics_casing work_cell");
        bind("planetary_logistics","planetary_tower logistics_drone grid_cable grid_power_inlet grid_cell combined_cycle nav_module freight_trunk");
        bind("rapid_haul","maglev_belt guide_rail");
        bind("extraction","mining_field");
        bind("information_matrix","routing_data routing_chip photon_film solar_sail");
        bind("distillation","fractionator");
        bind("industrial_furnace","blast_stack");
        bind("continuous_chemistry","reaction_plant");
        bind("parallel_fabrication","processing_array");
        bind("interstellar_logistics","interstellar_tower logistics_vessel warp_drive gantry_hoist orbital_collector");
        bind("cold_chain","cryopump");
        bind("gravity_matrix","orbital_data superconducting_ring space_warper pressure_frame transit_cable transit_cell transit_power_inlet generator_bus");
        bind("fusion","fusion_station field_coil");
        bind("throughput","pair_loader pair_unloader");
        bind("stellar_materials","stellar_frame stellar_alloy phase_coil quantum_core");
        bind("dyson_swarm","rail_ejector ray_receiver vertical_silo stellar_chip ejector_rail silo_brace receiver_mirror carrier_rocket dyson_casing superconducting_link");
        bind("antimatter_engineering","critical_photon antimatter");
        bind("annihilation_containment","annihilation_sphere antimatter_fuel_rod");
        bind("universe_matrix","deep_space_data");
        bind("artificial_star","artificial_star_core stellar_generator");
        bind("antimatter_engineering","space_elevator landmark_anchor");
        bind("artificial_star","singularity_ring");
        for(var model:plan.sencly.ProcessSeries.ALL)bind(model.gate(),model.id());
    }

    public static Map<String,String> products() { return Collections.unmodifiableMap(GATES); }

    public static String minimum(String target) {
        String id=target.contains(":")?target:"sencly:"+target;
        if(id.startsWith("sencly:pallet_")) id="sencly:"+id.substring("sencly:pallet_".length());
        return GATES.getOrDefault(id,"");
    }

    public static String formation(MultiblockBlueprint bp,int tiers) {
        if(bp==MultiblockBlueprint.MATRIX_TOWER)return tiers>1?"parallel_lab":"energy";
        if(bp==MultiblockBlueprint.CHEMICAL_TOWER&&tiers>1)return "wet_separation";
        if(bp==MultiblockBlueprint.ORBITAL_LINE&&tiers>1)return "parallel_fabrication";
        return minimum(bp.controllerId());
    }
}
