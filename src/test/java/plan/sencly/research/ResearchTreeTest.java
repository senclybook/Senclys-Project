package plan.sencly.research;

import java.util.*;
import static plan.sencly.research.ResearchTree.*;

/** No mod loader needed. java -cp <classes> plan.sencly.research.ResearchTreeTest */
public final class ResearchTreeTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    private static void invalid(List<Node> nodes) {
        try { validate(nodes); throw new AssertionError("invalid graph accepted"); }
        catch (IllegalArgumentException expected) {}
    }
    public static void main(String[] args) {
        var root = NODES.get("energy");
        var mid = NODES.get("structure");
        var end = NODES.get("precision");
        invalid(List.of(root,root));
        invalid(List.of(mid));
        invalid(List.of(new Node("energy","cycle",List.of("precision"),root.cost()),mid,end));
        check(List.copyOf(validate(List.of(end,mid,root)).values()).equals(List.of(root,mid,end)));
        var known = new HashSet<String>();
        var spent = new ArrayList<Cost>();
        var rich = new Cost(64,64,64);
        check(unlock(known,"future",rich,spent::add) == Result.UNKNOWN);
        check(unlock(known,end.id(),rich,spent::add) == Result.LOCKED);
        check(known.isEmpty() && spent.isEmpty());
        for (var node : List.of(root,mid,end)) {
            var cost = node.cost();
            int before = spent.size();
            for (int i=0; i<3; i++) {
                int[] stock = {cost.blue(),cost.red(),cost.yellow()};
                if (--stock[i] < 0) continue;
                check(unlock(known,node.id(),new Cost(stock[0],stock[1],stock[2]),spent::add) == Result.SHORT);
                check(!known.contains(node.id()) && spent.size() == before);
            }
            check(unlock(known,node.id(),cost,spent::add) == Result.PAID);
            check(unlock(known,node.id(),rich,spent::add) == Result.DONE);
            check(spent.size() == before + 1 && spent.get(before).equals(cost));
        }
        check(known.equals(NODES.keySet()));
        System.out.println("PASS: DAG, prerequisite order, every matrix shortage, exact payment and duplicate refusal");
    }
}
