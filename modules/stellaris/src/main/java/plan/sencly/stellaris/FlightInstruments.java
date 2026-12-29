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
    private static String length(double metres) {
        return metres>=1000 ? String.format(java.util.Locale.ROOT,"%.2f km",metres/1000) : Math.round(metres)+" m";
    }
    private static String time(int seconds) {
        return String.format(java.util.Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
    }

    private static boolean focused(StarshipEntity ship) {
        return StarshipClient.GameEvents.visualWarp(ship)!=0 || ship.ignitionTicks()>0 || ship.entryHeat()>0;
    }

    private static boolean approaching(StarshipEntity ship,StarspaceMath.Body body) {
        return body.distanceTo(ship.getX(),ship.getY(),ship.getZ()) < body.distanceTo(ship.xo,ship.yo,ship.zo)-.01;
    }
    private static boolean braking(StarshipEntity ship) {
        for (var b:StarshipNet.clientBodies)
            if(b.distanceTo(ship.getX(),ship.getY(),ship.getZ())-b.atmoRadius()<StarspaceMath.APPROACH_RANGE
                && approaching(ship,b)) return true;
        return false;
    }

    private static void glow(GuiGraphics g,int w,int h,int rgb,float opacity) {
        int width=Math.min(42,Math.max(12,h/10));
        int full=(int)(opacity*164)<<24|rgb;
        g.fillGradient(0,0,w,width,full,rgb);
        g.fillGradient(0,h-width,w,h,rgb,full);
        for (int x=0;x<width;x++) {
            float f=1-x/(float)width;
            int a=(int)(opacity*166*f*f);
            if (a<2) break;
            int color=a<<24|rgb;
            g.fill(x,0,x+1,h,color);
            g.fill(w-x-1,0,w-x,h,color);
        }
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
            int bottom=Math.max(82,cardY(w,h)-14);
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
    // In compact windows the two instruments sit above the entire vanilla hotbar and health rows.
    private static int cardY(int w,int h) {return h-(w<610?124:96);}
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

        int warp=StarshipClient.GameEvents.visualWarp(ship);
        if (ship.entryHeat()>0) glow(gg,w,h,0xff5719,ship.entryHeat());
        else if (warp>0) glow(gg,w,h,0x665aff,warp/(float)StarspaceMath.WARP_TICKS*.75f);
        else if (warp<0) {
            float fade=-warp/(float)StarspaceMath.WAKE_TICKS;
            gg.fill(0,0,w,h,(int)(210*fade*fade*fade)<<24|0xd5fcff);
            glow(gg,w,h,0x9bffff,fade);
        } else if (ship.isPulseActive()) glow(gg,w,h,0x29cadd,.24f);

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
            boolean brake=ship.isPulseActive() && braking(ship);
            if (warp>0) statusLine=tr("warp_charge",Math.round(100f*warp/StarspaceMath.WARP_TICKS),FlightChart.key("warp_jump"));
            else if (warp<0) statusLine=tr("warp_exit");
            else if (ship.entryHeat()>0) statusLine=tr("entry");
            else if (brake) statusLine=tr("gravity_brake");
            else if (ship.isPulseActive()) statusLine=tr(ship.getDisplaySpeed()<ship.pulseLimit()*19.6?"accelerate":"burst");
            else if (ship.ignitionTicks()>0) statusLine=tr("ignition",100*ship.ignitionTicks()/StarspaceMath.PULSE_TICKS);
            else statusLine=tr("orbital",FlightChart.key("pulse_drive"));
            statusCol=ship.entryHeat()>0 || brake ? 0xffffa454 : warp!=0 ? 0xffc6acff : 0xff89f6ff;
        } else {
            double rise=ship.getY()-ship.yo;
            if (ship.getReentryTicks()>0) statusLine=tr("decel");
            else if (ship.onGround()) statusLine=tr("landed");
            else if (rise<-.015) statusLine=tr("descending",Math.round(ship.getY()));
            else if (rise>.015) {
                int pct=Math.clamp((int)Math.round(ship.getY()*100/StarspaceMath.EXIT_ALTITUDE),0,100);
                statusLine=tr("ascent",pct,Math.round(ship.getY()));
            } else statusLine=tr("level",Math.round(ship.getY()));
            statusCol = ship.getReentryTicks() > 0 ? 0xFFFFA844 : 0xFFB8D4E6;
        }
        int lw=Math.min(inSpace?(w-24)/2:w-20,Math.max(160,Math.max(font.width(cabinLine),font.width(statusLine))+16));
        int lx=8,ly=cardY(w,h);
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

        if (!focused(ship)) {
            // Controls legend in its own bar under the telemetry (the old bottom hint sat behind the hotbar/waypoint HUD).
            String hint=tr(inSpace?"space_hint":"surface_hint",FlightChart.key("chart"),
                    FlightChart.key("pulse_drive"),FlightChart.key("warp_jump"));
            int hw=Math.min(w-8,font.width(hint)+16);
            int hx=(w-hw)/2;
            gg.fill(hx,topY+19,hx+hw,topY+33,0x7709131F);
            draw(gg,hint,hx+8,topY+22,hw-16,0xffcce8f8);
        }
        if (inSpace) {
            renderSpacePlanetMarkers(gg,font,mc,ship,w,h,lw,pulseFovBoost);
        }
    }

    private static void renderSpacePlanetMarkers(GuiGraphics gg, Font font, Minecraft mc,
                                                 StarshipEntity ship,int w,int h,int leftCardW,float pulseFovBoost){
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        var camera=mc.gameRenderer.getMainCamera();
        Vec3 look=new Vec3(camera.getLookVector());
        Vec3 right=new Vec3(camera.getLeftVector()).reverse();
        Vec3 up=new Vec3(camera.getUpVector());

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
        var survey=FlightChart.instruments;
        boolean active=focused(ship);
        var markers=new Markers();
        markers.reserve(w/2,h/2,12);

        for (StarspaceMath.Body b : visible) {
            Vec3 rel = new Vec3(b.x() - eye.x, b.y() - eye.y, b.z() - eye.z);
            double z = rel.dot(look);
            double x = rel.dot(right);
            double y = rel.dot(up);
            double dist=Math.max(0,b.distanceTo(ship.getX(),ship.getY(),ship.getZ())-b.atmoRadius());
            boolean isLocked=locked.isPresent() && locked.get().id().equals(b.id());
            boolean selected=b.landable() && survey!=null && survey.course()==plan.sencly.SectorAtlas.slot(b.dimensionId());
            if (active && !isLocked && !selected && !(b.star() && dist<800)) continue;
            if (ship.warpTicks()>0) continue;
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
                    String tag = b.label() + " " + length(dist);
                    markers.reserve(sx,sy,box);
                    if (!isLocked || dist>StarspaceMath.APPROACH_RANGE)
                        markers.label(tag,sx,sy+box+4,mCol,isLocked);
                    continue;
                }
            }

            // Off-screen or behind-camera directional edge compass indicator for landable planets & gas giants!
            if (!b.landable() && !b.gasGiant() || !selected && survey!=null && survey.course()>=0) continue;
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
            String label = (arrow.equals(" ▶")) ? (b.label() + " " + length(dist) + arrow)
                : (arrow + b.label() + " " + length(dist));
            markers.label(label,(int)((exNdc*.5+.5)*w),(int)((.5-eyNdc*.5)*h)-4,mCol,isLocked);
        }

        // Physical observation deck beacon (all star systems).
        double deckX = StarspaceMath.DECK_X + curSys * (double) plan.sencly.SectorAtlas.SYSTEM_GAP;
        Vec3 deckRel = new Vec3(deckX - eye.x, StarspaceMath.DECK_Y - eye.y, StarspaceMath.DECK_Z - eye.z);
        double dzDeck = deckRel.dot(look);
        if (!active && dzDeck>18) {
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
                String dTag=tr("station",length(deckRel.length()));
                markers.reserve(sx,sy,4);
                markers.label(dTag,sx,sy+9,dCol,false);
            }
        }

        // Derelict Freighter distress beacons for the current star system!
        boolean pulseBeacon = (System.currentTimeMillis() / 450L) % 2L == 0L;
        if (!active) for (double[] dPos : StarspaceMath.derelicts(curSys)) {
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
            String dTag = tr("derelict",length(dRel.length()));
            markers.reserve(sx,sy,3);
            markers.label(dTag,sx,sy+10,bCol,false);
        }
        markers.render(gg,font,w,h);

        // Right-side locked target telemetry card (auto-fit width + live Space Warper count!)
        int warpers = mc.player.getInventory().countItem(plan.sencly.Sencly.WARPER.get());
        String r1, r2, r3, r4;
        int c1, c2, c3, c4;
        var atlas=plan.sencly.WorldAtlas.client();
        var focus=locked;
        if (atlas!=null && survey!=null && atlas.active(survey.course()) &&
            (focus.isEmpty() || atlas.slot(survey.course()).system()!=curSys || ship.warpTicks()>0))
            focus=StarspaceMath.findByDimension(StarshipNet.clientBodies,atlas.slot(survey.course()).dimension());
        double progress=-1;
        String r5=null;
        if (focus.isPresent()) {
            var t = focus.get();
            double dist = t.distanceTo(ship.getX(), ship.getY(), ship.getZ());
            boolean jump=StarspaceMath.systemOf(t.x())!=curSys;
            double gap=Math.max(0,dist-t.atmoRadius());
            int eta=StarspaceMath.arrivalSeconds(gap,t.distanceTo(ship.xo,ship.yo,ship.zo)-dist,ship.getDisplaySpeed());
            if (!jump && ship.isPulseActive() && eta>0 && locked.isPresent()) {
                int predicted=StarspaceMath.pulseTicks(visible,t,ship.getX(),ship.getY(),ship.getZ(),
                    ship.getDisplaySpeed()/20,ship.pulseLimit(),StarspaceMath.pulseThrust(ship.gravityDrive()),0);
                eta=Math.max(1,Math.ceilDiv(predicted,20));
            }
            r1=locked.isPresent() && !jump?tr("target",t.label()):NavText.text("course",t.label()).getString();
            c1 = t.hasTitanium() ? 0xFFE6D4FF : 0xFF88F5FF;
            if (ship.warpTicks()>0) {
                progress=ship.warpTicks()/(double)StarspaceMath.WARP_TICKS;
                r2=tr("jump_eta",length(gap),String.format(java.util.Locale.ROOT,"%.1f",(StarspaceMath.WARP_TICKS-ship.warpTicks())/20.0));
            } else if (jump) {
                Vec3 course=new Vec3(t.x()-eye.x,t.y()-eye.y,t.z()-eye.z).normalize();
                int bearing=(int)Math.round(Math.toDegrees(Math.atan2(course.dot(right),course.dot(look))));
                r2=tr("heading",length(gap),bearing<0?"◀":"▶",Math.abs(bearing));
            } else {
                progress=1-Math.clamp(gap/StarspaceMath.APPROACH_RANGE,0,1);
                r2=eta<0?NavText.text("holding",length(gap)).getString():tr("distance",length(gap),time(eta));
            }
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
                if (jump || ship.warpTicks()>0) {
                    r4=tr("cross",FlightChart.key("warp_jump"),warpers);
                    c4=0xffc8abff;
                } else if(locked.isPresent() && approaching(ship,t) && gap<StarspaceMath.APPROACH_RANGE){
                    r4=NavText.text("brake",Math.round(20*StarspaceMath.gravityWellCap(gap,ship.pulseLimit()))).getString();
                    c4=0xFFFFBA65;
                }
            } else if (t.gasGiant()) {
                var giant=atlas==null?null:atlas.gasGiant(curSys).orElse(null);
                if(giant!=null&&dist<=giant.deployRadius()){
                    r4=tr("collector_ready");
                    c4=0xFF63F7D4;
                }else if(giant!=null){
                    r4=tr("collector_range",length(dist-giant.deployRadius()));
                    c4=0xFFFFD088;
                }else{
                    r4=tr("collector");
                    c4=0xFF7BFFB0;
                }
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
        if (active && focus.isPresent()) {
            r5=null;
            if (ship.warpTicks()>0) {
                r4=plan.sencly.Sencly.WARPER.get().getDescription().getString()+" × "+warpers;
                c4=0xffc8abff;
            }
        }
        int widest=Math.max(Math.max(font.width(r1),font.width(r2)),Math.max(font.width(r3),font.width(r4)));
        if (r5!=null) widest=Math.max(widest,font.width(r5));
        int rw=Math.min(w-leftCardW-24,Math.max(177,widest+16));
        int rx=w-rw-8,ry=cardY(w,h);
        gg.fill(rx, ry, rx + rw, ry + 64, 0x9909131F);
        gg.fill(rx, ry, rx + rw, ry + 1, 0xCC4EE2EC);
        int line=r5==null?14:12;
        int first=ry+(r5==null?7:4);
        draw(gg,r1,rx+8,first,rw-16,c1);
        draw(gg,r2,rx+8,first+line,rw-16,c2);
        draw(gg,r3,rx+8,first+line*2,rw-16,c3);
        draw(gg,r4,rx+8,first+line*3,rw-16,c4);
        if(r5!=null)draw(gg,r5,rx+8,first+line*4,rw-16,0xffa3e5dd);
        if (progress>=0) {
            gg.fill(rx,ry+63,rx+rw,ry+66,0xff1b394b);
            int fill=(int)Math.round(rw*progress);
            gg.fill(rx,ry+63,rx+fill,ry+66,ship.warpTicks()>0?0xffb287ff:progress>.88?0xffffa34b:0xff6bedff);
        }
    }
}
