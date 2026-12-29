package plan.sencly.multiblock;

import java.util.*;
import plan.sencly.research.ProductionPolicy;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;
import static plan.sencly.multiblock.LandmarkModules.*;

/** Uses the actual projections, stock lists, rotated entrances and server socket predicates. */
public final class LandmarkMegastructureTest {
    private static final Pos ORIGIN = new Pos(-127, 96, 15);

    public static void main(String[] args) {
        var identities = new HashSet<String>();
        for (var bp : ALL) {
            assert identities.add(bp.id()) && byId(bp.id()) == bp && byId(bp.controllerId()) == bp;
            if (bp != SPACE_ELEVATOR && bp != SINGULARITY_RING) assert sockets(bp).isEmpty();
        }
        assert ALL.size() >= 21;
        assert ALL.indexOf(SPACE_ELEVATOR) == 19 && ALL.indexOf(SINGULARITY_RING) == 20;
        assert ProductionPolicy.minimum(ANCHOR).equals("antimatter_engineering");
        assert ProductionPolicy.formation(SPACE_ELEVATOR, 1).equals("antimatter_engineering");
        assert ProductionPolicy.formation(SINGULARITY_RING, 1).equals("artificial_star");
        assert ELEVATOR.size() == 4 && RING.size() == 2;
        for (Facing facing : Facing.values()) {
            check(SPACE_ELEVATOR, facing, 9, 39, 2112);
            check(SINGULARITY_RING, facing, 11, 21, 1100);
        }
        arithmetic();
    }

    private static void check(MultiblockBlueprint bp, Facing facing, int r, int height, int count) {
        boolean lift = bp == SPACE_ELEVATOR;
        assert bp.historic() == null && bp.maxTiers() == 1;
        assert bp.dimensions(1).equals(lift ? "19×19×39" : "23×23×21");
        assert SiteEnvelope.of(bp).equals(new SiteEnvelope(-r, r, -1, height-2, 0, 2*r));
        assert bp.layers(1).size() == height;
        var world = new HashMap<Pos, String>();
        var sockets = sockets(bp);
        var solids = new HashSet<Pos>();
        var ports = new EnumMap<Role, Integer>(Role.class);
        for (var slot : bp.slotsForTiers(1)) {
            var at = slot.place(ORIGIN, facing);
            assert world.put(at, slot.preferredBlockId()) == null;
            if (slot.solid()) solids.add(at);
            assert (slot.role() == CONTROLLER) == at.equals(ORIGIN);
            if (!slot.role().port()) continue;
            ports.merge(slot.role(), 1, Integer::sum);
            assert slot.lz() == 0;
            if (slot.role() == POWER_PORT) {
                assert slot.options().equals(List.of(POWER.getLast()));
                assert !bp.accepts(slot, POWER.get(2));
            }
            if (slot.role() == GENERATOR) assert slot.local().equals(new Pos(0,-1,0));
        }
        assert ports.equals(lift ? Map.of(POWER_PORT,2,GENERATOR,1,GAS_OUT,2,OUTLET,2)
                                 : Map.of(POWER_PORT,2,INLET,1,OUTLET,1));
        assert solids.size() == count && world.get(ORIGIN).equals(bp.controllerId());
        // A diagonal corner alone is not a support. Each structural block must share a face
        // with the component containing the controller.
        assert connected(solids, ORIGIN);
        assert bp.materials(1, null, false).values().stream().mapToInt(Integer::intValue).sum() == count-1;
        assert bp.materials(1, null, false).size() <= 24;
        checkSilhouette(bp, r, lift);
        int width = lift ? 1 : 5;
        for (int y = lift ? -1 : 2; y <= (lift ? 37 : 18); y++)
            for (int x = -width; x <= width; x++) for (int z = -width; z <= width; z++)
                assert AIR.material.equals(world.get(facing.toWorld(ORIGIN, x, y, r+z)));
        BlockProbe blocks = p -> world.getOrDefault(p, AIR.material);
        var formed = bp.validate(ORIGIN, facing, blocks);
        assert formed.formed() && formed.facing() == facing;
        assert formed.energyHatches().size() == (lift ? 3 : 2);
        assert formed.itemHatches().size() == 2 && formed.fluidHatches().size() == (lift ? 2 : 0);
        for (var slot : bp.slotsForTiers(1)) if (slot.role().port() || slot.role() == CONTROLLER) {
            var missing = slot.place(ORIGIN, facing);
            assert !bp.checkOrientation(ORIGIN, facing, 1, p -> p.equals(missing) ? AIR.material : blocks.blockAt(p)).formed();
        }
        var centre = facing.toWorld(ORIGIN,0,lift ? 17 : 10,r);
        var failure = bp.checkOrientation(ORIGIN,facing,1,p -> p.equals(centre) ? "minecraft:stone" : blocks.blockAt(p));
        assert !failure.formed() && failure.mismatches().size()==1;
        assert failure.mismatches().getFirst().expected() == AIR;
        var occupied = new HashSet<>(world.keySet());
        for (var socket : sockets) {
            var base = socket.location(ORIGIN, facing);
            checkTower(socket, sockets.indexOf(socket), lift);
            assert socket.tower().size() == 47 && socket.foot().y() == -1;
            for (int y = 0; y < 7; y++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                assert occupied.add(new Pos(base.x()+x, base.y()+y, base.z()+z));
            var distinct = new HashSet<Pos>();
            for (var part : socket.tower()) {
                var p = socket.position(ORIGIN, facing, part);
                assert distinct.add(p) && occupied.contains(p) && !world.containsKey(p);
                assert Math.abs(p.x()-base.x())<=1 && Math.abs(p.z()-base.z())<=1;
                assert p.y()>=base.y() && p.y()<base.y()+7;
            }
            assert connected(distinct, base);
        }
        // Every subset, not just prefixes of the attachment list.
        for (int mask = 0; mask < 1 << sockets.size(); mask++) {
            for (int i=0; i<sockets.size(); i++) {
                var socket = sockets.get(i);
                boolean on = (mask & 1<<i) != 0;
                if (lift) assert has(mask,socket.kind()) == on;
                for (var part : socket.tower()) {
                    var p = socket.position(ORIGIN, facing, part);
                    if (on) world.put(p, part.id()); else world.remove(p);
                }
                assert socket.inspect(ORIGIN,facing,blocks).complete() == on;
            }
            assert scan(sockets, ORIGIN, facing, blocks) == mask;
            assert bp.checkOrientation(ORIGIN, facing, 1, blocks).formed();
        }
        for (var socket : sockets) {
            for (var part : socket.tower()) {
                var p = socket.position(ORIGIN,facing,part);
                BlockProbe damage = at -> at.equals(p) ? "minecraft:stone" : blocks.blockAt(at);
                assert !socket.matches(ORIGIN,facing,damage);
                assert socket.inspect(ORIGIN,facing,damage).missing().equals(part);
                assert socket.inspect(ORIGIN,facing,at -> at.equals(p) ? null : blocks.blockAt(at)).unloaded();
            }
        }
    }

    private static void checkSilhouette(MultiblockBlueprint bp, int depth, boolean lift) {
        var roles = new HashMap<Pos, Role>();
        int clean = 0, total = 0;
        for (var slot : bp.slotsForTiers(1)) {
            int x = slot.lx(), y = slot.ly(), z = slot.lz()-depth;
            var role = slot.role();
            roles.put(new Pos(x,y,z),role);
            if (!slot.solid()) continue;
            total++;
            assert role != BRACE && role != FIELD && role != CHILLER;
            switch (role) {
                case CLEAN_CASING, DYSON_CASING, BEAM, GLASS, GUIDE, OPTICS -> clean++;
            }
            int radius = Math.max(Math.abs(x), Math.abs(z));
            if (lift && y >= 33) {
                assert radius >= 6;
                // The entire inner docking dial (r = 6.6, plus trim) fits over the recessed deck.
                if (y == 35) assert Math.hypot(Math.max(0, Math.abs(x)-.5), Math.max(0, Math.abs(z)-.5)) > 6.7;
            }
            if (!lift) {
                if (y <= 0) assert radius >= 8;
                if (y >= 1 && y != 4 && y != 16) assert Math.min(Math.abs(x),Math.abs(z)) <= 1;
                if (y >= 2) assert radius >= 6;
            }
        }
        assert 10*clean >= 9*total;
        assert roles.get(new Pos(0,0,-depth)) == CONTROLLER;
        for (int s : new int[]{-1,1}) {
            assert roles.get(new Pos(s,0,-depth)) == (lift || s > 0 ? OUTLET : INLET);
            assert roles.get(new Pos((lift?3:2)*s,0,-depth)) == POWER_PORT;
            if (lift) {
                assert roles.get(new Pos(2*s,0,-depth)) == GAS_OUT;
                assert roles.get(new Pos(s,-1,-depth)) == BUS;
                for (int y : new int[]{8,14,20,26}) {
                    assert roles.get(new Pos(3*s,y,3)) == GUIDE;
                    assert roles.get(new Pos(3*s,y,0)) == CLEAN_CASING;
                }
                for (int side : new int[]{-1,1}) {
                    assert roles.get(new Pos(9*s,37,4*side)) == GUIDE;
                    assert roles.get(new Pos(4*s,37,9*side)) == GUIDE;
                }
            } else {
                assert roles.get(new Pos(8*s,10,0)) == OPTICS;
                assert roles.get(new Pos(0,10,8*s)) == OPTICS;
                assert roles.get(new Pos(6*s,19,0)) == GUIDE;
                assert roles.get(new Pos(0,19,6*s)) == GUIDE;
            }
        }
    }

    private static void checkTower(Socket socket, int i, boolean lift) {
        var expected = lift ? List.of(new Pos(0,-1,-5),new Pos(14,-1,9),new Pos(0,-1,23),new Pos(-14,-1,9))
                            : List.of(new Pos(-16,-1,11),new Pos(16,-1,11));
        var at = expected.get(i);
        assert socket.foot().equals(at);
        assert socket.kind() == (lift ? Kind.values()[i] : Kind.CALIBRATION);
        int depth = lift ? 9 : 11;
        assert Math.max(Math.abs(at.x()),Math.abs(at.z()-depth))-depth-2 == 3;
        var parts = new HashMap<Pos,String>();
        int[] counts = new int[7];
        for (var part : socket.tower()) {
            assert parts.put(part.offset(),part.id()) == null;
            counts[part.offset().y()]++;
        }
        assert Arrays.equals(counts, new int[]{9,5,9,9,9,5,1});
        assert parts.get(new Pos(0,0,0)).equals(ANCHOR);
        assert parts.get(new Pos(0,6,0)).equals(GUIDE.material);
        for (int y = 1; y <= 3; y++) assert parts.get(new Pos(0,y,0)).equals(socket.kind().column);
        var rib = new Pos(-Integer.signum(at.x()),0,Integer.signum(depth-at.z()));
        assert parts.get(rib).equals(BRACE.material);
        assert Collections.frequency(parts.values(),BRACE.material) == 1;
        assert Collections.frequency(parts.values(),GLASS.material) == 12;
        assert Collections.frequency(parts.values(),BEAM.material) == 12;
        assert Collections.frequency(parts.values(),DYSON_CASING.material) == 8;
    }

    private static boolean connected(Set<Pos> cells, Pos root) {
        var pending = new ArrayDeque<Pos>();
        pending.add(root);
        Set<Pos> unseen = new HashSet<>(cells);
        while (!pending.isEmpty()) {
            var p = pending.removeFirst();
            if (!unseen.remove(p)) continue;
            for (int step : new int[]{-1,1}) {
                pending.add(new Pos(p.x()+step, p.y(), p.z()));
                pending.add(new Pos(p.x(), p.y()+step, p.z()));
                pending.add(new Pos(p.x(), p.y(), p.z()+step));
            }
        }
        return unseen.isEmpty();
    }

    private static void arithmetic() {
        for (int mask = 0; mask < 16; mask++) {
            assert capacity(mask) == ((mask & 8) == 0 ? 2_048_000 : 3_072_000);
            assert period(mask) == ((mask & 8) == 0 ? 100 : 75);
            assert elevatorCost(mask,false,false) == ((mask & 8) == 0 ? 400 : 800);
            assert elevatorCost(mask,true,true) == 400 + ((mask & 2) == 0 ? 0 : 3200)
                + ((mask & 4) == 0 ? 0 : 2400) + ((mask & 8) == 0 ? 0 : 400);
        }
        for (int n=0; n<=2; n++) {
            assert lanes(n) == n+1 && discount(n) == 15*n;
            assert cost(CATALYSIS_COST,n) == 48_000 - 7_200*n;
            assert cost(FIELD_COST,n) == 12_000 - 1_800*n;
            for (int base : new int[]{Integer.MIN_VALUE,-1,0,1,17,101,4_000_001,Integer.MAX_VALUE})
                assert cost(base,n) == (Math.max(0L,base)*(100-15*n)+99)/100;
        }
        assert lanes(Integer.MIN_VALUE)==1 && lanes(Integer.MAX_VALUE)==3;
        assert cost(Integer.MAX_VALUE,Integer.MAX_VALUE)==1_503_238_553;
        assert request(-1,800)==0 && request(600,-12)==0;
        assert request(403,101)==100 && request(800,11)==11;
        assert request(Integer.MAX_VALUE,Integer.MAX_VALUE)==32_000;
    }
}
