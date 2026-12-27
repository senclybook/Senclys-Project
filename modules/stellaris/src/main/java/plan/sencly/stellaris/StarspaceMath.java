package plan.sencly.stellaris;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import plan.sencly.SectorAtlas;

/** Server and client share the same positions, transition shells and asteroid fields. */
public final class StarspaceMath {
    private StarspaceMath() {}

    public static final String STAR_SPACE_ID = "sencly_stellaris:star_space";
    public static final double EXIT_ALTITUDE = 380.0;
    public static final double REENTRY_ALTITUDE = 330.0;
    public static final double ATMO_FADE_START = 225.0;
    public static final double MIN_SPACE_Y = -200.0;
    public static final double MAX_SPACE_Y = 460.0;

    /** Legacy observation platform remains outside every approach shell. */
    public static final double DECK_X = 0.0;
    public static final double DECK_Y = 114.0;
    public static final double DECK_Z = -613.0;

    public static final double CRUISE_MAX_SPEED = 1.85;       // ~37 m/s normal flight in space
    public static final double PULSE_MAX_SPEED = 5.60;        // ~112 m/s Pulse Drive in space
    public static double pulseThrust(boolean gravityUpgrade) {
        return gravityUpgrade ? 1.24 : 0.80;
    }

    public static final double PLANET_MAX_SPEED = 1.25;       // ~25 m/s atmospheric flight

    // Smoothstep keeps the radial limit continuous at both ends, including boosted pulse flight.
    static final double APPROACH_RANGE=160;
    static double approachSpeed(double clearance){
        double t=Math.clamp(clearance/APPROACH_RANGE,0,1);
        return .85+(8.5*1.35-.85)*t*t*(3-2*t);
    }
    static double braking(double clearance,double closingSpeed){
        return clearance>=APPROACH_RANGE?0:Math.max(0,closingSpeed-approachSpeed(clearance));
    }
    static int arrivalSeconds(double clearance,double closedLastTick,double speed){
        // Client position interpolation can jump after a teleport. Never exceed the synced hull speed.
        double closing=Math.min(speed,20*closedLastTick);
        return closing<.1?-1:Math.max(1,(int)Math.ceil(clearance/closing));
    }
    record Caption(int x,int y,int width){}
    /** Move colliding captions one row at a time. Omit low-priority text when no row fits. */
    static int captionRow(List<Caption> drawn,int x,int width,int preferred,int top,int bottom){
        int anchor=Math.clamp(preferred,top,bottom);
        search:for(int i=0;i<=2*drawn.size();i++){
            int y=anchor+((i+1)/2)*(i%2==1?-14:14);
            if(y<top||y>bottom)continue;
            for(var c:drawn)if(x<c.x+c.width+7&&x+width+7>c.x&&Math.abs(y-c.y)<13)continue search;
            drawn.add(new Caption(x,y,width));
            return y;
        }
        return -1;
    }
    static float bank(float current,float yawError,int strafe){
        float requested=Math.clamp(-yawError*1.4f-strafe*18f,-35f,35f);
        boolean neutral=strafe==0&&Math.abs(yawError)<.20f;
        float next=neutral?current*.68f:current+.25f*(requested-current);
        return neutral&&Math.abs(next)<.2f?0:next;
    }

    public record Body(
        String id,
        String label,
        String dimensionId,
        String resourceNote,
        double x,
        double y,
        double z,
        double radius,
        double atmoRadius,
        int coreRgb,
        int bandRgb,
        int atmoRgb,
        boolean star,
        boolean hasTitanium
    ) {
        public boolean landable() {
            return !star && dimensionId != null && !dimensionId.isEmpty();
        }
        public boolean gasGiant() {
            return !star && id != null && id.startsWith("giant_");
        }
        public boolean blackHole() {
            return star && id != null && id.startsWith("bh_");
        }

        public double distanceTo(double px, double py, double pz) {
            double dx = x - px, dy = y - py, dz = z - pz;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    public record Vec3d(double x, double y, double z) {}

    public record SpawnPose(double x, double y, double z, float yaw, float pitch) {}

    public record AsteroidCluster(int index, double x, double y, double z, int radius, boolean titaniumRich) {}

    public static List<Body> layout(long seed,String legacyLabel){
        return layout(new SectorAtlas(seed));
    }
    public static List<Body> layout(SectorAtlas atlas){
        var result=new ArrayList<Body>();
        for(var star:atlas.stars()){
            String sid=(star.starClass()==SectorAtlas.StarClass.BLACK_HOLE?"bh_":"star_")+star.index();
            double starR=star.starClass().radius;
            result.add(new Body(sid,star.code(),"",star.starClass().key(),star.x(),135,star.z(),
                starR,starR+70,star.color(),star.corona(),star.color(),true,false));
            for(var planet:atlas.planets()){
                if(planet.system()!=star.index())continue;
                var climate=planet.landscape();
                result.add(new Body(planet.key(),planet.code(),planet.dimension(),
                    planet.minerals().getFirst().key(),planet.x(),planet.y(),planet.z(),planet.radius(),
                    planet.entryRadius(),climate.ground,climate.strata,climate.sky,false,planet.titanium()));
            }
            atlas.gasGiant(star.index()).ifPresent(g->result.add(
                new Body("giant_"+star.index(),g.code(),"",g.kind().key(),g.x(),g.y(),g.z(),
                    g.radius(),g.deployRadius(),g.kind().core,g.kind().band,g.kind().ring,false,false)));
        }
        return List.copyOf(result);
    }
    public static int systemOf(double x){
        return Math.clamp((int)Math.round(x/(double)SectorAtlas.SYSTEM_GAP),0,SectorAtlas.SYSTEMS-1);
    }

    /** Deterministic deep-space derelict freighter coordinates for a given star system (2 wrecks per system). */
    public static List<double[]> derelicts(int system) {
        int dx = Math.clamp(system, 0, SectorAtlas.SYSTEMS - 1) * SectorAtlas.SYSTEM_GAP;
        return List.of(
            new double[]{dx + 620.0, 148.0, 540.0},
            new double[]{dx - 680.0, 174.0, -590.0}
        );
    }
    static List<Body> visible(List<Body> all,int system){
        return all.stream().filter(b->systemOf(b.x())==system).toList();
    }
    public static Optional<Body> findByDimension(List<Body> bodies, String dimensionId) {
        for (Body b : bodies) {
            if (b.landable() && b.dimensionId.equals(dimensionId)) return Optional.of(b);
        }
        return Optional.empty();
    }

    /** Computes a safe outer-orbit departure point outside the planet's atmosphere, facing toward the neighboring world. */
    public static SpawnPose exitSpawnPos(List<Body> bodies, String fromDimensionId) {
        Body origin = findByDimension(bodies, fromDimensionId).orElse(bodies.get(1));
        int sys = systemOf(origin.x());
        Body lookTarget = origin.id.equals("home") ? bodies.get(2) : bodies.get(1);
        if(sys>0)for(var next:bodies){
            if(!next.star&&next!=origin&&systemOf(next.x())==sys){lookTarget=next;break;}
        }
        return exitSpawnPos(bodies,fromDimensionId,lookTarget.dimensionId);
    }
    public static SpawnPose exitSpawnPos(List<Body> bodies,String fromDimensionId,String targetDimension){
        Body origin=findByDimension(bodies,fromDimensionId).orElse(bodies.get(1));
        Body lookTarget=findByDimension(bodies,targetDimension).orElse(bodies.get(1));
        double dx = lookTarget.x - origin.x;
        double dz = lookTarget.z - origin.z;
        double horiz = Math.hypot(dx, dz);
        double nx = horiz > 1e-4 ? dx / horiz : 1.0;
        double nz = horiz > 1e-4 ? dz / horiz : 0.0;
        double clearance = origin.atmoRadius + 64.0;
        double sx = origin.x + nx * clearance;
        double sy = origin.y + 28.0;
        double sz = origin.z + nz * clearance;
        float yaw = (float) Math.toDegrees(Math.atan2(-nx, nz));
        float pitch=(float)-Math.toDegrees(Math.atan2(lookTarget.y-sy,Math.max(1,horiz-clearance)));
        return new SpawnPose(sx,sy,sz,yaw,pitch);
    }

    /** Returns the landable body whose atmospheric entry shell contains (px, py, pz), if any. */
    public static Optional<Body> reentryTarget(List<Body> bodies, double px, double py, double pz) {
        Body best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (Body b : bodies) {
            if (!b.landable()) continue;
            double d = b.distanceTo(px, py, pz);
            if (d <= b.atmoRadius && d < bestDist) {
                best = b;
                bestDist = d;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Picks the celestial body closest to the cockpit look vector within maxConeDegrees. */
    public static Optional<Body> targetUnderReticle(List<Body> bodies,
                                                    double cx, double cy, double cz,
                                                    double lx, double ly, double lz,
                                                    double maxConeDegrees) {
        double lLen = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (lLen < 1e-6) return Optional.empty();
        double nlx = lx / lLen, nly = ly / lLen, nlz = lz / lLen;
        double minCos = Math.cos(Math.toRadians(maxConeDegrees));
        Body best = null;
        double bestCos = minCos;
        for (Body b : bodies) {
            double dx = b.x - cx, dy = b.y - cy, dz = b.z - cz;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist < 1.0) continue;
            double cos = (dx * nlx + dy * nly + dz * nlz) / dist;
            if (cos > bestCos) {
                bestCos = cos;
                best = b;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Smooth 0..1 atmospheric exit progression from Y=225 to Y=380. */
    public static double atmosphereFactor(double y) {
        if (y <= ATMO_FADE_START) return 0.0;
        if (y >= EXIT_ALTITUDE) return 1.0;
        double t = (y - ATMO_FADE_START) / (EXIT_ALTITUDE - ATMO_FADE_START);
        return t * t * (3.0 - 2.0 * t);
    }

    /**
     * Generates 24 deterministic physical asteroid clusters along the orbital flight belt between
     * the first two charted neighbors while staying safely clear of every planet's atmosphere shell.
     */
    public static List<AsteroidCluster> asteroidClusters(long seed, List<Body> bodies) {
        Random rng = new Random(seed ^ 0xA57E201D4491L);
        List<AsteroidCluster> clusters = new ArrayList<>(24);
        Body home = bodies.get(1);
        Body first = bodies.get(2);
        // 8 clusters along the scenic homeworld to first colony flight corridor + 16 around the outer belt
        for (int i = 0; i < 24; i++) {
            double x, y, z;
            boolean rich;
            if (i < 8) {
                double t = 0.22 + (i + 0.5) * (0.56 / 8.0);
                double perpX = -(first.z - home.z);
                double perpZ = (first.x - home.x);
                double plen = Math.max(1.0, Math.hypot(perpX, perpZ));
                double offset = ((i % 2 == 0) ? 1 : -1) * (95.0 + rng.nextDouble() * 140.0);
                x = home.x + (first.x - home.x) * t + (perpX / plen) * offset;
                z = home.z + (first.z - home.z) * t + (perpZ / plen) * offset;
                y = 110.0 + rng.nextDouble() * 95.0;
                rich = (i % 3 == 0);
            } else {
                double angle = ((i - 8) / 16.0) * Math.PI * 2.0 + rng.nextDouble() * 0.25;
                double orbit = 2280.0 + (rng.nextDouble() - 0.5) * 320.0;
                x = Math.cos(angle) * orbit;
                z = Math.sin(angle) * orbit;
                y = 90.0 + rng.nextDouble() * 130.0;
                rich = (i % 2 == 0);
            }
            boolean clear = true;
            for (Body b : bodies) {
                if (b.distanceTo(x, y, z) < b.atmoRadius + 90.0) {
                    clear = false;
                    break;
                }
            }
            if (clear) {
                clusters.add(new AsteroidCluster(i, x, y, z, 4 + rng.nextInt(3), rich));
            }
        }
        return List.copyOf(clusters);
    }
}
