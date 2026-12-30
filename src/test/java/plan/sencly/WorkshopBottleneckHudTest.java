package plan.sencly;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import plan.sencly.WorkshopBottleneckHud.Badge;
import plan.sencly.WorkshopBottleneckHud.Issue;
import plan.sencly.WorkshopBottleneckHud.Summary;

/** Standalone headless unit tests for WorkshopBottleneckHud classification, belt deduplication, cap & math. */
public final class WorkshopBottleneckHudTest {
    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        testIssuePriorityAndPalette();
        testMachineClassifiers();
        testBeltJamHeadDeduplication();
        testDistanceCapAndSorting();
        testSummaryCounts();
        testFadeScaleAndBobMath();
        System.out.println("PASS: WorkshopBottleneckHudTest (priority, classifiers, belt-jam head & loop dedup, 48-cap sorting, fade/scale math)");
    }

    private static void testIssuePriorityAndPalette() {
        check(Issue.values().length == 4, "Expected exactly 4 Issue states");
        check(Issue.NO_POWER.priority() < Issue.BLOCKED.priority(), "NO_POWER must outrank BLOCKED");
        check(Issue.BLOCKED.priority() < Issue.UNFORMED.priority(), "BLOCKED must outrank UNFORMED");
        check(Issue.UNFORMED.priority() < Issue.STARVED.priority(), "UNFORMED must outrank STARVED");

        check(WorkshopBottleneckHud.higherPriority(Issue.STARVED, Issue.NO_POWER) == Issue.NO_POWER, "NO_POWER beats STARVED");
        check(WorkshopBottleneckHud.higherPriority(Issue.NO_POWER, Issue.BLOCKED) == Issue.NO_POWER, "NO_POWER beats BLOCKED");
        check(WorkshopBottleneckHud.higherPriority(Issue.UNFORMED, Issue.BLOCKED) == Issue.BLOCKED, "BLOCKED beats UNFORMED");
        check(WorkshopBottleneckHud.higherPriority(Issue.STARVED, Issue.UNFORMED) == Issue.UNFORMED, "UNFORMED beats STARVED");
        check(WorkshopBottleneckHud.higherPriority(null, Issue.STARVED) == Issue.STARVED, "Non-null beats null");
        check(WorkshopBottleneckHud.higherPriority(Issue.BLOCKED, null) == Issue.BLOCKED, "Non-null beats null (lhs)");
        check(WorkshopBottleneckHud.higherPriority(null, null) == null, "Null + null stays null");

        check(Issue.NO_POWER.rgb() == 0xFF4D62, "NO_POWER crimson color mismatch");
        check(Issue.BLOCKED.rgb() == 0xF28524, "BLOCKED safety-orange color mismatch");
        check(Issue.STARVED.rgb() == 0xFFCA58, "STARVED amber color mismatch");
        check(Issue.UNFORMED.rgb() == 0xFFCA58, "UNFORMED amber color mismatch");
    }

    private static void testMachineClassifiers() {
        // ProcessPlant / Fabricator (signal machines):
        // Single-block ProcessPlant never sets FORMED=true on BlockState and must NEVER report UNFORMED!
        check(WorkshopBottleneckHud.classifySignalMachine(false, false, true, 0, false, false) == null,
            "Running single-block ProcessPlant must be healthy");
        check(WorkshopBottleneckHud.classifySignalMachine(false, false, false, 2, false, false) == Issue.NO_POWER,
            "Single-block ProcessPlant signal=2 must be NO_POWER, not UNFORMED");
        check(WorkshopBottleneckHud.classifySignalMachine(false, false, false, 1, false, false) == Issue.STARVED,
            "Single-block ProcessPlant signal=1 must be STARVED");
        check(WorkshopBottleneckHud.classifySignalMachine(false, false, false, 0, false, false) == Issue.STARVED,
            "Idle single-block ProcessPlant must be STARVED");
        check(WorkshopBottleneckHud.classifySignalMachine(false, false, false, 2, true, false) == Issue.BLOCKED,
            "Redstone-paused single-block ProcessPlant must be BLOCKED");

        // Multiblock ProcessPlant / Fabricator:
        check(WorkshopBottleneckHud.classifySignalMachine(true, false, false, 2, false, false) == Issue.UNFORMED,
            "Unformed multiblock must report UNFORMED even if signal=2");
        check(WorkshopBottleneckHud.classifySignalMachine(true, true, true, 0, false, false) == null,
            "Formed working multiblock must be healthy");
        check(WorkshopBottleneckHud.classifySignalMachine(true, true, false, 2, false, false) == Issue.NO_POWER,
            "Formed multiblock signal=2 must report NO_POWER");
        check(WorkshopBottleneckHud.classifySignalMachine(true, true, false, 1, false, false) == Issue.STARVED,
            "Formed multiblock signal=1 must report STARVED");
        check(WorkshopBottleneckHud.classifySignalMachine(true, true, false, 0, false, true) == Issue.BLOCKED,
            "Moored shipyard / output-blocked multiblock must report BLOCKED");

        // Assembler:
        check(WorkshopBottleneckHud.classifyAssembler("energy", false) == Issue.NO_POWER, "Assembler energy -> NO_POWER");
        check(WorkshopBottleneckHud.classifyAssembler("pause", false) == Issue.BLOCKED, "Assembler pause -> BLOCKED");
        check(WorkshopBottleneckHud.classifyAssembler("craft", true) == Issue.BLOCKED, "Assembler redstone -> BLOCKED");
        check(WorkshopBottleneckHud.classifyAssembler("feed", false) == Issue.STARVED, "Assembler feed -> STARVED");
        check(WorkshopBottleneckHud.classifyAssembler("missing", false) == Issue.STARVED, "Assembler missing -> STARVED");
        check(WorkshopBottleneckHud.classifyAssembler("select", false) == Issue.STARVED, "Assembler select -> STARVED");
        check(WorkshopBottleneckHud.classifyAssembler("craft", false) == null, "Assembler craft -> healthy");
        check(WorkshopBottleneckHud.classifyAssembler("powered", false) == null, "Assembler powered -> healthy");

        // LandmarkController (Space Elevator & Singularity Ring):
        check(WorkshopBottleneckHud.classifyLandmark(false, false, false) == Issue.UNFORMED, "Unformed landmark");
        check(WorkshopBottleneckHud.classifyLandmark(true, true, false) == null, "Active landmark");
        check(WorkshopBottleneckHud.classifyLandmark(true, false, true) == Issue.BLOCKED, "Redstone-paused landmark");
        check(WorkshopBottleneckHud.classifyLandmark(true, false, false) == Issue.NO_POWER, "Unpowered formed landmark");

        // MatrixManufacturer:
        check(WorkshopBottleneckHud.classifyMatrixLab(false, true) == null, "Working standalone matrix bench is healthy");
        check(WorkshopBottleneckHud.classifyMatrixLab(false, false) == Issue.UNFORMED, "Idle unformed matrix lab");
        check(WorkshopBottleneckHud.classifyMatrixLab(true, false) == Issue.STARVED, "Idle formed matrix lab");
        check(WorkshopBottleneckHud.classifyMatrixLab(true, true) == null, "Working formed matrix tower");

        // Substation (Transformer vs Generator):
        check(WorkshopBottleneckHud.classifySubstation(true, true, false) == null, "Active transformer");
        check(WorkshopBottleneckHud.classifySubstation(true, false, false) == Issue.NO_POWER, "Dead transformer");
        check(WorkshopBottleneckHud.classifySubstation(false, false, true) == Issue.BLOCKED, "Paused generator");
        check(WorkshopBottleneckHud.classifySubstation(false, false, false) == Issue.STARVED, "Idle/unfueled generator");
        check(WorkshopBottleneckHud.classifySubstation(false, true, false) == null, "Active generator");

        // OrbitalUnit & LogisticsTower:
        check(WorkshopBottleneckHud.classifyOrbitalUnit(false, false) == Issue.UNFORMED, "Unformed orbital unit");
        check(WorkshopBottleneckHud.classifyOrbitalUnit(true, false) == Issue.STARVED, "Idle orbital unit");
        check(WorkshopBottleneckHud.classifyOrbitalUnit(true, true) == null, "Active orbital unit");
        check(WorkshopBottleneckHud.classifyLogisticsTower(false) == Issue.UNFORMED, "Unformed logistics tower");
        check(WorkshopBottleneckHud.classifyLogisticsTower(true) == null, "Formed logistics tower never spams idle");

        // Smelter/Refiner, Miner, Dock, CoalGenerator:
        check(WorkshopBottleneckHud.classifySmelterOrRefiner(true, true, true) == Issue.BLOCKED, "Backed-up smelter");
        check(WorkshopBottleneckHud.classifySmelterOrRefiner(false, false, true) == Issue.STARVED, "Empty smelter");
        check(WorkshopBottleneckHud.classifySmelterOrRefiner(false, true, false) == Issue.STARVED, "Unfueled smelter");
        check(WorkshopBottleneckHud.classifySmelterOrRefiner(false, true, true) == null, "Active smelter");

        check(WorkshopBottleneckHud.classifyMiner(true, true, true, true, false, false) == Issue.BLOCKED, "Full miner");
        check(WorkshopBottleneckHud.classifyMiner(false, false, true, true, false, false) == Issue.STARVED, "Depleted miner");
        check(WorkshopBottleneckHud.classifyMiner(false, true, true, false, false, false) == Issue.NO_POWER, "Unpowered electric miner");
        check(WorkshopBottleneckHud.classifyMiner(false, true, false, false, true, false) == Issue.STARVED, "Unfueled starter miner");
        check(WorkshopBottleneckHud.classifyMiner(false, true, false, false, false, false) == null, "Free starter miner");
        check(WorkshopBottleneckHud.classifyMiner(false, true, true, true, false, false) == null, "Powered electric miner");

        check(WorkshopBottleneckHud.classifyDock(true, true, false, true) == Issue.BLOCKED, "Paused dock");
        check(WorkshopBottleneckHud.classifyDock(false, true, false, false) == Issue.NO_POWER, "Unpowered dock");
        check(WorkshopBottleneckHud.classifyDock(false, true, true, false) == null, "Finished tool in dock");
        check(WorkshopBottleneckHud.classifyDock(false, false, false, false) == null, "Empty dock");

        check(WorkshopBottleneckHud.classifyCoalGenerator(true, false) == null, "Active coal gen");
        check(WorkshopBottleneckHud.classifyCoalGenerator(false, true) == Issue.BLOCKED, "Paused coal gen");
        check(WorkshopBottleneckHud.classifyCoalGenerator(false, false) == Issue.STARVED, "Idle coal gen");
    }

    private static void testBeltJamHeadDeduplication() {
        // 1. Empty
        check(WorkshopBottleneckHud.deduplicateBlockedBelts(Map.<Integer, Integer>of(), Comparator.naturalOrder()).isEmpty(),
            "Empty map must yield empty set");

        // 2. Chain of 5 blocked belts (0 -> 1 -> 2 -> 3 -> 4 -> 5[clear/chest]) -> exactly 1 marker at jam head (4)
        Map<BlockPos, BlockPos> chain5 = new LinkedHashMap<>();
        for (int i = 0; i < 5; i++) {
            chain5.put(new BlockPos(i, 64, 0), new BlockPos(i + 1, 64, 0));
        }
        Set<BlockPos> chain5Heads = WorkshopBottleneckHud.deduplicateBlockedBelts(chain5, BlockPos::compareTo);
        check(chain5Heads.size() == 1 && chain5Heads.contains(new BlockPos(4, 64, 0)),
            "5-belt blocked chain must collapse to 1 marker at downstream head (4,64,0), got " + chain5Heads);

        // 3. Long 30-belt curving line -> exactly 1 marker at the 30th belt
        Map<BlockPos, BlockPos> chain30 = new LinkedHashMap<>();
        for (int i = 0; i < 20; i++) {
            chain30.put(new BlockPos(i, 64, 0), new BlockPos(i + 1, 64, 0));
        }
        for (int j = 0; j < 10; j++) {
            chain30.put(new BlockPos(20, 64, j), new BlockPos(20, 64, j + 1));
        }
        Set<BlockPos> chain30Heads = WorkshopBottleneckHud.deduplicateBlockedBelts(chain30, BlockPos::compareTo);
        check(chain30Heads.equals(Set.of(new BlockPos(20, 64, 9))),
            "30-belt curving jam must yield 1 marker at (20,64,9), got " + chain30Heads);

        // 4. Y-merge feeding a shared blocked downstream jam head -> 1 marker at shared head
        Map<Integer, Integer> yMerge = new LinkedHashMap<>();
        yMerge.put(1, 3);
        yMerge.put(2, 3);
        yMerge.put(3, 4);
        yMerge.put(4, 99);
        Set<Integer> yHeads = WorkshopBottleneckHud.deduplicateBlockedBelts(yMerge, Comparator.naturalOrder());
        check(yHeads.equals(Set.of(4)), "Y-merge must produce 1 marker at shared head 4, got " + yHeads);

        // 5. Pure closed loop of 4 blocked belts -> exactly 1 deterministic marker regardless of insertion order!
        BlockPos a = new BlockPos(10, 64, 10);
        BlockPos b = new BlockPos(11, 64, 10);
        BlockPos c = new BlockPos(11, 64, 11);
        BlockPos d = new BlockPos(10, 64, 11);

        Map<BlockPos, BlockPos> loopForward = new LinkedHashMap<>();
        loopForward.put(a, b);
        loopForward.put(b, c);
        loopForward.put(c, d);
        loopForward.put(d, a);

        Map<BlockPos, BlockPos> loopRotated = new LinkedHashMap<>();
        loopRotated.put(c, d);
        loopRotated.put(d, a);
        loopRotated.put(a, b);
        loopRotated.put(b, c);

        Set<BlockPos> loopHeads1 = WorkshopBottleneckHud.deduplicateBlockedBelts(loopForward, BlockPos::compareTo);
        Set<BlockPos> loopHeads2 = WorkshopBottleneckHud.deduplicateBlockedBelts(loopRotated, BlockPos::compareTo);
        check(loopHeads1.size() == 1, "Closed loop must produce exactly 1 marker, got " + loopHeads1);
        check(loopHeads1.equals(loopHeads2), "Closed loop marker must be deterministic across iteration orders");
        check(loopHeads1.contains(a), "Deterministic min BlockPos in loop should be " + a + ", got " + loopHeads1);

        // 6. Lasso (tail feeding into a blocked cycle) -> exactly 1 deterministic marker ON the cycle!
        Map<Integer, Integer> lasso = new LinkedHashMap<>();
        lasso.put(0, 1);
        lasso.put(1, 2);
        lasso.put(2, 3);
        lasso.put(3, 4);
        lasso.put(4, 2); // cycle is {2, 3, 4}; tail is 0 -> 1 -> 2
        Set<Integer> lassoHeads = WorkshopBottleneckHud.deduplicateBlockedBelts(lasso, Comparator.naturalOrder());
        check(lassoHeads.equals(Set.of(2)), "Lasso must pick deterministic cycle node 2 (not tail 0), got " + lassoHeads);

        // 7. Disjoint chain + disjoint loop -> exactly 2 markers
        Map<Integer, Integer> mixed = new LinkedHashMap<>();
        mixed.put(10, 11);
        mixed.put(11, 12);
        mixed.put(12, 999);
        mixed.put(20, 21);
        mixed.put(21, 22);
        mixed.put(22, 20);
        Set<Integer> mixedHeads = WorkshopBottleneckHud.deduplicateBlockedBelts(mixed, Comparator.naturalOrder());
        check(mixedHeads.equals(Set.of(12, 20)), "Chain + loop must yield {12, 20}, got " + mixedHeads);
    }

    private static void testDistanceCapAndSorting() {
        List<Badge> many = new ArrayList<>();
        Issue[] issues = Issue.values();
        for (int i = 0; i < 96; i++) {
            // Deliberately scrambled distances
            int distIdx = (i * 37) % 96;
            double distSq = distIdx * distIdx + 0.25;
            many.add(new Badge(new BlockPos(distIdx, 64, i), issues[i % issues.length], 1.0f, distSq));
        }
        List<Badge> capped = WorkshopBottleneckHud.selectNearest(many, WorkshopBottleneckHud.MAX_BADGES);
        check(capped.size() == 48, "Expected cap of 48 badges, got " + capped.size());
        for (int i = 1; i < capped.size(); i++) {
            check(capped.get(i - 1).distSq() <= capped.get(i).distSq(),
                "Badges must be sorted by ascending distance at index " + i);
        }
        check(capped.getFirst().distSq() == 0.25, "Closest badge must be first");
        check(capped.getLast().distSq() == 47.0 * 47.0 + 0.25, "48th badge distance mismatch");

        // Tie-breaking at identical distance: higher priority Issue comes first
        List<Badge> tied = List.of(
            new Badge(new BlockPos(0, 64, 1), Issue.STARVED, 1.0f, 16.0),
            new Badge(new BlockPos(0, 64, 2), Issue.UNFORMED, 1.0f, 16.0),
            new Badge(new BlockPos(0, 64, 3), Issue.BLOCKED, 1.0f, 16.0),
            new Badge(new BlockPos(0, 64, 4), Issue.NO_POWER, 1.0f, 16.0));
        List<Badge> sortedTied = WorkshopBottleneckHud.selectNearest(tied, 48);
        check(sortedTied.get(0).issue() == Issue.NO_POWER, "Tie-break 0 must be NO_POWER");
        check(sortedTied.get(1).issue() == Issue.BLOCKED, "Tie-break 1 must be BLOCKED");
        check(sortedTied.get(2).issue() == Issue.UNFORMED, "Tie-break 2 must be UNFORMED");
        check(sortedTied.get(3).issue() == Issue.STARVED, "Tie-break 3 must be STARVED");
    }

    private static void testSummaryCounts() {
        List<Badge> list = List.of(
            new Badge(new BlockPos(1, 64, 0), Issue.NO_POWER, 1f, 1),
            new Badge(new BlockPos(2, 64, 0), Issue.NO_POWER, 1f, 4),
            new Badge(new BlockPos(3, 64, 0), Issue.STARVED, 1f, 9),
            new Badge(new BlockPos(4, 64, 0), Issue.UNFORMED, 1f, 16),
            new Badge(new BlockPos(5, 64, 0), Issue.BLOCKED, 0.3125f, 25));
        Summary s = WorkshopBottleneckHud.summarize(list);
        check(s.noPower() == 2 && s.starvedOrUnformed() == 2 && s.blocked() == 1 && s.total() == 5,
            "Unexpected summary: " + s);
        check(WorkshopBottleneckHud.summarize(List.of()).total() == 0, "Empty summary must have total 0");
    }

    private static void testFadeScaleAndBobMath() {
        // Alpha fade: 1.0 on [0, 20], smooth monotonic drop across (20, 28), 0.0 on [28, inf)
        check(WorkshopBottleneckHud.distanceAlpha(0.0f) == 1.0f, "Alpha at 0m must be 1.0");
        check(WorkshopBottleneckHud.distanceAlpha(12.5f) == 1.0f, "Alpha at 12.5m must be 1.0");
        check(WorkshopBottleneckHud.distanceAlpha(20.0f) == 1.0f, "Alpha at 20m must be 1.0");
        check(Math.abs(WorkshopBottleneckHud.distanceAlpha(24.0f) - 0.5f) < 1e-5f, "Alpha at midpoint 24m must be 0.5");
        check(WorkshopBottleneckHud.distanceAlpha(28.0f) == 0.0f, "Alpha at 28m must be 0.0");
        check(WorkshopBottleneckHud.distanceAlpha(64.0f) == 0.0f, "Alpha beyond 28m must be 0.0");
        check(WorkshopBottleneckHud.distanceAlpha(Float.NaN) == 0.0f, "Alpha for NaN must be 0.0");

        float prevAlpha = 1.0f;
        for (int step = 201; step <= 280; step++) {
            float d = step / 10.0f;
            float a = WorkshopBottleneckHud.distanceAlpha(d);
            check(a >= 0.0f && a <= prevAlpha, "Alpha must monotonically decrease at d=" + d + ": " + a + " > " + prevAlpha);
            prevAlpha = a;
        }

        // Scale math: positive, smooth, bounded, non-decreasing across [2, 28]
        float prevScale = WorkshopBottleneckHud.distanceScale(0.0f);
        check(prevScale > 0.2f && prevScale < 0.3f, "Near scale out of expected range: " + prevScale);
        for (int d = 2; d <= 28; d++) {
            float sc = WorkshopBottleneckHud.distanceScale(d);
            check(sc >= prevScale && sc <= 0.50f, "Scale monotonicity/bound failed at d=" + d + ": " + sc);
            prevScale = sc;
        }
        check(Math.abs(WorkshopBottleneckHud.distanceScale(28.0f) - 0.46f) < 1e-5f, "Far scale mismatch");
        check(Float.isFinite(WorkshopBottleneckHud.distanceScale(Float.NaN)), "NaN scale must stay finite");

        // Bobbing offset: strictly within +-0.06 so 0.65 + bob stays inside [0.55, 0.75]
        for (int t = 0; t < 400; t++) {
            float bob = WorkshopBottleneckHud.bobOffset(t * 0.5f, 1.23f);
            float height = WorkshopBottleneckHud.BASE_FLOAT_HEIGHT + bob;
            check(height >= 0.55f && height <= 0.75f, "Float height out of [0.55, 0.75]: " + height);
        }
    }
}
