package plan.sencly.research;

import java.util.List;
import java.util.Map;

/** Manufacturing orders are distinct from the research that consumes their results. */
public final class StudyOrders {
    private StudyOrders() {}
    public static final int RATE=20, OUTPUT_COUNT=4;
    public record Batch(String product,int ticks,Map<String,Integer> inputs) {
        public Batch {
            inputs=Map.copyOf(inputs);
            if (inputs.isEmpty() || inputs.size()>8 || ticks<1 || inputs.values().stream().anyMatch(n->n<1))
                throw new IllegalArgumentException(product);
        }
        public String gate(){return ProductionPolicy.minimum(product);}
        public boolean needsTower(){return !gate().isEmpty();}
    }

    public static final List<Batch> ALL=List.of(
        new Batch("sencly:power_data",60,Map.of("minecraft:glass",2,"minecraft:redstone",1,"sencly:coil",1)),
        new Batch("sencly:material_data",100,Map.of("sencly:energy_substrate",1,"sencly:circuit",1,
            "sencly:coil",1,"sencly:vacuum_tube",1)),
        new Batch("sencly:fabrication_data",140,Map.of("sencly:structure_substrate",1,"sencly:processor",1,
            "sencly:micro_crystal",1,"sencly:process_board",1)),
        new Batch("sencly:routing_data",180,Map.of("sencly_stellaris:titanium_alloy",1,"sencly:nav_module",1,
            "sencly:silicon_wafer",2,"sencly:plastic_sheet",2)),
        new Batch("sencly:orbital_data",220,Map.of("sencly:routing_data",1,"sencly:graviton_lens",1,
            "sencly:casimir_crystal",1,"sencly:nav_module",1)),
        new Batch("sencly:deep_space_data",360,Map.of("sencly:routing_data",1,"sencly:orbital_data",1,
            "sencly:antimatter",2,"sencly:critical_photon",2)));
}
