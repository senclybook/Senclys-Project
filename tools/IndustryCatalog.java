import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import plan.sencly.GridPhysics;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.TierBenefits;
import plan.sencly.research.*;

/** Export game-independent definitions from the same classes as the server and JEI. */
public final class IndustryCatalog {
    private static String quantities(Map<String,Integer> amounts) {
        return new TreeMap<>(amounts).entrySet().stream().map(e -> e.getKey()+"*"+e.getValue())
            .collect(Collectors.joining(" "));
    }
    public static void main(String[] args) throws IOException {
        var lines = new ArrayList<String>();
        ProductionPolicy.products().forEach((key,tech)->lines.add("gate\t"+key+"\t"+tech));
        for (var model:plan.sencly.ProcessSeries.PROFILES) {
            lines.add(String.join("\t", model.additional()?"operation":"cell", model.id(), model.source(), Integer.toString(model.stages()),
                Integer.toString(model.inlet()),model.machine(),model.gate(),model.programs().isEmpty()?"*":String.join(" ",model.programs())));
        }
        for (var node:ResearchTree.NODES.values()) {
            String cost=Arrays.stream(node.cost().quantities()).mapToObj(Integer::toString).collect(Collectors.joining(" "));
            lines.add(String.join("\t","tech",node.id(),String.join(" ",node.parents()),cost,node.evidence(),node.icon()));
        }
        for (var order:StudyOrders.ALL) {
            lines.add(String.join("\t","study",order.product(),order.gate(),Integer.toString(order.ticks()),
                Integer.toString(StudyOrders.OUTPUT_COUNT),quantities(order.inputs())));
        }
        for (int band=0;band<4;band++) {
            lines.add("bus\t"+MultiblockBlueprint.POWER.get(band)+"\t"+GridPhysics.rating(band));
        }
        int tiers=MultiblockBlueprint.ALL.stream().mapToInt(MultiblockBlueprint::maxTiers).max().orElseThrow();
        for (int tier=1;tier<=tiers;tier++) {
            lines.add("saving\t"+tier+"\t"+TierBenefits.saving(tier));
        }
        for (var design:MultiblockBlueprint.ALL) for(int tier=1;tier<=design.maxTiers();tier++) {
            int size=design.materials(tier,null,true).values().stream().mapToInt(Integer::intValue).sum();
            lines.add(String.join("\t","site",design.path(),design.controllerId(),Integer.toString(tier),
                ProductionPolicy.formation(design,tier),design.dimensions(tier),Integer.toString(size),
                quantities(design.materials(tier,null,false))));
        }
        Files.writeString(Path.of(args[0]),String.join("\n",lines)+"\n",StandardCharsets.UTF_8);
    }
}
