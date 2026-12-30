package plan.sencly.research;

import java.util.*;
import static plan.sencly.research.ResearchTree.*;

public final class ResearchTreeTest {
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    static void invalid(Runnable fn) {
        try { fn.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("bad research data accepted");
    }

    public static void main(String[] args) {
        var budget = new Cost(10000,10000,10000,10000,10000,10000);
        var a = new Node("one",List.of("two"),budget);
        var b = new Node("two",List.of("one"),budget);
        invalid(() -> validate(List.of(a,b)));
        invalid(() -> validate(List.of(a)));
        invalid(() -> validate(List.of(a,a)));
        invalid(() -> new Node("free",List.of(),new Cost(0,0,0)));
        invalid(() -> new Cost(1,2,3,4,5,-1));
        check(new Cost(1,2,4,5,8,10).labCost().equals(new Cost(1,2,4,4,7,8)));
        var known = new LinkedHashSet<String>();
        var spent = new ArrayList<Cost>();
        check(unlock(known,Set.of(),"lost",budget,spent::add)==Result.UNKNOWN);
        check(unlock(known,Set.of(),"energy",budget,spent::add)==Result.LOCKED);
        check(unlock(known,Set.of("power_data"),"energy",new Cost(NODES.get("energy").cost().power()-1,0,0),spent::add)==Result.SHORT);
        check(known.isEmpty() && spent.isEmpty());

        for (var node : NODES.values()) {
            check(known.containsAll(node.parents()));
            var facts = new LinkedHashSet<String>();
            if (!node.evidence().isEmpty()) for (String group : node.evidence().split(" ")) {
                check(unlock(known,facts,node.id(),budget,spent::add)==Result.LOCKED);
                facts.add(group.split("/")[0]);
            }
            if (node.cost().deepSpace()>0)
                check(unlock(known,facts,node.id(),new Cost(10000,10000,10000,10000,10000),spent::add)==Result.SHORT);
            check(unlock(known,facts,node.id(),budget,spent::add)==Result.PAID);
            check(unlock(known,Set.of(),node.id(),budget,spent::add)==Result.DONE);
            check(spent.size()==known.size() && spent.getLast().equals(node.cost()));
        }
        check(spent.size()>=40 && spent.stream().filter(x->x.deepSpace()>0).count()>=4);
        for (String route : List.of("defense","field_supply")) {
            var trial = new HashSet<>(Set.of("planetary_logistics"));
            check(unlock(trial,Set.of(route),"expedition",budget,spent::add)==Result.PAID);
        }
        for (String specialty : List.of("throughput","recovery")) {
            var trial = new HashSet<>(Set.of("information_matrix"));
            check(unlock(trial,Set.of(),"parallel_fabrication",budget,spent::add)==Result.LOCKED);
            trial.add(specialty);
            check(unlock(trial,Set.of(),"parallel_fabrication",budget,spent::add)==Result.PAID);
            importPrerequisites(trial);
            check(trial.contains("energy") && trial.contains("throughput")!=trial.contains("recovery"));
        }
        var old = new HashSet<>(Set.of("artificial_star","future_key"));
        importPrerequisites(old);
        check(old.containsAll(List.of("future_key","energy","recovery","parallel_fabrication","fusion")));
        var snapshot = Set.copyOf(old);
        importPrerequisites(old);
        check(snapshot.equals(old));
    }
}
