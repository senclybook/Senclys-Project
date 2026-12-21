package plan.sencly;

public final class WorkshopUpgradeTest {
    static void check(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args) {
        check(WorkshopUpgrade.chemistry("coal_coking",36,1)==15*60);
        check(WorkshopUpgrade.chemistry("antimatter",399,1)==160*60);
        check(WorkshopUpgrade.chemistry("unknown",50,0)==0);
        check(WorkshopUpgrade.chemistry("coal_coking",100,0)==0);
        check(WorkshopUpgrade.chemistry("coal_coking",12,2)==0);
        check(WorkshopUpgrade.fabrication("sencly:steel_batch",47,2)==24*32*2);
        check(WorkshopUpgrade.fabrication("sencly:steel_batch",100,1)==0);
        check(WorkshopUpgrade.fabrication("sencly:flight_computer",79,1)==79*80);
        check(WorkshopUpgrade.fabrication("sencly:debug",Integer.MAX_VALUE,1)==0);
        check(WorkshopUpgrade.fabrication("sencly:logic_die",-1,2)==0);
        check(WorkshopUpgrade.fabrication("sencly:logic_die",1,Integer.MAX_VALUE)==128);
    }
}
