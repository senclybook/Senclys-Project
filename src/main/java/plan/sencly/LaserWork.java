package plan.sencly;

import static plan.sencly.FieldKit.Extractor.note;
import static plan.sencly.Words.tr;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.multiblock.MultiblockHost;

/** The only client request is to cycle the held tool. Both ray casts and all costs are authoritative. */
final class LaserWork {
    static final int ARM_TICKS=8;
    private static final String MODE_KEY="laser_mode";
    private static final Map<ServerPlayer,LaserPlot> ARMED=new WeakHashMap<>();

    enum Mode {
        POINT("point"), AREA("area"), GRADE("grade");
        final String id;
        Mode(String id) { this.id=id; }
        Component label(int width) { return this==POINT ? tr("laser.point") : tr("laser."+id,width,width); }
    }

    static Mode mode(ItemStack stack) {
        if(!(stack.getItem() instanceof FieldKit.Extractor tool) || tool.width==1) return Mode.POINT;
        var id=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getString(MODE_KEY);
        if(tool.width==5 && id.equals(Mode.GRADE.id)) return Mode.GRADE;
        return id.equals(Mode.AREA.id)?Mode.AREA:Mode.POINT;
    }

    record Cycle(int slot) implements CustomPacketPayload {
        static final Type<Cycle> TYPE=new Type<>(ResourceLocation.parse("sencly:extractor_mode"));
        static final StreamCodec<RegistryFriendlyByteBuf,Cycle> CODEC=StreamCodec.of(
            (b,r)->b.writeByte(r.slot),b->new Cycle(b.readUnsignedByte()));
        @Override public Type<Cycle> type() { return TYPE; }
    }
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Cycle.TYPE,Cycle.CODEC,(r,c)->{
            if(c.player() instanceof ServerPlayer p) cycle(p,r.slot);
        });
    }
    static void cycle(ServerPlayer p,int slot) {
        var stack=p.getMainHandItem();
        if(slot!=p.getInventory().selected || !p.isAlive() || p.isSpectator() || p.isUsingItem()
                || p.containerMenu!=p.inventoryMenu || !(stack.getItem() instanceof FieldKit.Extractor tool)) return;
        if(tool.width==1) { note(p,"upgrade"); return; }
        Mode next=switch(mode(stack)) {
            case POINT -> Mode.AREA;
            case AREA -> tool.width==5?Mode.GRADE:Mode.POINT;
            case GRADE -> Mode.POINT;
        };
        ARMED.remove(p);
        CustomData.update(DataComponents.CUSTOM_DATA,stack,n->{
            if(next==Mode.POINT) n.remove(MODE_KEY); else n.putString(MODE_KEY,next.id);
        });
        note(p,"selected",next.label(tool.width),tr("laser."+next.id+"_help"));
    }

    static Component problem(Player p,FieldKit.Extractor tool,ItemStack stack,LaserPlot plot) {
        if(plot==null) return tr(mode(stack)==Mode.GRADE?"laser.level_aim":"laser.area_aim");
        int count=plot.steps().size();
        if(count==0) return tr(plot.mode()==Mode.GRADE && !p.getOffhandItem().is(Items.DIRT)
                ?"laser.no_cut":"laser.no_work");
        int charge=count*tool.cost;
        if(new FieldKit.Battery(stack).getEnergyStored()<charge) return tr("laser.need_power",charge);
        if(!p.isCreative()) {
            if(stack.isDamageableItem() && stack.getMaxDamage()-1-stack.getDamageValue()<count)
                return tr("laser.service",count);
            if(plot.fills()>p.getOffhandItem().getCount()) return tr("laser.need_soil",plot.fills());
        }
        return null;
    }

    static boolean begin(ServerPlayer p,FieldKit.Extractor tool,ItemStack stack) {
        ARMED.remove(p);
        var plot=LaserPlot.survey(p,tool,mode(stack));
        var issue=problem(p,tool,stack,plot);
        if(issue!=null) {
            p.displayClientMessage(issue,true);
            return false;
        }
        if(!allowed(p,plot)) { note(p,"protected"); return false; }
        ARMED.put(p,plot);
        return true;
    }

    private static boolean allowed(ServerPlayer p,LaserPlot plot) {
        if(!MultiblockHost.editAllowed(p,plot.origin())) return false;
        for(var step:plot.steps()) {
            if(!MultiblockHost.editAllowed(p,step.pos())) return false;
            if(step.fill() && !MultiblockHost.editAllowed(p,step.pos().below())) return false;
        }
        return true;
    }

    static void release(ServerPlayer p,FieldKit.Extractor tool,ItemStack stack,int ticks) {
        var plot=ARMED.remove(p);
        if(plot==null || !p.isAlive() || p.isSpectator() || !p.mayBuild() || p.getMainHandItem()!=stack
                || p.getUsedItemHand()!=InteractionHand.MAIN_HAND || p.getCooldowns().isOnCooldown(tool)) return;
        if(ticks<ARM_TICKS || p.isShiftKeyDown()) { note(p,"cancel"); return; }
        if(!plot.equals(LaserPlot.survey(p,tool,mode(stack)))) { note(p,"changed"); return; }
        var issue=problem(p,tool,stack,plot);
        if(issue!=null) { p.displayClientMessage(issue,true); return; }
        if(!allowed(p,plot)) { note(p,"protected"); return; }

        var level=p.serverLevel();
        var power=new FieldKit.Battery(stack);
        int done=0;
        for(var step:plot.steps()) {
            // A neighbouring block update or a mod event may invalidate later steps within the same pulse.
            if(p.getMainHandItem()!=stack || WorkshopGear.wornOut(stack) || power.getEnergyStored()<tool.cost
                    || !level.hasChunkAt(step.pos()) || !level.getBlockState(step.pos()).equals(step.before())) break;
            if(!(step.fill()?placeDirt(p,step):p.gameMode.destroyBlock(step.pos())
                    && !level.getBlockState(step.pos()).equals(step.before()))) break;
            power.spend(tool.cost);
            WorkshopGear.wear(stack,p);
            done++;
        }
        if(done>0) {
            if(!FactoryMute.muted(level,plot.origin()))
                level.playSound(null,plot.origin(),FxSounds.LASER_BEAM.get(),SoundSource.BLOCKS,.36f,1.08f);
            p.getCooldowns().addCooldown(tool,4);
        }
        note(p,done==plot.steps().size()?"complete":"interrupted",done,done*tool.cost);
    }

    private static boolean placeDirt(ServerPlayer p,LaserPlot.Step step) {
        var level=p.serverLevel();
        var pos=step.pos();
        if(!level.hasChunkAt(pos) || !level.hasChunkAt(pos.below())) return false;
        var dirt=p.getOffhandItem();
        var floor=level.getBlockState(pos.below());
        if(!dirt.is(Items.DIRT) || !level.getBlockState(pos).isAir() || !floor.isFaceSturdy(level,pos.below(),Direction.UP)
                || !floor.is(LaserPlot.TERRAIN) || floor.hasBlockEntity()) return false;
        var hit=new BlockHitResult(Vec3.atBottomCenterOf(pos),Direction.UP,pos.below(),false);
        // Use the actual offhand stack so normal placement checks, cancellation and consumption all apply.
        return dirt.useOn(new UseOnContext(p,InteractionHand.OFF_HAND,hit)).consumesAction()
            && level.getBlockState(pos).is(Blocks.DIRT);
    }
}
