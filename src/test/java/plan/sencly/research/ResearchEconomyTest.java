package plan.sencly.research;

import java.util.*;
import static plan.sencly.research.ResearchTree.*;

/** Budget checks use real manufacturing batches, before any personal or infinite bonuses. */
public final class ResearchEconomyTest {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static int[] bill(Set<String> ids) {
        int[] sum = new int[6];
        for (String id : ids) {
            int[] quantities = NODES.get(id).cost().quantities();
            for (int c = 0; c < sum.length; c++) sum[c] += quantities[c];
        }
        return sum;
    }

    public static void main(String[] args) {
        int batch = StudyOrders.OUTPUT_COUNT;
        check(batch == 4 && NODES.size() == 40, "revisit quest and production budgets");
        int[] rates = {800, 480, 343, 240, 200, 120};
        for (int c = 0; c < rates.length; c++) {
            check(StudyOrders.ALL.get(c).perMinuteTenths() == rates[c], "display rate " + c);
        }
        for (var node : NODES.values()) {
            Set<String> ancestors = new HashSet<>(node.parents());
            importPrerequisites(ancestors);
            int[] cost = node.cost().quantities();
            for (int c = 0; c < cost.length; c++) {
                if (cost[c] == 0) continue;
                var order = StudyOrders.ALL.get(c);
                check(cost[c] % batch == 0, node.id() + " partial batch " + c);
                check(!order.needsTower() || ancestors.contains(order.gate()),
                    node.id() + " consumes a matrix before " + order.gate());
            }
        }
        int first = NODES.get("energy").cost().power();
        int benchTicks = 2 * (first / batch * StudyOrders.ALL.getFirst().ticks() + first * Research.TICKS_PER_MATRIX);
        check(first == 16 && benchTicks == 960 && benchTicks * StudyOrders.RATE == 19200, "first powered bench");
        Set<String> ship = new HashSet<>(Set.of("shipbuilding"));
        importPrerequisites(ship);
        check(ship.size() == 10 && Arrays.equals(bill(ship), new int[]{752,404,128,0,0,0}), "dry dock budget");
        check(Arrays.equals(bill(NODES.keySet()), new int[]{12744,7556,5488,3000,1404,304}), "full tree budget");

        // Each production tower has its own inputs. No common color should take orders
        // of magnitude longer than the others for the final project.
        int[] last = NODES.get("artificial_star").cost().quantities();
        for (int c = 0; c < last.length; c++) {
            int ticks = last[c] / batch * StudyOrders.ALL.get(c).ticks();
            check(12 * 1200 <= ticks && ticks <= 20 * 1200, "final direct production " + c);
        }

        // Manual completion uses a suspended lab's credit. Neither a failed attempt nor
        // a repeat click can bill an already funded matrix a second time.
        var known = new HashSet<>(Set.of("energy"));
        var facts = Set.of("servo_motor");
        var charged = new ArrayList<Cost>();
        int[] progress = {22, 12, 0, 0, 0, 0};
        check(unlock(known, facts, "mechanization", new Cost(9,4,0), progress, charged::add) == Result.SHORT
            && charged.isEmpty(), "no partial debit");
        Cost due = new Cost(10,4,0);
        check(unlock(known, facts, "mechanization", due, progress, charged::add) == Result.PAID, "remaining deposit");
        check(unlock(known, facts, "mechanization", due, progress, charged::add) == Result.DONE
            && charged.equals(List.of(due)), "single debit");
        check(new Cost(16,0,0).remaining(new int[]{60,0,0,0,0,0}).equals(new Cost(0,0,0)), "preview credit");
        System.out.println("40 research gates, six production rates, full bills and paid-credit checks passed");
    }
}
