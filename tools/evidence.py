"""Independent game actions for production reachability.

Rows describe a sufficient route using already available items/stations. They do not
give the player credit. The server records actual completions and the candidate
probe separately compares every signed process name with loaded recipes.
"""
ACTION_ROUTES = """
black_box
visor_scan visor
mineral_scan visor
mine_copper miner copper_deposit
mine_iron miner iron_deposit
ore_produced +mine_iron
belt_delivery belt +ore_produced
belt_pull belt minecraft:barrel
timed_delivery timing_belt +ore_produced
maglev_delivery maglev_belt +ore_produced
belt_probe line_probe belt
crank_visit create:hand_crank
electric_drill miner_mk2 coal_generator
field_drill miner_mk3 plant_power_inlet
charged charging_dock extractor
field_charge power_cell extractor
powered_lift jetpack
laser_mining extractor iron_deposit
eva_test eva_boots eva_chest eva_helmet eva_legs
crushed crusher minecraft:raw_iron
refined refiner +crushed
smelted smelter +mine_iron
assembled assembler +circuit
diverted splitter +belt_delivery
filtered sorter +belt_delivery
paired pair_loader +belt_delivery
unpaired pair_unloader +paired
scope power_cable terminal
transformed transformer power_cable plant_cable
cycle_power combined_cycle refined_fuel
gas_power gas_turbine refined_fuel
star_power stellar_generator antimatter_fuel_rod
star_reactor @stellar_generator antimatter_fuel_rod
infinite_research ^universe_matrix deep_space_data
telemetry_opened +black_box
blueprint_pasted factory_blueprint belt
priority_routed priority_splitter +belt_delivery
site_packed structure_projector @matrix_lab
research_tower @matrix_lab
lab_run @matrix_lab ^parallel_lab
parallel_run @orbital_line/2 logistics_drone
ground_test +order_process_first_ship
waybill_desk +black_box terminal
short_dock handoff +waybill_desk
warehouse_bound warehouse +waybill_desk
shuttle_launch +short_dock +warehouse_bound +mine_iron
dock_received +shuttle_launch
short_haul +dock_received +smelted
plant_haul +dock_received +order_process_banded_dry
standing_order +short_haul
process_at_mine +short_haul
process_on_arrival +short_haul
order_pause +shuttle_launch
order_copy +short_haul
orbit_departure +ground_test +survey
sample_stored +sample_return warehouse
manual_far_return +second_system
neutron_system +second_system space_warper
geothermal_power geothermal_generator +alien_landing
orbital_collector_deployed orbital_collector +orbit_departure
orbital_harvest +orbital_collector_deployed @interstellar_tower logistics_vessel
exoplanet_poi +alien_landing
space_derelict +orbit_departure
ship_refit sencly_stellaris:starship sencly_stellaris:pulse_cannon_module
drone_handover +delivery
liquid_delivery +delivery fluid_pump
gas_delivery +delivery gas_pump hydrogen
return_load +delivery
rerouted +delivery
stellar_delivery +freight_return +second_system space_warper
freight_processed +freight_return +order_process_raw_titanium_sort
front_online sencly_outpost:relay
stormbreak +front_online sencly_outpost:arc_sentry sencly_outpost:coil_round
laser_defense +front_online sencly_outpost:laser_turret
mortar_barrage +front_online sencly_outpost:mortar_silo sencly_outpost:he_shell
shield_online +front_online sencly_outpost:shield_generator
offworld_defense +front_online +alien_landing sencly_outpost:relay sencly_outpost:laser_turret
vector_flight vector_jetpack
orbit_design @rail_ejector
sail_launched +orbit_design solar_sail
node_online @vertical_silo carrier_rocket
node_repaired +node_online service_kit
sail_service +sail_launched ^automated_sails
orbital_grid +orbital_power transit_cable
critical_photon critical_photon
solar_trade +stellar_delivery +orbital_grid interstellar_tower
"""


def routes():
    for line in ACTION_ROUTES.strip().splitlines():
        name, *parts = line.split()
        yield name, parts


def quest_edges(g, steps):
    for key, q in steps.items():
        needs = {"quest:" + parent for parent in q.parents}
        if q.proof == "-":
            needs.add(q.focus)
        else:
            for number, clause in enumerate(q.proof.split("+")):
                accepted = f"accepted:{key}.{number}"
                for evidence in clause.split("|"):
                    proof = "tech:" + evidence[5:] if evidence.startswith("tech.") else "proof:" + evidence
                    g.add("alternative/" + proof, {proof}, {accepted})
                needs.add(accepted)
        g.add("task/" + key, needs, {"quest:" + key})
