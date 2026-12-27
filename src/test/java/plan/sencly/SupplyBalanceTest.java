package plan.sencly;

import java.util.Random;

public final class SupplyBalanceTest {
    private record Bay(int team, int slot, String lane, String item) {}

    private static void expect(int actual, int expected) {
        if (actual != expected) throw new AssertionError("expected " + expected + ", got " + actual);
    }

    private static void flights() {
        var inbound = new SupplyBalance.Incoming<Bay>();
        var origin = new Bay(0, 0, "A", "iron");
        var other = new Bay(0, 0, "B", "copper");
        int[][] totals = new int[64][12];
        inbound.add(0, origin, 12);
        inbound.add(1, origin, -1);
        expect(inbound.count(origin), 0);
        for (int id = 1; id <= 8192; id++) {
            inbound.add(id, origin, 16);
            inbound.add(id, other, 37);
        }
        expect(inbound.count(origin), 8192 * 16);
        expect(inbound.count(other), 0);
        for (int id = 1; id <= 8192; id++) {
            if (!inbound.remove(id) || inbound.remove(id)) throw new AssertionError("duplicate recall " + id);
            int team = (id - 1) % 64, slot = (id - 1) / 64 % 12, amount = id % 19 + 1;
            totals[team][slot] += amount;
            inbound.add(id, new Bay(team, slot, "B", "copper"), amount);
        }
        expect(inbound.count(origin), 0);
        expect(inbound.count(new Bay(0, 0, "A", "copper")), 0);
        expect(inbound.count(new Bay(0, 0, "B", "iron")), 0);
        for (int n = 0; n < 1000; n++) {
            for (int team = 0; team < totals.length; team++)
                for (int slot = 0; slot < totals[team].length; slot++)
                    expect(inbound.count(new Bay(team, slot, "B", "copper")), totals[team][slot]);
        }
        for (int id = 1; id <= 8192; id++) if (!inbound.remove(id)) throw new AssertionError("lost leg");
        for (int team = 0; team < 64; team++)
            for (int slot = 0; slot < 12; slot++)
                expect(inbound.count(new Bay(team, slot, "B", "copper")), 0);
        inbound.add(1, other, Integer.MAX_VALUE);
        inbound.add(2, other, 8);
        expect(inbound.count(other), Integer.MAX_VALUE);
        inbound.remove(1);
        expect(inbound.count(other), 8);
    }

    private static void stock() {
        var ledger = new SupplyBalance.Retained();
        var rng = new Random(0x5e7c17);
        int plain = 0, signed = 0;
        for (int n = 0; n < 100_000; n++) {
            int have = plain + signed, added = rng.nextInt(65 - have);
            switch (rng.nextInt(8)) {
                case 0, 1 -> {
                    if (rng.nextBoolean()) ledger.observe(have + added);
                    ledger.landed(added, have + added);
                    signed += added;
                }
                case 2, 3 -> {
                    int removed = rng.nextInt(have + 1);
                    int fromReceipts = Math.min(signed, removed);
                    signed -= fromReceipts;
                    plain -= removed - fromReceipts;
                    ledger.observe(have - removed);
                }
                case 4, 5 -> {
                    plain += added;
                    ledger.observe(have + added);
                }
                case 6 -> {
                    int stored = ledger.count();
                    ledger = new SupplyBalance.Retained();
                    ledger.restore(stored, have);
                }
                case 7 -> {
                    ledger.clear();
                    plain = have;
                    signed = 0;
                }
            }
            expect(ledger.count(), signed);
            int goal = rng.nextInt(65), moving = rng.nextInt(100);
            var actual = SupplyBalance.of(goal, plain + signed, ledger.count(), moving);
            var expected = new SupplyBalance(goal, signed, moving, Math.max(0, goal - plain - signed - moving));
            if (!actual.equals(expected)) throw new AssertionError(n + ": " + actual + " != " + expected);
        }
        ledger.restore(200, 18);
        ledger.observe(13);
        ledger.observe(18);
        expect(ledger.count(), 13);
        ledger.observe(0);
        ledger.observe(18);
        expect(ledger.count(), 0);
        ledger.landed(40, 18);
        expect(ledger.count(), 0);
        if (!SupplyBalance.of(32, 4, 3, 5).equals(new SupplyBalance(32, 3, 5, 23))
                || !SupplyBalance.of(-1, -1, 55, -7).equals(new SupplyBalance(0, 0, 0, 0))
                || SupplyBalance.of(64, Integer.MAX_VALUE, -1, Integer.MAX_VALUE).missing() != 0)
            throw new AssertionError("stock and receipts counted twice or overflow");
    }

    public static void main(String[] args) {
        flights();
        stock();
        System.out.println("SENCLY_SUPPLY_PASS flights=8192 lookups=768000 stock-transitions=100000");
    }
}
