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
        public boolean covers(Cost c) {
            return power>=c.power && material>=c.material && fabrication>=c.fabrication
                && routing>=c.routing && orbital>=c.orbital && deepSpace>=c.deepSpace;
        }
        private static int discount(int amount) { return amount - amount / 5; }
        public Cost labCost() {
            return new Cost(discount(power), discount(material), discount(fabrication),
                discount(routing), discount(orbital), discount(deepSpace));
        }
        public String label() {
            var out=new StringJoiner(" ");
            var qty=quantities();
            String[] names={"动力","材料","制造","调度","轨道","深空"};
            for(int i=0;i<qty.length;i++) if(qty[i]>0) out.add(names[i]+"×"+qty[i]);
            return out.toString();
        }
    }
    public record Node(String id, String label, List<String> parents, Cost cost, String evidence, String icon) {
        public Node(String id,String label,List<String> parents,Cost cost) {
            this(id,label,parents,cost,"","sencly:power_data");
        }
        public Node {
            parents = List.copyOf(parents);
            if (!id.matches("[a-z][a-z_]*") || label.isBlank() || cost.equals(new Cost(0,0,0)))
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
        new Node("energy", "车间电气", List.of(),
            new Cost(4,0,0,0,0,0), "power_data", "sencly:material_data"),
        new Node("mechanization", "输送同步", List.of("energy"),
            new Cost(5,2,0,0,0,0), "servo_motor", "sencly:timing_belt"),
        new Node("metallurgy", "感应冶金", List.of("energy"),
            new Cost(8,3,0,0,0,0), "", "sencly:induction_furnace"),
        new Node("chemistry", "基础化工", List.of("energy"),
            new Cost(8,3,0,0,0,0), "", "sencly:chemical_reactor"),
        new Node("grid_engineering", "厂区输配", List.of("mechanization"),
            new Cost(10,4,0,0,0,0), "", "sencly:transformer"),
        new Node("wet_separation", "湿法选矿", List.of("chemistry"),
            new Cost(8,6,0,0,0,0), "", "sencly:wash_plant"),
        new Node("structure", "复合材料", List.of("metallurgy", "chemistry"),
            new Cost(12,8,0,0,0,0), "alloy_steel plastic_sheet", "sencly:fabrication_data"),
        new Node("precision", "精密机电", List.of("structure", "mechanization"),
            new Cost(12,8,6,0,0,0), "", "sencly:vector_motor"),
        new Node("parallel_lab", "多层研究", List.of("structure"),
            new Cost(8,8,4,0,0,0), "", "sencly:matrix_lab"),
        new Node("lithography", "洁净光刻", List.of("precision"),
            new Cost(14,10,6,0,0,0), "silicon_wafer", "sencly:lithography_array"),
        new Node("orbital_survey", "航线测绘", List.of("structure"),
            new Cost(10,8,4,0,0,0), "", "sencly_stellaris:star_chart"),
        new Node("flight_gear", "舱外作业", List.of("precision"),
            new Cost(10,8,4,0,0,0), "", "sencly:jetpack"),
        new Node("shipbuilding", "船坞总装", List.of("lithography", "orbital_survey"),
            new Cost(14,10,8,0,0,0), "flight_computer survey", "sencly:shipyard"),
        new Node("interstellar_flight", "行星际首航", List.of("shipbuilding"),
            new Cost(18,14,10,0,0,0), "orbital_thruster", "sencly_stellaris:starship"),
        new Node("titanium_metallurgy", "异星钛冶金", List.of("interstellar_flight"),
            new Cost(20,14,10,0,0,0), "sample_return", "sencly_stellaris:titanium_alloy"),
        new Node("orbital_fabrication", "轨道制造", List.of("titanium_metallurgy"),
            new Cost(22,16,12,0,0,0), "titanium_alloy", "sencly:orbital_line"),
        new Node("planetary_logistics", "行星货运", List.of("orbital_fabrication"),
            new Cost(22,18,12,0,0,0), "photonic_core", "sencly:planetary_tower"),
        new Node("rapid_haul", "磁轨运输", List.of("planetary_logistics"),
            new Cost(20,18,12,0,0,0), "", "sencly:maglev_belt"),
        new Node("extraction", "矿区开发", List.of("planetary_logistics", "wet_separation"),
            new Cost(16,16,10,0,0,0), "", "sencly:mining_field"),
        new Node("information_matrix", "货运调度", List.of("planetary_logistics"),
            new Cost(26,18,14,0,0,0), "delivery", "sencly:routing_data"),
        new Node("recovery", "伴生回收", List.of("wet_separation", "information_matrix"),
            new Cost(18,12,10,4,0,0), "", "sencly:wash_plant"),
        new Node("throughput", "连续生产", List.of("information_matrix"),
            new Cost(18,12,10,4,0,0), "", "sencly:processing_array"),
        new Node("distillation", "连续分馏", List.of("information_matrix", "chemistry"),
            new Cost(22,16,12,5,0,0), "", "sencly:fractionator"),
        new Node("industrial_furnace", "热风高炉", List.of("information_matrix", "metallurgy"),
            new Cost(22,16,12,5,0,0), "", "sencly:blast_stack"),
        new Node("continuous_chemistry", "催化反应", List.of("distillation"),
            new Cost(24,18,12,6,0,0), "", "sencly:reaction_plant"),
        new Node("parallel_fabrication", "并列加工", List.of("information_matrix"),
            new Cost(22,18,14,6,0,0), "", "sencly:processing_array"),
        new Node("interstellar_logistics", "星际港口", List.of("information_matrix", "parallel_fabrication"),
            new Cost(28,24,18,8,0,0), "logistics_drone", "sencly:interstellar_tower"),
        new Node("cold_chain", "低温运输", List.of("continuous_chemistry"),
            new Cost(26,18,14,8,0,0), "", "sencly:cryopump"),
        new Node("gravity_matrix", "轨道力学", List.of("interstellar_logistics"),
            new Cost(30,24,18,10,0,0), "freight_return", "sencly:orbital_data"),
        new Node("fusion", "可控聚变", List.of("gravity_matrix", "cold_chain"),
            new Cost(32,24,20,14,6,0), "", "sencly:fusion_station"),
        new Node("stellar_materials", "恒星材料", List.of("gravity_matrix", "industrial_furnace"),
            new Cost(34,26,20,14,6,0), "superconducting_ring", "sencly:phase_coil"),
        new Node("dyson_swarm", "恒星采光", List.of("stellar_materials"),
            new Cost(36,28,22,18,8,0), "stellar_alloy", "sencly:rail_ejector"),
        new Node("antimatter_engineering", "光子工程", List.of("dyson_swarm"),
            new Cost(40,32,24,20,10,0), "orbital_power", "sencly:critical_photon"),
        new Node("annihilation_containment", "湮灭约束", List.of("antimatter_engineering"),
            new Cost(44,34,26,20,12,0), "antimatter", "sencly:annihilation_sphere"),
        new Node("universe_matrix", "深空探测", List.of("annihilation_containment"),
            new Cost(48,36,28,24,14,0), "antimatter_fuel_rod", "sencly:deep_space_data"),
        new Node("automated_sails", "自动补帆", List.of("universe_matrix"),
            new Cost(0,0,20,18,12,4), "", "sencly:solar_sail"),
        new Node("logistics_autonomy", "远航调配", List.of("universe_matrix"),
            new Cost(0,0,20,18,12,4), "", "sencly:logistics_vessel"),
        new Node("remote_power", "远程输能", List.of("universe_matrix"),
            new Cost(0,0,24,20,14,6), "", "sencly:ray_receiver"),
        new Node("artificial_star", "人造恒星", List.of("universe_matrix", "fusion"),
            new Cost(52,40,32,28,16,8), "", "sencly:artificial_star_core"),
        new Node("expedition", "边区自持", List.of("planetary_logistics"),
            new Cost(14,12,8,0,0,0), "defense/field_supply", "sencly:logistics_drone")
    ));

    /** Expand prerequisites only when importing an older schema. Unknown keys stay intact. */
    static void importPrerequisites(Set<String> known) {
        var pending=new ArrayDeque<>(known);
        while(!pending.isEmpty()) {
            var n=NODES.get(pending.removeFirst());
            if(n!=null) for(String parent:n.parents()) if(known.add(parent)) pending.add(parent);
        }
        if(known.contains("parallel_fabrication")&&!known.contains("throughput")) known.add("recovery");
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
    static Result unlock(Set<String> known, String id, Cost available, java.util.function.Consumer<Cost> pay) {
        var node = NODES.get(id);
        if (node == null) return Result.UNKNOWN;
        if (known.contains(id)) return Result.DONE;
        if (!known.containsAll(node.parents())) return Result.LOCKED;
        if (!available.covers(node.cost())) return Result.SHORT;
        pay.accept(node.cost());
        known.add(id);
        return Result.PAID;
    }
}
