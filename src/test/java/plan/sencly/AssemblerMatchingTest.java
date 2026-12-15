package plan.sencly;

import java.util.Arrays;

public final class AssemblerMatchingTest {
    private static void check(boolean ok, String why) {
        if(!ok) throw new AssertionError(why);
    }

    private static boolean brute(int[] counts, boolean[][] choices, int cell) {
        if(cell==choices.length) return true;
        for(int slot=0;slot<counts.length;slot++) if(counts[slot]>0 && choices[cell][slot]) {
            counts[slot]--;
            boolean ok=brute(counts,choices,cell+1);
            counts[slot]++;
            if(ok) return true;
        }
        return false;
    }

    public static void main(String[] args) {
        check(Arrays.equals(AssemblerMatching.reserve(new int[]{1,1}, new boolean[][]{
            {true,true},{true,false}
        }),new int[]{1,0}),"oak belongs in the specific ingredient, birch fills the tag");
        check(Arrays.equals(AssemblerMatching.reserve(new int[]{2,1}, new boolean[][]{
            {true,true},{true,false},{true,false}
        }),new int[]{1,0,0}),"multiple specific cells reserve separate items from a single stack");
        check(AssemblerMatching.reserve(new int[]{1,3},new boolean[][]{{true,false},{true,false}})==null,
            "one physical item cannot satisfy two ingredient cells");

        // Exhaustive three slots/cells with capacities 0..2 and all ingredient edge patterns.
        for(int state=0;state<27;state++) for(int graph=0;graph<512;graph++) {
            int[] counts={state%3,state/3%3,state/9};
            boolean[][] choices=new boolean[3][3];
            for(int i=0;i<3;i++) for(int j=0;j<3;j++) choices[i][j]=(graph&(1<<(i*3+j)))!=0;
            int[] matched=AssemblerMatching.reserve(counts,choices);
            check((matched!=null)==brute(counts,choices,0),"matching completeness "+state+"/"+graph);
            if(matched!=null) {
                int[] used=new int[3];
                for(int i=0;i<3;i++) check(choices[i][matched[i]] && ++used[matched[i]]<=counts[matched[i]],"invalid reservation");
            }
        }
        System.out.println("PASS: assembler allocation: 13,824 exhaustive inventory/recipe combinations");
    }
}
