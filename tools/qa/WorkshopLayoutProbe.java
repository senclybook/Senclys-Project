package plan.sencly.arrival;

import java.util.ArrayList;
import java.util.List;

/** Run without launching Minecraft; the real client test exercises the native actions separately. */
public final class WorkshopLayoutProbe {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static boolean overlap(WorkshopLayout.Box a, WorkshopLayout.Box b) {
        return a.x()<b.right() && a.right()>b.x() && a.y()<b.bottom() && a.bottom()>b.y();
    }
    public static void main(String[] args) {
        int cases=0;
        for (int width=200;width<=820;width+=5) for (int height=150;height<=420;height+=3) {
            for (int count : new int[]{3,4}) for (int toolCount : new int[]{0,2,3,4}) {
                List<WorkshopLayout.Size> tools=new ArrayList<>();
                for(int i=0;i<toolCount;i++) tools.add(new WorkshopLayout.Size(20+(i%2)*2,20));
                var plan=WorkshopLayout.fit(width,height,count,count-1,2,tools);
                String label=width+"x"+height+" "+count+" actions / "+toolCount+" tools";
                check(plan!=null,label);
                check(plan.actions().size()==count && plan.pair().size()==2 && plan.tools().size()==toolCount,label);
                var boxes=new ArrayList<>(plan.actions());
                boxes.addAll(plan.pair());
                boxes.addAll(plan.tools());
                for (int i=0;i<boxes.size();i++) {
                    var a=boxes.get(i);
                    check(a.x()>=0 && a.y()>=0 && a.right()<=width && a.bottom()<=height-33,label+" "+a);
                    for (int j=i+1;j<boxes.size();j++) check(!overlap(a,boxes.get(j)),label+" overlap "+a+" "+boxes.get(j));
                }
                int firstRow=plan.actions().getFirst().y();
                check(firstRow>plan.header()+(plan.subtitle()?36:17),label+" header collision");
                cases++;
            }
        }
        check(!WorkshopLayout.fit(240,180,4,3,2,List.of(new WorkshopLayout.Size(20,20))).subtitle(),
            "240x180 keeps its heading out of the first button");
        check(WorkshopLayout.fit(199,150,4,3,2,List.of())==null,"tiny viewport fallback");
        check(WorkshopLayout.fit(640,360,4,3,2,List.of()).subtitle(),"default title layout still shows subtitle");
        System.out.println("WORKSHOP_LAYOUT_PASS "+cases+" cases");
    }
}
