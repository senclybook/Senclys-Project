package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class FxSounds {
    private static final DeferredRegister<SoundEvent> EVENTS = DeferredRegister.create(Registries.SOUND_EVENT, "sencly");
    public static final DeferredHolder<SoundEvent, SoundEvent> JAM = add("jam");
    public static final DeferredHolder<SoundEvent, SoundEvent> SCAN = add("scan");
    public static final DeferredHolder<SoundEvent, SoundEvent> JET = add("jet");
    public static final DeferredHolder<SoundEvent, SoundEvent> WIRE = add("wire");
    public static final DeferredHolder<SoundEvent, SoundEvent> PUMP = add("pump");
    public static final DeferredHolder<SoundEvent, SoundEvent> GENERATOR = add("generator");
    public static final DeferredHolder<SoundEvent, SoundEvent> ASSEMBLE = add("assemble");

    public static final DeferredHolder<SoundEvent, SoundEvent> CRUSHER_WORK = add("crusher_work");
    public static final DeferredHolder<SoundEvent, SoundEvent> MATRIX_WORK = add("matrix_work");
    public static final DeferredHolder<SoundEvent, SoundEvent> GENERATOR_WORK = add("generator_work");

    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_IGNITION = add("ship_ignition");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_PULSE = add("ship_pulse");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_WARP_CHARGE = add("ship_warp_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_WARP_BOOM = add("ship_warp_boom");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_REENTRY = add("ship_reentry");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIP_STOW = add("ship_stow");
    public static final DeferredHolder<SoundEvent, SoundEvent> LASER_BEAM = add("laser_beam");
    public static final DeferredHolder<SoundEvent, SoundEvent> MULTIBLOCK_FORM = add("multiblock_form");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_CLICK = add("ui_click");
    public static final DeferredHolder<SoundEvent, SoundEvent> TECH_COMPLETE = add("tech_complete");
    public static final DeferredHolder<SoundEvent, SoundEvent> ELEVATOR_HUM = add("elevator_hum");
    public static final DeferredHolder<SoundEvent, SoundEvent> SINGULARITY_PULSE = add("singularity_pulse");
    public static final DeferredHolder<SoundEvent, SoundEvent> STAR_REACTOR_HUM = add("star_reactor_hum");
    public static final DeferredHolder<SoundEvent, SoundEvent> MATRIX_SLOT = add("matrix_slot");
    public static final DeferredHolder<SoundEvent, SoundEvent> BELT_LOOP = add("belt_loop");

    private FxSounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> add(String name) {
        return EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath("sencly", name)));
    }

    public static void register(IEventBus bus) {
        EVENTS.register(bus);
    }

    /** Only local UI cues live here. Machine sounds are gated at their actual position by UtilityFeedback. */
    @EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
    public static final class Client {
        private static long nextClick,nextAlert,nextResearch,noticeUntil;
        private Client(){}

        private static void tone(SoundEvent sound,float pitch,float volume){
            var game=net.minecraft.client.Minecraft.getInstance();
            if(game.player!=null)game.getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound,pitch,volume));
        }

        // These menus synchronize quantities, not positions. Remember the machine the player actually opened.
        static BlockPos target(Class<? extends BlockEntity> type){
            var game=net.minecraft.client.Minecraft.getInstance();
            if(game.level==null || !(game.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK)return null;
            var pos=hit.getBlockPos();
            return game.level.hasChunkAt(pos)&&type.isInstance(game.level.getBlockEntity(pos))?pos:null;
        }

        // FactoryMute's saved data is server-only. On the client, use the synchronized switch on this machine.
        static boolean muted(BlockPos pos){
            var level=net.minecraft.client.Minecraft.getInstance().level;
            if(level==null||pos==null)return false;
            for(Direction face:Direction.values()){
                var adjacent=pos.relative(face);
                if(!level.hasChunkAt(adjacent))continue;
                var state=level.getBlockState(adjacent);
                if(state.is(FactoryMute.BUTTON.get()) && state.getValue(BlockStateProperties.FACING)==face
                        && state.getBlock().getStateDefinition().getProperty("muted") instanceof BooleanProperty off)
                    return state.getValue(off);
            }
            return false;
        }
        public static void click(){click(null);}
        public static void click(BlockPos pos){
            long now=net.minecraft.Util.getMillis();
            if(now<nextClick||muted(pos))return;
            nextClick=now+55;
            tone(UI_CLICK.get(),1f,.24f);
        }

        private static String key(Component text){
            return text.getContents() instanceof TranslatableContents tr?tr.getKey():"";
        }
        // Outpost announcements carry Sencly's wrapper and append the bearings as siblings.
        private static Component alert(Component text){
            String id=key(text);
            if(id.equals("outpost.sencly.alert.wave")||id.equals("outpost.sencly.alert.lost"))return text;
            if(!id.isEmpty()&&!id.equals("text.sencly.prefix"))return null;
            for(var part:text.getSiblings()){
                var found=alert(part);
                if(found!=null)return found;
            }
            return null;
        }
        private static Component tagged(Component text,int color){
            return Component.literal("◆ ").withColor(color&0xffffff).append(text.copy().withColor(color&0xffffff));
        }
        @SubscribeEvent public static void received(ClientChatReceivedEvent.System event){
            var game=net.minecraft.client.Minecraft.getInstance();
            if(game.player==null)return;
            Component message=event.getMessage();
            String id=key(message);
            long now=net.minecraft.Util.getMillis();
            // The recurring salvage compass can otherwise overwrite a result in the very same tick.
            if(event.isOverlay()&&now<noticeUntil&&(id.equals("text.sencly.wreck.track")||id.equals("text.sencly.wreck.near"))){
                event.setCanceled(true);
                return;
            }
            if(!event.isOverlay()&&(id.equals("text.sencly.prefix")||id.startsWith("outpost.sencly.alert."))){
                Component raid=alert(message);
                if(raid!=null){
                    // Keep the full multi-line report in chat. Only the countdown belongs over the hotbar.
                    game.gui.setOverlayMessage(tagged(raid.plainCopy(),ControlDeck.AMBER),false);
                    noticeUntil=now+1500;
                    if(now>=nextAlert){
                        nextAlert=now+2500;
                        tone(SoundEvents.NOTE_BLOCK_BELL.value(),.92f,.15f);
                        tone(SoundEvents.NOTE_BLOCK_HAT.value(),1.28f,.08f);
                    }
                    return;
                }
            }
            int color=switch(id){
                case "text.sencly.tech.paid","text.sencly.perk.done","infinite.sencly.done","message.sencly.queued_done" -> {
                    if(now>=nextResearch){
                        nextResearch=now+600;
                        tone(TECH_COMPLETE.get(),1f,.36f);
                    }
                    yield ControlDeck.TEAL;
                }
                case "blueprint.sencly.pasted","blueprint.sencly.starter_loaded","blueprint.sencly.captured","blueprint.sencly.rotated",
                    "blueprint.sencly.cleared","text.sencly.tech.start",
                    "build.sencly.completed","build.sencly.dismantled","message.sencly.audible" -> ControlDeck.TEAL;
                case "message.sencly.queue","message.sencly.muted","build.sencly.changed","build.sencly.target","build.sencly.point",
                    "blueprint.sencly.starter_locked","blueprint.sencly.starter_ore","blueprint.sencly.confirm_clear",
                    "blueprint.sencly.corner_a","blueprint.sencly.help","blueprint.sencly.nothing_to_place",
                    "blueprint.sencly.sneak_paste","text.sencly.tech.running","text.sencly.tech.repeat" -> ControlDeck.AMBER;
                case "build.sencly.rollback","build.sencly.claim","build.sencly.dismantle_busy","build.sencly.dismantle_empty",
                    "blueprint.sencly.invalid","blueprint.sencly.missing","blueprint.sencly.too_large","blueprint.sencly.too_many",
                    "blueprint.sencly.claim_blocked","blueprint.sencly.obstructed","blueprint.sencly.empty_capture",
                    "plant.sencly.order_rejected","plant.sencly.order_busy","plant.sencly.drain","plant.sencly.finish",
                    "text.sencly.tech.short","text.sencly.tech.required",
                    "text.sencly.tech.lab_first","text.sencly.tech.full","text.sencly.tech.prereq" -> ControlDeck.ROSE;
                default -> 0;
            };
            if(color==0)return;
            var notice=tagged(message,color);
            if(event.isOverlay()){
                noticeUntil=now+1500;
                event.setMessage(notice);
            }else if(game.font.width(notice)<=game.getWindow().getGuiScaledWidth()-16){
                noticeUntil=now+1500;
                event.setCanceled(true);
                game.gui.setOverlayMessage(notice,false);
            }else event.setMessage(notice);
        }
    }
}
