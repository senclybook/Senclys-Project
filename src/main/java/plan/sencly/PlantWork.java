package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;
import plan.sencly.research.Research;

/** Alternates process selection, conditioning and work. The commit rechecks the world and every tank. */
final class PlantWork {
    enum Status {
        STRUCTURE,LOCKED,IDLE,INPUT,PRODUCT,FEED,DRAIN,CATALYST,POWER,UNDERVOLTAGE,HEAT,PRESSURE,CONDENSE,
        COOLANT,STAGE,DEPOSIT,WORKING,BROWNOUT,PAUSED,GENERATING,BUFFER,SERVICE,OFFLINE,TEST,BERTH,SHAFT,LAUNCH,MOORED;
        String key(){return name().toLowerCase(Locale.ROOT);}
    }
    private static final int SERVICE_INTERVAL=36000;
    private static final int AUTO=0, AUTO_K_PER_TICK=256, AUTO_BAR_PER_TICK=16;
    private static final int FE_PER_PRESSURE_STEP=12; // One stroke moves up to two bar.
    private static final int[] TEMP={0,298,90,600,1500,2200}, PRESSURE={0,1,4,10,30,100};
    final ProcessPlant plant;
    Status state=Status.IDLE;
    int heatSetting=AUTO,pressureSetting=AUTO;
    int progress,shown=-1,mode=1,batch=1,wear,serviceTicks,kelvin=298,bar=1,draw;
    int burn,generation;
    String selected="",running="";
    boolean parallel=true,held;
    boolean paid(){return progress>0||carry>0;}
    private final Map<String,Integer> catalystWear=new HashMap<>();
    private long scanned=Long.MIN_VALUE;
    private Map<Industry.Deposit,BlockPos> deposits=Map.of();
    private long carry;
    private int jobCost;
    private int retryYard;
    private boolean launching,moored;
    private long nextMooringCheck;
    PlantWork(ProcessPlant owner){plant=owner;}
    final net.neoforged.neoforge.items.IItemHandler serviceIntake=new net.neoforged.neoforge.items.IItemHandler(){
        @Override public int getSlots(){return 1;}
        @Override public int getSlotLimit(int slot){return slot==0?1:0;}
        @Override public ItemStack getStackInSlot(int slot){return ItemStack.EMPTY;}
        @Override public boolean isItemValid(int slot,ItemStack offered){
            return slot==0&&offered.is(ProductionParts.item("service_kit"))&&plant.readyForIO()
                &&plant.getLevel() instanceof ServerLevel world&&GridSettings.get(world).service;
        }
        @Override public ItemStack insertItem(int slot,ItemStack offered,boolean simulate){
            if(!isItemValid(slot,offered)||serviceTicks<SERVICE_INTERVAL)return offered;
            if(!simulate){serviceTicks=0;plant.setChanged();}
            return offered.copyWithCount(offered.getCount()-1);
        }
        @Override public ItemStack extractItem(int slot,int n,boolean simulate){return ItemStack.EMPTY;}
    };
    boolean active(){return switch(state){
        case WORKING,BROWNOUT,GENERATING,HEAT,CONDENSE,PRESSURE,TEST -> true;
        default -> false;
    };}
    private void clear(){retryYard=0;running="";progress=0;batch=1;carry=0;jobCost=0;}
    // Warm-up may reserve several lines. A fractional payment already belongs to that batch.
    boolean discardUnpaidBatch(){
        if(paid())return false;
        clear();return true;
    }
    boolean cancelHeldBatch(){
        if(!held||burn>0||!paid())return false;
        clear();return true;
    }
    private void changeOrder(int shift){
        var jobs=plant.jobs();
        if(jobs.isEmpty())return;
        int current=-1;
        for(int i=0;i<jobs.size();i++)if(jobs.get(i).id().toString().equals(selected))current=i;
        int index=current<0?(shift<0?jobs.size()-1:0):Math.floorMod(current+shift,jobs.size());
        selected=jobs.get(index).id().toString();shown=index;clear();
    }
    boolean pin(ServerPlayer player,ResourceLocation id){
        if(paid()||burn>0||!plant.stillValid(player)||!plant.claim(player))return false;
        var jobs=plant.jobs();
        for(int i=0;i<jobs.size();i++){
            var job=jobs.get(i);
            if(!job.id().equals(id))continue;
            if(!plant.allowed(player.serverLevel(),job.value()))return false;
            selected=id.toString();shown=i;clear();plant.setChanged();return true;
        }
        return false;
    }
    boolean control(ServerPlayer player,int action){
        if(!plant.stillValid(player)||!plant.claim(player))return false;
        if(action>=0&&action<=2&&(paid()||burn>0)){
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("plant.sencly.order_busy"),true);
            return false;
        }
        switch(action){
            case 0 -> changeOrder(-1);
            case 1 -> changeOrder(1);
            case 2 -> {selected="";shown=-1;clear();}
            case 3 -> {if(ProcessSeries.generator(plant.station)||!discardUnpaidBatch())return false;mode=(mode+1)%3;}
            case 4 -> heatSetting=(heatSetting+1)%TEMP.length;
            case 5 -> pressureSetting=(pressureSetting+1)%PRESSURE.length;
            case 6 -> {if(burn>0||!discardUnpaidBatch())return false;parallel=!parallel;}
            case 7 -> {
                int slot=player.getInventory().findSlotMatchingItem(new ItemStack(ProductionParts.item("service_kit")));
                if(serviceTicks==0||!player.isCreative()&&slot<0)return false;
                if(!player.isCreative())player.getInventory().removeItem(slot,1);
                serviceTicks=0;
            }
            case 8 -> {if(!cancelHeldBatch())return false;}
            case 9,10 -> held=action==9;
            default -> {return false;}
        }
        plant.setChanged();return true;
    }
    OreCell deposit(ServerLevel world,ProcessRecipe recipe,int n){
        if(recipe.deposit().isEmpty())return null;
        var rules=Production.get(world);long now=world.getGameTime();
        BlockPos here=plant.getBlockPos();
        BlockPos location=here.below();
        if(plant.station.equals("mining_field")){
            if(scanned==Long.MIN_VALUE||now-scanned>=20){
                var center=here.relative(net.minecraft.core.Direction.valueOf(plant.front.name()).getOpposite(),4);
                deposits=Industry.scan(world,center,12,rules);
                scanned=now;
            }
            var target=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(recipe.deposit()));
            location=deposits.get(target);
        }
        if(location==null||Math.abs(location.getY()-here.getY())>12||!world.hasChunkAt(location))return null;
        return world.getBlockEntity(location) instanceof OreCell c&&!c.isRemoved()&&
            BuiltInRegistries.BLOCK.getKey(c.getBlockState().getBlock()).toString().equals(recipe.deposit())
            &&c.left(rules,now)>=n?c:null;
    }
    private Status requirement(ServerLevel world,ProcessRecipe r,int count){
        if(!plant.allowed(world,r))return Status.LOCKED;
        if(r.stages()>plant.tiers||plant.channels<count)return Status.STAGE;
        // One serial-numbered item per repair/upgrade. Never duplicate the first input's NBT across a batch.
        if(count>1&&WorkshopGear.individual(r))
            return Status.STAGE;
        if(!r.deposit().isEmpty()&&deposit(world,r,count)==null)return Status.DEPOSIT;
        if(r.dock()){
            for(int i=PlantStock.OUTPUT;i<PlantStock.SIZE;i++)if(!plant.itemsPort.stacks.get(i).isEmpty())return Status.PRODUCT;
        }
        // Do not flash a missing-parts alarm for the next build while the delivered ship is still here.
        if(!r.launch().isEmpty()&&!paid()){
            if(world.getGameTime()>=nextMooringCheck){
                moored=Shipyard.moored(world,plant);
                nextMooringCheck=world.getGameTime()+20;
            }
            if(moored)return Status.MOORED;
        }
        if(!plant.itemsPort.supplied(r,count))return Status.INPUT;
        if(!plant.itemsPort.tool(r))return Status.CATALYST;
        if(!r.launch().isEmpty()&&count!=1)return Status.STAGE;
        if(!plant.fluids.supplied(r,count))return Status.FEED;
        if(mode==2&&!plant.cooling)return Status.COOLANT;
        if(demand(r,count)>plant.gridLimit&&!r.generator())return Status.UNDERVOLTAGE;
        if(!r.launch().isEmpty()&&progress==0){
            var free=Shipyard.clearance(world,plant);
            if(free!=Status.IDLE)return free;
        }
        // Inputs can be removed by a player. Automation cannot fill the product side or drain the feed side.
        // Materialize the full transaction at admission and on commit, never for every intermediate work tick.
        if(progress>0&&progress<r.ticks()*1000)return Status.IDLE;
        if(plant.fluids.simulate(r,count,mode==2)==null)return mode==2&&plant.fluids.simulate(r,count,false)!=null?
            Status.COOLANT:Status.DRAIN;
        if(plant.itemsPort.quote(r,count,catalystWear.getOrDefault(key(r),0))==null)return Status.PRODUCT;
        return Status.IDLE;
    }
    private static String key(ProcessRecipe r){
        return r.catalyst().isEmpty()?"":BuiltInRegistries.ITEM.getKey(r.catalyst().getItem()).toString();
    }
    private int demand(ProcessRecipe r,int count){
        int factor=mode==0?55:mode==2?195:100;
        return ChemicalTower.cost(plant,Math.ceilDiv(r.rate()*count*factor,100),0);
    }
    private int unitCost(ProcessRecipe r,int count){
        return ChemicalTower.cost(plant,Math.ceilDiv(r.rate()*count*(mode==0?80:mode==2?130:100),100),jobCost);
    }
    private Status tune(ProcessRecipe r){
        var result=condition(r.window(),plant.energy,r.generator());
        if(result==Status.HEAT||result==Status.CONDENSE||result==Status.PRESSURE){
            plant.energy-=draw;
            plant.setChanged();
        }
        return result;
    }
    // Resolve the current recipe every tick. Never save its targets over the operator's dials.
    // Work starts on the next tick, so a conditioning payment cannot also buy production.
    Status condition(ProcessRecipe.Window window,int available,boolean generator){
        draw=0;
        int target=heatSetting==AUTO?window.aimK():targetK();
        int psi=pressureSetting==AUTO?window.aimBar():targetBar();
        int budget=generator?Integer.MAX_VALUE:available;
        Status result=Status.IDLE;
        if(kelvin!=target){
            // A weak supply can pay for a partial automatic ramp, still at one FE per kelvin.
            int limit=Math.min(AUTO_K_PER_TICK,budget);
            int step=heatSetting==AUTO?Math.clamp(target-kelvin,-limit,limit):Math.clamp(target-kelvin,-18,24);
            if(step==0||Math.abs(step)>budget)return Status.POWER;
            if(!generator)draw=Math.abs(step);
            kelvin+=step;
            result=step>0?Status.HEAT:Status.CONDENSE;
            // Keep manual adjustments sequential, including their safety checks.
            if(heatSetting!=AUTO||pressureSetting!=AUTO)return result;
        }else if(!window.heat(kelvin))return Status.OFFLINE;

        if(bar!=psi){
            int strokes=Math.min(pressureSetting==AUTO?AUTO_BAR_PER_TICK/2:1,(budget-draw)/FE_PER_PRESSURE_STEP);
            if(strokes==0)return result==Status.IDLE?Status.POWER:result;
            int step=Math.clamp(psi-bar,-2*strokes,2*strokes);
            if(!generator)draw+=Math.ceilDiv(Math.abs(step),2)*FE_PER_PRESSURE_STEP;
            bar+=step;
            if(result==Status.IDLE)result=Status.PRESSURE;
        }else if(!window.pressure(bar))return Status.OFFLINE;
        return result;
    }
    private Status select(ServerLevel world,List<RecipeHolder<ProcessRecipe>> recipes){
        shown=-1;
        Status best=Status.IDLE;int bestScore=-1;
        for(int i=0;i<recipes.size();i++){
            var holder=recipes.get(i);String key=holder.id().toString();var r=holder.value();
            if(!plant.listed(holder))continue;
            Status status=requirement(world,r,1);
            if(status==Status.IDLE){
                shown=i;running=key;
                if(parallel&&!r.generator())for(int c=plant.channels;c>1;c--)if(requirement(world,r,c)==Status.IDLE){batch=c;break;}
                jobCost=unitCost(r,batch);
                plant.setChanged();return Status.IDLE;
            }
            int score=switch(status){
                case LOCKED -> 0;
                case INPUT -> 1;
                case STAGE,DEPOSIT -> 2;
                case FEED,CATALYST -> 3;
                case DRAIN,PRODUCT,COOLANT,UNDERVOLTAGE -> 4;
                default -> 1;
            };
            if(score>bestScore){shown=i;bestScore=score;best=status;}
        }
        if(!selected.isEmpty()&&shown==-1){selected="";plant.setChanged();}
        return best;
    }
    int displayedIndex(){
        String id=running.isEmpty()?selected:running;
        if(id.isEmpty())return shown;
        var jobs=plant.jobs();
        if(shown>=0&&shown<jobs.size()&&jobs.get(shown).id().toString().equals(id))return shown;
        for(int i=0;i<jobs.size();i++)if(jobs.get(i).id().toString().equals(id))return i;
        return -1;
    }
    int displayedWear(){
        var jobs=plant.jobs();int i=displayedIndex();
        return i>=0&&i<jobs.size()?catalystWear.getOrDefault(key(jobs.get(i).value()),0):0;
    }
    int displayedDemand(int count){
        var jobs=plant.jobs();int i=displayedIndex();
        return i>=0&&i<jobs.size()?demand(jobs.get(i).value(),count):0;
    }
    Status advance(ServerLevel world){
        draw=0;
        if(launching)return Status.LAUNCH;
        if(!plant.access)return Status.LOCKED;
        if(!plant.formed)return Status.STRUCTURE;
        if(held||world.hasNeighborSignal(plant.getBlockPos()))return Status.PAUSED;
        if(retryYard>0){retryYard--;return state;}
        if(burn>0){
            if(plant.energy>ProcessPlant.CAP-generation)return Status.BUFFER;
            plant.energy+=generation;burn--;draw=generation;plant.setChanged();return Status.GENERATING;
        }
        boolean service=GridSettings.get(world).service;
        if(service&&serviceTicks>=SERVICE_INTERVAL)return Status.SERVICE;
        if(running.isEmpty()&&state!=Status.WORKING&&state!=Status.BROWNOUT&&state!=Status.GENERATING&&
            Math.floorMod(world.getGameTime()+plant.getBlockPos().asLong(),5)!=0)return state;
        var jobs=plant.jobs();
        if(jobs.isEmpty())return Status.IDLE;
        if(running.isEmpty()){
            var check=select(world,jobs);
            if(check!=Status.IDLE||running.isEmpty())return check;
        }
        shown=displayedIndex();
        if(shown<0||!plant.listed(jobs.get(shown))){
            return discardUnpaidBatch()?Status.IDLE:Status.LOCKED;
        }
        var r=jobs.get(shown).value();
        wear=catalystWear.getOrDefault(key(r),0);
        var pending=requirement(world,r,batch);
        if(pending!=Status.IDLE){
            discardUnpaidBatch();
            return pending;
        }
        var condition=tune(r);
        if(condition!=Status.IDLE)return condition;
        if(r.generator()){
            if(plant.energy>ProcessPlant.CAP-r.rate())return Status.BUFFER;
            if(!complete(world,r)){
                var retry=requirement(world,r,batch);
                return retry==Status.IDLE?Status.OFFLINE:retry;
            }
            generation=r.rate();burn=r.ticks()-1;plant.energy+=generation;draw=generation;plant.setChanged();
            return Status.GENERATING;
        }
        int unit=unitCost(r,batch);
        if(jobCost!=unit){jobCost=unit;carry=0;progress=0;}
        int need=demand(r,batch);
        int goal=r.ticks()*1000;
        if(progress<goal){
            if(plant.energy==0)return Status.POWER;
            long pendingCost=(long)(goal-progress)*unit-carry;
            int paid=(int)Math.min(Math.min(plant.energy,need),Math.ceilDiv(pendingCost,1000L));
            draw=paid;plant.energy-=paid;
            long millis=carry+1000L*paid;
            progress+=Math.toIntExact(millis/unit);carry=millis%unit;
            if(service)serviceTicks+=mode==2?2:1;
            plant.setChanged();
        }
        if(progress>=goal){
            if(!r.launch().isEmpty()){
                var free=Shipyard.clearance(world,plant);
                if(free!=Status.IDLE){retryYard=19;return free;}
            }
            if(!complete(world,r)){
                if(!r.launch().isEmpty()){retryYard=19;return Status.LAUNCH;}
                var retry=requirement(world,r,batch);
                return retry==Status.IDLE?Status.OFFLINE:retry;
            }
            return r.launch().isEmpty()?Status.WORKING:Status.MOORED;
        }
        if(r.dock()&&progress>=goal*9L/10)return Status.TEST;
        return draw<need?Status.BROWNOUT:Status.WORKING;
    }
    private boolean complete(ServerLevel world,ProcessRecipe r){
        if(!plant.verify(world)||!plant.allowed(world,r)||!r.window().heat(kelvin)||!r.window().pressure(bar)
                ||r.stages()>plant.tiers||batch>plant.channels)return false;
        var items=plant.itemsPort.quote(r,batch,wear);
        var media=plant.fluids.simulate(r,batch,mode==2);
        if(items==null||media==null)return false;
        if(!r.deposit().isEmpty()){
            OreCell source=deposit(world,r,batch);
            if(source==null||!source.take(Production.get(world),world.getGameTime(),batch))return false;
        }
        if(!r.launch().isEmpty()){
            if(batch!=1||launching)return false;
            launching=true;
            try{
                if(!Shipyard.launch(world,plant,r))return false;
            }finally{launching=false;}
        }
        String completed=running;
        plant.itemsPort.stacks=items.after();plant.fluids.commit(media);
        int completedBatch=batch; // clear() releases the running batch before research callbacks.
        FactoryTelemetry.processFluids(world,plant.team,r,completedBatch);
        Map<Item,Integer> bonusProduced = null;
        if(!r.deposit().isEmpty())for(var out:r.products()){
            int insertedExtra=0;
            if(plant.station.equals("mining_field")){
                int infLvl=Research.infiniteLevel(world,plant.team,plan.sencly.research.InfiniteTech.Track.MINING_YIELD);
                int extra=infLvl>0?plan.sencly.research.InfiniteTech.Track.MINING_YIELD.extraYield(infLvl,world.random.nextInt(100))*batch:0;
                if(extra>0){
                    int remaining=extra;
                    int maxStack=out.getMaxStackSize();
                    for(int slot=PlantStock.OUTPUT;slot<PlantStock.SIZE&&remaining>0;slot++){
                        var cur=plant.itemsPort.stacks.get(slot);
                        if(cur.isEmpty()){
                            int add=Math.min(remaining,maxStack);
                            plant.itemsPort.stacks.set(slot,out.copyWithCount(add));
                            remaining-=add;
                        } else if(ItemStack.isSameItemSameComponents(cur,out)&&cur.getCount()<cur.getMaxStackSize()){
                            int add=Math.min(remaining,cur.getMaxStackSize()-cur.getCount());
                            cur.grow(add);remaining-=add;
                        }
                    }
                    insertedExtra=extra-remaining;
                    if(insertedExtra>0){
                        if(bonusProduced==null)bonusProduced=new HashMap<>();
                        bonusProduced.merge(out.getItem(),insertedExtra,Integer::sum);
                    }
                }
            }
            FreightOrders.mine(world,plant.team,plant.getBlockPos(),out,out.getCount()*batch+insertedExtra);
        }
        if(!r.products().isEmpty()&&r.inputs().size()==1){
            for(var feed:items.used())FreightOrders.processed(world,plant.team,plant.getBlockPos(),
                completed,feed,feed.getCount(),r.products().getFirst());
        }
        FreightOrders.consumed(world,plant.team,items.used());
        for(var feed:items.used())FactoryTelemetry.consumed(world,plant.team,feed.getItem(),feed.getCount());
        if(!key(r).isEmpty())catalystWear.put(key(r),items.wear());
        clear();plant.setChanged();
        Research.record(world,plant.team,"operate_"+plant.station);
        // A paid run on the full-size line commissions its grade for the whole team.
        if(plant.design!=null&&ProcessSeries.calibrates(plant.station))
            for(int stage=2;stage<=plant.tiers;stage++)
                Research.record(world,plant.team,ProcessSeries.commissioned(plant.station,stage));
        Research.record(world,plant.team,DispatchGuide.operation(ResourceLocation.parse(completed)));
        for(var out:r.products()){
            Research.produced(world,plant.team,out);
            int extraCount=bonusProduced==null?0:bonusProduced.getOrDefault(out.getItem(),0);
            FactoryTelemetry.produced(world,plant.team,out.getItem(),out.getCount()*completedBatch+extraCount);
        }
        if(!r.launch().isEmpty()){
            nextMooringCheck=0;
            Research.record(world,plant.team,"ground_test");
            Research.record(world,plant.team,"starship");
            if(!plant.quiet)FactoryMute.sound(world,plant.getBlockPos(),FxSounds.SHIP_STOW.get(),.42f,.93f);
        }
        if(GridSettings.get(world).service&&r.discharges().stream().anyMatch(ProcessFluids::gas)
                &&plant.fluids.exhaustBackedUp()&&!plant.quiet){
            var pos=plant.getBlockPos();
            for(var player:world.getEntitiesOfClass(ServerPlayer.class,new net.minecraft.world.phys.AABB(pos).inflate(3),
                    p->!p.isSpectator()&&!p.isCreative()&&!WorkshopGear.sealed(p))){
                player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN,50));
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("plant.sencly.exhaust"),true);
            }
        }
        return true;
    }
    void save(CompoundTag tag){
        tag.putString("Order",selected);tag.putString("Running",running);
        tag.putInt("Work",progress);tag.putLong("Carry",carry);tag.putInt("Unit",jobCost);tag.putInt("Batch",batch);
        tag.putInt("Temp",kelvin);tag.putInt("Bar",bar);tag.putInt("TargetHeat",heatSetting);
        tag.putInt("TargetBar",pressureSetting);tag.putInt("LoadMode",mode);
        tag.putBoolean("Serial",!parallel);tag.putInt("Wear",serviceTicks);
        tag.putBoolean("OperatorHold",held);
        tag.putInt("Burn",burn);tag.putInt("Generation",generation);
        var tools=new CompoundTag();catalystWear.forEach(tools::putInt);tag.put("Catalysis",tools);
    }
    void loadBatch(CompoundTag tag){
        selected=tag.getString("Order");running=tag.getString("Running");shown=-1;
        held=tag.getBoolean("OperatorHold");
        progress=Math.clamp(tag.getInt("Work"),0,24000000);jobCost=Math.clamp(tag.getInt("Unit"),0,1000000);
        carry=Math.clamp(tag.getLong("Carry"),0L,Math.max(0,jobCost-1L));
        batch=Math.clamp(tag.getInt("Batch"),1,8);
        kelvin=tag.contains("Temp")?Math.clamp(tag.getInt("Temp"),1,20000):298;bar=Math.clamp(tag.getInt("Bar"),1,500);
        heatSetting=dial(tag.getInt("TargetHeat"),TEMP);
        pressureSetting=dial(tag.getInt("TargetBar"),PRESSURE);
        mode=tag.contains("LoadMode")?Math.clamp(tag.getInt("LoadMode"),0,2):1;parallel=!tag.getBoolean("Serial");
        if(!parallel&&batch>1)discardUnpaidBatch();
    }
    void load(CompoundTag tag){
        nextMooringCheck=0;
        loadBatch(tag);
        serviceTicks=Math.clamp(tag.getInt("Wear"),0,SERVICE_INTERVAL);
        if(ProcessSeries.generator(plant.station)){
            burn=Math.clamp(tag.getInt("Burn"),0,24000);generation=Math.clamp(tag.getInt("Generation"),0,64000);
        }
        catalystWear.clear();
        var tools=tag.getCompound("Catalysis");
        for(String key:tools.getAllKeys())catalystWear.put(key,Math.clamp(tools.getInt(key),0,10000));
    }
    private static int dial(int index,int[] choices){
        return index>=0&&index<choices.length?index:AUTO;
    }
    int targetK(){return TEMP[heatSetting];}
    int targetBar(){return PRESSURE[pressureSetting];}
}
