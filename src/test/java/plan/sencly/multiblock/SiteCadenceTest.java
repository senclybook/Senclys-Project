package plan.sencly.multiblock;

import java.util.ArrayList;
import java.util.List;
import static plan.sencly.multiblock.MultiblockBlueprint.*;

/** Standalone, including all blueprint orientations and no Minecraft bootstrap. */
public final class SiteCadenceTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void retries() {
        var timer = new SiteCadence.Retry();
        var scans = new ArrayList<Integer>();
        for (int t = 0; t <= 700; t++) {
            if (!timer.due(t)) continue;
            scans.add(t);
            timer.failed(t);
            check(!timer.due(t), "second poll within tick " + t);
        }
        check(scans.equals(List.of(0,20,60,140,300,500,700)), "unexpected scan ticks " + scans);
        for (int i=0; i<1000; i++) timer.reset();
        check(timer.requested() && timer.due(701), "edit not visible immediately");
        timer.failed(701);
        check(!timer.requested() && !timer.due(720) && timer.due(721), "must resume with 20 ticks");
        timer.failed(721);
        timer.reset();
        check(timer.due(721), "same-tick explicit survey must bypass the timer");
        timer.failed(721);
        check(timer.due(1), "world clock moved back");
        timer.failed(1);
        check(!timer.due(20) && timer.due(21), "clock change must restart fast polling");
    }

    private static int checkShape(SiteEnvelope box, MultiblockBlueprint bp) {
        var origin = new Pos(0,0,0);
        int positions = 0;
        for (var face : Facing.values())
            for (int tier=1; tier<=bp.maxTiers(); tier++)
                for (var slot : bp.slotsForTiers(tier)) {
                    var p=slot.place(origin, face);
                    if (!box.contains(p.x(),p.y(),p.z()) || Math.max(Math.abs(p.x()),Math.abs(p.z()))>box.radius())
                        throw new AssertionError("missing edit: " + bp.path() + " " + face + " " + p);
                    positions++;
                }
        return positions;
    }

    private static int bounds() {
        int positions=0;
        for (var bp : ALL) {
            var box=SiteEnvelope.of(bp);
            positions+=checkShape(box,bp);
            if (bp.historic()!=null) positions+=checkShape(box,bp.historic());
            check(!box.contains(0,box.low()-1,0) && !box.contains(0,box.high()+1,0)
                && !box.contains(0,0,box.radius()+1), "outside edit woke " + bp.id());
        }
        return positions;
    }

    private static void display() {
        var light=new SiteCadence.Lamp();
        var shell=new SiteCadence.Lamp();
        boolean visible=false;
        int writes=0,produced=0,previous=-20;
        for (int tick=0;tick<200;tick++) {
            boolean active=tick%2==0;
            if (active) produced++;
            if (visible!=active && light.allow(tick)) {
                check(tick-previous>=20,"rapid display update");
                previous=tick;
                writes++;
                visible=active;
            }
        }
        check(writes>0 && writes<=10 && produced==100,"lamp must not gate production");
        check(shell.allow(previous) && !shell.allow(previous+19) && shell.allow(previous+20), "shell clock");
        check(light.allow(previous+20) && light.allow(0),"independent clock and time reset");
    }

    public static void main(String[] args) {
        retries();
        display();
        System.out.println("SENCLY_SITE_CADENCE_PASS positions="+bounds());
    }
}
