package plan.sencly.research;

import java.util.*;

/** Stable ids are also save keys. 20-node 5x4 DAG spanning home-planet matrices, spaceflight/titanium, PLS/ILS logistics, and Dyson Swarm. */
public final class ResearchTree {
    public record Cost(int blue, int red, int yellow, int purple, int green) {
        public Cost(int blue, int red, int yellow) {
            this(blue, red, yellow, 0, 0);
        }
        public Cost {
            if (blue < 0 || red < 0 || yellow < 0 || purple < 0 || green < 0)
                throw new IllegalArgumentException("negative cost");
        }
        public boolean covers(Cost c) {
            return blue >= c.blue && red >= c.red && yellow >= c.yellow
                && purple >= c.purple && green >= c.green;
        }
        public String label() {
            return "电磁矩阵×" + blue
                + (red > 0 ? " 能量矩阵×" + red : "")
                + (yellow > 0 ? " 结构矩阵×" + yellow : "")
                + (purple > 0 ? " 信息矩阵×" + purple : "")
                + (green > 0 ? " 引力矩阵×" + green : "");
        }
    }
    public record Node(String id, String label, List<String> parents, Cost cost) {
        public Node {
            parents = List.copyOf(parents);
            if (!id.matches("[a-z][a-z_]*") || label.isBlank() || cost.equals(new Cost(0,0,0,0,0)))
                throw new IllegalArgumentException("invalid node " + id);
        }
    }
    public static final Map<String,Node> NODES = validate(List.of(
        new Node("energy", "储能与能量矩阵", List.of(), new Cost(8,0,0)),
        new Node("metallurgy", "感应冶金", List.of("energy"), new Cost(12,4,0)),
        new Node("chemistry", "煤化工", List.of("energy"), new Cost(10,4,0)),
        new Node("structure", "结构矩阵", List.of("metallurgy", "chemistry"), new Cost(12,8,0)),
        new Node("precision", "精密机电", List.of("structure"), new Cost(16,12,8)),
        new Node("lithography", "洁净光刻", List.of("precision"), new Cost(20,12,8)),
        new Node("orbital_survey", "恒星系勘测", List.of("structure"), new Cost(16,12,4)),
        new Node("interstellar_flight", "星际航行", List.of("lithography", "orbital_survey"), new Cost(24,16,12)),
        new Node("titanium_metallurgy", "异星钛冶金", List.of("interstellar_flight"), new Cost(24,20,16)),
        new Node("orbital_fabrication", "轨道制造", List.of("titanium_metallurgy"), new Cost(28,20,16)),
        new Node("planetary_logistics", "行星物流", List.of("orbital_fabrication"), new Cost(32,24,20)),
        new Node("information_matrix", "信息矩阵", List.of("planetary_logistics"), new Cost(40,32,24)),
        new Node("interstellar_logistics", "星际物流", List.of("information_matrix"), new Cost(40,32,28,8,0)),
        new Node("gravity_matrix", "引力矩阵", List.of("information_matrix", "interstellar_logistics"), new Cost(48,40,32,16,0)),
        new Node("stellar_materials", "恒星材料", List.of("gravity_matrix"), new Cost(48,40,32,20,8)),
        new Node("dyson_swarm", "戴森工程", List.of("stellar_materials"), new Cost(64,48,40,24,12)),
        new Node("antimatter_engineering", "反物质工程", List.of("gravity_matrix", "dyson_swarm"), new Cost(72,64,56,40,32)),
        new Node("annihilation_containment", "湮灭约束与反物质燃料棒", List.of("antimatter_engineering"), new Cost(80,72,64,48,40)),
        new Node("universe_matrix", "宇宙矩阵", List.of("annihilation_containment"), new Cost(88,80,72,56,48)),
        new Node("artificial_star", "人造恒星", List.of("universe_matrix"), new Cost(96,88,80,64,56))
    ));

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
