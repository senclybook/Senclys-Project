package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Cosmetic overlay only; never consumes a click or alters the target. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class WrenchGridHud {
    private static final int INK=0xff10171d, WHITE=0xffeffaff, CURRENT=0xff55ddff, NEXT=0xffffbb43, INVALID=0xff89959c;
    private static final double[] CUT={0,WrenchGrid.EDGE,1-WrenchGrid.EDGE,1};

    private record Look(BlockHitResult hit, BlockState state, double height, WrenchGrid.Cell cell) {
        Direction current() { return state.getValue(MachineBlock.FACING); }
    }

    private static Look look(Minecraft mc) {
        var p=mc.player;
        var world=mc.level;
        if(p==null || world==null || mc.screen!=null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()
                || mc.getCameraEntity()!=p || !p.isAlive() || p.isSpectator() || !p.mayBuild() || p.isUsingItem()) return null;
        if(!p.getMainHandItem().is(FieldKit.WRENCH.get())) return null;
        if(!(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK || hit.isInside()) return null;
        var pos=hit.getBlockPos();
        if(!world.hasChunkAt(pos) || !world.mayInteract(p,pos)) return null;
        var state=world.getBlockState(pos);
        if(!(state.getBlock() instanceof MachineBlock)) return null;
        if(p.getEyePosition().subtract(hit.getLocation()).dot(Vec3.atLowerCornerOf(hit.getDirection().getNormal()))<=.01)
            return null;
        double height=WrenchGrid.height(state);
        return new Look(hit,state,height,WrenchGrid.cell(hit.getDirection(),pos,hit.getLocation(),height));
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc=Minecraft.getInstance();
        var pick=look(mc);
        if(pick==null) return;
        var pos=pick.hit().getBlockPos();
        var face=pick.hit().getDirection();
        var camera=event.getCamera().getPosition();
        var current=pick.current();
        double height=pick.height();
        var selected=pick.cell();
        var source=mc.renderBuffers().bufferSource();
        var type=RenderType.debugQuads();
        var g=new Grid(source.getBuffer(type),event.getPoseStack().last(),pos,face,camera,height);
        for(int i=0;i<4;i++){
            double q=Math.clamp(CUT[i],.014,.986);
            g.stroke(.014,q,.986,q,WHITE,.009);
            g.stroke(q,.014,q,.986,WHITE,.009);
        }
        boolean isBelt=pick.state().getBlock() instanceof MachineBlock mb && mb.belt;
        boolean extractOn=isBelt && mc.level!=null && mc.level.getBlockEntity(pos) instanceof Machine m && m.extract;
        for(int y=0;y<3;y++)for(int x=0;x<3;x++){
            var cell=new WrenchGrid.Cell(x,y);
            var target=WrenchGrid.target(face,cell);
            boolean beltTopCenter=isBelt && face==Direction.UP && x==1 && y==1;
            double u=(CUT[x]+CUT[x+1])*.5,v=(CUT[y]+CUT[y+1])*.5;
            if(target==null){
                if(beltTopCenter){
                    boolean active=cell.equals(selected);
                    int icon=active?NEXT:extractOn?CURRENT:WHITE;
                    int ring=extractOn?CURRENT:icon;
                    for(int j=0;j<12;j++){
                        double a=j*Math.PI/6,b=(j+1)*Math.PI/6;
                        g.stroke(u+Math.cos(a)*.072,v+Math.sin(a)*.072,u+Math.cos(b)*.072,v+Math.sin(b)*.072,ring,.009);
                    }
                    g.stroke(u-.040,v,u,v+.040,icon,.010);
                    g.stroke(u,v+.040,u+.040,v,icon,.010);
                    g.stroke(u+.040,v,u,v-.040,icon,.010);
                    g.stroke(u,v-.040,u-.040,v,icon,.010);
                    g.stroke(u-.014,v,u+.014,v,icon,.024);
                } else {
                    g.stroke(u-.037,v-.037,u+.037,v+.037,INVALID,.011);
                    g.stroke(u-.037,v+.037,u+.037,v-.037,INVALID,.011);
                }
            } else {
                boolean active=cell.equals(selected);
                int icon=active?NEXT:target==current?CURRENT:WHITE;
                if(target==current){
                    for(int j=0;j<12;j++){
                        double a=j*Math.PI/6,b=(j+1)*Math.PI/6;
                        g.stroke(u+Math.cos(a)*.071,v+Math.sin(a)*.071,u+Math.cos(b)*.071,v+Math.sin(b)*.071,CURRENT,.009);
                    }
                }
                if(target==face) {
                    // Pointing out of this face: dot in a small diamond.
                    g.stroke(u-.012,v,u+.012,v,icon,.020);
                    g.stroke(u-.032,v,u,v+.032,icon,.008);
                    g.stroke(u,v+.032,u+.032,v,icon,.008);
                    g.stroke(u+.032,v,u,v-.032,icon,.008);
                    g.stroke(u,v-.032,u-.032,v,icon,.008);
                } else if(target==face.getOpposite()) {
                    // Corners select the back face: a hooked return arrow, not an unavailable X.
                    g.stroke(u-.038,v-.025,u-.038,v+.024,icon,.011);
                    g.stroke(u-.038,v+.024,u+.034,v+.024,icon,.011);
                    g.arrow(u+.034,v+.024,u+.034,v-.028,icon,.011);
                } else {
                    double dx=(x-1)*.048,dy=(y-1)*.048;
                    g.arrow(u-dx,v-dy,u+dx,v+dy,icon,active?.017:.011);
                }
            }
            if(cell.equals(selected)){
                double x0=CUT[x]+.036,x1=CUT[x+1]-.036,y0=CUT[y]+.036,y1=CUT[y+1]-.036;
                int color=(target==null && !beltTopCenter)?INVALID:NEXT;
                for(double a:new double[]{x0,x1})for(double b:new double[]{y0,y1}){
                    g.stroke(a,b,a+(a==x0?.045:-.045),b,color,.016);
                    g.stroke(a,b,a,b+(b==y0?.045:-.045),color,.016);
                }
            }
        }
        source.endBatch(type);
    }

    private record Grid(VertexConsumer out,PoseStack.Pose pose,BlockPos pos,Direction face,Vec3 camera,double height) {
        void arrow(double ax,double ay,double bx,double by,int color,double width) {
            double len=Math.hypot(bx-ax,by-ay);
            double dx=(bx-ax)/len,dy=(by-ay)/len;
            stroke(ax,ay,bx,by,color,width);
            double x=bx-dx*.024,y=by-dy*.024;
            stroke(bx,by,x+dy*.020,y-dx*.020,color,width);
            stroke(bx,by,x-dy*.020,y+dx*.020,color,width);
        }
        void stroke(double ax,double ay,double bx,double by,int color,double width){
            band(ax,ay,bx,by,width+.012,INK,.004);
            band(ax,ay,bx,by,width,color,.005);
        }
        void band(double ax,double ay,double bx,double by,double width,int color,double lift){
            double len=Math.hypot(bx-ax,by-ay);
            double dx=(ay-by)*width/(2*len),dy=(bx-ax)*width/(2*len);
            var a=point(ax+dx,ay+dy,lift);var b=point(ax-dx,ay-dy,lift);
            var c=point(bx-dx,by-dy,lift);var d=point(bx+dx,by+dy,lift);
            vertex(a,color);vertex(b,color);vertex(c,color);vertex(d,color);
            vertex(d,color);vertex(c,color);vertex(b,color);vertex(a,color);
        }
        Vec3 point(double u,double v,double lift){return WrenchGrid.point(face,pos,u,v,lift,height).subtract(camera);}
        void vertex(Vec3 v,int color){out.addVertex(pose,(float)v.x,(float)v.y,(float)v.z).setColor(color);}
    }
}
