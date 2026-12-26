package plan.sencly;

import java.util.*;

/**
 * Versioned ephemeris shared by world generation, navigation, power and freight.
 * Slot 0 always names the existing Overworld. Only active slots have flight paths.
 * Parameter draw sequences are local to a slot, so surveying one body cannot move another.
 */
public final class SectorAtlas {
    public static final int VERSION=3, SLOTS=10, SYSTEMS=3;
    public static final String SPACE="sencly_stellaris:star_space", PREFIX="sencly_stellaris:world_";
    public static final int SYSTEM_GAP=12288;
    public enum Landscape {
        HOME(0x316c96,0x59ab75,0x8cddff),
        RIFT(0x864a43,0xe69b6c,0xffc097),
        GLACIER(0x477696,0xc1e5e3,0xa2deff),
        SALT(0xb79b76,0xffe8c5,0x95fff4),
        BASALT(0x363748,0x84668a,0xffb67a),
        MESA(0xb37841,0xe6c060,0xf8de8d),
        TUNDRA(0x345052,0x80baa1,0x82cfbb);
        public final int ground,strata,sky;
        Landscape(int a,int b,int c){ground=a;strata=b;sky=c;}
        public String key(){return "planet.sencly."+name().toLowerCase(Locale.ROOT);}
    }
    public enum Vein {
        IRONSAND, TITANIUM, SULFIDE, BANDED, AURIFEROUS, OIL, IRON, COPPER, COAL, REDSTONE, PRISM;
        public String block(){return "sencly:"+name().toLowerCase(Locale.ROOT)+"_deposit";}
        public String key(){return "block.sencly."+name().toLowerCase(Locale.ROOT)+"_deposit";}
    }
    public record Star(int index,String code,int luminosity,int color,int corona,int orbits){
        public double x(){return index*SYSTEM_GAP;}
        public double z(){return 0;}
    }
    /** Gravity, atmosphere and wind are in thousandths of the homeworld's values. */
    public record Planet(int slot,Star star,String code,String dimension,long terrain,Landscape landscape,
                         double x,double y,double z,int radius,int gravity,int atmosphere,int wind,int kelvin,
                         List<Vein> minerals) {
        public Planet {minerals=List.copyOf(minerals);}
        public boolean titanium(){return minerals.contains(Vein.IRONSAND)||minerals.contains(Vein.TITANIUM);}
        public boolean home(){return slot==0;}
        public double orbit(){return Math.hypot(x-star.x(),z-star.z());}
        public double distance(Planet other){return Math.hypot(Math.hypot(x-other.x,z-other.z),y-other.y);}
        public int surfaceLight(){
            double inverseSquare=1220.0/Math.max(600,orbit());
            return Math.clamp(Math.round(star.luminosity*inverseSquare*inverseSquare*(1.0-.00019*atmosphere)),120,2400);
        }
        public String key(){return home()?"home":slot==1?"first":"body_"+slot;}
        public int entryRadius(){return radius+52+atmosphere/46;}
        public int system(){return star.index;}
    }
    private final long seed;
    private final List<Star> stars;
    private final List<Planet> planets;
    private final Map<String,Planet> routes;
    private final List<Planet> slots;
    public SectorAtlas(long seed){
        this.seed=seed;
        var random=new Random(mix(seed^0x68C0923F100E4B83L));
        int code=random.nextInt(900)+100;
        var a=new Star(0,prefix(random)+code,1100+random.nextInt(281),0xffcc75,0xff8d50,3+random.nextInt(2));
        var b=new Star(1,prefix(random)+(100+(code+351)%900),1540+random.nextInt(551),0xc7efff,0x76b8ff,4+random.nextInt(2));
        int near=2+random.nextInt(3),far=2+random.nextInt(3);
        double theta=random.nextDouble()*Math.PI*2, phi=random.nextDouble()*Math.PI*2;
        var climates=new ArrayList<>(List.of(Landscape.RIFT,Landscape.GLACIER,Landscape.SALT,
                Landscape.BASALT,Landscape.MESA,Landscape.TUNDRA));
        Collections.shuffle(climates,random);
        // Draw System 2 (Neutron Star) AFTER System 0/1 random sequence so v2 saves preserve identical home/second systems!
        var c=new Star(2,"NS-"+(100+(code+703)%900),2400+random.nextInt(401),0xa8d8ff,0xb678ff,5);
        double psi=random.nextDouble()*Math.PI*2;
        this.stars=List.of(a,b,c);
        var all=new ArrayList<Planet>();var active=new ArrayList<Planet>();
        var map=new LinkedHashMap<String,Planet>();
        for(int slot=0;slot<=SLOTS;slot++){
            int sys=slot<=4?0:slot<=8?1:2;
            Star star=sys==0?a:sys==1?b:c;
            int ordinal=sys==0?slot:sys==1?slot-5:slot-9;
            long turn=mix(seed+0x9e3779b97f4a7c15L*(slot+1));
            var rng=new Random(turn);
            int radius=switch(slot){
                case 0 -> 1220;
                case 1 -> 1780+rng.nextInt(180);
                case 2 -> 910+rng.nextInt(100);
                case 3 -> 2480+rng.nextInt(210);
                case 4 -> 3020+rng.nextInt(245);
                case 9 -> 1080+rng.nextInt(160);
                case 10 -> 1960+rng.nextInt(220);
                default -> 840+ordinal*605+rng.nextInt(120);
            };
            double angle=sys==0?theta+Math.toRadians(switch(slot){
                case 0 -> 0;
                case 1 -> 42+rng.nextDouble()*13;
                case 2 -> -47-rng.nextDouble()*20;
                case 3 -> 128+rng.nextDouble()*34;
                default -> -142-rng.nextDouble()*22;
            }):sys==1?phi+Math.toRadians(ordinal*93+rng.nextDouble()*21)
                :psi+Math.toRadians(ordinal*148+rng.nextDouble()*28);
            var climate=slot==0?Landscape.HOME:slot==9?Landscape.BASALT:slot==10?Landscape.GLACIER
                :climates.get((slot-1)%climates.size());
            int temp=switch(climate){
                case HOME -> 289;
                case GLACIER -> 194+rng.nextInt(45);
                case RIFT -> 308+rng.nextInt(74);
                case SALT -> 275+rng.nextInt(48);
                case TUNDRA -> 245+rng.nextInt(30);
                case BASALT -> 420+rng.nextInt(96);
                case MESA -> 325+rng.nextInt(60);
            };
            var resources=new LinkedHashSet<Vein>();
            if(slot==0)resources.addAll(List.of(Vein.IRON,Vein.COPPER,Vein.COAL,Vein.REDSTONE,
                Vein.BANDED,Vein.SULFIDE,Vein.AURIFEROUS,Vein.OIL));
            if(slot==1)resources.addAll(List.of(Vein.IRONSAND,Vein.TITANIUM,Vein.BANDED));
            if(slot==2)resources.addAll(List.of(Vein.SULFIDE,Vein.IRONSAND,Vein.OIL));
            if(slot>=5)resources.add(Vein.PRISM);
            if(slot==5)resources.addAll(List.of(Vein.TITANIUM,Vein.AURIFEROUS,Vein.OIL));
            if(slot==6)resources.addAll(List.of(Vein.OIL,Vein.SULFIDE,Vein.TITANIUM));
            if(slot>=9)resources.addAll(List.of(Vein.TITANIUM,Vein.AURIFEROUS,Vein.SULFIDE,Vein.OIL));
            for(int i=0;resources.size()<5&&i<48;i++)resources.add(Vein.values()[rng.nextInt(Vein.values().length-1)]);
            var p=new Planet(slot,star,star.code()+"-"+(char)('A'+ordinal),dimension(slot),mix(turn),climate,
                star.x()+Math.cos(angle)*radius,slot==0?136:107+rng.nextInt(80),star.z()+Math.sin(angle)*radius,
                slot==0?90:53+rng.nextInt(42),slot==0?1000:445+rng.nextInt(771),slot==0?1000:178+rng.nextInt(1172),
                slot==0?1000:260+rng.nextInt(1581),temp,List.copyOf(resources));
            all.add(p);
            if((sys==0&&slot<=near)||(sys==1&&ordinal<far)||sys==2){active.add(p);map.put(p.dimension,p);}
        }
        this.slots=List.copyOf(all);this.planets=List.copyOf(active);routes=Map.copyOf(map);
    }
    private static String prefix(Random rng){return ""+(char)('A'+rng.nextInt(26))+(char)('A'+rng.nextInt(26))+"-";}
    public static String dimension(int slot){return slot==0?"minecraft:overworld":PREFIX+slot;}
    public static int slot(String dim){
        if(dim.equals("minecraft:overworld"))return 0;
        if(!dim.startsWith(PREFIX))return -1;
        try{
            int n=Integer.parseInt(dim.substring(PREFIX.length()));
            return n>0&&n<=SLOTS?n:-1;
        }catch(NumberFormatException ignored){return -1;}
    }
    /** Stable integer noise used by terrain and vein fields. */
    public static long mix(long x){
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return x^(x>>>31);
    }
    public long seed(){return seed;}
    public List<Star> stars(){return stars;}
    public List<Planet> planets(){return planets;}
    public Planet slot(int id){return slots.get(id);}
    public Optional<Planet> find(String dimension){return Optional.ofNullable(routes.get(dimension));}
    public int system(String dimension,double x){
        if(dimension.equals(SPACE))return Math.clamp((int)Math.round(x/(double)SYSTEM_GAP),0,SYSTEMS-1);
        var p=routes.get(dimension);return p==null?-1:p.system();
    }
    public boolean active(int slot){return slot>=0&&slot<=SLOTS&&routes.containsKey(dimension(slot));}
    public static int cruiseCost(Planet origin,Planet destination){
        if(origin.slot()==destination.slot())return 0;
        if(origin.system()!=destination.system())return 980;
        return 520+(int)Math.ceil(origin.distance(destination)*.18);
    }
}
