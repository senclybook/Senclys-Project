package plan.sencly;

import java.util.Arrays;

/** A bounded augmenting match between crafting cells and individual units in buffered stacks. */
final class AssemblerMatching {
    private AssemblerMatching() {}

    static int[] reserve(int[] counts, boolean[][] candidates) {
        int cells=candidates.length;
        int units=0;
        for(int count:counts) units+=Math.clamp(count,0,cells);
        if(units<cells) return null;
        int[] slotForUnit=new int[units], cellForUnit=new int[units];
        int end=0;
        for(int slot=0;slot<counts.length;slot++) {
            int next=end+Math.clamp(counts[slot],0,cells);
            Arrays.fill(slotForUnit,end,next,slot);
            end=next;
        }
        Arrays.fill(cellForUnit,-1);
        for(int cell=0;cell<cells;cell++) {
            if(!assign(cell,candidates,slotForUnit,cellForUnit,new boolean[units])) return null;
        }
        int[] result=new int[cells];
        for(int unit=0;unit<units;unit++) {
            int cell=cellForUnit[unit];
            if(cell>=0) result[cell]=slotForUnit[unit];
        }
        return result;
    }

    private static boolean assign(int cell, boolean[][] candidates, int[] slotForUnit, int[] cellForUnit,
                                  boolean[] visited) {
        // Prefer an unreserved unit first to keep the existing slot-order tie break when possible.
        for (int unit=0;unit<slotForUnit.length;unit++) {
            if (cellForUnit[unit]<0 && candidates[cell][slotForUnit[unit]]) {
                cellForUnit[unit]=cell;
                return true;
            }
        }
        for(int unit=0;unit<slotForUnit.length;unit++) {
            if(visited[unit] || !candidates[cell][slotForUnit[unit]]) continue;
            visited[unit]=true;
            int displaced=cellForUnit[unit];
            if(displaced<0 || assign(displaced,candidates,slotForUnit,cellForUnit,visited)) {
                cellForUnit[unit]=cell;
                return true;
            }
        }
        return false;
    }
}
