package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.registries.DeferredItem;

final class FieldKit {
    static final DeferredItem<Cell> CELL=Sencly.ITEMS.registerItem("power_cell",Cell::new);
    static final DeferredItem<Wrench> WRENCH=Sencly.ITEMS.registerItem("wrench",Wrench::new);
    static final DeferredItem<Visor> VISOR=Sencly.ITEMS.registerItem("visor",p->new Visor(p,64));
    static final DeferredItem<Visor> VISOR2=Sencly.ITEMS.registerItem("visor_mk2",p->new Visor(p,96));
    static final DeferredItem<Extractor> LASER=Sencly.ITEMS.registerItem("extractor",p->new Extractor(p,16,20,4000,100,1));
    static final DeferredItem<Extractor> LASER2=Sencly.ITEMS.registerItem("extractor_mk2",p->new Extractor(p,32,10,12000,80,3));

    static final DeferredItem<Extractor> LASER3=Sencly.ITEMS.registerItem("extractor_mk3",p->new Extractor(p,48,5,32000,60,5));

    static void register(IEventBus bus) {
        bus.addListener(FieldKit::capabilities);
        bus.addListener(LaserWork::register);
    }
    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.EnergyStorage.ITEM,(stack,ctx)->new Battery(stack),LASER.get(),LASER2.get(),LASER3.get(),CELL.get());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,Industry.MACHINE.get(),
            (machine,side)->machine instanceof Dock dock?dock:null);
    }
    static void issue(ServerPlayer p) {
        var visor=new ItemStack(VISOR.get());
        if(p.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) p.setItemSlot(EquipmentSlot.HEAD,visor);
        else Sencly.give(p,visor);
        Sencly.give(p,new ItemStack(WRENCH.get()));
        Sencly.give(p,new ItemStack(LASER.get()));
        Sencly.give(p,new ItemStack(Items.REDSTONE,2));
    }
    static final class Wrench extends Item {
        Wrench(Properties p) { super(p.stacksTo(1)); }

        @Override public InteractionResult useOn(UseOnContext ctx) {
            var level=ctx.getLevel();
            var pos=ctx.getClickedPos();
            var player=ctx.getPlayer();
            if(player==null || !player.mayBuild() || !level.mayInteract(player,pos)) return InteractionResult.PASS;
            var state=level.getBlockState(pos);
            var block=state.getBlock();

            if(player.isShiftKeyDown()) {
                if(block instanceof MachineBlock || block instanceof PowerGrid.Cable || block instanceof LiquidPipes.Pipe) {
                    if(!level.isClientSide) {
                        if(!(player instanceof ServerPlayer sp)
                                || !plan.sencly.multiblock.MultiblockHost.editAllowed(sp,pos))
                            return InteractionResult.FAIL;
                        if(block instanceof MachineBlock && level.getBlockEntity(pos) instanceof Machine m) {
                            if(!m.cargo.isEmpty()) {
                                Sencly.give(sp,m.cargo.copy());
                                m.cargo=ItemStack.EMPTY;
                            }
                            if(!m.head.isEmpty()) {
                                Sencly.give(sp,m.head.copy());
                                m.head=ItemStack.EMPTY;
                            }
                            if(m instanceof Assembler asm) {
                                for(int i=0;i<Assembler.SLOTS;i++) {
                                    var slot=asm.input.get(i);
                                    if(!slot.isEmpty()) {
                                        Sencly.give(sp,slot.copy());
                                        asm.input.set(i,ItemStack.EMPTY);
                                    }
                                }
                            }
                        }
                        if(!level.removeBlock(pos,false)) return InteractionResult.FAIL;
                        if(block instanceof PowerGrid.Cable) GridRouter.invalidate(sp.serverLevel(),pos);
                        if(!sp.isCreative()) Sencly.give(sp,new ItemStack(block));
                        level.playSound(null,pos,SoundEvents.ITEM_PICKUP,SoundSource.PLAYERS,0.45f,1.2f);
                        level.playSound(null,pos,SoundEvents.COPPER_BULB_TURN_OFF,SoundSource.BLOCKS,0.55f,1.3f);
                        sp.displayClientMessage(Component.translatable("wrench.sencly.picked",block.getName())
                            .withStyle(ChatFormatting.AQUA),true);
                    }
                    return InteractionResult.sidedSuccess(level.isClientSide);
                }
                return InteractionResult.PASS;
            }

            if(!(block instanceof MachineBlock mb)) return InteractionResult.PASS;
            var face=ctx.getClickedFace();
            var cell=WrenchGrid.cell(face,pos,ctx.getClickLocation(),WrenchGrid.height(state));
            if(mb.belt && face==Direction.UP && cell.x()==1 && cell.y()==1) {
                if(!level.isClientSide) {
                    if(!(player instanceof ServerPlayer sp)
                            || !plan.sencly.multiblock.MultiblockHost.editAllowed(sp,pos))
                        return InteractionResult.FAIL;
                    if(level.getBlockEntity(pos) instanceof Machine m && m.belt) {
                        m.extract=!m.extract;
                        m.sync();
                        level.playSound(null,pos,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,0.55f,m.extract ? 1.25f : 0.85f);
                        sp.displayClientMessage(Component.translatable(
                            m.extract ? "wrench.sencly.extract_on" : "wrench.sencly.extract_off"
                        ).withStyle(m.extract ? ChatFormatting.AQUA : ChatFormatting.GRAY),true);
                    }
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            var choice=WrenchGrid.target(face,cell);
            if(choice==null) return InteractionResult.FAIL;
            if(!level.isClientSide && choice!=state.getValue(MachineBlock.FACING)) {
                if(!(player instanceof ServerPlayer p)||!plan.sencly.multiblock.MultiblockHost.editAllowed(p,pos)
                        ||!level.setBlockAndUpdate(pos,state.setValue(MachineBlock.FACING,choice)))return InteractionResult.FAIL;
                plan.sencly.research.Research.record(p.serverLevel(),plan.sencly.research.Research.teamId(p),"rerouted");
                level.playSound(null,pos,SoundEvents.COPPER_BULB_TURN_ON,SoundSource.BLOCKS,.55f,1.4f);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override public void appendHoverText(ItemStack s,TooltipContext ctx,List<Component> out,TooltipFlag f) {
            ItemHints.append(out, "wrench");
        }
    }
    static final class Visor extends Item implements Equipable {
        final int radius;
        Visor(Properties p,int radius) { super(p.stacksTo(1)); this.radius=radius; }
        @Override public EquipmentSlot getEquipmentSlot() { return EquipmentSlot.HEAD; }
        @Override public InteractionResultHolder<ItemStack> use(Level l,Player p,InteractionHand hand) {
            return swapWithEquipmentSlot(this,l,p,hand);
        }
        @Override public void appendHoverText(ItemStack s,TooltipContext ctx,List<Component> out,TooltipFlag f) {
            ItemHints.append(out, radius > 64 ? "visor_mk2" : "visor", radius);
        }
    }

    static final class Cell extends Item {
        static final int CAPACITY=8000;
        Cell(Properties p) { super(p.stacksTo(1)); }
        @Override public boolean isBarVisible(ItemStack s) { return true; }
        @Override public int getBarWidth(ItemStack s) { return Math.round(13f*new Battery(s).getEnergyStored()/CAPACITY); }
        @Override public int getBarColor(ItemStack s) { return 0x24f6dd; }
        @Override public void appendHoverText(ItemStack s,TooltipContext ctx,List<Component> out,TooltipFlag f) {
            out.add(Component.literal(new Battery(s).getEnergyStored()+" / "+CAPACITY+" FE").withStyle(ChatFormatting.AQUA));
            ItemHints.append(out, "power_cell");
        }
    }

    // The same stack data drives the FE capability, hotbar and extraction checks.
    record Battery(ItemStack stack) implements IEnergyStorage {
        @Override public int getMaxEnergyStored() { return stack.getItem() instanceof Extractor tool ? tool.capacity : stack.getItem() instanceof Jetpack ? Jetpack.CAPACITY : stack.is(WorkshopGear.VECTOR_JETPACK.get()) ? WorkshopGear.VECTOR_CAPACITY : stack.is(WorkshopGear.CHEST.get()) ? WorkshopGear.RIG_CAPACITY : Cell.CAPACITY; }
        @Override public int getEnergyStored() {
            var data=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY);
            if(stack.getItem() instanceof Cell) return Math.clamp(data.copyTag().getInt("stored"),0,Cell.CAPACITY);
            return getMaxEnergyStored()-Math.clamp(data.copyTag().getInt("spent"),0,getMaxEnergyStored());
        }
        void set(int value) {
            final int clamped=Math.clamp(value,0,getMaxEnergyStored());
            CustomData.update(DataComponents.CUSTOM_DATA,stack,n->{
                if(stack.getItem() instanceof Cell) {
                    if(clamped==0) n.remove("stored"); else n.putInt("stored",clamped);
                    return;
                }
                int spent=getMaxEnergyStored()-clamped;
                if(spent==0) n.remove("spent"); else n.putInt("spent",spent);
            });
        }
        @Override public int receiveEnergy(int max,boolean simulate) {
            int old=getEnergyStored(), gain=Math.clamp(max,0,getMaxEnergyStored()-old);
            if(!simulate && gain>0) set(old+gain);
            return gain;
        }
        boolean spend(int cost) {
            int old=getEnergyStored();
            if(cost<=0 || old<cost) return false;
            set(old-cost);
            return true;
        }
        @Override public int extractEnergy(int max,boolean simulate) {
            if(!canExtract()) return 0;
            int amount=Math.clamp(max,0,getEnergyStored());
            if(!simulate && amount>0) spend(amount);
            return amount;
        }
        @Override public boolean canReceive() { return true; }
        @Override public boolean canExtract() { return stack.getItem() instanceof Cell; }
    }
    static final class Extractor extends Item {
        final int range,period,capacity,cost,width;
        Extractor(Properties props,int range,int period,int capacity,int cost,int width) {
            super(props.durability(range*40+1));
            this.range=range; this.period=period; this.capacity=capacity; this.cost=cost; this.width=width;
        }
        @Override public boolean isBarVisible(ItemStack s) { return true; }
        @Override public int getBarWidth(ItemStack s) { return Math.round(13f*new Battery(s).getEnergyStored()/capacity); }
        @Override public int getBarColor(ItemStack s) { return new Battery(s).getEnergyStored()<cost?0xff6834:0x20e2db; }
        @Override public void appendHoverText(ItemStack s,TooltipContext ctx,List<Component> out,TooltipFlag f) {
            out.add(Component.translatable("gear.sencly.charge",new Battery(s).getEnergyStored(),capacity,cost).withStyle(ChatFormatting.AQUA));
            WorkshopGear.condition(s,out);
            ItemHints.append(out, width==5 ? "extractor_mk3" : width==3 ? "extractor_mk2" : "extractor", range, 20 / period);
            if(width>1) {
                out.add(tr("laser.setting",LaserWork.mode(s).label(width),Component.keybind("key.sencly.extractor_mode")).withStyle(ChatFormatting.GOLD));
                out.add(tr("laser.controls").withStyle(ChatFormatting.GRAY));
                if(width==5) out.add(tr("laser.grade_help").withStyle(ChatFormatting.GRAY));
            }
        }
        @Override public int getUseDuration(ItemStack stack,LivingEntity user) { return 72000; }
        @Override public InteractionResult useOn(UseOnContext c) {
            if(c.getPlayer()==null) return InteractionResult.PASS;
            return use(c.getLevel(),c.getPlayer(),c.getHand()).getResult();
        }
        @Override public InteractionResultHolder<ItemStack> use(Level l,Player p,InteractionHand hand) {
            var stack=p.getItemInHand(hand);
            if(hand!=InteractionHand.MAIN_HAND || p.isSpectator()) return InteractionResultHolder.pass(stack);
            Battery power=new Battery(stack);
            if(p.isShiftKeyDown()) {
                if(!l.isClientSide) {
                    int slot=p.getInventory().findSlotMatchingItem(new ItemStack(Items.REDSTONE));
                    if(power.getEnergyStored()==capacity) note(p,"full");
                    else {
                        ItemStack cellStack = ItemStack.EMPTY;
                        boolean anyCell = false;
                        if(p.getOffhandItem().is(CELL.get())) {
                            anyCell = true;
                            if(new Battery(p.getOffhandItem()).getEnergyStored() > 0) cellStack = p.getOffhandItem();
                        }
                        if(cellStack.isEmpty()) {
                            for(ItemStack inv : p.getInventory().items) {
                                if(!inv.is(CELL.get())) continue;
                                anyCell = true;
                                if(new Battery(inv).getEnergyStored() > 0) { cellStack = inv; break; }
                            }
                        }
                        if(!cellStack.isEmpty()) {
                            var source=new Battery(cellStack);
                            int moved=source.extractEnergy(capacity-power.getEnergyStored(),false);
                            power.receiveEnergy(moved,false);
                            if(p instanceof ServerPlayer sp)
                                plan.sencly.research.Research.record(sp.serverLevel(),plan.sencly.research.Research.teamId(sp),"field_charge");
                            note(p,"transfer",moved,source.getEnergyStored());
                            p.getCooldowns().addCooldown(this,10);
                        } else if(slot>=0 || p.isCreative()) {
                            if(!p.isCreative()) p.getInventory().removeItem(slot,1);
                            int gained=power.receiveEnergy(2000,false);
                            note(p,"charge",gained,power.getEnergyStored(),capacity);
                            p.getCooldowns().addCooldown(this,10);
                        } else {
                            note(p, anyCell ? "empty" : "redstone");
                        }
                    }
                }
                return InteractionResultHolder.sidedSuccess(stack,l.isClientSide);
            }
            if(WorkshopGear.wornOut(stack)) {
                if(!l.isClientSide)p.displayClientMessage(Component.translatable("gear.sencly.worn"),true);
                return InteractionResultHolder.fail(stack);
            }
            if(!p.mayBuild() || power.getEnergyStored()<cost) {
                if(!l.isClientSide) note(p,p.mayBuild()?"low":"mode");
                return InteractionResultHolder.fail(stack);
            }
            if(LaserWork.mode(stack)!=LaserWork.Mode.POINT && p instanceof ServerPlayer server
                    && !LaserWork.begin(server,this,stack)) return InteractionResultHolder.fail(stack);
            p.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }
        @Override public void releaseUsing(ItemStack stack,Level level,LivingEntity user,int left) {
            if(user instanceof ServerPlayer p && LaserWork.mode(stack)!=LaserWork.Mode.POINT)
                LaserWork.release(p,this,stack,getUseDuration(stack,user)-left);
        }
        static void note(Player p,String key,Object... args) {
            p.displayClientMessage(tr("laser."+key,args).withStyle(ChatFormatting.AQUA),true);
        }
        @Override public boolean canAttackBlock(BlockState state,Level level,BlockPos pos,Player p) {
            // The area head is a powered tool. Ordinary left clicks cannot use its extra harvest rules.
            return LaserWork.mode(p.getMainHandItem())==LaserWork.Mode.POINT || p.isUsingItem();
        }
        @Override public boolean isCorrectToolForDrops(ItemStack stack,BlockState state) {
            return canMineOre(state) || (LaserWork.mode(stack)!=LaserWork.Mode.POINT
                && state.is(LaserPlot.TERRAIN) && !state.is(BlockTags.INCORRECT_FOR_DIAMOND_TOOL));
        }
        boolean canMineOre(BlockState state) {
            return state.is(Tags.Blocks.ORES) && state.is(BlockTags.MINEABLE_WITH_PICKAXE) &&
                !state.is(width>1?BlockTags.INCORRECT_FOR_DIAMOND_TOOL:BlockTags.INCORRECT_FOR_IRON_TOOL);
        }
        @Override public void onUseTick(Level level,LivingEntity user,ItemStack stack,int left) {
            if(level.isClientSide || !(user instanceof Player p) || !p.mayBuild() || p.isSpectator() || p.getMainHandItem()!=stack) return;
            if(LaserWork.mode(stack)!=LaserWork.Mode.POINT) return;
            int elapsed=getUseDuration(stack,p)-left;
            var hit=p.pick(range,0,false);
            if(!(hit instanceof BlockHitResult block) || hit.getType()!=HitResult.Type.BLOCK) {
                if(elapsed%20==0) note(p,"aim",range);
                return;
            }
            BlockPos at=block.getBlockPos();
            if(!level.hasChunkAt(at)) return;
            var state=level.getBlockState(at);
            if(!(state.getBlock() instanceof Industry.Deposit) && !canMineOre(state)) {
                if(elapsed%20==0) note(p,"blocked");
                return;
            }
            if(elapsed%period!=0 || !(p instanceof ServerPlayer server)) return;
            var battery=new Battery(stack);
            if(WorkshopGear.wornOut(stack)||battery.getEnergyStored()<cost ||
                    !plan.sencly.multiblock.MultiblockHost.editAllowed(server,at)) { p.stopUsingItem(); return; }
            if(state.getBlock() instanceof Industry.Deposit deposit) {
                Item material=deposit.material();
                if(material==Items.AIR) {
                    note(p,"unknown"); p.stopUsingItem(); return;
                }
                if(!(level.getBlockEntity(at) instanceof OreCell cell) ||
                        !cell.take(Production.get(level),level.getGameTime())) {
                    note(p,"depleted"); p.stopUsingItem(); return;
                }
                var result=SampleOrigin.harvest(server.serverLevel(),cell,new ItemStack(material));
                Sencly.give(server,result);
                plan.sencly.research.Research.record(server.serverLevel(),plan.sencly.research.Research.teamId(server),"laser_mining");
            } else if(level.getBlockEntity(at)!=null || state.getDestroySpeed(level,at)<0 ||
                    !server.gameMode.destroyBlock(at)) {
                p.stopUsingItem(); return;
            }
            battery.spend(cost);
            WorkshopGear.wear(stack,p);
            // Single ore blocks may be gone by the time the client renders the first tick.
            // Keep the confirmed hit on the original face, not the next block behind it.
            if (!(state.getBlock() instanceof Industry.Deposit) && !block.isInside()) {
                var face=block.getLocation().relative(block.getDirection(),.045);
                server.serverLevel().sendParticles(server,
                    new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,state),
                    false,face.x,face.y,face.z,5,.018,.018,.018,.065);
            }
            if(!FactoryMute.muted(level,at))
                level.playSound(null,at,FxSounds.LASER_BEAM.get(),SoundSource.BLOCKS,.28f,1.22f);
            note(p,"done",battery.getEnergyStored(),capacity);
            if(battery.getEnergyStored()<cost||WorkshopGear.wornOut(stack)) p.stopUsingItem();
        }
    }
}
