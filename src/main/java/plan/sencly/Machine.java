package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.ItemHandlerHelper;

class Machine extends BlockEntity {
    static final int PER_COAL=8, STEP=5, CAPACITY=64;
    final boolean belt;
    final int rate;
    final MotorBuffer drive;
    java.util.UUID operator;
    final BeltFlow.State flow;
    private boolean legacyDrive;
    private java.util.Set<String> logged;
    void milestone(String key){
        if(operator==null||!(level instanceof ServerLevel w))return;
        if(logged==null)logged=new java.util.HashSet<>();
        if(!logged.contains(key)&&plan.sencly.research.Research.record(w,operator,key))logged.add(key);
    }
    boolean delivered(boolean moved){
        if(moved&&belt){
            milestone("belt_delivery");
            if(rate==8)milestone("timed_delivery");
            if(rate==16)milestone("maglev_delivery");
        }
        return moved;
    }
    private final String product;
    private boolean permitted=true;
    private long lastCheck=Long.MIN_VALUE;
    boolean authorized() {
        if(!(level instanceof ServerLevel server)) return false;
        if (plan.sencly.research.ProcessAccess.minimum(product).isEmpty()) return true;
        long now=level.getGameTime();
        if(lastCheck==Long.MIN_VALUE || lastCheck+20<=now) {
            permitted=plan.sencly.research.ProcessAccess.allowed(server,operator,product,"");
            lastCheck=now;
        }
        return permitted;
    }
    void bind(net.minecraft.server.level.ServerPlayer player) {
        if(operator==null&&!player.isSpectator()&&player.mayBuild()) {
            operator=plan.sencly.research.Research.teamId(player);
            lastCheck=Long.MIN_VALUE;
            setChanged();
        }
    }
    /** A small storage interface for electric drill heads. */
    final class MotorBuffer extends net.neoforged.neoforge.energy.EnergyStorage {
        MotorBuffer(){super(16000,256,0);}
        @Override public int receiveEnergy(int max,boolean simulate){
            if(isRemoved()||max<=0)return 0;
            int accepted=super.receiveEnergy(max,simulate);
            if(accepted>0&&!simulate)setChanged();
            return accepted;
        }
        void restore(int amount){energy=Math.clamp(amount,0,capacity);}
        void draw(int amount){energy-=amount;}
    }
    int charge,progress;
    long lastStep=Long.MIN_VALUE;
    Direction entry=Direction.NORTH;
    // Belts have two half-block slots. On a miner cargo is the output buffer.
    ItemStack cargo=ItemStack.EMPTY,head=ItemStack.EMPTY;
    boolean blocked,extract;
    BeltMotion motion;

    static Machine create(BlockPos pos,BlockState state) {
        if(state.is(Industry.PACKER.get())||state.is(Industry.UNPACKER.get()))return new BundleStation(pos,state);
        if(state.is(Industry.DOCK.get())) return new Dock(pos,state);
        if(state.is(Industry.ASSEMBLER.get())) return new Assembler(pos,state);
        if(state.is(Industry.SMELTER.get())||state.is(Industry.CRUSHER.get())) return new Smelter(pos,state);
        if(state.is(Industry.SORTER.get())) return new Sorter(pos,state);
        if(state.is(Industry.SPLITTER.get())) return new Splitter(pos,state);
        if(state.is(Industry.PRIORITY_SPLITTER.get())) return new PrioritySplitter(pos,state);
        if(state.is(Industry.REFINER.get())) return new Refiner(pos,state);
        return new Machine(pos,state);
    }

    Machine(BlockPos pos,BlockState state) {
        super(Industry.MACHINE.get(),pos,state);
        belt=state.getBlock() instanceof MachineBlock track && track.belt;
        flow=belt?new BeltFlow.State():null;
        rate=state.is(Industry.TIMING.get()) ? 8 :
            state.is(Industry.MAGLEV.get())||state.is(Industry.PACKER.get())||state.is(Industry.UNPACKER.get())
            ||state.is(Industry.SPLITTER.get())||state.is(Industry.PRIORITY_SPLITTER.get())||state.is(Industry.SORTER.get()) ? 16 : 4;
        product=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        drive=state.is(Industry.MINER.get())||state.is(Industry.MINER2.get())||state.is(Industry.MINER3.get())?new MotorBuffer():null;
    }
    @Override public void onLoad(){super.onLoad();if(belt)BeltFlow.attach(this);}
    @Override public void onChunkUnloaded(){if(belt)BeltFlow.detach(this);super.onChunkUnloaded();}
    @Override public void setRemoved(){if(belt)BeltFlow.detach(this);super.setRemoved();}
    @Override public void setBlockState(BlockState state){
        var old=getBlockState();super.setBlockState(state);
        if(belt&&old!=state)BeltFlow.attach(this);
    }
    Direction direction() { return getBlockState().getValue(MachineBlock.FACING); }
    Component side() {return tr("dir."+direction().getName());}
    int drawPerItem(){
        return getBlockState().is(Industry.MINER.get())?120:getBlockState().is(Industry.MINER2.get())?160:240;
    }
    Component powerStatus(Production rules) {
        if (drive==null) return Component.empty();
        boolean assisted=getBlockState().is(Industry.MINER.get())||legacyDrive;
        if(assisted && !rules.fuel() && (getBlockState().is(Industry.MINER.get()) || drive.getEnergyStored()<drawPerItem()))
            return tr("mine.free");
        var text=tr("mine.fe",drive.getEnergyStored(),drawPerItem());
        return assisted && rules.fuel()?text.append(" · ").append(tr("mine.fuel",charge)):text;
    }
    OreCell ore() {
        return level.getBlockEntity(worldPosition.below()) instanceof OreCell ore ? ore:null;
    }

    void tick() {
        long time=level.getGameTime();
        if(!TransportClock.due(time,rate) || !authorized()) return;
        if(belt) {
            advance(time);
            // A neighbour may already have advanced this belt. Pull only on its own scheduled tick.
            if(extract && cargo.isEmpty()) pull();
            return;
        }
        if(lastStep==time) return;
        lastStep=time;
        process(time);
    }

    void process(long time) {
        var rules=Production.get(level);
        progress+=STEP;
        boolean changed=false;
        boolean outputPending=!cargo.isEmpty();
        if(outputPending && push(cargo,time)) { cargo.shrink(1); changed=true; }
        if(progress>=period(rules)) {
            progress=0;
            if(mine(rules,time)) changed=true;
        }
        // A newly produced item can enter the first free slot immediately.
        if(!outputPending && !cargo.isEmpty() && push(cargo,time)) { cargo.shrink(1); changed=true; }
        if(changed) sync();
    }

    int period(Production rules) {
        if(getBlockState().is(Industry.MINER3.get()))return Math.max(STEP,rules.period()/4);
        return getBlockState().is(Industry.MINER2.get()) ? Math.max(STEP,rules.period()/2) : rules.period();
    }
    String speed(Production rules) { return period(rules)==40?"0.5":String.valueOf(20/period(rules)); }

    static boolean isFuel(ItemStack stack) { return stack.is(Items.COAL)||stack.is(Items.CHARCOAL); }
    static boolean mayUseWarehouse(Warehouse.Stock stock,java.util.UUID team) {
        var owner=stock.owner();
        return owner==null || owner.equals(team);
    }
    void refuel() {
        if(takeFuel()) charge=PER_COAL;
    }
    boolean takeFuel() {
        var above=worldPosition.above();
        if(level.getBlockEntity(above) instanceof Warehouse.Stock stock && !mayUseWarehouse(stock,operator)) return false;
        var source=level.getCapability(Capabilities.ItemHandler.BLOCK,above,Direction.DOWN);
        if(source==null) return false;
        for(int i=0;i<source.getSlots();i++) {
            if(isFuel(source.getStackInSlot(i)) && isFuel(source.extractItem(i,1,false))) return true;
        }
        return false;
    }

    boolean mine(Production rules,long time) {
        if(cargo.getCount()>=CAPACITY) return false;
        OreCell cell=ore();
        if(cell==null || cell.left(rules,time)==0) return false;
        var material=((Industry.Deposit)cell.getBlockState().getBlock()).material();
        if(material==Items.AIR) return false;
        ItemStack harvested=new ItemStack(material);
        if(level instanceof ServerLevel server)harvested=SampleOrigin.harvest(server,cell,harvested);
        if(!cargo.isEmpty()&&!ItemStack.isSameItemSameComponents(cargo,harvested)) return false;
        boolean starter=getBlockState().is(Industry.MINER.get());
        int draw=drawPerItem();
        boolean electric=drive!=null && drive.getEnergyStored()>=draw && (!starter||rules.fuel());
        if(!electric && !starter && !legacyDrive)return false;
        if(!electric && rules.fuel()) {
            if(charge==0) refuel();
            if(charge==0) return false;
        }
        if(!cell.take(rules,time)) return false;
        if(electric) drive.draw(draw);
        else if(rules.fuel()) charge--;
        int gain=1;
        if(level instanceof ServerLevel server){
            int infLvl=plan.sencly.research.Research.infiniteLevel(server,operator,plan.sencly.research.InfiniteTech.Track.MINING_YIELD);
            if(infLvl>0) gain+=plan.sencly.research.InfiniteTech.Track.MINING_YIELD.extraYield(infLvl,server.random.nextInt(100));
            gain=Math.min(gain,CAPACITY-cargo.getCount());
            milestone("ore_produced");
            if(material==Items.RAW_IRON)milestone("mine_iron");
            if(material==Items.RAW_COPPER)milestone("mine_copper");
            if(electric)milestone(getBlockState().is(Industry.MINER3.get())?"field_drill":"electric_drill");
            FreightOrders.mine(server,operator,worldPosition,harvested,gain);
            FactoryTelemetry.produced(server,operator,harvested.getItem(),gain);
        }
        if(cargo.isEmpty()) cargo=harvested.copyWithCount(gain); else cargo.grow(gain);
        MachineFx.DRILL.pulse(level,worldPosition,direction(),true);
        return true;
    }

    private Machine downstream() {
        BlockPos pos=worldPosition.relative(direction());
        if(!level.hasChunkAt(pos) || !((ServerLevel)level).shouldTickBlocksAt(ChunkPos.asLong(pos))) return null;
        return level.getBlockEntity(pos) instanceof Machine next && next.belt ? next:null;
    }

    // Resolve occupied downstream slots first, exactly once per pulse. Iterative even for very long lines.
    private void advance(long time) {
        if(lastStep==time || flow.sleeping || !TransportClock.due(time,rate) || !authorized()) return;
        if(cargo.isEmpty() && head.isEmpty()) { lastStep=time; return; }
        ArrayDeque<Machine> run=new ArrayDeque<>();
        Machine here=this;
        while(here!=null && here.lastStep!=time && !here.flow.sleeping && TransportClock.due(time,here.rate) && here.authorized()) {
            here.lastStep=time;
            run.push(here);
            here=here.head.isEmpty()?null:here.downstream();
        }
        while(!run.isEmpty()) {
            Machine m=run.pop();
            boolean oldBlocked=m.blocked;
            m.blocked=!m.head.isEmpty() && !BeltFlow.forward(m,time);
            if(!m.blocked) {
                if(m.head.isEmpty() && m.cargo.isEmpty() && !oldBlocked) continue;
                m.head=m.cargo;
                m.cargo=ItemStack.EMPTY;
                m.sync();
            } else if(!oldBlocked) m.sync();
        }
    }

    boolean push(ItemStack item,long time) {
        return push(item,time,direction());
    }

    boolean push(ItemStack item,long time,Direction out) {
        BlockPos to=worldPosition.relative(out);
        if(!level.hasChunkAt(to)) return false;
        var target=level.getBlockEntity(to);
        if(target instanceof Machine next) {
            if(!((ServerLevel)level).shouldTickBlocksAt(ChunkPos.asLong(to))) return false;
            if(!next.authorized()) return false;
            if(next instanceof Splitter junction) return delivered(junction.receive(this,out.getOpposite(),item));
            if(next instanceof PrioritySplitter junction) return delivered(junction.receive(this,out.getOpposite(),item));
            if(next.direction()==out.getOpposite()) return false;
            if(next instanceof Sorter && next.direction().getClockWise()==out.getOpposite()) return false;
            if(!next.belt) return delivered(next.accept(item));
            next.advance(time);
            if(!next.cargo.isEmpty()) return false;
            next.cargo=belt?item.copy():item.copyWithCount(1);
            next.entry=out;
            next.sync();
            return true;
        }
        Direction side=target instanceof AbstractFurnaceBlockEntity ? Direction.UP : out.getOpposite();
        var inventory=level.getCapability(Capabilities.ItemHandler.BLOCK,to,side);
        return delivered(inventory!=null && ItemHandlerHelper.insertItemStacked(inventory,item.copyWithCount(1),false).isEmpty());
    }

    boolean accept(ItemStack stack) { return false; }

    private void pull() {
        BlockPos from=worldPosition.relative(direction().getOpposite());
        if(!level.hasChunkAt(from) || !((ServerLevel)level).shouldTickBlocksAt(ChunkPos.asLong(from))) return;
        var be=level.getBlockEntity(from);
        boolean furnace=be instanceof AbstractFurnaceBlockEntity;
        if(!furnace && !(be instanceof MatrixManufacturer)
            && !(be instanceof net.minecraft.world.level.block.entity.ChestBlockEntity)
            && !(be instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity)
            && !(be instanceof LogisticsTower.TowerBE)
            && !(be instanceof ProcessPlant)
            && !(be instanceof OrbitalUnit)
            && !(be instanceof TieredPower.ExchangerBE)
            && !(be instanceof plan.sencly.multiblock.MultiblockBlocks.ItemHatchBE)
            && !(be instanceof Warehouse.Stock)) return;
        var source=level.getCapability(Capabilities.ItemHandler.BLOCK,from,furnace?Direction.DOWN:direction());
        if(source==null) return;
        int limit=BeltFlow.pullLimit(this,from);
        for(int i=0;i<source.getSlots();i++) {
            var item=source.extractItem(i,limit,false);
            if(item.isEmpty()) continue;
            cargo=item;
            milestone("belt_pull");
            entry=direction();
            sync();
            return;
        }
    }

    void collect(Player p) {
        if(!head.isEmpty()) {
            p.getInventory().placeItemBackInInventory(head);
            head=ItemStack.EMPTY;
            if((this instanceof Splitter || this instanceof PrioritySplitter || this instanceof Sorter) && !cargo.isEmpty()) {
                head=cargo;
                cargo=ItemStack.EMPTY;
            }
            blocked=false;
        } else if(!cargo.isEmpty()) {
            p.getInventory().placeItemBackInInventory(cargo);
            cargo=ItemStack.EMPTY;
            if(this instanceof Smelter || this instanceof Refiner) progress=0;
        } else { describe(p); return; }
        sync();
    }

    void describe(Player p) {
        var rules=Production.get(level);
        if(belt) p.displayClientMessage(tr("belt.status",side(),rate,tr(extract?"belt.auto":"belt.manual")),true);
        else {
            var cell=ore();
            p.displayClientMessage(tr("mine.status",cell==null?tr("mine.below"):cell.display(rules,level.getGameTime()),
                cargo.getCount(),powerStatus(rules),side()),true);
        }
    }

    void sync() {
        setChanged();
        if(belt&&level instanceof ServerLevel server)BeltFlow.queue(server,this);
        else level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.saveAdditional(tag,lookup);
        if(operator!=null)tag.putUUID("operator",operator);
        if(drive!=null){tag.putInt("drive",drive.getEnergyStored());tag.putBoolean("legacyDrive",legacyDrive);}
        tag.putInt("charge",charge);
        tag.putInt("progress",progress);
        tag.putBoolean("blocked",blocked);
        if(extract) tag.putBoolean("extract",true);
        if(!head.isEmpty()) tag.put("head",head.save(lookup));
        if(!cargo.isEmpty()) {
            tag.put("cargo",cargo.save(lookup));
            tag.putInt("entry",entry.get3DDataValue());
        }
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.loadAdditional(tag,lookup);
        logged=null;
        operator=tag.hasUUID("operator")?tag.getUUID("operator"):null;
        lastCheck=Long.MIN_VALUE;
        if(drive!=null) {
            legacyDrive=tag.getBoolean("legacyDrive")||!tag.contains("drive")&&getBlockState().is(Industry.MINER2.get());
            drive.restore(tag.getInt("drive"));
        }
        charge=tag.getInt("charge");
        progress=tag.getInt("progress");
        blocked=tag.getBoolean("blocked");
        extract=belt && tag.getBoolean("extract");
        cargo=ItemStack.parseOptional(lookup,tag.getCompound("cargo"));
        head=ItemStack.parseOptional(lookup,tag.getCompound("head"));
        entry=Direction.from3DDataValue(tag.getInt("entry"));
        if(belt && tag.contains("beltTick")) {
            if(motion==null) motion=new BeltMotion();
            motion.record(tag.getLong("beltTick"),cargo,head,entry,blocked,rate);
        }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        var tag=saveWithoutMetadata(lookup);
        if(belt && level!=null) tag.putLong("beltTick",level.getGameTime());
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
