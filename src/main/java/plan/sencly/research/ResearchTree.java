package plan.sencly.research;

import java.util.*;

/** Stable research keys survive changes to labels, icons, positions and laboratory recipes. */
public final class ResearchTree {
    public record Cost(int power, int material, int fabrication, int routing, int orbital, int deepSpace) {
        public Cost(int a,int b,int c) { this(a,b,c,0,0,0); }
        public Cost(int a,int b,int c,int d,int e) { this(a,b,c,d,e,0); }
        public Cost {
            if ((power|material|fabrication|routing|orbital|deepSpace) < 0)
                throw new IllegalArgumentException("negative cost");
        }
        public int[] quantities() { return new int[]{power,material,fabrication,routing,orbital,deepSpace}; }
        public Cost remaining(int[] invested) {
            if (invested == null) return this;
            int[] amounts = quantities();
            for (int i=0;i<amounts.length;i++) amounts[i]=Math.max(0,amounts[i]-invested[i]);
            return new Cost(amounts[0],amounts[1],amounts[2],amounts[3],amounts[4],amounts[5]);
        }
        public boolean covers(Cost c) {
            return power>=c.power && material>=c.material && fabrication>=c.fabrication
                && routing>=c.routing && orbital>=c.orbital && deepSpace>=c.deepSpace;
        }
        private static int discount(int amount) { return amount - amount / 5; }
        public Cost labCost() {
            return new Cost(discount(power), discount(material), discount(fabrication),
                discount(routing), discount(orbital), discount(deepSpace));
        }
    }
    public record Node(String id, List<String> parents, Cost cost, String evidence, String icon) {
        public String titleKey() { return "research.sencly."+id; }
        public Node(String id,List<String> parents,Cost cost) {
            this(id,parents,cost,"","sencly:power_data");
        }
        public Node {
            parents = List.copyOf(parents);
            if (!id.matches("[a-z][a-z_]*") || cost.equals(new Cost(0,0,0)))
                throw new IllegalArgumentException("invalid node " + id);
        }

        /** A space separates requirements, a slash indicates equivalent routes. */
        public String missing(Set<String> facts, Set<String> researched) {
            if (id.equals("parallel_fabrication") && !researched.contains("recovery") && !researched.contains("throughput"))
                return "specialty";
            if (!evidence.isEmpty()) for (var group : evidence.split(" "))
                if (Arrays.stream(group.split("/")).noneMatch(facts::contains)) return group.replace('/', '_');
            return "";
        }
    }
    public static final Map<String,Node> NODES = validate(List.of(
        // 单站完成第一项研究，随后用独立的制造塔和研究站衔接。
        new Node("energy", List.of(),
            new Cost(16,0,0,0,0,0), "power_data", "sencly:material_data"),
        new Node("mechanization", List.of("energy"),
            new Cost(32,16,0,0,0,0), "servo_motor", "sencly:timing_belt"),
        new Node("metallurgy", List.of("energy"),
            new Cost(48,24,0,0,0,0), "", "sencly:induction_furnace"),
        new Node("chemistry", List.of("energy"),
            new Cost(48,24,0,0,0,0), "", "sencly:chemical_reactor"),
        new Node("grid_engineering", List.of("mechanization"),
            new Cost(64,32,0,0,0,0), "", "sencly:transformer"),
        new Node("wet_separation", List.of("chemistry","mechanization","metallurgy"),
            new Cost(72,40,0,0,0,0), "", "sencly:wash_plant"),
        new Node("structure", List.of("metallurgy","chemistry","mechanization"),
            new Cost(96,48,0,0,0,0), "alloy_steel plastic_sheet", "sencly:fabrication_data"),
        // 结构矩阵消耗昂贵的处理器，用首条自动线即可备齐船坞课题。
        new Node("precision", List.of("structure","grid_engineering"),
            new Cost(96,56,28,0,0,0), "", "sencly:vector_motor"),
        new Node("parallel_lab", List.of("structure"),
            new Cost(64,40,20,0,0,0), "", "sencly:matrix_lab"),
        new Node("lithography", List.of("precision"),
            new Cost(128,72,36,0,0,0), "silicon_wafer", "sencly:lithography_array"),
        new Node("orbital_survey", List.of("structure"),
            new Cost(80,44,20,0,0,0), "", "sencly_stellaris:star_chart"),
        new Node("flight_gear", List.of("precision"),
            new Cost(88,48,24,0,0,0), "", "sencly:jetpack"),
        new Node("shipbuilding", List.of("lithography", "orbital_survey"),
            new Cost(144,88,44,0,0,0), "flight_computer survey", "sencly:shipyard"),
        // Phase III · 星舰航行与行星物流 (2-3 座矩阵塔并行扩展期)
        new Node("interstellar_flight", List.of("shipbuilding"),
            new Cost(160,96,56,0,0,0), "orbital_thruster", "sencly_stellaris:orbital_thruster"),
        new Node("titanium_metallurgy", List.of("interstellar_flight"),
            new Cost(192,112,68,0,0,0), "sample_return", "sencly_stellaris:titanium_alloy"),
        new Node("orbital_fabrication", List.of("titanium_metallurgy"),
            new Cost(224,132,80,0,0,0), "titanium_alloy", "sencly:orbital_line"),
        new Node("planetary_logistics", List.of("orbital_fabrication"),
            new Cost(256,152,96,0,0,0), "photonic_core", "sencly:planetary_tower"),
        // Phase IV · 信息矩阵与重工星港 (引入信息矩阵，多厂区物流扩产)
        new Node("rapid_haul", List.of("planetary_logistics","wet_separation"),
            new Cost(224,128,80,0,0,0), "", "sencly:maglev_belt"),
        new Node("extraction", List.of("planetary_logistics", "wet_separation"),
            new Cost(200,120,72,0,0,0), "", "sencly:mining_field"),
        new Node("information_matrix", List.of("planetary_logistics"),
            new Cost(288,172,104,0,0,0), "delivery", "sencly:routing_data"),
        new Node("recovery", List.of("wet_separation", "information_matrix"),
            new Cost(208,128,76,40,0,0), "", "sencly:mineral_separator"),
        new Node("throughput", List.of("information_matrix"),
            new Cost(208,128,76,40,0,0), "", "sencly:pair_loader"),
        new Node("distillation", List.of("information_matrix", "chemistry"),
            new Cost(256,152,92,52,0,0), "", "sencly:fractionator"),
        new Node("industrial_furnace", List.of("information_matrix", "metallurgy"),
            new Cost(256,152,92,52,0,0), "", "sencly:blast_stack"),
        new Node("continuous_chemistry", List.of("distillation"),
            new Cost(320,192,112,64,0,0), "", "sencly:reaction_plant"),
        new Node("parallel_fabrication", List.of("information_matrix"),
            new Cost(320,192,112,68,0,0), "", "sencly:processing_array"),
        new Node("interstellar_logistics", List.of("information_matrix", "parallel_fabrication"),
            new Cost(448,264,152,92,0,0), "logistics_drone", "sencly:interstellar_tower"),
        new Node("cold_chain", List.of("continuous_chemistry"),
            new Cost(352,208,128,84,0,0), "", "sencly:cryopump"),
        // Phase V · 引力、戴森与宇宙终局 (跨星系规模化矩阵塔集群)
        new Node("gravity_matrix", List.of("interstellar_logistics","wet_separation"),
            new Cost(576,344,212,128,0,0), "freight_return", "sencly:orbital_data"),
        new Node("fusion", List.of("gravity_matrix", "cold_chain"),
            new Cost(640,384,232,144,80,0), "", "sencly:fusion_station"),
        new Node("stellar_materials", List.of("gravity_matrix", "industrial_furnace"),
            new Cost(672,400,252,156,88,0), "superconducting_ring", "sencly:phase_coil"),
        new Node("dyson_swarm", List.of("stellar_materials","fusion","rapid_haul"),
            new Cost(832,496,316,200,112,0), "stellar_alloy", "sencly:rail_ejector"),
        new Node("antimatter_engineering", List.of("dyson_swarm"),
            new Cost(960,576,368,240,136,0), "orbital_power", "sencly:critical_photon"),
        new Node("annihilation_containment", List.of("antimatter_engineering"),
            new Cost(1120,672,432,288,164,0), "antimatter", "sencly:annihilation_sphere"),
        new Node("universe_matrix", List.of("annihilation_containment"),
            new Cost(1280,768,492,336,192,0), "antimatter_fuel_rod", "sencly:deep_space_data"),
        new Node("automated_sails", List.of("universe_matrix"),
            new Cost(0,0,300,192,120,48), "", "sencly:solar_sail"),
        new Node("logistics_autonomy", List.of("universe_matrix"),
            new Cost(0,0,300,192,120,48), "", "sencly:logistics_vessel"),
        new Node("remote_power", List.of("universe_matrix"),
            new Cost(0,0,360,240,144,64), "", "sencly:ray_receiver"),
        new Node("artificial_star", List.of("universe_matrix"),
            new Cost(1600,960,600,392,248,144), "", "sencly:artificial_star_core"),
        new Node("expedition", List.of("planetary_logistics"),
            new Cost(176,96,56,0,0,0), "defense/field_supply", "sencly:logistics_drone")
    ));

    /** Expand prerequisites only when importing an older schema. Unknown keys stay intact. */
    static void importPrerequisites(Set<String> known) {
        var pending=new ArrayDeque<>(known);
        while(!pending.isEmpty()) {
            var n=NODES.get(pending.removeFirst());
            if(n==null)continue;
            if(n.id().equals("parallel_fabrication")&&!known.contains("throughput")&&known.add("recovery"))
                pending.add("recovery");
            for(String parent:n.parents()) if(known.add(parent)) pending.add(parent);
        }
    }

    static Map<String,Node> validate(List<Node> nodes) {
        var index = new LinkedHashMap<String,Node>();
        for (Node n : nodes)
            if (index.putIfAbsent(n.id(), n) != null) throw new IllegalArgumentException("duplicate " + n.id());
        var ordered = new LinkedHashMap<String,Node>();
        while (ordered.size() != index.size()) {
            int size = ordered.size();
            for (Node n : nodes)
                if (ordered.keySet().containsAll(n.parents())) ordered.put(n.id(), n);
            if (size == ordered.size()) throw new IllegalArgumentException("cycle or missing prerequisite");
        }
        return Collections.unmodifiableMap(ordered);
    }

    enum Result { UNKNOWN, DONE, LOCKED, SHORT, PAID }
    static Result unlock(Set<String> known, Set<String> facts, String id, Cost available, java.util.function.Consumer<Cost> pay) {
        return unlock(known, facts, id, available, null, pay);
    }
    static Result unlock(Set<String> known, Set<String> facts, String id, Cost available, int[] invested,
                         java.util.function.Consumer<Cost> pay) {
        var node = NODES.get(id);
        if (node == null) return Result.UNKNOWN;
        if (known.contains(id)) return Result.DONE;
        if (!known.containsAll(node.parents())||!node.missing(facts,known).isEmpty()) return Result.LOCKED;
        Cost due = node.cost().remaining(invested);
        if (!available.covers(due)) return Result.SHORT;
        pay.accept(due);
        known.add(id);
        return Result.PAID;
    }
}
