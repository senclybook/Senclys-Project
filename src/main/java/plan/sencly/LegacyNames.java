package plan.sencly;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** 0.3 registry conversions. An alias resolves through the registry, including palettes and nested stacks.
 *  Never duplicate item instances or issue replacement rewards when loading a save. */
public final class LegacyNames {
    private LegacyNames() {}

    public static final Map<String, String> PATHS = Map.ofEntries(
        Map.entry("motor_lv", "motor"),
        Map.entry("motor_mv", "servo_motor"),
        Map.entry("motor_hv", "vector_motor"),
        Map.entry("motor_ev", "ducted_fan"),
        Map.entry("motor_iv", "maglev_motor"),
        Map.entry("motor_luv", "maglev_motor"),
        Map.entry("conveyor_lv", "roller_set"),
        Map.entry("conveyor_mv", "roller_set"),
        Map.entry("conveyor_hv", "timing_tensioner"),
        Map.entry("conveyor_ev", "timing_tensioner"),
        Map.entry("conveyor_iv", "guide_rail"),
        Map.entry("conveyor_luv", "guide_rail"),
        Map.entry("pump_lv", "feed_pump"),
        Map.entry("pump_mv", "feed_pump"),
        Map.entry("pump_hv", "circulation_pump"),
        Map.entry("pump_ev", "circulation_pump"),
        Map.entry("pump_iv", "cryopump"),
        Map.entry("pump_luv", "cryopump"),
        Map.entry("piston_lv", "press_ram"),
        Map.entry("piston_mv", "press_ram"),
        Map.entry("piston_hv", "hydraulic_clamp"),
        Map.entry("piston_ev", "hydraulic_clamp"),
        Map.entry("piston_iv", "hydraulic_clamp"),
        Map.entry("piston_luv", "hydraulic_clamp"),
        Map.entry("robot_arm_lv", "pick_head"),
        Map.entry("robot_arm_mv", "pick_head"),
        Map.entry("robot_arm_hv", "alignment_stage"),
        Map.entry("robot_arm_ev", "alignment_stage"),
        Map.entry("robot_arm_iv", "gantry_hoist"),
        Map.entry("robot_arm_luv", "gantry_hoist"),
        Map.entry("circuit_mv", "relay_board"),
        Map.entry("circuit_hv", "process_board"),
        Map.entry("circuit_ev", "nav_module"),
        Map.entry("circuit_iv", "routing_chip"),
        Map.entry("circuit_luv", "stellar_chip"),
        Map.entry("hull_mv", "reinforced_frame"),
        Map.entry("hull_hv", "sealed_frame"),
        Map.entry("hull_ev", "titanium_frame"),
        Map.entry("hull_iv", "pressure_frame"),
        Map.entry("hull_luv", "stellar_frame"),
        Map.entry("cable_mv", "copper_bus"),
        Map.entry("cable_hv", "plant_cable"),
        Map.entry("cable_ev", "grid_cable"),
        Map.entry("cable_iv", "transit_cable"),
        Map.entry("cable_luv", "superconducting_link"),
        Map.entry("matrix_blue", "power_data"),
        Map.entry("matrix_red", "material_data"),
        Map.entry("matrix_yellow", "fabrication_data"),
        Map.entry("matrix_purple", "routing_data"),
        Map.entry("matrix_green", "orbital_data"),
        Map.entry("matrix_white", "deep_space_data"),
        Map.entry("energy_hatch_mv", "plant_power_inlet"),
        Map.entry("energy_hatch_hv", "grid_power_inlet"),
        Map.entry("energy_hatch_ev", "transit_power_inlet")
    );

    public static String canonical(String id) {
        if (id.startsWith("sencly:")) return "sencly:" + canonical(id.substring(7));
        return PATHS.getOrDefault(id, id);
    }

    static void bind() {
        PATHS.forEach((oldName, name) -> {
            var from = ResourceLocation.fromNamespaceAndPath("sencly", oldName);
            var to = ResourceLocation.fromNamespaceAndPath("sencly", name);
            Sencly.ITEMS.addAlias(from, to);
            if (name.endsWith("_power_inlet")) Industry.BLOCKS.addAlias(from, to);
        });
    }
}
