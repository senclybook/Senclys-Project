package plan.sencly.multiblock;

import plan.sencly.multiblock.BuildPlanner.State;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/** Shared by the construction panel, world overlay and the offline structure tests. */
public final class PreviewRules {
    private PreviewRules(){}
    public enum Fault {
        SHELL, PORT, CLEARANCE, CONFLICT;
        public String key(){return "multiblock.sencly.tier.fault."+name().toLowerCase(java.util.Locale.ROOT);}
    }

    public static Fault classify(Role role,boolean occupied){
        if(role==Role.AIR)return Fault.CLEARANCE;
        if(occupied||role==Role.CONTROLLER)return Fault.CONFLICT;
        return role.port()?Fault.PORT:Fault.SHELL;
    }

    public static String hint(Role role,State state){
        return switch(state){
            case MISSING,SHORT -> classify(role,false).key();
            case OCCUPIED,ORIENTATION -> classify(role,true).key();
            default -> "build.sencly."+state.name().toLowerCase(java.util.Locale.ROOT);
        };
    }
    /** Stable order within each group follows the server bill. Do not hide an obstruction behind missing stock. */
    public static int priority(State state){
        return switch(state){
            case OCCUPIED,ORIENTATION -> 0;
            case DENIED,UNLOADED -> 1;
            case SHORT -> 2;
            case MISSING -> 3;
            case REPLACE,RECOVER -> 4;
            case PRESENT -> 5;
        };
    }

    public static boolean delta(MultiblockBlueprint bp,int base,int target,Slot slot,State state){
        return state!=State.PRESENT&&addition(bp,base,target,slot);
    }
    static boolean addition(MultiblockBlueprint bp,int base,int target,Slot slot){
        if(base<1||target<=base||slot==null)return false;
        return target==base+1?BuildPlanner.isAddition(bp,target,slot):bp.contains(target,slot)&&!bp.contains(base,slot);
    }
}
