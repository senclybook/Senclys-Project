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
    public static final double MIN_SPACE_Y = -360.0;
    public static final double MAX_SPACE_Y = 640.0;
    public static final double DECK_X = 0.0, DECK_Y = 114.0, DECK_Z = -1280.0;
    public static final double CRUISE_MAX_SPEED = 2.4, PULSE_MAX_SPEED = 14.0;
    public static final double PLANET_MAX_SPEED = 1.25;
    public static final int PULSE_TICKS = 12, WARP_TICKS = 40, WAKE_TICKS = 16;
    public static final double APPROACH_RANGE = 1200, FRICTION_SHELL = 95, ENTRY_SPEED = 1.4;
    public static final double EXIT_CLEARANCE = 48, WARP_CLEARANCE = 168;

    public static double pulseSpeed(boolean gravity, boolean stabilizer) {
        double base = gravity ? 22.0 / 1.35 : PULSE_MAX_SPEED;
        return base * (stabilizer ? 1.35 : 1);
    }

    public static double pulseThrust(boolean gravity) {
        return gravity ? .12 : .095;
    }

    /** Zero means a real reposition, e.g. a jump between systems. Ordinary network
     * batches can cover five ticks at 22 m/t. Catch up faster than the hull, but cap
     * each correction so a delayed batch cannot move the camera 40–55 m in one tick. */
    static int interpolationSteps(double distanceSq,int requested,boolean fast) {
        if (distanceSq>(fast ? 112*112 : 64*64)) return 0;
        int normal=Math.clamp(requested,1,fast ? 2 : 3);
        return fast ? Math.max(normal,(int)Math.ceil(Math.sqrt(distanceSq)/34)) : normal;
    }

    /** Ease into the well early, while keeping both ends flat. Speeds are blocks/tick. */
    public static double gravityWellCap(double clearance, double maximum) {
        double x = Math.clamp(clearance / APPROACH_RANGE, 0, 1);
        // A tangential launch spends longer near the edge of the source atmosphere. Ease
        // out of that inner region a little earlier, keeping zero slope at both endpoints.
        double t = 1 - (1-x)*(1-x)*(1-.24*x);
        return ENTRY_SPEED + (maximum - ENTRY_SPEED) * t * t * (3 - 2 * t);
    }

    public static double clearance(List<Body> bodies, double x, double y, double z) {
        double nearest = Double.POSITIVE_INFINITY;
        for (var body : bodies) nearest = Math.min(nearest, body.distanceTo(x,y,z) - body.atmoRadius());
        return nearest;
    }

    static double approachSpeed(double gap) {
        return gravityWellCap(gap, PULSE_MAX_SPEED);
    }

    // Limit inward velocity only. Leave tangential motion, reverse and docking controls available.
    static double braking(double gap, double closingSpeed) {
        return braking(gap, closingSpeed, PULSE_MAX_SPEED);
    }
    static double braking(double gap, double closingSpeed, double maximum) {
        double limit = Math.min(gravityWellCap(gap, maximum), Math.max(.85, gap + .05));
        return Math.max(0, closingSpeed - limit);
    }

    /** Straight-line time to the entry shell, integrating acceleration and both gravity wells. */
    static int pulseTicks(List<Body> bodies, Body target, double x, double y, double z, double speed,
                          double maximum, double response, int charge) {
        double d = target.distanceTo(x,y,z);
        double left = d - target.atmoRadius();
        if (left <= 0) return 0;
        double nx=(target.x-x)/d, ny=(target.y-y)/d, nz=(target.z-z)/d;
        int ticks = Math.clamp(charge, 0, PULSE_TICKS);
        while (left > 0 && ticks < 3600) {
            double cap = gravityWellCap(clearance(bodies,x,y,z), maximum);
            speed = Math.min(cap, speed + (maximum-speed)*response);
            x += speed*nx; y += speed*ny; z += speed*nz;
            left -= speed;
            ticks++;
        }
        return ticks;
    }

    /** The planet and star define the ascending meridian of a circular inclined orbit. */
    public static Vec3d orbitPoint(Body star, Body body, double phase) {
        double x=body.x-star.x, y=body.y-star.y, z=body.z-star.z;
        double c=Math.cos(phase), s=Math.sin(phase)*Math.sqrt(x*x+y*y+z*z)/Math.max(1,Math.hypot(x,z));
        return new Vec3d(star.x+x*c-z*s, star.y+y*c, star.z+z*c+x*s);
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
            new double[]{dx + 5430.0, 211.0, 4450.0},
            new double[]{dx - 6100.0, 83.0, -3700.0}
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

    public static SpawnPose exitSpawnPos(List<Body> bodies, String fromDimensionId) {
        return exitSpawnPos(bodies, fromDimensionId, 0f, -12f);
    }

    /** Keep the v4 callable signature for integrations. Navigation no longer rotates the pilot. */
    public static SpawnPose exitSpawnPos(List<Body> bodies,String fromDimensionId,String targetDimension) {
        return exitSpawnPos(bodies,fromDimensionId);
    }

    /** Keep pilot heading. The radial and flight vectors differ by ~65 degrees at insertion. */
    public static SpawnPose exitSpawnPos(List<Body> bodies, String fromDimensionId, float yaw, float pitch) {
        Body origin = findByDimension(bodies, fromDimensionId).orElse(bodies.get(1));
        double angle = Math.toRadians(yaw);
        double d = origin.atmoRadius + EXIT_CLEARANCE;
        double ahead = d * .32;
        return new SpawnPose(origin.x - Math.sin(angle) * ahead, origin.y + Math.sqrt(d*d-ahead*ahead),
            origin.z + Math.cos(angle) * ahead, yaw, Math.clamp(pitch-10f, -28f, -6f));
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

    /** World coordinates and stable, disjoint IDs. Do not recycle pre-expansion PlacedIds (0..95). */
    public static List<AsteroidCluster> asteroidClusters(long seed, List<Body> bodies) {
        List<AsteroidCluster> clusters = new ArrayList<>(SectorAtlas.SYSTEMS * 28);
        for (var star : bodies) {
            if (!star.star()) continue;
            int system = systemOf(star.x);
            var random = new Random(SectorAtlas.mix(seed ^ 0xA57E201D4491L ^ system));
            int count = 24 + random.nextInt(9);
            double phase = random.nextDouble() * Math.TAU;
            // These gaps stay clear even when a world rolls the largest possible atmosphere.
            double belt = system == 0 ? 5500 : 4950;
            for (int i=0; i<count; i++) {
                double a = phase + (i + random.nextDouble()*.42) * Math.TAU/count;
                double radius = belt + random.nextDouble()*460 - 230;
                double x = star.x + Math.cos(a)*radius, z = star.z + Math.sin(a)*radius;
                double y = star.y + Math.sin(a+phase)*96 + random.nextDouble()*40 - 20;
                if (clearance(bodies,x,y,z) < 155) continue;
                clusters.add(new AsteroidCluster(3000+system*32+i, x, y, z,
                    4+random.nextInt(3), i%3==0 || random.nextInt(5)==0));
            }
        }
        return List.copyOf(clusters);
    }
}
