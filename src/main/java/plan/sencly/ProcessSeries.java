package plan.sencly;

import java.util.*;

/** Thirteen buildable machines. A machine can accept several kinds of order, each
 * with its own source, power envelope and research. Only machines have a registry id. */
public final class ProcessSeries {
    private ProcessSeries() {}

    public record Model(String id, String machine, String source, String gate, int stages, int inlet,
                        List<String> programs) {
        public boolean hall() { return inlet == 0; }
        public boolean additional() { return !machine.equals(id); }
        public boolean requiresLine() { return !programs.isEmpty(); }
        public boolean prototypeOrder() { return source.equals("orbital_line") && stages > 1; }
        public boolean accepts(String path, int required) {
            return required <= stages && (programs.isEmpty() || programs.contains(path));
        }
        public boolean needsProof() {
            return requiresLine() || prototypeOrder() || source.equals("fusion_station") || source.equals("shipyard");
        }
        public String proof(String product) {
            if (requiresLine()) return commissioned(source,stages);
            if (source.equals("shipyard")) return "ground_test";
            if (source.equals("fusion_station")) return "operate_fusion_station";
            if (prototypeOrder()) return prototype(product);
            return "";
        }
        public int ticks(int base) {
            if (source.equals("fusion_station")) return Math.multiplyExact(base, 6);
            if (prototypeOrder()) return Math.multiplyExact(base, 4);
            if (source.equals("equipment_bench")) return Math.ceilDiv(base, 2);
            return hall() ? base : Math.multiplyExact(base, 2);
        }
        public int rate(int base) {
            if (source.equals("fusion_station")) return Math.min(inlet, base / 9);
            int percent = prototypeOrder() ? 40 : source.equals("equipment_bench") ? 180 : hall() ? 90 : 65;
            return Math.ceilDiv(base * percent, 100);
        }
    }

    private static Model hall(String id, String source, String gate) {
        return new Model(id,id,source,gate,1,0,List.of());
    }
    private static Model cell(String id, String source, String gate, int inlet) {
        return new Model(id,id,source,gate,1,inlet,List.of());
    }
    private static Model operation(String key, String machine, String source, String gate,
                                   int stages, int inlet, String... programs) {
        return new Model(key,machine,source,gate,stages,inlet,
            Arrays.stream(programs).map(name -> "process/" + name).toList());
    }

    public static final List<Model> ALL = List.of(
        cell("casting_pot", "oritech:foundry_block", "metallurgy", 1000),
        hall("roller_mill", "crusher", "mechanization"),
        hall("electrolysis_hall", "electrolyzer", "grid_engineering"),
        hall("sequencing_line", "sequencer", "precision"),
        hall("press_train", "servo_press", "shipbuilding"),
        hall("vacuum_battery", "vacuum_furnace", "wet_separation"),
        hall("well_cluster", "oil_derrick", "distillation"),
        cell("drum_washer", "wash_plant", "wet_separation", 1000),
        cell("bench_reactor", "chemical_reactor", "chemistry", 1000),
        cell("precision_cell", "processing_array", "parallel_fabrication", 4000),
        cell("mask_writer", "lithography_array", "lithography", 4000),
        cell("orbital_bench", "orbital_line", "orbital_fabrication", 16000),
        cell("pulse_fusion", "fusion_station", "fusion", 4000)
    );
    private static final List<Model> OPERATIONS = List.of(
        operation("casting", "vacuum_battery", "casting_pot", "industrial_furnace", 1, 0),
        operation("smelting", "vacuum_battery", "refiner", "metallurgy", 1, 0),
        operation("separation", "roller_mill", "mineral_separator", "wet_separation", 1, 0),
        operation("repair", "sequencing_line", "equipment_bench", "orbital_fabrication", 1, 0),
        operation("assembly", "sequencing_line", "assembler", "orbital_fabrication", 1, 0),
        operation("distillation", "bench_reactor", "fractionator", "distillation", 1, 4000),
        operation("synthesis", "bench_reactor", "reaction_plant", "continuous_chemistry", 1, 4000),
        operation("blast", "casting_pot", "blast_stack", "industrial_furnace", 1, 16000),
        operation("induction", "casting_pot", "induction_furnace", "metallurgy", 1, 4000),
        operation("heavy_assembly", "orbital_bench", "orbital_line", "gravity_matrix", 4, 16000),
        operation("shipbuilding", "orbital_bench", "shipyard", "orbital_fabrication", 1, 1000),
        operation("acid_leaching", "bench_reactor", "chemical_reactor", "titanium_metallurgy", 3, 4000,
            "loop_titanium_acid_leach"),
        operation("crystallization", "bench_reactor", "chemical_reactor", "information_matrix", 4, 4000,
            "casimir", "exotic_casimir", "casimir_reflux", "loop_optical_lamination"),
        operation("deposition", "bench_reactor", "chemical_reactor", "orbital_fabrication", 3, 4000,
            "loop_fire_ice_reforming", "nanotube_deposition"),
        operation("reflux", "bench_reactor", "fractionator", "distillation", 4, 16000,
            "fractional_second", "fractional_reflux", "fractional_vacuum", "loop_closed_chiller"),
        operation("cryogenics", "precision_cell", "processing_array", "gravity_matrix", 4, 16000,
            "loop_cryo_graviton", "photon_pair", "loop_cryo_antimatter", "charge_bottle"),
        operation("field_winding", "precision_cell", "processing_array", "gravity_matrix", 4, 16000,
            "array_singularity", "warper", "warper_continuous",
            "loop_unipolar_container", "loop_unipolar_ring", "loop_unipolar_warper"),
        operation("composites", "precision_cell", "processing_array", "gravity_matrix", 2, 4000,
            "prism_film", "array_steel", "loop_spiniform_braiding")
    );
    public static final List<Model> PROFILES = java.util.stream.Stream.concat(ALL.stream(),OPERATIONS.stream()).toList();
    private static final Map<String,Model> INDEX = new HashMap<>();
    private static final Map<String,List<Model>> TOOLS = new HashMap<>();
    static {
        for (var machine : ALL) {
            INDEX.put(machine.id(),machine);
            TOOLS.put(machine.id(),PROFILES.stream().filter(m -> m.machine().equals(machine.id())).toList());
        }
        var names=new HashSet<String>();
        for (var tool : PROFILES) {
            var owner = get(tool.machine());
            if (!names.add(tool.id()) || owner==null || owner.hall()!=tool.hall())
                throw new IllegalStateException("Invalid operation: "+tool.id());
        }
    }
    public static List<Model> tools(String id) { return TOOLS.getOrDefault(id,List.of()); }
    public static String commissioned(String source,int stage) { return "commission_"+source+"_"+stage; }
    public static boolean calibrates(String name) {
        return name.equals("chemical_reactor") || name.equals("processing_array") || name.equals("fractionator");
    }
    public static String expansion(String id) {
        if (id.equals("smelter")) id="refiner";
        for(var tool : PROFILES) if(tool.hall() && tool.source().equals(id)) return tool.machine();
        return "";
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
