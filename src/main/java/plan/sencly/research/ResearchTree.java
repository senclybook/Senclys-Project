package plan.sencly.research;

import java.util.*;

/** Stable ids are also save keys. The first planet provides the entire starting tier. */
public final class ResearchTree {
    public record Cost(int blue, int red, int yellow) {
        public Cost {
            if (blue < 0 || red < 0 || yellow < 0) throw new IllegalArgumentException("negative cost");
        }
        public boolean covers(Cost c) { return blue >= c.blue && red >= c.red && yellow >= c.yellow; }
        public String label() {
            return "蓝×" + blue + (red > 0 ? " 红×" + red : "") + (yellow > 0 ? " 黄×" + yellow : "");
        }
    }
    public record Node(String id, String label, List<String> parents, Cost cost) {
        public Node {
            parents = List.copyOf(parents);
            if (!id.matches("[a-z][a-z_]*") || label.isBlank() || cost.equals(new Cost(0,0,0)))
                throw new IllegalArgumentException("invalid node " + id);
        }
    }
    public static final Map<String,Node> NODES = validate(List.of(
        new Node("energy", "储能基片 → 能量矩阵（红）", List.of(), new Cost(8,0,0)),
        new Node("structure", "晶构基片 → 结构矩阵（黄）", List.of("energy"), new Cost(12,8,0)),
        new Node("precision", "精密工程", List.of("structure"), new Cost(16,12,8))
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
