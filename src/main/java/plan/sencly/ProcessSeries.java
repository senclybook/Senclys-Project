package plan.sencly;

import java.util.*;

/** Recipe families for dedicated workcells. The same table is exported to the offline production graph. */
public final class ProcessSeries {
    private ProcessSeries() {}

    public record Model(String id, String source, String gate, int stages, int inlet, List<String> programs) {
        public boolean hall() { return inlet == 0; }
        public boolean accepts(String path, int required) {
            // A calibration is performed on the original line. A portable machine cannot certify a copy.
            return !path.startsWith("process/calibrate_") && required <= stages
                && (programs.isEmpty() || programs.contains(path));
        }
        public boolean needsProof() {
            return id.equals("heavy_fixture") || source.equals("fusion_station") || source.equals("shipyard");
        }
        public String proof(String product) {
            if (source.equals("shipyard")) return "ground_test";
            if (source.equals("fusion_station")) return "operate_fusion_station";
            if (id.equals("heavy_fixture")) return prototype(product);
            return "";
        }
        public int ticks(int base) {
            if (source.equals("fusion_station")) return Math.multiplyExact(base, 6);
            if (id.equals("heavy_fixture")) return Math.multiplyExact(base, 4);
            if (id.equals("service_hangar")) return Math.ceilDiv(base, 2);
            return hall() ? base : Math.multiplyExact(base, 2);
        }
        public int rate(int base) {
            // Two slow strokes with a smaller peak, or 2/4 simultaneous jobs with shared drives.
            if (source.equals("fusion_station")) return Math.min(inlet, base / 9);
            int percent = id.equals("heavy_fixture") ? 40 : id.equals("service_hangar") ? 180 : hall() ? 90 : 65;
            return Math.ceilDiv(base * percent, 100);
        }
    }

    private static Model hall(String id, String source, String gate) {
        return new Model(id,source,gate,1,0,List.of());
    }
    private static Model cell(String id, String source, String gate, int inlet) {
        return new Model(id,source,gate,1,inlet,List.of());
    }
    private static Model calibrated(String id, String source, String gate, int stages, int inlet, String... programs) {
        return new Model(id,source,gate,stages,inlet,
            Arrays.stream(programs).map(name -> "process/" + name).toList());
    }

    public static final List<Model> ALL = List.of(
        cell("casting_pot", "oritech:foundry_block", "metallurgy", 1000),
        hall("casting_line", "casting_pot", "industrial_furnace"),
        hall("roller_mill", "crusher", "mechanization"),
        hall("tunnel_kiln", "refiner", "metallurgy"),
        hall("sorting_gallery", "mineral_separator", "wet_separation"),
        hall("electrolysis_hall", "electrolyzer", "grid_engineering"),
        hall("sequencing_line", "sequencer", "precision"),
        hall("press_train", "servo_press", "shipbuilding"),
        hall("vacuum_battery", "vacuum_furnace", "wet_separation"),
        hall("well_cluster", "oil_derrick", "distillation"),
        hall("service_hangar", "equipment_bench", "orbital_fabrication"),
        hall("assembly_hall", "assembler", "orbital_fabrication"),

        cell("drum_washer", "wash_plant", "wet_separation", 1000),
        cell("bench_reactor", "chemical_reactor", "chemistry", 1000),
        cell("bench_still", "fractionator", "distillation", 4000),
        cell("pressure_kettle", "reaction_plant", "continuous_chemistry", 4000),
        cell("arc_crucible", "blast_stack", "industrial_furnace", 16000),
        cell("precision_cell", "processing_array", "parallel_fabrication", 4000),
        cell("induction_pot", "induction_furnace", "metallurgy", 4000),
        cell("mask_writer", "lithography_array", "lithography", 4000),
        cell("orbital_bench", "orbital_line", "orbital_fabrication", 16000),

        // Field copies require proof of a successful run on the team's original large installation.
        new Model("heavy_fixture", "orbital_line", "gravity_matrix", 4, 16000, List.of()),
        cell("expedition_dock", "shipyard", "orbital_fabrication", 1000),
        cell("pulse_fusion", "fusion_station", "fusion", 4000),

        calibrated("leach_vat", "chemical_reactor", "titanium_metallurgy", 3, 4000,
            "copper_leach", "nickel_leach", "titanium_pickling", "loop_titanium_acid_leach"),
        calibrated("crystal_puller", "chemical_reactor", "information_matrix", 4, 4000,
            "organic_crystal", "titanium_crystal", "casimir", "exotic_casimir", "casimir_reflux",
            "loop_optical_lamination"),
        calibrated("carbon_depositor", "chemical_reactor", "orbital_fabrication", 3, 4000,
            "graphene", "exotic_fire_ice", "loop_fire_ice_reforming", "nanotube", "exotic_nanotube",
            "nanotube_deposition"),
        calibrated("reflux_skid", "fractionator", "distillation", 4, 16000,
            "fractional_second", "fractional_reflux", "fractional_vacuum", "loop_closed_chiller"),
        calibrated("cryo_cavity", "processing_array", "gravity_matrix", 4, 16000,
            "loop_cryo_graviton", "photon_pair", "loop_cryo_antimatter", "charge_bottle"),
        calibrated("flux_winder", "processing_array", "gravity_matrix", 4, 16000,
            "exotic_particle", "array_singularity", "warper", "warper_continuous",
            "loop_unipolar_container", "loop_unipolar_ring", "loop_unipolar_warper"),
        calibrated("composite_loom", "processing_array", "gravity_matrix", 2, 4000,
            "prism_film", "array_steel", "loop_spiniform_braiding")
    );

    private static final Map<String,Model> INDEX = new HashMap<>();
    static {
        for (var model : ALL) {
            if (INDEX.put(model.id(),model) != null) throw new IllegalStateException(model.id());
        }
    }
    public static String prototype(String product) { return "prototype_" + product.replace(':','_'); }
    public static boolean dock(String station) { return source(station).equals("shipyard"); }
    public static boolean generator(String station) { return source(station).equals("fusion_station"); }
    public static Model get(String id) { return INDEX.get(id); }
    public static String source(String id) {
        var model = get(id);
        return model == null ? id : model.source();
    }
}
