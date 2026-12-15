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
        var info = NODES.get("information_matrix");
        var gravity = NODES.get("gravity_matrix");
        var dyson = NODES.get("dyson_swarm");
        check(energy != null && chemistry != null && structure != null && precision != null
            && survey != null && flight != null && titanium != null && pls != null && ils != null
            && info != null && gravity != null && dyson != null);
        check(NODES.size() == 12);
        invalid(List.of(energy, energy));
        invalid(List.of(structure));
        invalid(List.of(new Node("energy", "cycle", List.of("dyson_swarm"), energy.cost()),
            chemistry, structure, precision, survey, flight, titanium, pls, ils, info, gravity, dyson));
        // Topological order from reversed input must place every parent before its children.
        var ordered = List.copyOf(validate(List.of(dyson, gravity, info, ils, pls, titanium, flight, survey, precision, structure, chemistry, energy)).values());
        for (int i = 0; i < ordered.size(); i++) {
            for (String parent : ordered.get(i).parents()) {
                int pIdx = -1;
                for (int j = 0; j < ordered.size(); j++) if (ordered.get(j).id().equals(parent)) pIdx = j;
                check(pIdx >= 0 && pIdx < i);
            }
        }
        var known = new HashSet<String>();
        var spent = new ArrayList<Cost>();
        var rich = new Cost(99, 99, 99, 99, 99);
        check(unlock(known, "future", rich, spent::add) == Result.UNKNOWN);
        check(unlock(known, flight.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, titanium.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, pls.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, ils.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, info.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, gravity.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, dyson.id(), rich, spent::add) == Result.LOCKED);
        check(known.isEmpty() && spent.isEmpty());

        // Unlock home-planet chain + chemistry; verify dual-parent gate on interstellar_flight.
        for (var node : List.of(energy, chemistry, structure, precision)) {
            var cost = node.cost();
            int before = spent.size();
            for (int i = 0; i < 5; i++) {
                int[] stock = {cost.blue(), cost.red(), cost.yellow(), cost.purple(), cost.green()};
                if (--stock[i] < 0) continue;
                check(unlock(known, node.id(), new Cost(stock[0], stock[1], stock[2], stock[3], stock[4]), spent::add) == Result.SHORT);
                check(!known.contains(node.id()) && spent.size() == before);
            }
            check(unlock(known, node.id(), cost, spent::add) == Result.PAID);
            check(unlock(known, node.id(), rich, spent::add) == Result.DONE);
            check(spent.size() == before + 1 && spent.get(before).equals(cost));
        }
        // Only precision is unlocked, orbital_survey is missing -> interstellar_flight must remain LOCKED.
        check(unlock(known, flight.id(), rich, spent::add) == Result.LOCKED);
        check(!known.contains(flight.id()));

        // Unlock orbital_survey -> interstellar_flight -> titanium_metallurgy -> planetary_logistics.
        for (var node : List.of(survey, flight)) {
            check(unlock(known, node.id(), node.cost(), spent::add) == Result.PAID);
        }
        check(unlock(known, pls.id(), rich, spent::add) == Result.LOCKED);
        check(unlock(known, titanium.id(), titanium.cost(), spent::add) == Result.PAID);
        check(unlock(known, pls.id(), pls.cost(), spent::add) == Result.PAID);

        // Verify dual-parent gate on gravity_matrix (needs BOTH information_matrix AND interstellar_logistics).
        check(unlock(known, info.id(), info.cost(), spent::add) == Result.PAID);
        check(unlock(known, gravity.id(), rich, spent::add) == Result.LOCKED);

        // Unlock interstellar_logistics -> gravity_matrix -> dyson_swarm, checking all 5 matrix shortages.
        for (var node : List.of(ils, gravity, dyson)) {
            var cost = node.cost();
            int before = spent.size();
            for (int i = 0; i < 5; i++) {
                int[] stock = {cost.blue(), cost.red(), cost.yellow(), cost.purple(), cost.green()};
                if (--stock[i] < 0) continue;
                check(unlock(known, node.id(), new Cost(stock[0], stock[1], stock[2], stock[3], stock[4]), spent::add) == Result.SHORT);
                check(!known.contains(node.id()) && spent.size() == before);
            }
            check(unlock(known, node.id(), cost, spent::add) == Result.PAID);
            check(unlock(known, node.id(), rich, spent::add) == Result.DONE);
            check(spent.size() == before + 1 && spent.get(before).equals(cost));
        }
        check(known.equals(NODES.keySet()));
        System.out.println("PASS: 12-node 5-matrix DAG (incl. chemistry, PLS/ILS, purple/green matrices & Dyson Swarm)");
    }
}
