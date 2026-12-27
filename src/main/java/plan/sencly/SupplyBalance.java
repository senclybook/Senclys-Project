package plan.sencly;

import java.util.HashMap;
import java.util.Map;

/** Current demand, not a cumulative delivery counter. All quantities are in physical units. */
record SupplyBalance(int target, int received, int moving, int missing) {
    static SupplyBalance of(int target, int held, int signed, int moving) {
        int goal = Math.max(0, target);
        int stock = Math.max(0, held);
        int flying = Math.max(0, moving);
        int deficit = Math.max(0, goal - stock);
        return new SupplyBalance(goal, Math.clamp(signed, 0, stock), flying, Math.max(0, deficit - flying));
    }

    /** A ticket can have only one live cargo leg. Rebuilt from the durable tickets on load. */
    static final class Incoming<K> {
        private record Leg<K>(K key, int amount) {}
        private final Map<Long, Leg<K>> legs = new HashMap<>();
        private final Map<K, Long> totals = new HashMap<>();

        void add(long id, K key, int amount) {
            if (id <= 0 || amount <= 0 || legs.putIfAbsent(id, new Leg<>(key, amount)) != null) return;
            totals.merge(key, (long) amount, Long::sum);
        }

        boolean remove(long id) {
            var old = legs.remove(id);
            if (old == null) return false;
            totals.compute(old.key(), (k, total) -> total == old.amount() ? null : total - old.amount());
            return true;
        }

        int count(K key) {
            return Math.clamp(totals.getOrDefault(key, 0L), 0, Integer.MAX_VALUE);
        }
    }

    /** Track only the signed portion still on hand. A withdrawal spends that portion first. */
    static final class Retained {
        private int stock;
        private int receipts;

        int count() { return receipts; }
        void clear() { stock = receipts = 0; }

        void restore(int saved, int physical) {
            stock = Math.max(0, physical);
            receipts = Math.clamp(saved, 0, stock);
        }

        void observe(int physical) {
            int now = Math.max(0, physical);
            if (now < stock) receipts = Math.max(0, receipts - (stock - now));
            stock = now;
        }

        void landed(int amount, int physical) {
            if (amount <= 0 || physical < amount) return;
            // The slot callback may already have observed the new stock. Only credit this leg.
            receipts = amount + Math.min(receipts, physical - amount);
            stock = physical;
        }
    }
}
