package plan.sencly.stellaris;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import plan.sencly.OrbitView;

final class FlightInstruments{
    private FlightInstruments(){}
    private static String tr(String k,Object... args){
        return net.minecraft.network.chat.Component.translatable("cockpit.sencly."+k,args).getString();
    }
    private static void draw(GuiGraphics gui,String s,int x,int y,int w,int color){
        plan.sencly.multiblock.AssemblyView.text(gui,net.minecraft.network.chat.Component.literal(s),x,y,w,color);
    }
    private record Beacon(String text,int x,int y,int color){}
    /** Reserve the reticle and projected symbols before laying out any text. The target goes first. */
    private static final class Markers {
        private final java.util.List<StarspaceMath.Caption> occupied=new java.util.ArrayList<>();
        private final java.util.List<Beacon> labels=new java.util.ArrayList<>();
        void reserve(int x,int y,int radius){
            occupied.add(new StarspaceMath.Caption(x-radius,y-radius,2*radius));
            if(radius>5)occupied.add(new StarspaceMath.Caption(x-radius,y+radius-8,2*radius));
        }
        void label(String text,int x,int y,int color,boolean locked){
            var b=new Beacon(text,x,y,color);
            if(locked)labels.addFirst(b);else labels.add(b);
        }
        void render(GuiGraphics g,Font font,int w,int h){
            int bottom=Math.max(82,w<540?h-116:h-97);
            for(var b:labels){
                int width=font.width(b.text);
                int x=Mth.clamp(b.x-width/2,10,Math.max(10,w-width-10));
                int y=StarspaceMath.captionRow(occupied,x,width,b.y,82,bottom);
                if(y<0)continue;
                g.fill(x-3,y-2,x+width+3,y+10,0x99081420);
                g.drawString(font,b.text,x,y,b.color,false);
            }
        }
    }
    private static String orbitStatus(){
        return OrbitView.sails()==0&&OrbitView.built()==0?"":"  ·  "+
            net.minecraft.network.chat.Component.translatable("flight.sencly.orbit",OrbitView.sails(),OrbitView.built()).getString();
    }
    // Jade uses the top centre. On the home world the rescue beacon is centred at
    // clamp(h/6, 46, 72) with a 9 px lower edge. Reserve its lane without a module dependency.
    static int telemetryY(int height,boolean home){
        return home?Math.clamp(height/6,46,72)+12:44;
    }
    static void render(RenderGuiEvent.Post event,float pulseFovBoost){
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen instanceof ChartScreen) return;
        GuiGraphics gg = event.getGuiGraphics();
        Font font = mc.font;
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        if (!(mc.player.getVehicle() instanceof StarshipEntity ship)) {
            if (mc.level.dimension().equals(StarshipEntity.STAR_SPACE_KEY)) {
                String dysonStat=orbitStatus();
                String eva = "EVA" + dysonStat;
                int ew = font.width(eva) + 12;
                int ex = (w - ew) / 2;
                gg.fill(ex, 8, ex + ew, 24, 0x990A1624);
                gg.fill(ex, 23, ex + ew, 24, 0xCC7FFFD4);
                gg.drawString(font, eva, ex + 6, 12, 0xFFE6FAFF, false);
            }
            return;
        }
        boolean inSpace = ship.isInStarSpace();

        // 1. Atmospheric plasma or Pulse Drive screen-edge glow
        if (ship.getReentryTicks() > 0) {
            int alpha = Math.min(115, ship.getReentryTicks() * 2);
            int col = (alpha << 24) | 0xFF6A1A;
            gg.fill(0, 0, w, 12, col);
            gg.fill(0, h - 12, w, h, col);
            gg.fill(0, 0, 12, h, col);
            gg.fill(w - 12, 0, w, h, col);
        } else if (ship.isPulseActive()) {
            int col = 0x4544E8FF;
            gg.fill(0, 0, w, 6, col);
            gg.fill(0, h - 6, w, h, col);
            gg.fill(0, 0, 6, h, col);
            gg.fill(w - 6, 0, w, h, col);
        }

        // 2. Top telemetry bar
        String dimId = mc.level.dimension().location().toString();
        String zone = inSpace?tr("space")
            : StarspaceMath.findByDimension(StarshipNet.clientBodies, dimId)
                .map(b->tr("air",b.label())).orElse(dimId);
        String topText=tr("header",zone,Math.round(ship.getY()),String.format(java.util.Locale.ROOT,"%.1f",ship.getDisplaySpeed()))

            +(inSpace?orbitStatus():"");
        int topW=Math.min(w-8,font.width(topText)+18);
        int topX = (w - topW) / 2;
        int topY=telemetryY(h,mc.level.dimension()==net.minecraft.world.level.Level.OVERWORLD);
        gg.fill(topX, topY, topX + topW, topY+16, 0x990A1624);
        gg.fill(topX, topY+15, topX + topW, topY+16, 0xCC4EE2EC);
        draw(gg,topText,topX+9,topY+4,topW-18,0xffe6faff);

        // 3. Left flight gauges (auto-fit width so Chinese/ASCII telemetry never clips at any GUI scale)
        int maxFuel = ship.clientMaxFuel();
        int fuelPct = Math.min(100, ship.getFuel() * 100 / Math.max(1, maxFuel));
        String fuelLine=tr("fuel",fuelPct);
        int hullPct = Math.min(100, ship.clientIntegrity() * 100 / Math.max(1, ship.clientMaxIntegrity()));
        var modTags = new java.util.ArrayList<String>();
        if (ship.hasWarpStabilizer()) modTags.add(tr("mod_warp"));
        if (ship.hasPulseCannon()) modTags.add(tr("mod_cannon"));
        if (ship.hasHeavyHold()) modTags.add(tr("mod_hold"));
        String cabinLine=tr("cabin") + " · " + tr("hull", hullPct)
            + (modTags.isEmpty() ? "" : " · " + String.join("/", modTags));
        String statusLine;
        int statusCol;
        if (inSpace) {
            statusLine=tr(ship.isPulseActive()?"burst":"standby",FlightChart.key("pulse_drive"));
            statusCol = ship.isPulseActive() ? 0xFF66F8FF : 0xFFB8D4E6;
        } else {
            int climbPct = (int) Math.round(StarspaceMath.atmosphereFactor(ship.getY()) * 100.0);
            statusLine=ship.getReentryTicks()>0?tr("decel"):tr("ascent",climbPct,Math.round(ship.getY()));

            statusCol = ship.getReentryTicks() > 0 ? 0xFFFFA844 : 0xFFB8D4E6;
        }
        int lw=Math.min(inSpace?(w-24)/2:w-20,Math.max(160,Math.max(font.width(cabinLine),font.width(statusLine))+16));
        int lx=8,ly=w<540?h-104:h-85;
        gg.fill(lx, ly, lx + lw, ly + 64, 0x9909131F);
        gg.fill(lx, ly, lx + lw, ly + 1, 0xCC4EE2EC);
        draw(gg,fuelLine,lx+8,ly+7,lw-16,fuelPct<15?0xffff6655:0xff9af4e8);
        int barW = lw - 16;
        gg.fill(lx + 8, ly + 19, lx + 8 + barW, ly + 25, 0xFF1A2838);
        gg.fill(lx + 8, ly + 19, lx + 8 + (barW * fuelPct / 100), ly + 25,
            fuelPct < 15 ? 0xFFFF5544 : 0xFF39D9C8);
        draw(gg,cabinLine,lx+8,ly+31,lw-16,hullPct<35?0xffffaa55:0xff7fffd4);
        draw(gg,statusLine,lx+8,ly+45,lw-16,statusCol);

        // 4. Center reticle + 3D-to-2D projected planet markers inside star_space
        int cx = w / 2, cy = h / 2;
        int retCol = ship.isPulseActive() ? 0xDD66F8FF : 0x9988E6F0;
        gg.fill(cx - 12, cy, cx - 5, cy + 1, retCol);
        gg.fill(cx + 6, cy, cx + 13, cy + 1, retCol);
        gg.fill(cx, cy - 12, cx + 1, cy - 5, retCol);
        gg.fill(cx, cy + 6, cx + 1, cy + 13, retCol);

        // Controls legend in its own bar under the telemetry (the old bottom hint sat behind the hotbar/waypoint HUD).
        String hint=tr(inSpace?"space_hint":"surface_hint",FlightChart.key("chart"),
                FlightChart.key("pulse_drive"),FlightChart.key("warp_jump"));


        int hw=Math.min(w-8,font.width(hint)+16);
        int hx = (w - hw) / 2;
        gg.fill(hx, topY+19, hx + hw, topY+33, 0x7709131F);
        draw(gg,hint,hx+8,topY+22,hw-16,0xffcce8f8);
        if (inSpace) {
            renderSpacePlanetMarkers(gg,font,mc,ship,w,h,lw,pulseFovBoost);
        }
    }

    private static void renderSpacePlanetMarkers(GuiGraphics gg, Font font, Minecraft mc,
                                                 StarshipEntity ship,int w,int h,int leftCardW,float pulseFovBoost){
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 look = Vec3.directionFromRotation(mc.player.getXRot(), mc.player.getYRot()).normalize();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        else right = right.normalize();
        Vec3 up = right.cross(look).normalize();

        double fovRad = Math.toRadians(mc.options.fov().get() + pulseFovBoost);
        double tanHalfY = Math.tan(fovRad * 0.5);
        double aspect = (double) w / Math.max(1, h);
        if (StarshipNet.clientBodies.isEmpty()) {
            String warning=tr("bad_chart");
            gg.drawString(font, warning, 10, h-22, 0xFFFF8855, true);
            return;
        }

        int curSys = StarspaceMath.systemOf(eye.x);
        var visible = StarspaceMath.visible(StarshipNet.clientBodies, curSys);
        var locked = StarspaceMath.targetUnderReticle(
            visible, eye.x, eye.y, eye.z, look.x, look.y, look.z, 11.0);
        var markers=new Markers();
        markers.reserve(w/2,h/2,12);

        for (StarspaceMath.Body b : visible) {
            Vec3 rel = new Vec3(b.x() - eye.x, b.y() - eye.y, b.z() - eye.z);
            double z = rel.dot(look);
            double x = rel.dot(right);
            double y = rel.dot(up);
            int dist = (int) Math.round(rel.length());
            boolean isLocked = locked.isPresent() && locked.get().id().equals(b.id());
            int mCol = isLocked ? 0xFF66FFFF : b.gasGiant() ? 0xFFFFD088 : b.blackHole() ? 0xFFC888FF
                : (b.hasTitanium() ? 0xFFD9C2FF : (b.star() ? 0xFFFFCC66 : 0xFF9AD8FF));

            if (z > 12.0) {
                double ndcX = x / (z * tanHalfY * aspect);
                double ndcY = y / (z * tanHalfY);
                if (Math.abs(ndcX) <= 0.96 && Math.abs(ndcY) <= 0.92) {
                    int sx = (int) ((ndcX * 0.5 + 0.5) * w);
                    int sy = (int) ((0.5 - ndcY * 0.5) * h);
                    int box = isLocked ? 10 : 6;
                    gg.fill(sx - box, sy - box, sx - box + 4, sy - box + 1, mCol);
                    gg.fill(sx - box, sy - box, sx - box + 1, sy - box + 4, mCol);
                    gg.fill(sx + box - 3, sy - box, sx + box + 1, sy - box + 1, mCol);
                    gg.fill(sx + box, sy - box, sx + box + 1, sy - box + 4, mCol);
                    gg.fill(sx - box, sy + box, sx - box + 4, sy + box + 1, mCol);
                    gg.fill(sx - box, sy + box - 3, sx - box + 1, sy + box + 1, mCol);
                    gg.fill(sx + box - 3, sy + box, sx + box + 1, sy + box + 1, mCol);
                    gg.fill(sx + box, sy + box - 3, sx + box + 1, sy + box + 1, mCol);
                    String tag = b.label() + " " + dist + "m";
                    markers.reserve(sx,sy,box);
                    markers.label(tag,sx,sy+box+4,mCol,isLocked);
                    continue;
                }
            }

            // Off-screen or behind-camera directional edge compass indicator for landable planets & gas giants!
            if (!b.landable() && !b.gasGiant()) continue;
            double dirX = z > 1.0 ? (x / (z * tanHalfY * aspect)) : x;
            double dirY = z > 1.0 ? (y / (z * tanHalfY)) : y;
            if (Math.abs(dirX) < 1e-4 && Math.abs(dirY) < 1e-4) dirX = 1.0;
            double maxAxis = Math.max(Math.abs(dirX) / 0.92, Math.abs(dirY) / 0.78);
            if (maxAxis < 1e-4) maxAxis = 1.0;
            double exNdc = dirX / maxAxis;
            double eyNdc = dirY / maxAxis;
            String arrow = Math.abs(exNdc) >= Math.abs(eyNdc)
                ? (exNdc < 0 ? "◀ " : " ▶")
                : (eyNdc > 0 ? "▲ " : "▼ ");
            String label = (arrow.equals(" ▶")) ? (b.label() + " " + dist + "m" + arrow)
                : (arrow + b.label() + " " + dist + "m");
            markers.label(label,(int)((exNdc*.5+.5)*w),(int)((.5-eyNdc*.5)*h)-4,mCol,isLocked);
        }

        // Physical observation deck beacon (all star systems).
        double deckX = StarspaceMath.DECK_X + curSys * (double) plan.sencly.SectorAtlas.SYSTEM_GAP;
        Vec3 deckRel = new Vec3(deckX - eye.x, StarspaceMath.DECK_Y - eye.y, StarspaceMath.DECK_Z - eye.z);
        double dzDeck = deckRel.dot(look);
        if (dzDeck > 18.0) {
            double dxDeck = deckRel.dot(right);
            double dyDeck = deckRel.dot(up);
            double ndcX = dxDeck / (dzDeck * tanHalfY * aspect);
            double ndcY = dyDeck / (dzDeck * tanHalfY);
            if (Math.abs(ndcX) <= 0.94 && Math.abs(ndcY) <= 0.90) {
                int sx = (int) ((ndcX * 0.5 + 0.5) * w);
                int sy = (int) ((0.5 - ndcY * 0.5) * h);
                int dCol = 0xFFFFD478;
                gg.fill(sx - 4, sy, sx + 5, sy + 1, dCol);
                gg.fill(sx, sy - 4, sx + 1, sy + 5, dCol);
                String dTag=tr("station",Math.round(deckRel.length()));
                markers.reserve(sx,sy,4);
                markers.label(dTag,sx,sy+9,dCol,false);
            }
        }

        // Derelict Freighter distress beacons for the current star system!
        boolean pulseBeacon = (System.currentTimeMillis() / 450L) % 2L == 0L;
        for (double[] dPos : StarspaceMath.derelicts(curSys)) {
            Vec3 dRel = new Vec3(dPos[0] - eye.x, dPos[1] - eye.y, dPos[2] - eye.z);
            double dzD = dRel.dot(look);
            if (dzD <= 14.0) continue;
            double ndcX = dRel.dot(right) / (dzD * tanHalfY * aspect);
            double ndcY = dRel.dot(up) / (dzD * tanHalfY);
            if (Math.abs(ndcX) > 0.94 || Math.abs(ndcY) > 0.90) continue;
            int sx = (int) ((ndcX * 0.5 + 0.5) * w);
            int sy = (int) ((0.5 - ndcY * 0.5) * h);
            int bCol = pulseBeacon ? 0xFFFFAA33 : 0xFFCC7722;
            gg.fill(sx - 3, sy - 3, sx + 4, sy - 2, bCol);
            gg.fill(sx - 3, sy + 3, sx + 4, sy + 4, bCol);
            gg.fill(sx - 3, sy - 3, sx - 2, sy + 4, bCol);
            gg.fill(sx + 3, sy - 3, sx + 4, sy + 4, bCol);
            String dTag = tr("derelict", Math.round(dRel.length()));
            markers.reserve(sx,sy,3);
            markers.label(dTag,sx,sy+10,bCol,false);
        }
        markers.render(gg,font,w,h);

        // Right-side locked target telemetry card (auto-fit width + live Space Warper count!)
        int warpers = mc.player.getInventory().countItem(plan.sencly.Sencly.WARPER.get());
        String r1, r2, r3, r4;
        int c1, c2, c3, c4;
        var atlas=plan.sencly.WorldAtlas.client();
        var survey=FlightChart.instruments;
        var focus=locked;
        if(focus.isEmpty()&&atlas!=null&&survey!=null&&atlas.active(survey.course()))
            focus=StarspaceMath.findByDimension(StarshipNet.clientBodies,atlas.slot(survey.course()).dimension());
        String r5=null;
        if (focus.isPresent()) {
            var t = focus.get();
            double dist = t.distanceTo(ship.getX(), ship.getY(), ship.getZ());
            int eta=StarspaceMath.arrivalSeconds(dist-t.atmoRadius(),
                t.distanceTo(ship.xo,ship.yo,ship.zo)-dist,ship.getDisplaySpeed());
            r1=locked.isPresent()?tr("target",t.label()):NavText.text("course",t.label()).getString();
            c1 = t.hasTitanium() ? 0xFFE6D4FF : 0xFF88F5FF;
            r2=eta<0?NavText.text("holding",Math.round(dist)).getString():tr("distance",Math.round(dist),eta);
            c2 = 0xFFFFFFFF;
            r3 = net.minecraft.network.chat.Component.translatable(t.resourceNote()).getString();
            c3 = 0xFFAAD8E8;
            if (t.landable()) {
                r4=warpers>0?tr("approach",warpers,FlightChart.key("warp_jump")):tr("ordinary");
                c4 = warpers > 0 ? 0xFF7BFFB0 : 0xFFE6D48A;
                var planet=atlas==null?null:atlas.find(t.dimensionId()).orElse(null);
                if(planet!=null&&survey!=null){
                    r1+=" · "+NavText.landed(survey,planet).getString()+" · "+NavText.titanium(planet).getString();
                    r3=NavText.rare(planet).getString();
                    r5=NavText.operations(survey,planet,atlas).getString();
                }
                double gap=Math.max(0,dist-t.atmoRadius());
                if(locked.isPresent()&&gap<StarspaceMath.APPROACH_RANGE){
                    r4=NavText.text("brake",Math.round(gap),
                        Math.round(20*StarspaceMath.approachSpeed(gap))).getString();
                    c4=0xFFFFBA65;
                }
            } else if (t.gasGiant()) {
                r4=tr("collector",Math.round(t.atmoRadius()));
                c4 = 0xFF7BFFB0;
                if(survey!=null)r5=NavText.collectors(survey,curSys).getString();
            } else {
                r4=tr("avoid");
                c4 = 0xFFFF8855;
            }
        } else {
            r1=tr("reticle");
            c1 = 0xFFB8D4E6;
            r2=tr("drive",warpers,FlightChart.key("pulse_drive"),FlightChart.key("warp_jump"));
            c2 = 0xFF66F0FF;
            r3=tr("beam");
            c3 = 0xFFA8C8D8;
            r4=tr("arrows");
            c4 = 0xFF7BA4BC;
        }
        int rw=Math.min(w-leftCardW-24,Math.max(177,Math.max(Math.max(font.width(r1),font.width(r2)),Math.max(font.width(r3),font.width(r4)))+16));
        int rx=w-rw-8,ry=w<540?h-104:h-85;
        gg.fill(rx, ry, rx + rw, ry + 64, 0x9909131F);
        gg.fill(rx, ry, rx + rw, ry + 1, 0xCC4EE2EC);
        int line=r5==null?14:12;
        int first=ry+(r5==null?7:4);
        draw(gg,r1,rx+8,first,rw-16,c1);
        draw(gg,r2,rx+8,first+line,rw-16,c2);
        draw(gg,r3,rx+8,first+line*2,rw-16,c3);
        draw(gg,r4,rx+8,first+line*3,rw-16,c4);
        if(r5!=null)draw(gg,r5,rx+8,first+line*4,rw-16,0xffa3e5dd);
    }
}
