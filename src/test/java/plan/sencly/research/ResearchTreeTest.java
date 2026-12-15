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
        var energy = NODES.get("energy");
        var chemistry = NODES.get("chemistry");
        var structure = NODES.get("structure");
        var precision = NODES.get("precision");
        var survey = NODES.get("orbital_survey");
        var flight = NODES.get("interstellar_flight");
        var titanium = NODES.get("titanium_metallurgy");
        var pls = NODES.get("planetary_logistics");
        var ils = NODES.get("interstellar_logistics");
        check(energy != null && chemistry != null && structure != null && precision != null
            && survey != null && flight != null && titanium != null && pls != null && ils != null);
        invalid(List.of(energy, energy));
        invalid(List.of(structure));
        invalid(List.of(new Node("energy", "cycle", List.of("interstellar_logistics"), energy.cost()),
            chemistry, structure, precision, survey, flight, titanium, pls, ils));
        // Topological order from reversed input must place every parent before its children.
        var ordered = List.copyOf(validate(List.of(ils, pls, titanium, flight, survey, precision, structure, chemistry, energy)).values());
        for (int i = 0; i < ordered.size(); i++) {
            for (String parent : ordered.get(i).parents()) {
                int pIdx = -1;
                for (int j = 0; j < ordered.size(); j++) if (ordered.get(j).id().equals(parent)) pIdx = j;
                check(pIdx >= 0 && pIdx < i);
            }
        }
        var known = new HashSet<String>();
        var spent = new ArrayList<Cost>();
        var rich = new Cost(64, 64, 64);
        check(unlock(known, "future", rich, spent::add) == Result.UNKNOWN);
        check(unlock(known, flight.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, titanium.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, pls.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, ils.id(), rich, spent::add) == Result.LOCKED);
        check(known.isEmpty() && spent.isEmpty());

        // Unlock home-planet chain + chemistry + orbital_survey; verify dual-parent gate on interstellar_flight.
        for (var node : List.of(energy, chemistry, structure, precision)) {
            var cost = node.cost();
            int before = spent.size();
            for (int i = 0; i < 3; i++) {
                int[] stock = {cost.blue(), cost.red(), cost.yellow()};
                if (--stock[i] < 0) continue;
                check(unlock(known, node.id(), new Cost(stock[0], stock[1], stock[2]), spent::add) == Result.SHORT);
                check(!known.contains(node.id()) && spent.size() == before);
            }
            check(unlock(known, node.id(), cost, spent::add) == Result.PAID);
            check(unlock(known, node.id(), rich, spent::add) == Result.DONE);
            check(spent.size() == before + 1 && spent.get(before).equals(cost));
        }
        // Only precision is unlocked, orbital_survey is missing -> interstellar_flight must remain LOCKED.
        check(unlock(known, flight.id(), rich, spent::add) == Result.LOCKED);
        check(!known.contains(flight.id()));

        // Unlock orbital_survey -> interstellar_flight -> titanium_metallurgy; PLS must stay LOCKED until titanium!
        for (var node : List.of(survey, flight)) {
            check(unlock(known, node.id(), node.cost(), spent::add) == Result.PAID);
        }
        check(unlock(known, pls.id(), rich, spent::add) == Result.LOCKED);

        // Unlock titanium_metallurgy -> planetary_logistics -> interstellar_logistics.
        for (var node : List.of(titanium, pls, ils)) {
            var cost = node.cost();
            int before = spent.size();
            for (int i = 0; i < 3; i++) {
                int[] stock = {cost.blue(), cost.red(), cost.yellow()};
                if (--stock[i] < 0) continue;
                check(unlock(known, node.id(), new Cost(stock[0], stock[1], stock[2]), spent::add) == Result.SHORT);
                check(!known.contains(node.id()) && spent.size() == before);
            }
            check(unlock(known, node.id(), cost, spent::add) == Result.PAID);
            check(unlock(known, node.id(), rich, spent::add) == Result.DONE);
            check(spent.size() == before + 1 && spent.get(before).equals(cost));
        }
        check(known.equals(NODES.keySet()));
        System.out.println("PASS: 9-node DAG (incl. pre-titanium chemistry & post-titanium PLS/ILS), dual-parent flight gate, shortages & exact payment");
    }
}
