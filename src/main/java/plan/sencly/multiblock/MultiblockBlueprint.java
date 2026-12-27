package plan.sencly.multiblock;

import java.util.*;

/**
 * Pure-Java declarative modular multiblock structure definition & validator.
 * Zero Minecraft runtime dependencies so blueprints and stacking rules can be unit-tested offline.
 *
 * Coordinate convention in local space (controller at local (0, 0, 0), facing = forward/front):
 *   localX: right (+1) / left (-1) when looking from front toward back of machine
 *   localY: up (+1) / down (-1)
 *   localZ: depth into structure (+1 = behind controller)
 */
public final class MultiblockBlueprint {

    public enum Facing {
        NORTH(0, -1, 1, 0),   // Front faces NORTH (-Z): depth goes SOUTH (+Z), right goes EAST (+X)
        SOUTH(0, 1, -1, 0),   // Front faces SOUTH (+Z): depth goes NORTH (-Z), right goes WEST (-X)
        WEST(-1, 0, 0, -1),   // Front faces WEST (-X):  depth goes EAST (+X),  right goes NORTH (-Z)
        EAST(1, 0, 0, 1);     // Front faces EAST (+X):  depth goes WEST (-X),  right goes SOUTH (+Z)

        final int frontX, frontZ, rightX, rightZ;
        Facing(int frontX, int frontZ, int rightX, int rightZ) {
            this.frontX = frontX;
            this.frontZ = frontZ;
            this.rightX = rightX;
            this.rightZ = rightZ;
        }

        public Pos toWorld(Pos origin, int localX, int localY, int localZ) {
            // depth (+localZ) goes opposite to front vector
            int dx = rightX * localX - frontX * localZ;
            int dz = rightZ * localX - frontZ * localZ;
            return new Pos(origin.x + dx, origin.y + localY, origin.z + dz);
        }
    }

    public record Pos(int x, int y, int z) {}

    public enum Role {
        AIR("air"),
        CONTROLLER("controller"),
        CASING("machine_casing"),
        GLASS("research_glass"),
        BASE_CASING("machine_casing"),
        CHEM_CASING("chem_casing"),
        LOGISTICS_CASING("logistics_casing"),
        LOGISTICS_BASE("logistics_casing"),
        DYSON_CASING("dyson_casing"),
        DYSON_BASE("dyson_casing"),
        POWER_PORT("energy_hatch"),
        ITEM_PORT("item_hatch"),
        HEAT_COIL("induction_coil"),
        CLEAN_CASING("clean_casing"),
        CLEAN_BASE("clean_casing"),
        FILTER("clean_filter"),
        OPTICS("focus_array"),
        LINE_RAIL("line_rail"),
        ARM("line_arm"),
        ACCELERATOR("ejector_rail"),
        MIRROR("receiver_mirror"),
        BRACE("silo_brace"),
        BEAM("load_beam"),
        LIFT("lift_shaft"),
        DECK("berth_deck"),
        GUIDE("guidance_beacon"),
        CONVEYOR("freight_trunk"),
        PIPE_RACK("pipe_rack"),
        BUS("power_spine"),
        LINING("refractory_lining"),
        COLUMN("reaction_tray"),
        CHILLER("cooling_loop"),
        DUCT("exhaust_duct"),
        SERVICE("service_panel"),
        WORK_CELL("work_cell"),
        CLAMP("keel_clamp"),
        FIELD("field_coil"),
        INLET("input_bus"),
        OUTLET("output_bus"),
        LIQUID_IN("liquid_inlet"),
        LIQUID_OUT("liquid_outlet"),
        GAS_IN("gas_inlet"),
        GAS_OUT("gas_outlet"),
        GENERATOR("generator_bus"),
        MUFFLER("silencer");
        public final String material;
        public final int colorCode;
        public final String label;
        Role(String id) {
            material=id.equals("air")?"minecraft:air":"sencly:"+id;
            colorCode=ordinal();
            label="role.sencly."+name().toLowerCase(Locale.ROOT);
        }
        public boolean port(){
            return switch(this) {
                case POWER_PORT,ITEM_PORT,INLET,OUTLET,LIQUID_IN,LIQUID_OUT,GAS_IN,GAS_OUT,GENERATOR,SERVICE -> true;
                default -> false;
            };
        }
        public boolean pipe(){return this==LIQUID_IN||this==LIQUID_OUT||this==GAS_IN||this==GAS_OUT;}
    }

    public record Slot(int lx,int ly,int lz,Role role,String preferredBlockId) {
        public Slot(int x,int y,int z,Role role){this(x,y,z,role,role.material);}
        public Pos local(){return new Pos(lx,ly,lz);}
        public Pos place(Pos origin,Facing facing){return facing.toWorld(origin,lx,ly,lz);}
        public boolean solid(){return role!=Role.AIR;}
        public Slot shifted(int n){return new Slot(lx,ly+n,lz,role,preferredBlockId);}
        public boolean material(){return solid()&&role!=Role.CONTROLLER;}
        /** Current designs have fixed structural ribs and explicit service sockets. */
        public List<String> options(){
            return switch(role){
                case POWER_PORT -> {
                    int start=POWER.indexOf(preferredBlockId);
                    yield start<0?List.of(preferredBlockId):POWER.subList(start,POWER.size());
                }
                case INLET,OUTLET -> List.of(preferredBlockId,"sencly:item_hatch");
                case HEAT_COIL -> List.of("sencly:induction_coil","sencly:phase_coil");
                case DUCT -> List.of("sencly:exhaust_duct","sencly:silencer");
                case BASE_CASING,LOGISTICS_BASE,DYSON_BASE,CLEAN_BASE ->
                    List.of(preferredBlockId,"sencly:energy_hatch","sencly:item_hatch");
                default -> List.of(preferredBlockId);
            };
        }
    }
    public record Mismatch(Pos pos,Role expected,String preferredBlockId,boolean occupied) {}
    public record CheckResult(boolean formed,Facing facing,int tiers,List<Pos> energyHatches,
        List<Pos> itemHatches,List<Mismatch> mismatches,List<Pos> fluidHatches) {
        public CheckResult(boolean formed,Facing facing,int tiers,List<Pos> energy,List<Pos> items,List<Mismatch> bad){
            this(formed,facing,tiers,energy,items,bad,List.of());
        }
        public CheckResult reject(Pos at,Role wanted,String name){
            return new CheckResult(false,facing,tiers,List.of(),List.of(),List.of(new Mismatch(at,wanted,name,true)));
        }
    }
    @FunctionalInterface
    public interface BlockProbe {String blockAt(Pos pos);}

    public static final int VERSION=2;
    public static final List<String> POWER=List.of("sencly:energy_hatch","sencly:plant_power_inlet",
        "sencly:grid_power_inlet","sencly:transit_power_inlet");
    private final String id,controllerId;
    private final List<List<Slot>> stages;
    private final List<Set<Slot>> stageIndex;
    private final Slot[] extensions;
    private final int version;
    private final int maxTiers;

    private MultiblockBlueprint(String id,String controllerId,List<List<Slot>> variants,int version){
        this.id=id;
        this.controllerId=controllerId;
        this.version=version;
        this.stages=variants.stream().map(List::copyOf).toList();
        this.stageIndex=stages.stream().map(Set::copyOf).toList();
        this.maxTiers=stages.size();
        if(maxTiers<1||maxTiers>4)throw new IllegalArgumentException(id);
        extensions=new Slot[maxTiers];
        for(int i=1;i<maxTiers;i++){
            for(var slot:stages.get(i))if(slot.material()&&!stageIndex.get(i-1).contains(slot))extensions[i]=slot;
        }
    }
    static MultiblockBlueprint design(String name,String controller,int n,java.util.function.IntFunction<List<Slot>> draw){
        List<List<Slot>> stages=new ArrayList<>();
        for(int t=1;t<=n;t++)stages.add(draw.apply(t));
        return new MultiblockBlueprint("sencly:"+name,"sencly:"+controller,stages,VERSION);
    }
    /** Old drafting method. A vertical unit inserted directly under a single movable cap. */
    public static MultiblockBlueprint createSimple(String id,String controller,List<Slot> base,
            List<Slot> ring,List<Slot> cap,int count){
        var stages=new ArrayList<List<Slot>>();
        for(int t=1;t<=count;t++){
            var slots=new ArrayList<>(base);
            for(int i=0;i<t-1;i++)for(var s:ring)slots.add(s.shifted(i));
            for(var s:cap)slots.add(s.shifted(t-1));
            stages.add(slots);
        }
        return new MultiblockBlueprint(id,controller,stages,1);
    }
    public String id(){return id;}
    public String path(){return id.substring(id.indexOf(':')+1);}
    public String controllerId(){return controllerId;}
    public int version(){return version;}
    public int maxTiers(){return maxTiers;}
    public List<Slot> slotsForTiers(int n){return stages.get(Math.clamp(n,1,maxTiers)-1);}
    boolean contains(int tier,Slot slot){return tier>0&&tier<=maxTiers&&stageIndex.get(tier-1).contains(slot);}
    public List<Integer> layers(int n){return slotsForTiers(n).stream().map(Slot::ly).distinct().sorted().toList();}
    public String dimensionsLabel(){return dimensions(1);}
    public String dimensions(int tiers){
        var slots=slotsForTiers(tiers);
        var xs=slots.stream().mapToInt(Slot::lx).summaryStatistics();
        var ys=slots.stream().mapToInt(Slot::ly).summaryStatistics();
        var zs=slots.stream().mapToInt(Slot::lz).summaryStatistics();
        return (xs.getMax()-xs.getMin()+1)+"×"+(zs.getMax()-zs.getMin()+1)+"×"+(ys.getMax()-ys.getMin()+1);
    }
    public String footprintLabel(){String s=dimensions(1);return s.substring(0,s.lastIndexOf('×'));}
    public String tieredDimensionsLabel(int hCount){return footprintLabel()+"×"+hCount;}
    public MultiblockBlueprint historic(){return HistoricLayouts.get(id);}
    public Map<String,Integer> materials(int tiers,Integer layer,boolean includeController){
        var out=new LinkedHashMap<String,Integer>();
        for(var s:slotsForTiers(tiers))if(s.solid()&&(includeController||s.material())&&(layer==null||s.ly==layer))
            out.merge(s.preferredBlockId,1,Integer::sum);
        return Collections.unmodifiableMap(out);
    }

    public static final MultiblockBlueprint MATRIX_TOWER=FactoryShapes.tower(false),
        CHEMICAL_TOWER=FactoryShapes.tower(true),
        PLANETARY_TOWER=PortShapes.station(false),
        INTERSTELLAR_TOWER=PortShapes.station(true),
        INDUCTION_FURNACE=FactoryShapes.furnace(false),
        LITHOGRAPHY_ARRAY=FactoryShapes.optics(),
        ORBITAL_LINE=FactoryShapes.line(),
        RAIL_EJECTOR=FactoryShapes.ejector(),
        VERTICAL_SILO=FactoryShapes.silo(),
        RAY_RECEIVER=FactoryShapes.receiver(),
        MINING_FIELD=FactoryShapes.mine(),
        WASH_PLANT=FactoryShapes.washer(),
        BLAST_STACK=FactoryShapes.furnace(true),
        REACTION_PLANT=FactoryShapes.reactors(),
        FRACTIONATOR=FactoryShapes.fractionator(),
        PROCESSING_ARRAY=FactoryShapes.array(),
        SHIPYARD=FactoryShapes.shipyard(),
        FUSION_STATION=FactoryShapes.fusion(),
        ARTIFICIAL_STAR=FactoryShapes.artificialStar(),
        ROLLER_MILL=WorkshopShapes.roller(),
        TUNNEL_KILN=WorkshopShapes.tunnel(),
        SORTING_GALLERY=WorkshopShapes.sorting(),
        ELECTROLYSIS_HALL=WorkshopShapes.electrolysis(),
        SEQUENCING_LINE=WorkshopShapes.sequencing(),
        PRESS_TRAIN=WorkshopShapes.press(),
        VACUUM_BATTERY=WorkshopShapes.vacuum(),
        WELL_CLUSTER=WorkshopShapes.well(),
        SERVICE_HANGAR=WorkshopShapes.hangar(),
        ASSEMBLY_HALL=WorkshopShapes.assembly(),
        CASTING_LINE=WorkshopShapes.casting();
    public static final List<MultiblockBlueprint> ALL=List.of(MATRIX_TOWER,CHEMICAL_TOWER,
            INDUCTION_FURNACE,WASH_PLANT,LITHOGRAPHY_ARRAY,SHIPYARD,MINING_FIELD,ORBITAL_LINE,
            PLANETARY_TOWER,BLAST_STACK,FRACTIONATOR,REACTION_PLANT,PROCESSING_ARRAY,INTERSTELLAR_TOWER,
            FUSION_STATION,RAIL_EJECTOR,RAY_RECEIVER,VERTICAL_SILO,ARTIFICIAL_STAR,
            ROLLER_MILL,TUNNEL_KILN,SORTING_GALLERY,ELECTROLYSIS_HALL,SEQUENCING_LINE,PRESS_TRAIN,VACUUM_BATTERY,
            WELL_CLUSTER,SERVICE_HANGAR,ASSEMBLY_HALL,CASTING_LINE);
    /** Existing revision-two stacks can grow from their original roof or loading bay. */
    private static final Map<String,List<MultiblockBlueprint>> ANCHORS=Map.of(
        CHEMICAL_TOWER.id,List.of(CHEMICAL_TOWER,FactoryShapes.tower(true,2),FactoryShapes.tower(true,3),FactoryShapes.tower(true,4)),
        ORBITAL_LINE.id,List.of(ORBITAL_LINE,FactoryShapes.line(2),FactoryShapes.line(3),FactoryShapes.line(4)));
    public int anchor(){
        var list=ANCHORS.get(id);
        return list==null?1:Math.max(1,1+list.indexOf(this));
    }
    MultiblockBlueprint anchored(int number){
        var list=ANCHORS.get(id);
        return version!=VERSION||list==null||number<1||number>list.size()?this:list.get(number-1);
    }
    /** Called only after the saved design has failed. Never accept an isolated roof or port. */
    MultiblockBlueprint compatible(Pos at,BlockProbe probe){
        if(version==VERSION)for(var alt:ANCHORS.getOrDefault(id,List.of())){
            if(alt==this)continue;
            for(var facing:Facing.values()){
                if(alt.possible(at,facing,alt.anchor(),probe))return alt;
            }
        }
        return this;
    }
    public static MultiblockBlueprint byId(String id){
        for(var b:ALL) if(b.id.equals(id)||b.controllerId.equals(id)||b.path().equals(id))return b;
        return null;
    }
    public static boolean isEnergyHatch(String id){return POWER.contains(id)||id.equals("sencly:generator_bus");}
    public static boolean isItemHatch(String id){
        return id.equals("sencly:item_hatch")||id.equals("sencly:input_bus")||id.equals("sencly:output_bus");
    }
    public static boolean isHatch(String id){return isEnergyHatch(id)||isItemHatch(id);}
    public static boolean isAir(String id){return id.equals("minecraft:air")||id.equals("minecraft:cave_air")||id.equals("minecraft:void_air");}
    public static String shellCasingFor(String controller){
        if(controller.contains("chemical"))return Role.CHEM_CASING.material;
        if(controller.contains("planetary")||controller.contains("interstellar"))return Role.LOGISTICS_CASING.material;
        if(controller.contains("rail_ejector")||controller.contains("ray_receiver")||controller.contains("vertical_silo")||controller.contains("stellar_generator"))return Role.DYSON_CASING.material;
        return Role.CASING.material;
    }
    /** Compatibility predicate for the flexible shells in revision one. */
    public static boolean matchesRole(Role role,String controller,String actual){
        return matchesRoleStrict(role,controller,actual)||switch(role){
            case GLASS -> actual.equals(shellCasingFor(controller))||isHatch(actual);
            case CASING,CHEM_CASING,LOGISTICS_CASING,DYSON_CASING,BASE_CASING,LOGISTICS_BASE,DYSON_BASE,CLEAN_BASE -> isHatch(actual);
            default -> false;
        };
    }
    public static boolean matchesRoleStrict(Role role,String controller,String actual){
        return switch(role){
            case AIR -> isAir(actual);
            case CONTROLLER -> controller.equals(actual);
            case POWER_PORT -> POWER.contains(actual);
            case HEAT_COIL -> role.material.equals(actual)||actual.equals("sencly:phase_coil");
            case INLET,OUTLET -> role.material.equals(actual)||actual.equals("sencly:item_hatch");
            case DUCT -> role.material.equals(actual)||actual.equals("sencly:silencer");
            default -> role.material.equals(actual);
        };
    }
    public boolean accepts(Slot s,String actual){
        if(version==1)return matchesRole(s.role,controllerId,actual);
        if(s.preferredBlockId.equals(actual))return true;
        return switch(s.role){
            case AIR -> isAir(actual);
            case POWER_PORT,HEAT_COIL,DUCT,INLET,OUTLET,BASE_CASING,LOGISTICS_BASE,DYSON_BASE,CLEAN_BASE -> s.options().contains(actual);
            default -> false;
        };
    }

    /** A single mismatched material rules out the entire variant. No missing-list allocation. */
    boolean possible(Pos origin,Facing facing,int tiers,BlockProbe probe){
        // Check one new part before walking the large common base of a starport.
        Slot extra=extensions[tiers-1];
        if(extra!=null&&!accepts(extra,probe.blockAt(extra.place(origin,facing))))return false;
        for(Slot s:slotsForTiers(tiers)){
            if(s==extra)continue;
            if(!accepts(s,probe.blockAt(s.place(origin,facing))))return false;
        }
        return true;
    }
    boolean possible(Pos origin,BlockProbe probe){
        for(var facing:Facing.values())for(int t=1;t<=maxTiers;t++){
            if(possible(origin,facing,t,probe))return true;
        }
        return false;
    }

    /** Evaluates one specific facing & tier count. */
    public CheckResult checkOrientation(Pos origin, Facing facing, int tiers, BlockProbe probe) {
        List<Pos> energy = new ArrayList<>(), fluids=new ArrayList<>();
        List<Pos> items = new ArrayList<>();
        List<Mismatch> bad = new ArrayList<>();
        String heat=null;
        for (Slot s : slotsForTiers(tiers)) {
            Pos wp = facing.toWorld(origin, s.lx, s.ly, s.lz);
            String actual = probe.blockAt(wp);
            if (s.role == Role.HEAT_COIL && matchesRole(s.role,controllerId,actual)) {
                if (heat == null) heat=actual;
                else if (!actual.equals(heat)) {
                    bad.add(new Mismatch(wp,s.role,heat,true));
                    continue;
                }
            }
            if (accepts(s,actual)) {
                if (isEnergyHatch(actual)) energy.add(wp);
                else if (isItemHatch(actual)) items.add(wp);
                else if (s.role.pipe()) fluids.add(wp);
            } else {
                boolean occupied = !matchesRole(Role.AIR, controllerId, actual);
                bad.add(new Mismatch(wp, s.role, s.preferredBlockId, occupied));
            }
        }
        return new CheckResult(bad.isEmpty(), facing, tiers, List.copyOf(energy), List.copyOf(items), List.copyOf(bad),List.copyOf(fluids));
    }

    /**
     * Checks all 4 horizontal facings (and highest valid stack tier first!).
     * If formed, returns the highest formed tier.
     * If unformed, returns the facing with the FEWEST mismatches at tier=1 (best preview orientation!).
     */
    public CheckResult validate(Pos origin, Facing preferredFacing, BlockProbe probe) {
        List<Facing> order = new ArrayList<>(4);
        if (preferredFacing != null) order.add(preferredFacing);
        for (Facing f : Facing.values()) if (!order.contains(f)) order.add(f);

        // Prefer the longest complete line. Equal variants retain the controller's facing.
        for(int tier=maxTiers;tier>1;tier--)for(Facing f:order){
            if(!possible(origin,f,tier,probe))continue;
            var result=checkOrientation(origin,f,tier,probe);
            if(result.formed)return result;
        }
        CheckResult best=null;
        for(Facing f:order){
            CheckResult result=checkOrientation(origin,f,1,probe);
            if(result.formed)return result;
            if(best==null||result.mismatches.size()<best.mismatches.size())best=result;
        }
        return best;
    }

    public static int speedNumerator(int tiers){return 2+Math.clamp(tiers,1,4)-1;}
}
