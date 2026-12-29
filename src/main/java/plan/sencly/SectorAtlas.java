package plan.sencly;

import java.util.*;

/**
 * Versioned procedural star-cluster ephemeris shared by world generation, navigation, power and freight.
 * Slot 0 always names the existing Overworld. System 0 always guarantees Titanium nearby; every outer
 * star system's star class, planet count, landscapes, gas giant, and exotic shortcut veins are rolled
 * procedurally from the world seed.
 */
public final class SectorAtlas {
    public static final int VERSION=4, SLOTS=14, SYSTEMS=4;
    public static final String SPACE="sencly_stellaris:star_space", PREFIX="sencly_stellaris:world_";
    public static final int SYSTEM_GAP=32768, HOME_ORBIT=3200;

    public enum StarClass {
        YELLOW_DWARF("G-", 1080, 1380, 0xffcc75, 0xff8d50, 160),
        RED_DWARF("M-", 680, 960, 0xff7852, 0xd93822, 142),
        BLUE_WHITE("A-", 1480, 1980, 0xc7efff, 0x76b8ff, 175),
        BLUE_GIANT("O-", 2150, 2680, 0x8ec8ff, 0x3b8bff, 190),
        NEUTRON_STAR("NS-", 2400, 2900, 0xa8f0ff, 0xb678ff, 135),
        BLACK_HOLE("BH-", 420, 640, 0x100b1c, 0xff9444, 136);

        public final String prefix;
        public final int minLum, maxLum, color, corona, radius;
        StarClass(String prefix, int minLum, int maxLum, int color, int corona, int radius) {
            this.prefix = prefix;
            this.minLum = minLum;
            this.maxLum = maxLum;
            this.color = color;
            this.corona = corona;
            this.radius = radius;
        }
        public String key() { return "star.sencly." + name().toLowerCase(Locale.ROOT); }
        public boolean exotic() { return this == NEUTRON_STAR || this == BLACK_HOLE || this == BLUE_GIANT; }
    }

    public enum GasKind {
        HYDROGEN_GIANT(0xd69a5c, 0xf2cf9b, 0xc8ae88),
        ICE_GIANT(0x52b6dc, 0xa8ecff, 0x8ad8f0);
        public final int core, band, ring;
        GasKind(int core, int band, int ring) { this.core = core; this.band = band; this.ring = ring; }
        public String key() { return "giant.sencly." + name().toLowerCase(Locale.ROOT); }
    }

    public record GasGiant(int system, String code, GasKind kind, double x, double y, double z, int radius) {
        public double orbit(Star star) { return Math.hypot(x - star.x(), z - star.z()); }
        public int deployRadius() { return radius + 160; }
    }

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
        IRONSAND, TITANIUM, SULFIDE, BANDED, AURIFEROUS, OIL, IRON, COPPER, COAL, REDSTONE, PRISM,
        FIRE_ICE, OPTICAL_GRATING, SPINIFORM, UNIPOLAR;
        public String block(){return "sencly:"+name().toLowerCase(Locale.ROOT)+"_deposit";}
        public String key(){return "block.sencly."+name().toLowerCase(Locale.ROOT)+"_deposit";}
        public boolean exotic(){return this==FIRE_ICE||this==OPTICAL_GRATING||this==SPINIFORM||this==UNIPOLAR;}
    }

    private static final Vein[] COMMON_VEINS = {
        Vein.IRONSAND, Vein.TITANIUM, Vein.SULFIDE, Vein.BANDED, Vein.AURIFEROUS,
        Vein.OIL, Vein.IRON, Vein.COPPER, Vein.COAL, Vein.REDSTONE
    };

    public record Star(int index,StarClass starClass,String code,int luminosity,int color,int corona,int orbits){
        public Star(int index,String code,int luminosity,int color,int corona,int orbits){
            this(index,StarClass.YELLOW_DWARF,code,luminosity,color,corona,orbits);
        }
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
            double inverseSquare=HOME_ORBIT/Math.max(1500,orbit());
            return Math.clamp(Math.round(star.luminosity*inverseSquare*inverseSquare*(1.0-.00019*atmosphere)),120,2400);
        }
        public String key(){return home()?"home":slot==1?"first":"body_"+slot;}
        public int entryRadius(){return radius+52+atmosphere/46;}
        public int system(){return star.index;}
    }

    private final long seed;
    private final List<Star> stars;
    private final List<Planet> planets;
    private final List<GasGiant> gasGiants;
    private final Map<String,Planet> routes;
    private final List<Planet> slots;

    private static StarClass rollOuterStar(Random rng) {
        int r = rng.nextInt(100);
        if (r < 20) return StarClass.RED_DWARF;
        if (r < 35) return StarClass.YELLOW_DWARF;
        if (r < 55) return StarClass.BLUE_WHITE;
        if (r < 73) return StarClass.BLUE_GIANT;
        if (r < 88) return StarClass.NEUTRON_STAR;
        return StarClass.BLACK_HOLE;
    }

    private static Landscape rollLandscape(Random rng, StarClass sc, int orbitRadius) {
        boolean cold = sc == StarClass.BLACK_HOLE || sc == StarClass.RED_DWARF || orbitRadius > 2350;
        boolean hot = (sc == StarClass.BLUE_GIANT || sc == StarClass.NEUTRON_STAR || sc == StarClass.BLUE_WHITE) && orbitRadius < 1450;
        Landscape[] pool = hot
            ? new Landscape[]{Landscape.BASALT, Landscape.RIFT, Landscape.MESA, Landscape.SALT, Landscape.BASALT, Landscape.RIFT}
            : cold
            ? new Landscape[]{Landscape.GLACIER, Landscape.TUNDRA, Landscape.BASALT, Landscape.SALT, Landscape.GLACIER, Landscape.TUNDRA}
            : new Landscape[]{Landscape.RIFT, Landscape.GLACIER, Landscape.SALT, Landscape.BASALT, Landscape.MESA, Landscape.TUNDRA};
        return pool[rng.nextInt(pool.length)];
    }

    private static int systemForSlot(int slot) {
        if (slot <= 4) return 0;
        if (slot <= 8) return 1;
        if (slot <= 11) return 2;
        return 3;
    }

    private static int ordinalInSystem(int slot) {
        if (slot <= 4) return slot;
        if (slot <= 8) return slot - 5;
        if (slot <= 11) return slot - 9;
        return slot - 12;
    }

    public SectorAtlas(long seed){
        this.seed=seed;
        var random=new Random(mix(seed^0x68C0923F100E4B83L));
        int baseCode=random.nextInt(900)+100;
        var starList=new ArrayList<Star>(SYSTEMS);
        // System 0: stable home star; Systems 1..3: fully seed-randomized spectral classes!
        var homeStar=new Star(0,StarClass.YELLOW_DWARF,prefix(random)+baseCode,
            1100+random.nextInt(281),StarClass.YELLOW_DWARF.color,StarClass.YELLOW_DWARF.corona,3+random.nextInt(2));
        starList.add(homeStar);
        int[] activeCount=new int[SYSTEMS];
        activeCount[0]=2+random.nextInt(3); // 2..4 neighbors in home system
        activeCount[1]=2+random.nextInt(3); // 2..4 planets in system 1
        activeCount[2]=2+random.nextInt(2); // 2..3 planets in system 2
        activeCount[3]=2+random.nextInt(2); // 2..3 planets in system 3
        double[] baseAngles=new double[SYSTEMS];
        for(int s=0;s<SYSTEMS;s++)baseAngles[s]=random.nextDouble()*Math.PI*2;
        var homeClimates=new ArrayList<>(List.of(Landscape.RIFT,Landscape.GLACIER,Landscape.SALT,
                Landscape.BASALT,Landscape.MESA,Landscape.TUNDRA));
        Collections.shuffle(homeClimates,random);

        for(int s=1;s<SYSTEMS;s++){
            var sc=rollOuterStar(random);
            int lum=sc.minLum+random.nextInt(Math.max(1,sc.maxLum-sc.minLum+1));
            int num=100+(baseCode+s*317+random.nextInt(97))%900;
            String code=(sc==StarClass.YELLOW_DWARF||sc==StarClass.BLUE_WHITE)?prefix(random)+num:sc.prefix+num;
            starList.add(new Star(s,sc,code,lum,sc.color,sc.corona,activeCount[s]+1));
        }
        this.stars=List.copyOf(starList);

        var all=new ArrayList<Planet>(SLOTS+1);
        var active=new ArrayList<Planet>();
        var map=new LinkedHashMap<String,Planet>();
        for(int slot=0;slot<=SLOTS;slot++){
            int sys=systemForSlot(slot);
            Star star=starList.get(sys);
            int ordinal=ordinalInSystem(slot);
            long turn=mix(seed+0x9e3779b97f4a7c15L*(slot+1));
            var rng=new Random(turn);
            // Keep the v4 climate roll and PRNG order independent of flight distances.
            // Changing this roll would change the terrain and vein identities of existing saves.
            int climateBand=switch(slot){
                case 0 -> 1220;
                case 1 -> 1780+rng.nextInt(180);
                case 2 -> 910+rng.nextInt(100);
                case 3 -> 2480+rng.nextInt(210);
                case 4 -> 3020+rng.nextInt(245);
                default -> 820+ordinal*590+rng.nextInt(240);
            };
            int radius=switch(slot){
                case 0 -> HOME_ORBIT;
                case 1 -> 4600+(climateBand-1870);
                case 2 -> 2200+(climateBand-960);
                case 3 -> 6400+(climateBand-2585);
                case 4 -> 8200+(climateBand-3142);
                // The original fourth observation deck is at (36864, -613), 4142 m from
                // the new second star. Keep its whole approach clear for every longitude.
                case 6 -> 3490+(climateBand-1410);
                default -> 2120+ordinal*1810+(climateBand-820-ordinal*590);
            };
            double angle=sys==0?baseAngles[0]+Math.toRadians(switch(slot){
                case 0 -> 0;
                case 1 -> 42+rng.nextDouble()*13;
                case 2 -> -47-rng.nextDouble()*20;
                case 3 -> 128+rng.nextDouble()*34;
                default -> -142-rng.nextDouble()*22;
            }):baseAngles[sys]+Math.toRadians(ordinal*(360.0/Math.max(2,activeCount[sys]))+rng.nextDouble()*28-14);
            var climate=slot==0?Landscape.HOME:sys==0?homeClimates.get((slot-1)%homeClimates.size())
                :rollLandscape(rng,star.starClass,climateBand);
            int tempBase=switch(climate){
                case HOME -> 289;
                case GLACIER -> 188+rng.nextInt(48);
                case RIFT -> 308+rng.nextInt(76);
                case SALT -> 272+rng.nextInt(50);
                case TUNDRA -> 240+rng.nextInt(34);
                case BASALT -> 420+rng.nextInt(96);
                case MESA -> 325+rng.nextInt(60);
            };
            int temp=slot==0?289:Math.clamp(tempBase+(star.starClass==StarClass.BLACK_HOLE?-35:star.starClass==StarClass.BLUE_GIANT?30:0),140,620);

            var resources=new LinkedHashSet<Vein>();
            if(slot==0){
                resources.addAll(List.of(Vein.IRON,Vein.COPPER,Vein.COAL,Vein.REDSTONE,
                    Vein.BANDED,Vein.SULFIDE,Vein.AURIFEROUS,Vein.OIL));
            } else if(sys==0){
                // Home system guarantee: Titanium/Ironsand always available nearby!
                if(slot==1)resources.addAll(List.of(Vein.IRONSAND,Vein.TITANIUM,Vein.BANDED));
                else if(slot==2)resources.addAll(List.of(Vein.IRONSAND,Vein.SULFIDE,Vein.OIL));
                else resources.add(COMMON_VEINS[rng.nextInt(COMMON_VEINS.length)]);
                int targetCount=4+rng.nextInt(2);
                for(int i=0;resources.size()<targetCount&&i<40;i++)
                    resources.add(COMMON_VEINS[rng.nextInt(COMMON_VEINS.length)]);
            } else {
                // Outer systems: fully procedural veins + purely optional exotic shortcut veins!
                if(rng.nextInt(100)<36)resources.add(Vein.PRISM);
                if((climate==Landscape.GLACIER&&rng.nextInt(100)<48)||(climate==Landscape.TUNDRA&&rng.nextInt(100)<28))
                    resources.add(Vein.FIRE_ICE);
                if((climate==Landscape.SALT&&rng.nextInt(100)<42)||((climate==Landscape.MESA||climate==Landscape.RIFT)&&rng.nextInt(100)<24))
                    resources.add(Vein.OPTICAL_GRATING);
                if((climate==Landscape.BASALT&&rng.nextInt(100)<40)||((climate==Landscape.RIFT||climate==Landscape.TUNDRA)&&rng.nextInt(100)<22))
                    resources.add(Vein.SPINIFORM);
                int uniChance=switch(star.starClass){
                    case BLACK_HOLE -> 58;
                    case NEUTRON_STAR -> 46;
                    case BLUE_GIANT, RED_DWARF -> 18;
                    default -> 6;
                };
                if(rng.nextInt(100)<uniChance)resources.add(Vein.UNIPOLAR);
                int targetCount=3+rng.nextInt(3); // 3..5 veins per outer planet
                for(int i=0;resources.size()<targetCount&&i<48;i++)
                    resources.add(COMMON_VEINS[rng.nextInt(COMMON_VEINS.length)]);
            }

            var p=new Planet(slot,star,star.code()+"-"+(char)('A'+ordinal),dimension(slot),mix(turn),climate,
                star.x()+Math.cos(angle)*radius,slot==0?136:-40+380.0*rng.nextInt(84)/83.0,star.z()+Math.sin(angle)*radius,
                slot==0?90:53+rng.nextInt(42),slot==0?1000:445+rng.nextInt(771),slot==0?1000:178+rng.nextInt(1172),
                slot==0?1000:260+rng.nextInt(1581),temp,List.copyOf(resources));
            all.add(p);
            boolean isActive=(sys==0&&slot<=activeCount[0])||(sys>0&&ordinal<activeCount[sys]);
            if(isActive){active.add(p);map.put(p.dimension,p);}
        }

        // Cluster-wide anti-softlock check: ensure at least 1 random active outer planet has PRISM for Stellar Alloy.
        boolean hasOuterPrism=active.stream().anyMatch(p->p.system()>=1&&p.minerals().contains(Vein.PRISM));
        if(!hasOuterPrism){
            var outerActive=active.stream().filter(p->p.system()>=1).toList();
            if(!outerActive.isEmpty()){
                var picked=outerActive.get(random.nextInt(outerActive.size()));
                var patched=new ArrayList<>(picked.minerals());
                patched.addFirst(Vein.PRISM);
                var updated=new Planet(picked.slot,picked.star,picked.code,picked.dimension,picked.terrain,
                    picked.landscape,picked.x,picked.y,picked.z,picked.radius,picked.gravity,picked.atmosphere,
                    picked.wind,picked.kelvin,patched);
                all.set(picked.slot,updated);
                active.set(active.indexOf(picked),updated);
                map.put(updated.dimension,updated);
            }
        }

        // Procedural Gas Giants per star system (0 or 1 per system, random Hydrogen vs Ice Giant)
        var giants=new ArrayList<GasGiant>();
        for(int s=0;s<SYSTEMS;s++){
            var grng=new Random(mix(seed^0x47A561A97L^(s*0x9e3779b97f4a7c15L)));
            if(grng.nextInt(100)>=75)continue;
            var star=starList.get(s);
            GasKind kind=(star.starClass==StarClass.RED_DWARF||star.starClass==StarClass.BLACK_HOLE)
                ?(grng.nextInt(100)<60?GasKind.ICE_GIANT:GasKind.HYDROGEN_GIANT)
                :(grng.nextInt(100)<38?GasKind.ICE_GIANT:GasKind.HYDROGEN_GIANT);
            double orbit=(s==0?9800:8870)+grng.nextInt(540)*(s==0?1400:730)/539.0;
            double ang=baseAngles[s]+Math.toRadians(s==0?-15-grng.nextDouble()*14:215+grng.nextDouble()*65);
            giants.add(new GasGiant(s,star.code()+"-G",kind,
                star.x()+Math.cos(ang)*orbit,-40+grng.nextInt(41)*9.5,star.z()+Math.sin(ang)*orbit,
                104+grng.nextInt(24)));
        }
        if(giants.isEmpty()){
            int s=random.nextInt(SYSTEMS);
            var star=starList.get(s);
            double orbit=s==0?10400:9300;
            double ang=baseAngles[s]+Math.toRadians(s==0?-22:230);
            giants.add(new GasGiant(s,star.code()+"-G",GasKind.HYDROGEN_GIANT,
                star.x()+Math.cos(ang)*orbit,150,star.z()+Math.sin(ang)*orbit,112));
        }
        this.gasGiants=List.copyOf(giants);
        this.slots=List.copyOf(all);
        this.planets=List.copyOf(active);
        this.routes=Map.copyOf(map);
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
    public List<GasGiant> gasGiants(){return gasGiants;}
    public Optional<GasGiant> gasGiant(int system){
        for(var g:gasGiants)if(g.system==system)return Optional.of(g);
        return Optional.empty();
    }
    public Planet slot(int id){return slots.get(id);}
    public Optional<Planet> find(String dimension){return Optional.ofNullable(routes.get(dimension));}
    public int system(String dimension,double x){
        if(dimension.equals(SPACE))return Math.clamp((int)Math.round(x/(double)SYSTEM_GAP),0,SYSTEMS-1);
        var p=routes.get(dimension);return p==null?-1:p.system();
    }
    public boolean active(int slot){return slot>=0&&slot<=SLOTS&&routes.containsKey(dimension(slot));}
    public static int cruiseCost(Planet origin,Planet destination){
        if(origin.slot()==destination.slot())return 0;
        return estimateCruise(origin.system(),destination.system(),origin.distance(destination));
    }
    /** One-way chart estimate, also used for a fly-by to a collector's operating radius. */
    public static int estimateCruise(int originSystem,int destinationSystem,double distance){
        if(originSystem!=destinationSystem)return 980;
        // Round-trip reserve in the chart, including ascent and local manoeuvres.
        return 520+(int)Math.ceil(distance*.055);
    }
}
