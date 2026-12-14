package plan.sencly;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.registries.DeferredItem;
import org.joml.Vector3f;

final class FieldKit {
    static final DeferredItem<Cell> CELL=Sencly.ITEMS.registerItem("power_cell",Cell::new);
    static final DeferredItem<Wrench> WRENCH=Sencly.ITEMS.registerItem("wrench",Wrench::new);
    static final DeferredItem<Visor> VISOR=Sencly.ITEMS.registerItem("visor",p->new Visor(p,64));
    static final DeferredItem<Visor> VISOR2=Sencly.ITEMS.registerItem("visor_mk2",p->new Visor(p,96));
    static final DeferredItem<Extractor> LASER=Sencly.ITEMS.registerItem("extractor",p->new Extractor(p,16,20,4000,100));
    static final DeferredItem<Extractor> LASER2=Sencly.ITEMS.registerItem("extractor_mk2",p->new Extractor(p,32,10,12000,80));

    static void register(IEventBus bus) {
        bus.addListener(FieldKit::capabilities);
    }
    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.EnergyStorage.ITEM,(stack,ctx)->new Battery(stack),LASER.get(),LASER2.get(),CELL.get());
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
        Sencly.tell(p,"外勤装备已签收。戴上目镜长按 F 勘探，手持开采器按住右键采矿。潜行右键用红石充电。");
    }
    static final class Wrench extends Item {
        Wrench(Properties p) { super(p.stacksTo(1)); }
        @Override public InteractionResult useOn(UseOnContext ctx) {
            var level=ctx.getLevel();
            var pos=ctx.getClickedPos();
            var player=ctx.getPlayer();
            if(player==null || !player.mayBuild() || !level.mayInteract(player,pos)) return InteractionResult.PASS;
            var state=level.getBlockState(pos);
            if(!(state.getBlock() instanceof MachineBlock)) return InteractionResult.PASS;
            if(!level.isClientSide) {
                var rot=player.isShiftKeyDown()?Rotation.COUNTERCLOCKWISE_90:Rotation.CLOCKWISE_90;
                level.setBlockAndUpdate(pos,state.rotate(level,pos,rot));
                if(level.getBlockEntity(pos) instanceof Machine m) {
                    String note=m instanceof Splitter?" · 侧口朝"+side(m.direction().getClockWise()):"";
                    player.displayClientMessage(Component.literal("§b出口朝"+m.side()+note),true);
                }
                level.playSound(null,pos,SoundEvents.COPPER_BULB_TURN_ON,SoundSource.BLOCKS,.55f,1.4f);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        private String side(net.minecraft.core.Direction d) {
            return switch(d) {case NORTH->"北";case SOUTH->"南";case EAST->"东";default->"西";};
        }
        @Override public void appendHoverText(ItemStack s,TooltipContext ctx,List<Component> out,TooltipFlag f) {
            out.add(Component.literal("右键机器或带子转动出口 · 潜行时反向旋转").withStyle(ChatFormatting.AQUA));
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
            out.add(Component.literal("右键佩戴 · 长按交换副手键（默认 F）扫描 "+radius+" 格").withStyle(ChatFormatting.AQUA));
            out.add(Component.literal(radius>64?"增强定位 · 显示矿点余量与坐标":"优先标记红石和铁矿 · 轻点仍可交换副手"));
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
            out.add(Component.literal("放入充电台补电 · 可重复充放"));
            out.add(Component.literal("副手持电池，主手持开采器潜行右键转移电量"));
        }
    }

    // The same stack data drives the FE capability, hotbar and extraction checks.
    record Battery(ItemStack stack) implements IEnergyStorage {
        @Override public int getMaxEnergyStored() { return stack.getItem() instanceof Extractor tool?tool.capacity:Cell.CAPACITY; }
        @Override public int getEnergyStored() {
            var data=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY);
            if(stack.getItem() instanceof Cell) return Math.clamp(data.copyTag().getInt("stored"),0,Cell.CAPACITY);
            return getMaxEnergyStored()-Math.clamp(data.copyTag().getInt("spent"),0,getMaxEnergyStored());
        }
        private void set(int value) {
            CustomData.update(DataComponents.CUSTOM_DATA,stack,n->{
                if(stack.getItem() instanceof Cell) {
                    if(value==0) n.remove("stored"); else n.putInt("stored",value);
                    return;
                }
                int spent=getMaxEnergyStored()-value;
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
        final int range,period,capacity,cost;
        final DustParticleOptions beam;
        Extractor(Properties props,int range,int period,int capacity,int cost) {
            super(props.stacksTo(1));
            this.range=range; this.period=period; this.capacity=capacity; this.cost=cost;
            beam=new DustParticleOptions(range>16?new Vector3f(1,.52f,.11f):new Vector3f(.08f,1,.96f),.28f);
        }
        @Override public boolean isBarVisible(ItemStack s) { return true; }
        @Override public int getBarWidth(ItemStack s) { return Math.round(13f*new Battery(s).getEnergyStored()/capacity); }
        @Override public int getBarColor(ItemStack s) { return new Battery(s).getEnergyStored()<cost?0xff6834:0x20e2db; }
        @Override public void appendHoverText(ItemStack s,TooltipContext ctx,List<Component> out,TooltipFlag f) {
            out.add(Component.literal(new Battery(s).getEnergyStored()+" / "+capacity+" FE · 每次 "+cost+" FE").withStyle(ChatFormatting.AQUA));
            out.add(Component.literal("按住右键开采 · "+range+" 格 · 每秒 "+20/period+" 次"));
            out.add(Component.literal("潜行右键优先用副手电池 · 无电池时 1 红石补 2,000 FE"));
            out.add(Component.literal("露天矿直接入包 · 普通矿石原地掉落"));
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
                    if(power.getEnergyStored()==capacity) note(p,"电量已满");
                    else if(p.getOffhandItem().is(CELL.get())) {
                        var source=new Battery(p.getOffhandItem());
                        int moved=source.extractEnergy(capacity-power.getEnergyStored(),false);
                        if(moved==0) note(p,"副手电池已耗尽 · 放入充电台补电");
                        else {
                            power.receiveEnergy(moved,false);
                            note(p,"转入 "+moved+" FE · 电池剩余 "+source.getEnergyStored()+" FE");
                            p.getCooldowns().addCooldown(this,10);
                        }
                    }
                    else if(slot<0 && !p.isCreative()) note(p,"背包中需要 1 份红石粉");
                    else {
                        if(!p.isCreative()) p.getInventory().removeItem(slot,1);
                        int gained=power.receiveEnergy(2000,false);
                        note(p,"充电 +"+gained+" FE · "+power.getEnergyStored()+" / "+capacity);
                        p.getCooldowns().addCooldown(this,10);
                    }
                }
                return InteractionResultHolder.sidedSuccess(stack,l.isClientSide);
            }
            if(!p.mayBuild() || power.getEnergyStored()<cost) {
                if(!l.isClientSide) note(p,p.mayBuild()?"电量不足 · 潜行右键用红石充电":"当前模式无法开采");
                return InteractionResultHolder.fail(stack);
            }
            p.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }
        private static void note(Player p,String text) {
            p.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.AQUA),true);
        }
        @Override public boolean isCorrectToolForDrops(ItemStack stack,BlockState state) {
            return state.is(Tags.Blocks.ORES) && state.is(BlockTags.MINEABLE_WITH_PICKAXE) &&
                !state.is(range>16?BlockTags.INCORRECT_FOR_DIAMOND_TOOL:BlockTags.INCORRECT_FOR_IRON_TOOL);
        }
        @Override public void onUseTick(Level level,LivingEntity user,ItemStack stack,int left) {
            if(!(user instanceof Player p) || !p.mayBuild() || p.isSpectator() || p.getMainHandItem()!=stack) return;
            int elapsed=getUseDuration(stack,p)-left;
            var hit=p.pick(range,0,false);
            if(!(hit instanceof BlockHitResult block) || hit.getType()!=HitResult.Type.BLOCK) {
                if(!level.isClientSide && elapsed%20==0) note(p,"将准星对准 "+range+" 格内的矿点");
                return;
            }
            BlockPos at=block.getBlockPos();
            if(!level.hasChunkAt(at)) return;
            var state=level.getBlockState(at);
            if(!(state.getBlock() instanceof Industry.Deposit) && !isCorrectToolForDrops(stack,state)) {
                if(!level.isClientSide && elapsed%20==0) note(p,"视线受阻 · 只能开采矿物");
                return;
            }
            if(level.isClientSide) {
                var lateral=p.getLookAngle().cross(new Vec3(0,1,0)).normalize()
                    .scale(p.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT?.23:-.23);
                var start=p.getEyePosition().add(p.getLookAngle().scale(.65)).add(lateral).add(0,-.19,0);
                var delta=hit.getLocation().subtract(start);
                int steps=(int)(delta.length()*3)+1;
                for(int i=0;i<=steps;i++) {
                    var point=start.add(delta.scale((i+level.random.nextDouble())/(steps+1)));
                    level.addParticle(beam,point.x,point.y,point.z,0,0,0);
                }
                return;
            }
            if(elapsed%period!=0 || !(p instanceof ServerPlayer server)) return;
            var battery=new Battery(stack);
            if(battery.getEnergyStored()<cost || !level.mayInteract(p,at) ||
                    !level.getWorldBorder().isWithinBounds(at)) { p.stopUsingItem(); return; }
            if(state.getBlock() instanceof Industry.Deposit deposit) {
                if(!(level.getBlockEntity(at) instanceof OreCell cell) ||
                        !cell.take(Production.get(level),level.getGameTime())) {
                    note(p,"矿点已枯竭"); p.stopUsingItem(); return;
                }
                Sencly.give(server,new ItemStack(deposit.material));
            } else if(level.getBlockEntity(at)!=null || state.getDestroySpeed(level,at)<0 ||
                    !server.gameMode.destroyBlock(at)) {
                p.stopUsingItem(); return;
            }
            battery.spend(cost);
            level.playSound(null,at,SoundEvents.AMETHYST_BLOCK_HIT,SoundSource.BLOCKS,.5f,1.55f);
            note(p,"采集完成 · "+battery.getEnergyStored()+" / "+capacity+" FE");
            if(battery.getEnergyStored()<cost) p.stopUsingItem();
        }
    }
}
