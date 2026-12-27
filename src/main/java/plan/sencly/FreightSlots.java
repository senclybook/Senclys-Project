package plan.sencly;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import plan.sencly.LogisticsMath.Mode;
import plan.sencly.multiblock.MultiblockBlueprint.Role;

/** Station bay policies. Equipment and the old physical filter slot are outside the freight address space. */
final class FreightSlots {
    static final int GOODS=12,TANKS=4,TANK=16000,SLOTS=GOODS+TANKS,MAX_STOCK=4096;

    /** Rates are per minute. Never bank a backlog through a power outage or a full bay. */
    static final class SteadySupply{
        static final int COST=200,PER_SECOND=16;
        record Proof(UUID team,String item,int rate){}
        static final class Proofs{
            private final Map<UUID,Map<String,Integer>> rates=new HashMap<>();
            int rate(UUID team,String id){
                var table=rates.get(team);
                return table==null?0:table.getOrDefault(id,0);
            }
            boolean record(UUID team,String id,int proven,int target){
                if(team==null||id==null||id.isBlank()||target<=0||proven<target)return false;
                int capped=Math.min(proven,Math.max(target,PER_SECOND*60));
                if(capped<=rate(team,id))return false;
                rates.computeIfAbsent(team,k->new HashMap<>()).put(id,capped);
                return true;
            }
            List<Proof> snapshot(){
                var result=new ArrayList<Proof>();
                rates.forEach((team,items)->items.forEach((id,rate)->result.add(new Proof(team,id,rate))));
                return result;
            }
        }
        static int prove(SteadyWindow counter,long second,int target,int previous){
            int maximum=Math.max(target,PER_SECOND*60);
            if(counter==null||target<=0||previous>=maximum)return previous;
            int low=Math.max(target,previous+1);
            if(counter.steadySeconds(second,low)<SteadyWindow.SECONDS)return previous;
            // A last-second burst must not buy a minute of continuous high-rate capacity.
            int high=Math.min(maximum,counter.totalProduced(second)-counter.totalConsumed(second));
            while(low<high){
                int mid=low+(high-low+1)/2;
                if(counter.steadySeconds(second,mid)==SteadyWindow.SECONDS)low=mid;
                else high=mid-1;
            }
            return low;
        }
        static boolean eligible(int slot,Mode mode,String id,int proven){
            return slot>=0&&slot<GOODS&&mode==Mode.SUPPLY&&id!=null&&!id.isBlank()&&proven>0;
        }
        record Fill(int count,int cost,int remainder){}
        static Fill plan(int rate,int remainder,int room,int energy){
            int carry=Math.clamp(remainder,0,59);
            if(rate<=0||room<=0||energy<COST)return new Fill(0,0,carry);
            int units=Math.min(rate,PER_SECOND*60)+carry;
            int count=Math.min(Math.min(room,energy/COST),units/60);
            return new Fill(count,count*COST,units%60);
        }
    }
    static final class Rule{
        Mode mode=Mode.STORAGE;
        int priority=2,target,reserve,minimum;
        String filter="",lane="1";
        boolean publicLane,steadySupply;
        int remainder;
        void steady(int slot,boolean on,int proven){
            steadySupply=on&&SteadySupply.eligible(slot,mode,filter,proven);
            if(!steadySupply)remainder=0;
        }
        void resetIfChanged(int slot,String previous){
            if(!filter.equals(previous)||!SteadySupply.eligible(slot,mode,filter,1))steady(slot,false,0);
        }
        long served;
        private final SupplyBalance.Retained receipt=new SupplyBalance.Retained();
        boolean singleDemand(){return mode==Mode.DEMAND&&!publicLane&&!filter.isEmpty();}
        Rule(boolean tank){target=tank?TANK:64;minimum=tank?250:1;}
        boolean accepts(String commodity){return filter.isEmpty()||filter.equals(commodity);}
        void set(int slot,int mode,int weight,int threshold,int keep,int batch,String route,String id,boolean open){
            boolean tracked=singleDemand();
            String previousLane=lane,previousFilter=filter;
            boolean tank=slot>=GOODS;
            int cap=tank?TANK:MAX_STOCK;
            this.mode=Mode.byOrdinal(mode);
            priority=Math.clamp(weight,0,5);
            target=Math.clamp(threshold,1,cap);
            reserve=Math.clamp(keep,0,cap);
            minimum=Math.clamp(batch,1,tank?TANK:64);
            lane=LogisticsMath.lane(route);
            if(lane.isBlank())lane="1";
            publicLane=open;
            filter="";
            var key=ResourceLocation.tryParse(tank?id:LegacyNames.canonical(id));
            if(key!=null&&!id.isBlank()&&(tank?BuiltInRegistries.FLUID.containsKey(key):
                    BuiltInRegistries.ITEM.containsKey(key)))filter=key.toString();
            resetIfChanged(slot,previousFilter);
            if(!tracked||!singleDemand()||!previousLane.equals(lane)||!previousFilter.equals(filter))receipt.clear();
        }
        CompoundTag save(){
            var t=new CompoundTag();
            t.putInt("Mode",mode.ordinal());t.putInt("Priority",priority);t.putInt("Target",target);
            t.putInt("Reserve",reserve);t.putInt("Batch",minimum);
            t.putString("Filter",filter);t.putString("Lane",lane);t.putBoolean("Open",publicLane);
            t.putLong("Served",served);
            if(steadySupply){t.putBoolean("SteadySupply",true);t.putInt("SteadyRemainder",remainder);}
            return t;
        }
        void load(int slot,CompoundTag t){
            set(slot,t.getInt("Mode"),t.getInt("Priority"),t.getInt("Target"),t.getInt("Reserve"),
                t.getInt("Batch"),t.getString("Lane"),t.getString("Filter"),t.getBoolean("Open"));
            served=Math.max(0,t.getLong("Served"));
            // World data is loaded separately. Check the actual team's proof before any payment.
            steadySupply=t.getBoolean("SteadySupply")&&SteadySupply.eligible(slot,mode,filter,1);
            remainder=steadySupply?Math.clamp(t.getInt("SteadyRemainder"),0,59):0;
        }
    }
    final Rule[] rules=new Rule[SLOTS];
    // Only the front stack travels through vanilla menu/container codecs. The extra units are
    // homogeneous with it, including all data components. Never encode an oversized ItemStack.
    private final ItemStack[] extra=new ItemStack[GOODS];
    private int deep;
    int extra(int slot){return extra[slot].getCount();}
    int stock(int slot){return port.getItem(slot).getCount()+extra(slot);}
    void clearExtra(){Arrays.fill(extra,ItemStack.EMPTY);deep=0;}
    private void overflow(int slot,ItemStack template,int n){
        extra[slot]=n>0?template.copyWithCount(n):ItemStack.EMPTY;
        if(n>0)deep|=1<<slot;else deep&=~(1<<slot);
    }
    boolean compatible(int slot,ItemStack stack){
        return extra[slot].isEmpty()||ItemStack.isSameItemSameComponents(extra[slot],stack);
    }
    void dropExtra(net.minecraft.world.level.Level level,net.minecraft.core.BlockPos pos){
        for(int i=0;i<GOODS;i++){
            var stack=extra[i];
            while(!stack.isEmpty())net.minecraft.world.Containers.dropItemStack(level,pos.getX(),pos.getY(),pos.getZ(),
                stack.split(Math.min(64,stack.getMaxStackSize())));
        }
        clearExtra();
    }
    final FluidStack[] contents=new FluidStack[TANKS];
    final int[] outbound=new int[SLOTS];
    final LogisticsTower.TowerBE port;
    private int credited;
    void clearReceipts(){
        for(var rule:rules)rule.receipt.clear();
        credited=0;
    }
    void supply(){
        for(int i=0;i<count();i++){
            var r=rules[i];
            if(!r.steadySupply)continue;
            int rate=FactoryTelemetry.steadyProvenRate(port.factoryTeam(),r.filter);
            if(!SteadySupply.eligible(i,r.mode,r.filter,rate)){
                r.steady(i,false,0);port.setChanged();continue;
            }
            if(port.energy<SteadySupply.COST||cargo(i).amount()>=r.target)continue;
            var item=BuiltInRegistries.ITEM.get(ResourceLocation.parse(r.filter));
            var sample=CargoLot.of(new ItemStack(item));
            var fill=SteadySupply.plan(rate,r.remainder,room(i,sample),port.energy);
            if(fill.count()>0){
                if(!put(i,sample.count(fill.count())))continue;
                port.debit(fill.cost(),false);
            }
            if(r.remainder!=fill.remainder()){
                r.remainder=fill.remainder();port.setChanged();
            }
        }
    }
    void forget(int slot){
        if(slot<0||slot>=GOODS)return;
        rules[slot].receipt.clear();
        credited&=~(1<<slot);
    }
    // Hoppers and shift-click can shrink a stack in place. Visit only slots with live receipts.
    void observe(){
        for(int mask=deep;mask!=0;mask&=mask-1){
            int i=Integer.numberOfTrailingZeros(mask);
            var front=port.getItem(i);
            var back=extra[i];
            int move=Math.min(back.getCount(),Math.min(64,back.getMaxStackSize())-front.getCount());
            if(move<=0)continue;
            port.displayStack(i,back.copyWithCount(front.getCount()+move));
            back.shrink(move);
            if(back.isEmpty())deep&=~(1<<i);
        }
        for(int mask=credited;mask!=0;mask&=mask-1){
            int slot=Integer.numberOfTrailingZeros(mask);
            var rule=rules[slot];
            rule.receipt.observe(stock(slot));
            if(!rule.singleDemand()||rule.receipt.count()==0)forget(slot);
        }
    }
    void signed(int slot,CargoLot lot){
        if(slot<0||slot>=count()||lot.liquid()||lot.empty())return;
        var rule=rules[slot];
        if(!rule.singleDemand()||!rule.filter.equals(lot.id()))return;
        rule.receipt.landed(lot.amount(),stock(slot));
        credited|=1<<slot;
    }
    SupplyBalance balance(int slot,CargoLot cargo,int moving){
        var rule=rules[slot];
        if(slot>=count()||!rule.singleDemand())return SupplyBalance.of(0,0,0,0);
        boolean matches=rule.filter.equals(cargo.id());
        return SupplyBalance.of(rule.target,matches?cargo.amount():0,rule.receipt.count(),moving);
    }
    private final EnumMap<Role,IFluidHandler> pipes=new EnumMap<>(Role.class);
    final IFluidHandler direct=new Manifold(null,null);
    FreightSlots(LogisticsTower.TowerBE port){
        this.port=port;
        clearExtra();
        Arrays.fill(contents,FluidStack.EMPTY);
        Arrays.setAll(rules,i->new Rule(i>=GOODS));
        for(var role:Role.values())if(role.pipe())
            pipes.put(role,new Manifold(role==Role.LIQUID_IN||role==Role.GAS_IN,
                role==Role.GAS_IN||role==Role.GAS_OUT));
    }
    IFluidHandler face(Role role){return pipes.get(role);}
    int count(){return port.isInterstellar()?12:8;}
    int tanks(){return port.isInterstellar()?4:2;}
    boolean enabled(int slot){return slot>=0&&(slot<count()||slot>=GOODS&&slot<GOODS+tanks());}
    boolean valid(int slot,CargoLot lot){
        return enabled(slot)&&!lot.empty()&&lot.liquid()==(slot>=GOODS)
            &&(slot<GOODS||lot.gas()==((slot-GOODS)%2==1))&&rules[slot].accepts(lot.id());
    }
    CargoLot cargo(int slot){
        if(!enabled(slot))return CargoLot.EMPTY;
        if(slot>=GOODS)return CargoLot.of(contents[slot-GOODS]);
        var front=port.getItem(slot);
        return extra[slot].isEmpty()?CargoLot.of(front):new CargoLot(extra[slot].copyWithCount(stock(slot)),FluidStack.EMPTY);
    }
    int available(int i){
        var r=rules[i];
        return Math.max(0,cargo(i).amount()-outbound[i]-(r.mode==Mode.SUPPLY?r.reserve:0));
    }
    void replace(int i,CargoLot lot){
        if(i<GOODS){
            if(lot.amount()>MAX_STOCK)throw new IllegalArgumentException("Freight bay overflow");
            int visible=Math.min(Math.min(64,lot.limit()),lot.amount());
            overflow(i,lot.item(),lot.amount()-visible);
            port.setItem(i,lot.item().copyWithCount(visible));
        }
        else {contents[i-GOODS]=lot.fluid().copy();port.setChanged();}
    }
    boolean take(int i,CargoLot lot){
        var stock=cargo(i);
        if(!stock.same(lot)||available(i)<lot.amount())return false;
        replace(i,stock.count(stock.amount()-lot.amount()));
        return true;
    }
    int room(int slot,CargoLot lot){
        if(!valid(slot,lot))return 0;
        var old=cargo(slot);
        if(!old.empty()&&!old.same(lot))return 0;
        return Math.max(0,(slot<GOODS?rules[slot].target:TANK)-old.amount());
    }
    boolean put(int slot,CargoLot lot){
        if(lot.empty()||room(slot,lot)<lot.amount())return false;
        replace(slot,lot.count(cargo(slot).amount()+lot.amount()));
        return true;
    }
    void save(CompoundTag tag,HolderLookup.Provider reg){
        for(int i=0;i<SLOTS;i++){
            var policy=rules[i].save();
            if(i<GOODS&&extra(i)>0)policy.putInt("ExtraUnits",extra(i));
            int retained=rules[i].receipt.count();
            if(retained>0)policy.putInt("Retained",retained);
            tag.put("Policy"+i,policy);
        }
        for(int i=0;i<TANKS;i++)if(!contents[i].isEmpty())tag.put("Medium"+i,contents[i].save(reg));
    }
    void load(CompoundTag tag,HolderLookup.Provider reg){
        clearReceipts();clearExtra();Arrays.fill(outbound,0);
        for(int i=0;i<SLOTS;i++){
            if(!tag.contains("Policy"+i)){rules[i]=new Rule(i>=GOODS);continue;}
            var policy=tag.getCompound("Policy"+i);
            var rule=rules[i];
            rule.load(i,policy);
            if(i<count()&&!port.getItem(i).isEmpty()){
                var front=port.getItem(i);
                overflow(i,front,Math.clamp(policy.getInt("ExtraUnits"),0,MAX_STOCK-front.getCount()));
            }
            if(i>=count()||!rule.singleDemand()||!rule.filter.equals(cargo(i).id()))continue;
            rule.receipt.restore(policy.getInt("Retained"),stock(i));
            if(rule.receipt.count()>0)credited|=1<<i;
        }
        for(int i=0;i<tanks();i++){
            var f=FluidStack.parseOptional(reg,tag.getCompound("Medium"+i));
            contents[i]=!f.isEmpty()&&ProcessFluids.gas(f)==(i%2==1)?f.copyWithAmount(Math.min(TANK,f.getAmount())):FluidStack.EMPTY;
        }
    }
    /** Legacy filter remains a real item accessible in the service slot. */
    void migrate(CompoundTag t,ItemStack filter){
        clearReceipts();clearExtra();Arrays.fill(outbound,0);
        Arrays.fill(contents,FluidStack.EMPTY);
        Arrays.setAll(rules,i->new Rule(i>=GOODS));
        String id=filter.isEmpty()?"":BuiltInRegistries.ITEM.getKey(filter.getItem()).toString();
        for(int i=0;i<6;i++){
            rules[i].set(i,t.getInt("Mode"),2,64,0,t.getBoolean("BulkOnly")?16:1,
                Integer.toString(Math.clamp(t.getInt("Channel"),1,16)),id,t.getBoolean("PublicChannel"));
        }
    }
    boolean empty(){return Arrays.stream(contents).allMatch(FluidStack::isEmpty);}
    final IFluidHandler rescue=new Manifold(false,null);
    private final class Manifold implements IFluidHandler{
        private final Boolean input,gas;
        Manifold(Boolean input,Boolean gas){this.input=input;this.gas=gas;}
        boolean live(int index){
            return (port.online()||this==rescue&&!port.isRemoved())&&index>=0&&index<tanks()&&(gas==null||gas==(index%2==1));
        }
        @Override public int getTanks(){return tanks();}
        @Override public int getTankCapacity(int i){return i>=0&&i<tanks()?TANK:0;}
        @Override public FluidStack getFluidInTank(int i){return live(i)?contents[i].copy():FluidStack.EMPTY;}
        @Override public boolean isFluidValid(int i,FluidStack fluid){
            return input!=Boolean.FALSE&&live(i)&&!fluid.isEmpty()&&rules[GOODS+i].mode!=Mode.DEMAND
                &&valid(GOODS+i,CargoLot.of(fluid));
        }
        @Override public int fill(FluidStack fluid,FluidAction action){
            if(fluid.isEmpty())return 0;
            var lot=CargoLot.of(fluid);
            for(int pass=0;pass<2;pass++)for(int i=0;i<tanks();i++){
                if((pass==0)==contents[i].isEmpty()||!isFluidValid(i,fluid))continue;
                int n=Math.min(fluid.getAmount(),room(GOODS+i,lot));
                if(n<1)continue;
                if(action.execute())put(GOODS+i,lot.count(n));
                return n;
            }
            return 0;
        }
        @Override public FluidStack drain(FluidStack request,FluidAction action){
            if(input==Boolean.TRUE||request.isEmpty())return FluidStack.EMPTY;
            for(int i=0;i<tanks();i++){
                if(!live(i)||contents[i].isEmpty()||!FluidStack.isSameFluidSameComponents(contents[i],request))continue;
                int n=Math.min(request.getAmount(),this==rescue?contents[i].getAmount()-outbound[GOODS+i]:available(GOODS+i));
                if(n<=0)continue;
                var result=contents[i].copyWithAmount(n);
                if(action.execute()){contents[i].shrink(n);port.setChanged();}
                return result;
            }
            return FluidStack.EMPTY;
        }
        @Override public FluidStack drain(int n,FluidAction action){
            if(n>0)for(int i=0;i<tanks();i++)if(live(i)&&(this==rescue?!contents[i].isEmpty():available(GOODS+i)>0))
                return drain(contents[i].copyWithAmount(n),action);
            return FluidStack.EMPTY;
        }
    }
}
