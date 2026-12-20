package plan.sencly.stellaris;

import java.io.*;
import java.util.*;
import static java.util.Objects.requireNonNull;

/** Standalone starter-system layout. No Minecraft or filesystem calls. */
public final class StarterGalaxy {
    static final int MAGIC=0x53474c58, VERSION=1, FIRST_RANGE=100;
    public record Identity(long seed, UUID salt) {
        public Identity { requireNonNull(salt); }
        public static Identity fresh(long seed) { return new Identity(seed,UUID.randomUUID()); }
        public void write(DataOutput out) throws IOException {
            out.writeInt(MAGIC); out.writeInt(VERSION); out.writeLong(seed);
            out.writeLong(salt.getMostSignificantBits()); out.writeLong(salt.getLeastSignificantBits());
        }
        public static Identity load(DataInput in,long expected) throws IOException {
            if(in.readInt()!=MAGIC || in.readInt()!=VERSION || in.readLong()!=expected)
                throw new IOException("Invalid or unsupported system; do not regenerate");
            return new Identity(expected,new UUID(in.readLong(),in.readLong()));
        }
    }
    public enum Resource { WOOD, STONE, COAL, COPPER, IRON, ANDESITE, REDSTONE, GOLD, DIAMOND,
        WATER, SAND, CLAY, CANE, TITANIUM, NICKEL }
    static final List<Resource> HOME=List.copyOf(EnumSet.range(Resource.WOOD,Resource.CANE));
    static int minimum(Resource r) {
        return switch(r) {
            case DIAMOND -> 8;
            case WATER -> 2;
            case GOLD, CANE -> 16;
            case COAL, COPPER, IRON -> 128;
            default -> 32;
        };
    }
    static void check(boolean ok) { if(!ok) throw new IllegalArgumentException("invalid starter plan"); }
    /** offsets from the spawn/landing pad, not global coordinates */
    public record Site(Resource material,int x,int z,int units) {
        public Site {
            requireNonNull(material);
            check(x>=-96 && x<=96 && z>=-96 && z<=96 && (x!=0 || z!=0)
                && x%16==0 && z%16==0 && units>=minimum(material) && units<=256);
        }
    }
    public record Planet(String id,String label,int orbit,int angle,List<Site> sites) {
        public Planet {
            requireNonNull(id); requireNonNull(label); sites=List.copyOf(sites);
            check(orbit>=0 && orbit<=600 && angle>=0 && angle<360);
            Set<Integer> cells=new HashSet<>();
            for(Site site:sites) check(cells.add(site.x*256+site.z));
        }
        boolean has(Resource r) {return sites.stream().anyMatch(s->s.material==r);}
    }
    public record SystemPlan(List<Planet> bodies) {
        public SystemPlan {
            bodies=List.copyOf(bodies); check(bodies.size()>=3 && bodies.size()<=6);
            Planet home=bodies.get(0), first=bodies.get(1);
            check(home.id.equals("home") && home.orbit==0 && HOME.stream().allMatch(home::has));
            check(first.id.equals("first") && first.orbit<=FIRST_RANGE && first.has(Resource.TITANIUM));
            Set<String> ids=new HashSet<>(); int last=-1;
            for(Planet p:bodies) {
                check(p.orbit>last && ids.add(p.id)); last=p.orbit;
                if(p!=home && p!=first) check(p.orbit>FIRST_RANGE);
            }
        }
        public boolean canFlyBeforeWarp(String from,String to) {
            return from.equals("home") && to.equals("first") || from.equals("first") && to.equals("home");
        }
    }
    // Fixed SplitMix64 sequence for version 1. Intentional wrapping only here.
    static long mix(long x) {
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return x^(x>>>31);
    }
    private long state;
    private StarterGalaxy(Identity id) {
        state=mix(mix(id.seed)^id.salt.getMostSignificantBits())^id.salt.getLeastSignificantBits();
    }
    private int draw(int n) {return (int)Long.remainderUnsigned(mix(state+=0x9e3779b97f4a7c15L),n);}
    private List<Site> sites(List<Resource> required,int extras,boolean home) {
        var cells=new ArrayList<Integer>();
        for(int c=0;c<169;c++) if(c!=84) cells.add(c);
        var resources=new ArrayList<>(required);
        for(int i=0;i<extras;i++) resources.add(home?HOME.get(draw(HOME.size())):Resource.values()[draw(Resource.values().length)]);
        var result=new ArrayList<Site>();
        for(Resource r:resources) {
            int cell=cells.remove(draw(cells.size()));
            result.add(new Site(r,(cell%13-6)*16,(cell/13-6)*16,minimum(r)+draw(17)));
        }
        return result;
    }
    public static SystemPlan generate(Identity identity) {return new StarterGalaxy(identity).build();}
    private SystemPlan build() {
        var planets=new ArrayList<Planet>();
        planets.add(new Planet("home","HOME",0,0,sites(HOME,draw(4),true)));
        int n=3+draw(4);
        String[] prefixes={"RS","CR","QF","GL","RT","FR","BA","DS"};
        for(int i=1;i<n;i++) {
            boolean first=i==1;
            planets.add(new Planet(first?"first":"outer"+i,prefixes[draw(prefixes.length)]+"-"+i,
                first?40+draw(61):100*i+draw(90),draw(360),
                sites(first?List.of(Resource.TITANIUM):List.of(),2+draw(5),false)));
        }
        return new SystemPlan(planets);
    }

    /** Probe returns guaranteed obtainable units via verified walkable/harvestable path, not raw ore count. */
    public interface Terrain {
        int accessible(Planet planet,Site site);
        void reservePadDeposit(Planet planet,Site site);
    }
    public static void verifyBeforeOpening(SystemPlan plan,Terrain terrain) {
        for(Planet p:plan.bodies.subList(0,2)) for(Site s:p.sites) {
            if(p.id.equals("first") && s.material!=Resource.TITANIUM) continue;
            int count=terrain.accessible(p,s);
            check(count>=0);
            if(count<s.units) {
                terrain.reservePadDeposit(p,s);
                check(terrain.accessible(p,s)>=s.units);
            }
        }
    }
}
